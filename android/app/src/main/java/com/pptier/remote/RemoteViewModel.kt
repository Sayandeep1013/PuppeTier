package com.pptier.remote

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pptier.remote.bt.BluetoothKeyboard
import com.pptier.remote.net.Discovery
import com.pptier.remote.net.Laptop
import com.pptier.remote.net.LaptopClient
import com.pptier.remote.net.RemoteView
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

enum class Screen { Bluetooth, Connect, Remote }

data class UiState(
    val screen: Screen = Screen.Bluetooth,
    val laptops: List<Laptop> = emptyList(),
    val scanning: Boolean = false,
    val connecting: Laptop? = null,
    val askPinFor: Laptop? = null,
    val pinError: String? = null,
    val laptop: Laptop? = null,
    val online: Boolean = false,
    val view: RemoteView? = null,
    val clockOffset: Long = 0,
    val volumeKeys: Boolean = true,
)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)

    private val _ui = MutableStateFlow(UiState(volumeKeys = prefs.volumeKeys))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    /** Every NEXT/BACK press, from the screen or the volume keys; drives button animations + haptics. */
    private val _presses = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val presses: SharedFlow<String> = _presses.asSharedFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var client: LaptopClient? = null
    private var stream: EventSource? = null
    private var generation = 0
    private var scanJob: Job? = null
    private var retryJob: Job? = null

    /** Bluetooth keyboard mode: works with any laptop, nothing to install, no Wi-Fi needed. */
    val bt = BluetoothKeyboard(app)

    init {
        bt.start()
        if (prefs.mode == "wifi") {
            _ui.update { it.copy(screen = Screen.Connect) }
            val last = prefs.lastLaptop
            val pin = last?.let { prefs.pinFor(it.host) }
            if (last != null && pin != null) connect(last, pin, auto = true) else startScan()
        }
    }

    // ---------- switching between Bluetooth and the Windows app ----------
    fun openWifi() {
        prefs.mode = "wifi"
        _ui.update { it.copy(screen = Screen.Connect) }
        startScan()
    }

    fun openBluetooth() {
        prefs.mode = "bt"
        generation++
        stream?.cancel()
        stream = null
        client = null
        scanJob?.cancel()
        _ui.update { it.copy(screen = Screen.Bluetooth, view = null, laptop = null, online = false, askPinFor = null) }
        bt.start()
    }

    // ---------- finding a laptop ----------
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
                    _ui.update { it.copy(screen = Screen.Remote, laptop = laptop, askPinFor = null, pinError = null, connecting = null, view = null) }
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
                    if (code == 401) {
                        viewModelScope.launch { switchLaptop() }
                    } else {
                        retrySoon(gen)
                    }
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

    fun switchLaptop() {
        generation++
        stream?.cancel()
        stream = null
        client = null
        _ui.update { it.copy(screen = Screen.Connect, online = false, view = null, laptop = null) }
        startScan()
    }

    // ---------- presenting ----------
    fun send(cmd: String, extra: Map<String, Any?> = emptyMap()) {
        if (cmd == "next" || cmd == "back") _presses.tryEmit(cmd)
        if (_ui.value.screen == Screen.Bluetooth) {
            if (!bt.command(cmd, extra["slide"] as? Int)) _messages.tryEmit("Connect to your laptop first")
            return
        }
        val c = client ?: return
        viewModelScope.launch {
            c.send(cmd, extra)?.let { _messages.tryEmit(it) }
        }
    }

    fun goTo(index: Int) = send("goto", mapOf("slide" to index))

    suspend fun thumb(index: Int, key: String): ImageBitmap? = client?.thumb(index, key)

    fun setVolumeKeys(on: Boolean) {
        prefs.volumeKeys = on
        _ui.update { it.copy(volumeKeys = on) }
    }

    val onRemote get() = _ui.value.screen == Screen.Remote || (_ui.value.screen == Screen.Bluetooth && bt.isConnected)
    val volumeKeysActive get() = onRemote && _ui.value.volumeKeys

    override fun onCleared() {
        generation++
        stream?.cancel()
        bt.stop()
    }
}
