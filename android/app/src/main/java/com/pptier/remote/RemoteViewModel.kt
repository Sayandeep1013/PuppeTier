package com.pptier.remote

import android.app.Application
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pptier.remote.bt.BluetoothKeyboard
import com.pptier.remote.net.BleLink
import com.pptier.remote.net.Discovery
import com.pptier.remote.net.Laptop
import com.pptier.remote.net.LaptopClient
import com.pptier.remote.net.LaptopFinder
import com.pptier.remote.net.NearbyLaptop
import com.pptier.remote.net.RemoteView
import com.pptier.remote.update.AppUpdater
import com.pptier.remote.update.Updates
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.sse.EventSource
import org.json.JSONObject

/** Home: laptops with PuppeTier nearby. Keyboard: phone as a Bluetooth keyboard. Connect: Wi-Fi by address. */
enum class Screen { Home, Keyboard, Connect, Remote }

/** Where we are in connecting to a laptop with PuppeTier for Windows. */
sealed interface LinkState {
    data object Idle : LinkState
    data class Connecting(val laptop: String) : LinkState
    data class WaitingForAllow(val laptop: String, val color: String?) : LinkState
    data class Blocked(val laptop: String) : LinkState
    data class Failed(val message: String) : LinkState
}

data class UiState(
    val screen: Screen = Screen.Home,
    // Home (PuppeTier for Windows over Bluetooth)
    val nearby: List<NearbyLaptop> = emptyList(),
    val link: LinkState = LinkState.Idle,
    // Wi-Fi by address
    val laptops: List<Laptop> = emptyList(),
    val scanning: Boolean = false,
    val connecting: Laptop? = null,
    val askPinFor: Laptop? = null,
    val pinError: String? = null,
    // Presenting
    val laptop: Laptop? = null,
    val laptopColor: String? = null,
    val online: Boolean = false,
    val view: RemoteView? = null,
    val clockOffset: Long = 0,
    val volumeKeys: Boolean = true,
)

class RemoteViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)

    private val _ui = MutableStateFlow(UiState(volumeKeys = prefs.volumeKeys))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    /** Every NEXT/BACK press, from the screen or the volume keys; drives button animations + haptics. */
    private val _presses = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val presses: SharedFlow<String> = _presses.asSharedFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Bluetooth keyboard mode: works with any laptop, nothing to install. */
    val bt = BluetoothKeyboard(app)

    /** Finds laptops running PuppeTier for Windows. */
    val finder = LaptopFinder(app, viewModelScope)

    /** Keeps the app up to date: GitHub releases or Google Play, depending on the build. */
    val updater: AppUpdater = Updates.create(app, viewModelScope)

    // Wi-Fi by address (the Node helper)
    private var client: LaptopClient? = null
    private var stream: EventSource? = null
    private var generation = 0
    private var scanJob: Job? = null
    private var retryJob: Job? = null

    // Bluetooth link to PuppeTier for Windows
    private var link: BleLink? = null
    private var linkJob: Job? = null
    private var autoConnect = true

    init {
        updater.checkQuietly()
        when (prefs.mode) {
            "keyboard" -> openKeyboard()
            "wifi" -> {
                _ui.update { it.copy(screen = Screen.Connect) }
                val last = prefs.lastLaptop
                val pin = last?.let { prefs.pinFor(it.host) }
                if (last != null && pin != null) connect(last, pin, auto = true) else startScan()
            }
        }
        viewModelScope.launch {
            finder.laptops.collect { list ->
                _ui.update { it.copy(nearby = list) }
                // Last time's laptop is here: connect without asking.
                val last = prefs.lastPc
                if (autoConnect && last != null && link == null && _ui.value.screen == Screen.Home && _ui.value.link == LinkState.Idle) {
                    list.firstOrNull { it.name == last }?.let { connectTo(it) }
                }
            }
        }
    }

    // ---------------------------------------------------------------- modes

    fun openHome() {
        prefs.mode = "app"
        dropWifi()
        bt.stop()
        _ui.update { it.copy(screen = Screen.Home, view = null, laptop = null, online = false, askPinFor = null, link = LinkState.Idle) }
        startFinding()
    }

    fun openKeyboard() {
        prefs.mode = "keyboard"
        closeLink()
        finder.stop()
        dropWifi()
        _ui.update { it.copy(screen = Screen.Keyboard, view = null, laptop = null, online = false) }
        bt.start()
    }

    fun openWifi() {
        prefs.mode = "wifi"
        closeLink()
        finder.stop()
        bt.stop()
        _ui.update { it.copy(screen = Screen.Connect) }
        startScan()
    }

    // ---------------------------------------------------------------- PuppeTier for Windows, over Bluetooth

    /** Called whenever Home is shown or comes back to the front. */
    fun startFinding() {
        if (_ui.value.screen != Screen.Home || !bt.hasPermission()) return
        finder.start()
    }

    fun stopFinding() = finder.stop()

    fun connectTo(laptop: NearbyLaptop) {
        val device = finder.device(laptop.address) ?: return
        closeLink()
        _ui.update { it.copy(link = LinkState.Connecting(laptop.label)) }
        val l = BleLink(app, device, linkListener(laptop))
        link = l
        linkJob = viewModelScope.launch {
            if (!l.open(hello())) {
                if (link === l) {
                    link = null
                    autoConnect = false
                    _ui.update { it.copy(link = LinkState.Failed("Couldn't connect to ${laptop.label}. Is PuppeTier open on it?")) }
                }
                return@launch
            }
            // The laptop answers a hello straight away. Silence means something is stuck: say so instead of spinning.
            delay(8000)
            if (link === l && _ui.value.link is LinkState.Connecting) {
                closeLink()
                autoConnect = false
                _ui.update { it.copy(link = LinkState.Failed("${laptop.label} didn't answer. Quit PuppeTier on the laptop (tray icon → Quit), open it again, then retry.")) }
            }
        }
    }

    fun cancelLink() {
        autoConnect = false
        closeLink()
        _ui.update { it.copy(link = LinkState.Idle) }
    }

    private fun hello() = JSONObject()
        .put("t", "hello")
        .put("id", prefs.installId)
        .put("name", bt.friendly.text)
        .put("device", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")

    private fun linkListener(laptop: NearbyLaptop) = object : BleLink.Listener {
        override fun onAuth(state: String, laptopName: String, color: String?) {
            val name = laptopName.ifBlank { laptop.label }
            when (state) {
                "ok" -> {
                    watch(laptop)
                    prefs.lastPc = name
                    autoConnect = true
                    finder.stop()
                    _ui.update {
                        it.copy(
                            screen = Screen.Remote, link = LinkState.Idle, online = true,
                            laptop = Laptop(name, laptop.address, 0), laptopColor = color,
                        )
                    }
                }
                "pending" -> _ui.update { it.copy(link = LinkState.WaitingForAllow(name, color)) }
                "denied" -> {
                    autoConnect = false
                    closeLink()
                    _ui.update { it.copy(link = LinkState.Blocked(name), screen = if (it.screen == Screen.Remote) Screen.Home else it.screen) }
                }
            }
        }

        override fun onView(view: RemoteView) {
            _ui.update { it.copy(view = view, online = true, clockOffset = view.serverNow - System.currentTimeMillis()) }
        }

        override fun onClosed() {
            if (link == null) return
            link = null
            if (_ui.value.screen == Screen.Remote) {
                // Out of range or the laptop slept: keep trying quietly while the presenter carries on.
                _ui.update { it.copy(online = false) }
                reconnect(laptop)
            } else {
                _ui.update { it.copy(link = LinkState.Failed("${laptop.label} closed the connection.")) }
            }
        }
    }

    /** Notices a laptop that went quiet (PuppeTier quit, laptop asleep) even when Bluetooth itself still looks connected. */
    private var watchdog: Job? = null

    private fun watch(laptop: NearbyLaptop) {
        val l = link ?: return
        watchdog?.cancel()
        watchdog = viewModelScope.launch {
            while (isActive && link === l) {
                delay(2000)
                if (link === l && System.currentTimeMillis() - l.lastHeard > 9000) {
                    link = null
                    l.close()
                    if (_ui.value.screen == Screen.Remote) {
                        _ui.update { it.copy(online = false) }
                        reconnect(laptop)
                    }
                    return@launch
                }
            }
        }
    }

    private fun reconnect(laptop: NearbyLaptop) {
        linkJob?.cancel()
        linkJob = viewModelScope.launch {
            var attempt = 0
            while (isActive && _ui.value.screen == Screen.Remote && link == null) {
                delay(if (attempt == 0) 500L else 2500L)
                attempt++
                val device = finder.device(laptop.address) ?: continue
                val l = BleLink(app, device, linkListener(laptop))
                link = l
                val opened = System.currentTimeMillis()
                if (l.open(hello())) {
                    // Connected is not enough: the laptop must answer the hello.
                    delay(5000)
                    if (link === l && l.lastHeard > opened) return@launch
                }
                if (link === l) link = null
                l.close()
                // The laptop may have a new Bluetooth address: look for it by name again.
                if (attempt == 4) finder.start()
                if (attempt >= 4) finder.laptops.value.firstOrNull { it.name == laptop.name && it.address != laptop.address }?.let { moved ->
                    finder.stop()
                    reconnect(moved)
                    return@launch
                }
            }
        }
    }

    private fun closeLink() {
        linkJob?.cancel()
        linkJob = null
        link?.close()
        link = null
    }

    // ---------------------------------------------------------------- Wi-Fi by address (advanced)

    fun startScan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _ui.update { it.copy(scanning = true) }
            // A laptop stays listed until it misses three scans in a row, so the list doesn't flicker.
            val seen = LinkedHashMap<String, Pair<Laptop, Int>>()
            while (isActive && _ui.value.screen == Screen.Connect) {
                val found = Discovery.scan()
                for (key in seen.keys.toList()) seen[key] = seen.getValue(key).let { it.first to it.second + 1 }
                for (l in found) seen[l.host] = l to 0
                seen.entries.removeAll { it.value.second >= 3 }
                _ui.update { it.copy(laptops = seen.values.map { v -> v.first }) }
                delay(2000)
            }
            _ui.update { it.copy(scanning = false) }
        }
    }

    fun pick(laptop: Laptop) {
        val pin = prefs.pinFor(laptop.host)
        if (pin == null) _ui.update { it.copy(askPinFor = laptop, pinError = null) } else connect(laptop, pin)
    }

    fun connectManual(address: String) {
        val clean = address.trim().removePrefix("http://").substringBefore('/')
        if (clean.isEmpty()) return
        val host = clean.substringBefore(':')
        val port = clean.substringAfter(':', "3000").toIntOrNull() ?: 3000
        pick(Laptop(host, host, port))
    }

    fun submitPin(pin: String) {
        val laptop = _ui.value.askPinFor ?: return
        connect(laptop, pin.trim())
    }

    fun dismissPin() = _ui.update { it.copy(askPinFor = null, pinError = null) }

    private fun connect(laptop: Laptop, pin: String, auto: Boolean = false) {
        viewModelScope.launch {
            _ui.update { it.copy(connecting = laptop) }
            val c = LaptopClient(laptop, pin)
            when (c.ping()) {
                200 -> {
                    prefs.savePin(laptop.host, pin)
                    prefs.lastLaptop = laptop
                    client = c
                    scanJob?.cancel()
                    _ui.update { it.copy(screen = Screen.Remote, laptop = laptop, laptopColor = null, askPinFor = null, pinError = null, connecting = null, view = null) }
                    listen()
                }
                401 -> {
                    prefs.forgetPin(laptop.host)
                    _ui.update { it.copy(askPinFor = laptop, pinError = if (auto) null else "That PIN didn't work. Check the laptop window.", connecting = null) }
                    if (_ui.value.screen == Screen.Connect && scanJob?.isActive != true) startScan()
                }
                else -> {
                    _ui.update { it.copy(connecting = null) }
                    if (!auto) _messages.tryEmit("Couldn't reach ${laptop.name}. Is the helper running, on the same Wi-Fi?")
                    if (scanJob?.isActive != true) startScan()
                }
            }
        }
    }

    private fun listen() {
        val c = client ?: return
        val gen = ++generation
        stream?.cancel()
        stream = c.listen(
            onView = { v ->
                if (gen == generation) _ui.update { it.copy(view = v, online = true, clockOffset = v.serverNow - System.currentTimeMillis()) }
            },
            onConnected = { if (gen == generation) _ui.update { it.copy(online = true) } },
            onFail = { code ->
                if (gen == generation) {
                    _ui.update { it.copy(online = false) }
                    if (code == 401) viewModelScope.launch { switchLaptop() } else retrySoon(gen)
                }
            },
        )
    }

    private fun retrySoon(gen: Int) {
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(1500)
            if (gen == generation && _ui.value.screen == Screen.Remote) listen()
        }
    }

    private fun dropWifi() {
        generation++
        stream?.cancel()
        stream = null
        client = null
        scanJob?.cancel()
    }

    /** Leave the current laptop and pick another one. */
    fun switchLaptop() {
        if (client != null) {
            dropWifi()
            _ui.update { it.copy(screen = Screen.Connect, online = false, view = null, laptop = null) }
            startScan()
            return
        }
        autoConnect = false
        closeLink()
        _ui.update { it.copy(screen = Screen.Home, online = false, view = null, laptop = null, link = LinkState.Idle) }
        startFinding()
    }

    // ---------------------------------------------------------------- presenting

    fun send(cmd: String, extra: Map<String, Any?> = emptyMap()) {
        if (cmd == "next" || cmd == "back") _presses.tryEmit(cmd)
        if (_ui.value.screen == Screen.Keyboard) {
            if (!bt.command(cmd, extra["slide"] as? Int)) _messages.tryEmit("Connect to your laptop first")
            return
        }
        val l = link
        val c = client
        viewModelScope.launch {
            val error = when {
                l != null -> l.send(cmd, extra)
                c != null -> c.send(cmd, extra)
                else -> "Reconnecting to the laptop…"
            }
            error?.let { _messages.tryEmit(it) }
        }
    }

    fun goTo(index: Int) = send("goto", mapOf("slide" to index))

    suspend fun thumb(index: Int, key: String): ImageBitmap? = link?.thumb(index, key) ?: client?.thumb(index, key)

    fun setVolumeKeys(on: Boolean) {
        prefs.volumeKeys = on
        _ui.update { it.copy(volumeKeys = on) }
    }

    /** A slideshow is on the big screen right now: no interruptions (updates wait, risky actions ask first). */
    val isLive get() = _ui.value.screen == Screen.Remote && _ui.value.view?.ready == true

    val onRemote get() =_ui.value.screen == Screen.Remote || (_ui.value.screen == Screen.Keyboard && bt.isConnected)
    val volumeKeysActive get() = onRemote && _ui.value.volumeKeys

    override fun onCleared() {
        generation++
        stream?.cancel()
        link?.close()
        finder.stop()
        bt.stop()
    }
}
