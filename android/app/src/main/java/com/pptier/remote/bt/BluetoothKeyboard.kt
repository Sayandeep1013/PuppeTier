package com.pptier.remote.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/**
 * Makes the phone a Bluetooth keyboard, the way wireless presentation clickers work.
 * The laptop needs nothing installed: PowerPoint, Google Slides, Keynote, Canva and PDF viewers all
 * react to the arrow keys this sends. See docs/specs/bluetooth-pairing.md for the pairing flow.
 */
@SuppressLint("MissingPermission") // every entry point checks hasPermission() first
class BluetoothKeyboard(private val context: Context) {

    data class Host(val name: String, val address: String, val isComputer: Boolean, val bonded: Boolean)

    sealed interface Status {
        data object Unsupported : Status
        data object NeedsPermission : Status
        data object BluetoothOff : Status
        data object Starting : Status
        data object Ready : Status
        data class Pairing(val host: Host) : Status
        data class Connecting(val host: Host) : Status
        data class Connected(val host: Host) : Status
        data class Failed(val message: String) : Status
    }

    val friendly: FriendlyName = FriendlyName.get(context)

    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val prefs = context.getSharedPreferences("pptier_bt", Context.MODE_PRIVATE)
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val _status = MutableStateFlow<Status>(Status.Starting)
    val status: StateFlow<Status> = _status.asStateFlow()

    /** Laptops this phone already knows: paired computers, plus anything that has connected to PuppeTier before. */
    private val _hosts = MutableStateFlow<List<Host>>(emptyList())
    val hosts: StateFlow<List<Host>> = _hosts.asStateFlow()

    /** Computers found nearby while the "connect a laptop" screen is open. */
    private val _nearby = MutableStateFlow<List<Host>>(emptyList())
    val nearby: StateFlow<List<Host>> = _nearby.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** The name the laptop will show for this phone right now. */
    private val _visibleName = MutableStateFlow("this phone")
    val visibleName: StateFlow<String> = _visibleName.asStateFlow()

    private var hid: BluetoothHidDevice? = null
    private var proxyRequested = false
    private var registered = false
    private var registeringSince = 0L
    private var connected: BluetoothDevice? = null
    private var receiverOn = false
    private var wantScan = false
    private var pairingActive = false
    /** Tries left to get back to a laptop that dropped out by itself (out of range, asleep). */
    @Volatile private var returnsLeft = 0
    /** The connection being made right now is our own idea, not a tap: a tap on something else goes first. */
    @Volatile private var returning = false
    /** Tries left to become a keyboard (again) before saying it doesn't work. */
    @Volatile private var registersLeft = 0
    /** Android only lets the app in front be a keyboard. */
    @Volatile var inFront = false
    private val found = LinkedHashMap<String, BluetoothDevice>()

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && adapter != null
    val isConnected: Boolean get() = connected != null

    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
        )
        else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION) // scanning needs it on Android 9–11
    }

    fun hasPermission(): Boolean =
        permissions().all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Safe to call often (on resume, after permission, after Bluetooth turns on). */
    fun start() {
        if (!supported) { _status.value = Status.Unsupported; return }
        if (!hasPermission()) { _status.value = Status.NeedsPermission; return }
        listenToSystem()
        val a = adapter ?: return
        if (!a.isEnabled) { _status.value = Status.BluetoothOff; return }
        if (!pairingActive) restoreName()
        _visibleName.value = a.name ?: "this phone"
        refreshHosts()
        if (registered) {
            val c = connected
            if (c != null) _status.value = Status.Connected(c.toHost())
            else if (_status.value !is Status.Pairing && _status.value !is Status.Connecting) _status.value = Status.Ready
            return
        }
        registersLeft = 3
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, 10_000)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hid != null) {
            // Android takes the keyboard role away while the app is in the background: ask for it again.
            if (System.currentTimeMillis() - registeringSince > 5000) {
                _status.value = Status.Starting
                register()
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !proxyRequested) {
            _status.value = Status.Starting
            proxyRequested = a.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
            if (!proxyRequested) _status.value = Status.Unsupported
        }
    }

    fun stop() {
        stayAway()
        returning = false
        main.removeCallbacks(registerAgain)
        main.removeCallbacks(giveUp)
        stopScan()
        endPairing()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching { if (registered && hasPermission()) hid?.unregisterApp() }
        runCatching { hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) } }
        if (receiverOn) runCatching { context.unregisterReceiver(systemReceiver) }
        receiverOn = false
        hid = null; registered = false; connected = null; proxyRequested = false; registeringSince = 0L
    }

    fun refreshHosts() {
        if (!hasPermission()) return
        val known = prefs.getStringSet("known_hosts", emptySet()).orEmpty()
        val bonded = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        _hosts.value = bonded.map { it.toHost() }
            .filter { it.isComputer || it.address in known }
            .sortedBy { it.name.lowercase() }
        if (found.isNotEmpty()) publishNearby()
    }

    // ---------------------------------------------------------------- pairing session

    /** Pairing screen opened: show up on the laptop as "PuppeTier · Red Tomato" for a few minutes. */
    fun beginPairing() {
        if (!hasPermission()) return
        stopReturning()
        val a = adapter ?: return
        main.removeCallbacks(pairingTimeout)
        main.postDelayed(pairingTimeout, 3 * 60_000L)
        if (pairingActive && a.name == friendly.bluetoothName) return
        pairingActive = true
        if (!prefs.contains("original_name") && a.name != friendly.bluetoothName) prefs.edit().putString("original_name", a.name).apply()
        val renamed = runCatching { a.setName(friendly.bluetoothName) }.getOrDefault(false)
        _visibleName.value = if (renamed) friendly.bluetoothName else (a.name ?: "this phone")
    }

    /** Pairing finished or abandoned: give the phone its own name back. */
    fun endPairing() {
        main.removeCallbacks(pairingTimeout)
        pairingActive = false
        restoreName()
    }

    private val pairingTimeout = Runnable { endPairing() }

    private fun restoreName() {
        val original = prefs.getString("original_name", null) ?: return
        if (!hasPermission()) return
        val a = adapter ?: return
        if (a.isEnabled && runCatching { a.setName(original) }.getOrDefault(false)) {
            prefs.edit().remove("original_name").apply()
            _visibleName.value = original
        }
    }

    // ---------------------------------------------------------------- finding laptops nearby

    fun startScan() {
        if (!hasPermission()) return
        wantScan = true
        val a = adapter ?: return
        if (!a.isEnabled) return
        // Android can say no: Location is off (Android 11 and older), or Bluetooth is busy. Then "Look again" shows.
        _scanning.value = runCatching { a.isDiscovering || a.startDiscovery() }.getOrDefault(false)
    }

    fun stopScan() {
        wantScan = false
        main.removeCallbacks(scanAgain)
        _scanning.value = false
        if (hasPermission()) runCatching { adapter?.cancelDiscovery() }
    }

    /** Discovery runs ~12 s at a time; keep looking while the screen is open, but not while pairing or connecting. */
    private val scanAgain: Runnable = object : Runnable {
        override fun run() {
            if (!wantScan) return
            if (_status.value is Status.Pairing || _status.value is Status.Connecting) main.postDelayed(this, 1500) else startScan()
        }
    }

    private fun publishNearby() {
        val bondedAddresses = runCatching { adapter?.bondedDevices.orEmpty().map { it.address }.toSet() }.getOrDefault(emptySet())
        _nearby.value = found.values.map { it.toHost().copy(bonded = it.address in bondedAddresses) }
    }

    /** Tap on a nearby laptop: connect if already paired, otherwise start pairing from the phone. */
    fun pair(host: Host) {
        if (!hasPermission()) return
        val device = found[host.address] ?: adapter?.getRemoteDevice(host.address) ?: return
        stopReturning()
        runCatching { adapter?.cancelDiscovery() } // discovery slows pairing down
        if (device.bondState == BluetoothDevice.BOND_BONDED) { connect(device.toHost()); return }
        _status.value = Status.Pairing(host)
        if (!device.createBond()) {
            _status.value = Status.Failed("Couldn't start pairing with ${host.name}. Keep its Bluetooth settings open and try again.")
        }
    }

    // ---------------------------------------------------------------- connecting

    fun connect(host: Host) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !hasPermission()) return
        val h = hid ?: return
        val device = adapter?.getRemoteDevice(host.address) ?: return
        stayAway()
        returning = false
        // Let go of the laptop it's on, or still on its way to.
        val other = connected?.address ?: (_status.value as? Status.Connecting)?.host?.address
        if (other != null && other != host.address) runCatching { adapter?.getRemoteDevice(other)?.let { h.disconnect(it) } }
        runCatching { adapter?.cancelDiscovery() } // older phones fail to connect while searching
        _status.value = Status.Connecting(host)
        if (!h.connect(device)) _status.value = Status.Failed("Couldn't reach ${host.name}. Is its Bluetooth on?")
    }

    fun disconnect() {
        stayAway()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !hasPermission()) return
        connected?.let { hid?.disconnect(it) }
    }

    private fun stayAway() {
        returnsLeft = 0
        main.removeCallbacks(comeBack)
    }

    /** The presenter wants another laptop: forget about getting back to the last one, also when that's under way. */
    private fun stopReturning() {
        stayAway()
        if (!returning) return
        returning = false
        val target = (_status.value as? Status.Connecting)?.host ?: return
        if (connected != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching { adapter?.getRemoteDevice(target.address)?.let { hid?.disconnect(it) } }
        _status.value = Status.Ready
    }

    /** The laptop dropped out by itself: a computer never calls a keyboard back, so the phone has to. */
    private val comeBack = Runnable {
        if (returnsLeft <= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !hasPermission()) return@Runnable
        val target = lastDevice()
        if (target == null || !registered || connected != null || _status.value !is Status.Ready) return@Runnable
        returnsLeft--
        returning = true
        _status.value = Status.Connecting(target.toHost())
        if (hid?.connect(target) != true) { _status.value = Status.Ready; comeBackSoon() }
    }

    private fun comeBackSoon() {
        main.removeCallbacks(comeBack)
        if (returnsLeft > 0) main.postDelayed(comeBack, 3000)
    }

    fun dismissError() {
        if (_status.value is Status.Failed) _status.value = if (registered) Status.Ready else Status.Starting
        start()
    }

    // ---------------------------------------------------------------- keys

    /** Presentation commands → keys. Returns false if no laptop is connected. */
    fun command(cmd: String, slide: Int? = null): Boolean {
        if (connected == null) return false
        when (cmd) {
            "next" -> tap(Keys.RIGHT)
            "back" -> tap(Keys.LEFT)
            "blank" -> tap(Keys.B)
            "start" -> tap(Keys.F5)
            "startHere" -> tap(Keys.F5, Keys.SHIFT)
            "stop" -> tap(Keys.ESC)
            "goto" -> if (slide != null) {
                // PowerPoint and Keynote: type the slide number, then Enter.
                (slide + 1).toString().forEach { tap(Keys.digit(it)) }
                tap(Keys.ENTER)
            }
            else -> return false
        }
        return true
    }

    private fun tap(key: Int, modifiers: Int = 0) {
        io.execute {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@execute
            val device = connected ?: return@execute
            val h = hid ?: return@execute
            runCatching {
                h.sendReport(device, REPORT_ID, byteArrayOf(modifiers.toByte(), 0, key.toByte(), 0, 0, 0, 0, 0))
                Thread.sleep(14)
                h.sendReport(device, REPORT_ID, ByteArray(8))
                Thread.sleep(10)
            }
        }
    }

    // ---------------------------------------------------------------- Bluetooth plumbing

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
            hid = proxy as BluetoothHidDevice
            register()
        }

        override fun onServiceDisconnected(profile: Int) {
            hid = null; registered = false; connected = null; proxyRequested = false; registeringSince = 0L
            _status.value = Status.Starting
            main.postDelayed({ if (receiverOn && inFront) start() }, 1000) // receiverOn: the keyboard screen is still open
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun register() {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "PuppeTier Remote", "Presentation remote", "PuppeTier",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD, KEYBOARD_DESCRIPTOR,
        )
        registeringSince = System.currentTimeMillis()
        val ok = runCatching { hid?.registerApp(sdp, null, null, io, callback) ?: false }.getOrDefault(false)
        if (!ok) {
            registeringSince = 0L
            notAKeyboard()
        }
    }

    /** Android refused, or took the role away: try a few times while the app is in front, then say so. */
    private fun notAKeyboard() {
        if (!inFront) { _status.value = Status.Starting; return } // start() asks again when the app is back
        if (registersLeft <= 0) { _status.value = Status.Failed(NO_KEYBOARD); return }
        registersLeft--
        _status.value = Status.Starting
        main.removeCallbacks(registerAgain)
        main.postDelayed(registerAgain, 1000)
    }

    private val registerAgain = Runnable {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hid != null && !registered && inFront && hasPermission()) register()
    }

    /** Some phones say yes and then never answer. */
    private val giveUp = Runnable {
        if (_status.value != Status.Starting || !inFront) return@Runnable
        if (hid == null) proxyRequested = false
        registeringSince = 0L
        _status.value = Status.Failed(NO_KEYBOARD)
    }

    // Created lazily: BluetoothHidDevice.Callback doesn't exist before Android 9.
    private val callback by lazy { hidCallback() }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun hidCallback() = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            this@BluetoothKeyboard.registered = registered
            registeringSince = 0L
            if (!registered) {
                connected = null
                if (hid != null) notAKeyboard() else _status.value = Status.Starting
                return
            }
            if (connected == null) _status.value = Status.Ready
            // Reconnect to the laptop used last time, so it "just works" next time.
            // Not while the presenter is connecting a new one.
            val target = if (pairingActive) null else pluggedDevice ?: lastDevice()
            if (target != null && connected == null) {
                returning = true
                _status.value = Status.Connecting(target.toHost())
                if (hid?.connect(target) != true) _status.value = Status.Ready
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connected = device
                    returning = false
                    returnsLeft = 8
                    registersLeft = 3
                    val known = prefs.getStringSet("known_hosts", emptySet()).orEmpty() + device.address
                    prefs.edit().putString("last", device.address).putStringSet("known_hosts", known).apply()
                    main.post { stopScan(); endPairing() }
                    _status.value = Status.Connected(device.toHost())
                }
                BluetoothProfile.STATE_CONNECTING -> if (connected == null) _status.value = Status.Connecting(device.toHost())
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connected == null || connected?.address == device.address) {
                        connected = null
                        val s = _status.value
                        // The old laptop letting go mustn't hide that the next one is being connected.
                        val another = s is Status.Connecting && s.host.address != device.address
                        if (registered && s !is Status.Pairing && !another) { returning = false; _status.value = Status.Ready }
                    }
                    main.post { refreshHosts(); comeBackSoon() }
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            hid?.replyReport(device, type, REPORT_ID.toByte(), ByteArray(8))
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    private fun lastDevice(): BluetoothDevice? {
        val address = prefs.getString("last", null) ?: return null
        return runCatching { adapter?.bondedDevices?.firstOrNull { it.address == address } }.getOrNull()
    }

    private fun Intent.device(): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else { @Suppress("DEPRECATION") getParcelableExtra(BluetoothDevice.EXTRA_DEVICE) }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val s = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (s == BluetoothAdapter.STATE_ON) { start(); if (wantScan) startScan() }
                    if (s == BluetoothAdapter.STATE_OFF) {
                        registered = false; connected = null; hid = null; proxyRequested = false; registeringSince = 0L
                        _scanning.value = false
                        _status.value = Status.BluetoothOff
                    }
                }
                BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED -> {
                    val device = intent.device() ?: return
                    val major = runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()
                    if (major == BluetoothClass.Device.Major.COMPUTER) {
                        found[device.address] = device
                        publishNearby()
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    main.removeCallbacks(scanAgain)
                    if (wantScan) main.postDelayed(scanAgain, 1500)
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    refreshHosts()
                    val device = intent.device() ?: return
                    when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                        // Just paired with a laptop: connect straight away so the user doesn't have to.
                        BluetoothDevice.BOND_BONDED -> if (registered && connected == null) connect(device.toHost())
                        BluetoothDevice.BOND_NONE -> if ((_status.value as? Status.Pairing)?.host?.address == device.address) {
                            _status.value = Status.Failed("Pairing with ${device.toHost().name} didn't finish. Try again and click Yes on the laptop.")
                        }
                    }
                }
            }
        }
    }

    private fun listenToSystem() {
        if (receiverOn) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context.registerReceiver(systemReceiver, filter, Context.RECEIVER_EXPORTED)
        else context.registerReceiver(systemReceiver, filter)
        receiverOn = true
    }

    private fun BluetoothDevice.toHost(): Host {
        val n = runCatching { name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Unnamed computer"
        val major = runCatching { bluetoothClass?.majorDeviceClass }.getOrNull()
        return Host(n, address, major == BluetoothClass.Device.Major.COMPUTER, runCatching { bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false))
    }

    private object Keys {
        const val SHIFT = 0x02
        const val RIGHT = 0x4F
        const val LEFT = 0x50
        const val B = 0x05
        const val F5 = 0x3E
        const val ESC = 0x29
        const val ENTER = 0x28
        fun digit(c: Char): Int = if (c == '0') 0x27 else 0x1E + (c - '1')
    }

    private companion object {
        const val REPORT_ID = 1
        const val NO_KEYBOARD = "Another app may be using this phone as a keyboard. Close it and try again. If there's no such app, this phone may simply not support it: installing PuppeTier on the laptop is the other way."

        /** Standard boot keyboard with report id 1: modifiers, reserved, LEDs, six keys. */
        val KEYBOARD_DESCRIPTOR = byteArrayOf(
            0x05, 0x01, 0x09, 0x06, 0xA1.toByte(), 0x01,
            0x85.toByte(), 0x01,
            0x05, 0x07, 0x19, 0xE0.toByte(), 0x29, 0xE7.toByte(), 0x15, 0x00, 0x25, 0x01,
            0x75, 0x01, 0x95.toByte(), 0x08, 0x81.toByte(), 0x02,
            0x95.toByte(), 0x01, 0x75, 0x08, 0x81.toByte(), 0x01,
            0x95.toByte(), 0x05, 0x75, 0x01, 0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x91.toByte(), 0x02,
            0x95.toByte(), 0x01, 0x75, 0x03, 0x91.toByte(), 0x01,
            0x95.toByte(), 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81.toByte(), 0x00,
            0xC0.toByte(),
        )
    }
}
