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
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/**
 * Makes the phone a Bluetooth keyboard, the way wireless presentation clickers work.
 * The laptop needs nothing installed: PowerPoint, Google Slides, Keynote, Canva and PDF viewers all
 * react to the arrow keys this sends.
 */
@SuppressLint("MissingPermission") // every entry point checks hasPermission() first
class BluetoothKeyboard(private val context: Context) {

    data class Host(val name: String, val address: String, val isComputer: Boolean)

    sealed interface Status {
        data object Unsupported : Status
        data object NeedsPermission : Status
        data object BluetoothOff : Status
        data object Starting : Status
        data object Ready : Status
        data class Connecting(val host: Host) : Status
        data class Connected(val host: Host) : Status
        data class Failed(val message: String) : Status
    }

    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val prefs = context.getSharedPreferences("pptier_bt", Context.MODE_PRIVATE)
    private val io = Executors.newSingleThreadExecutor()

    private val _status = MutableStateFlow<Status>(Status.Starting)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _hosts = MutableStateFlow<List<Host>>(emptyList())
    val hosts: StateFlow<List<Host>> = _hosts.asStateFlow()

    private var hid: BluetoothHidDevice? = null
    private var proxyRequested = false
    private var registered = false
    private var connected: BluetoothDevice? = null
    private var receiverOn = false

    val phoneName: String get() = if (hasPermission()) adapter?.name ?: "this phone" else "this phone"

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && adapter != null

    fun permissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            emptyArray()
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
        refreshHosts()
        if (registered) {
            connected?.let { _status.value = Status.Connected(it.toHost()) } ?: run { _status.value = Status.Ready }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !proxyRequested) {
            _status.value = Status.Starting
            proxyRequested = a.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
            if (!proxyRequested) _status.value = Status.Unsupported
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching { if (registered && hasPermission()) hid?.unregisterApp() }
        runCatching { hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) } }
        if (receiverOn) runCatching { context.unregisterReceiver(systemReceiver) }
        receiverOn = false
        hid = null; registered = false; connected = null; proxyRequested = false
    }

    fun refreshHosts() {
        if (!hasPermission()) return
        val bonded = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        _hosts.value = bonded.map { it.toHost() }.sortedWith(compareByDescending<Host> { it.isComputer }.thenBy { it.name.lowercase() })
    }

    fun connect(host: Host) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !hasPermission()) return
        val h = hid ?: return
        val device = adapter?.getRemoteDevice(host.address) ?: return
        connected?.let { if (it.address != host.address) h.disconnect(it) }
        _status.value = Status.Connecting(host)
        if (!h.connect(device)) _status.value = Status.Failed("Couldn't reach ${host.name}. Is its Bluetooth on?")
    }

    fun disconnect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !hasPermission()) return
        connected?.let { hid?.disconnect(it) }
    }

    val isConnected: Boolean get() = connected != null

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
            hid = null; registered = false; connected = null; proxyRequested = false
            _status.value = Status.Starting
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun register() {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "PPTier Remote", "Presentation remote", "PPTier",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD, KEYBOARD_DESCRIPTOR,
        )
        val ok = runCatching { hid?.registerApp(sdp, null, null, io, callback) ?: false }.getOrDefault(false)
        if (!ok) _status.value = Status.Failed("Another app is already using this phone as a keyboard. Close it and try again.")
    }

    // Created lazily: BluetoothHidDevice.Callback doesn't exist before Android 9.
    private val callback by lazy { hidCallback() }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun hidCallback() = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            this@BluetoothKeyboard.registered = registered
            if (!registered) { connected = null; _status.value = Status.Starting; return }
            if (connected == null) _status.value = Status.Ready
            // Reconnect to the laptop used last time, so it "just works" next time.
            val target = pluggedDevice ?: lastDevice()
            if (target != null && connected == null) {
                _status.value = Status.Connecting(target.toHost())
                if (hid?.connect(target) != true) _status.value = Status.Ready
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connected = device
                    prefs.edit().putString("last", device.address).apply()
                    _status.value = Status.Connected(device.toHost())
                }
                BluetoothProfile.STATE_CONNECTING -> if (connected == null) _status.value = Status.Connecting(device.toHost())
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connected == null || connected?.address == device.address) {
                        connected = null
                        if (registered) _status.value = Status.Ready
                    }
                    refreshHosts()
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

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val s = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (s == BluetoothAdapter.STATE_ON) start()
                    if (s == BluetoothAdapter.STATE_OFF) {
                        registered = false; connected = null; hid = null; proxyRequested = false
                        _status.value = Status.BluetoothOff
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    refreshHosts()
                    // Just paired with a laptop: connect straight away so the user doesn't have to.
                    val bonded = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE) == BluetoothDevice.BOND_BONDED
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (bonded && device != null && registered && connected == null) connect(device.toHost())
                }
            }
        }
    }

    private fun listenToSystem() {
        if (receiverOn) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context.registerReceiver(systemReceiver, filter, Context.RECEIVER_EXPORTED)
        else context.registerReceiver(systemReceiver, filter)
        receiverOn = true
    }

    private fun BluetoothDevice.toHost(): Host {
        val n = runCatching { name }.getOrNull()?.takeIf { it.isNotBlank() } ?: address
        val major = runCatching { bluetoothClass?.majorDeviceClass }.getOrNull()
        return Host(n, address, major == BluetoothClass.Device.Major.COMPUTER)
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
