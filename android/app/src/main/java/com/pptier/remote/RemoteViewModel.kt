package com.pptier.remote

import android.app.Application
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pptier.remote.bt.BluetoothKeyboard
import com.pptier.remote.bt.BluetoothKeyboard.Status
import com.pptier.remote.net.Auth
import com.pptier.remote.net.BleLink
import com.pptier.remote.net.Discovery
import com.pptier.remote.net.LanDial
import com.pptier.remote.net.LanFinder
import com.pptier.remote.net.LanLink
import com.pptier.remote.net.LanPeer
import com.pptier.remote.net.Laptop
import com.pptier.remote.net.LaptopClient
import com.pptier.remote.net.LaptopFinder
import com.pptier.remote.net.LaptopLink
import com.pptier.remote.net.LocalNetwork
import com.pptier.remote.net.NearbyLaptop
import com.pptier.remote.net.RemoteView
import com.pptier.remote.net.Way
import com.pptier.remote.net.mergeLaptops
import com.pptier.remote.update.AppUpdater
import com.pptier.remote.update.Updates
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.sse.EventSource
import org.json.JSONObject

/** Home: laptops with PuppeTier nearby. Keyboard: phone as a Bluetooth keyboard. Connect: Wi-Fi, hotspot or USB cable. */
enum class Screen { Home, Keyboard, Connect, Remote }

/** Where we are in connecting to a laptop with PuppeTier for Windows. */
sealed interface LinkState {
    data object Idle : LinkState
    data class Connecting(val laptop: String, val way: Way) : LinkState
    /** [code] is set over Wi-Fi: the laptop shows the same four digits. */
    data class WaitingForAllow(val laptop: String, val color: String?, val code: String?) : LinkState
    data class Blocked(val laptop: String) : LinkState
    data class Failed(val message: String) : LinkState
}

data class UiState(
    val screen: Screen = Screen.Home,
    // PuppeTier for Windows, over Bluetooth and over Wi-Fi, a hotspot or a USB cable
    val nearby: List<NearbyLaptop> = emptyList(),
    val link: LinkState = LinkState.Idle,
    // The older Wi-Fi helper (node server.js), tucked away at the bottom of the Wi-Fi screen
    val helperOpen: Boolean = false,
    val laptops: List<Laptop> = emptyList(),
    val connecting: Laptop? = null,
    val askPinFor: Laptop? = null,
    val pinError: String? = null,
    // Presenting
    val laptop: Laptop? = null,
    val laptopColor: String? = null,
    /** How this phone is connected right now. */
    val way: Way? = null,
    val online: Boolean = false,
    /** While reconnecting: what the presenter can do, when waiting alone won't help. */
    val reconnectHint: String? = null,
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

    /** When the talk started in keyboard mode: the laptop can't tell us there. */
    val keyboardTalkStart = MutableStateFlow<Long?>(null)

    /** Finds laptops running PuppeTier for Windows over Bluetooth… */
    val finder = LaptopFinder(app, viewModelScope)
    /** …and on the same Wi-Fi, hotspot or USB cable. */
    val lan = LanFinder(app, viewModelScope)

    /** Keeps the app up to date: GitHub releases or Google Play, depending on the build. */
    val updater: AppUpdater = Updates.create(app, viewModelScope)

    // The older Wi-Fi helper (node server.js)
    private var client: LaptopClient? = null
    private var stream: EventSource? = null
    private var generation = 0
    private var scanJob: Job? = null
    private var retryJob: Job? = null
    private var connectJob: Job? = null

    // The link to PuppeTier for Windows
    private var link: LaptopLink? = null
    private var linkJob: Job? = null
    private var watchdog: Job? = null
    private var autoConnect = true
    private var findingSince = 0L
    private var inFront = false
    /** The laptop called this phone by its address: it may not be heard on the network at all. */
    private var byAddress = false

    init {
        updater.checkQuietly()
        when (prefs.mode) {
            "keyboard" -> openKeyboard()
            "wifi" -> {
                val last = prefs.lastLaptop
                val pin = last?.let { prefs.pinFor(it.host) }
                if (last != null && pin != null) {
                    _ui.update { it.copy(screen = Screen.Connect, helperOpen = true) }
                    connect(last, pin, auto = true)
                } else {
                    prefs.mode = "app"
                }
            }
        }
        viewModelScope.launch {
            combine(finder.laptops, lan.laptops) { bluetooth, wifi -> mergeLaptops(bluetooth, wifi) }.collect { list ->
                _ui.update { it.copy(nearby = list) }
                connectToLast()
            }
        }
        viewModelScope.launch {
            // Start in keyboard mode next time, but only once this phone has shown it can be a keyboard.
            bt.status.collect { status ->
                if (_ui.value.screen == Screen.Keyboard) when (status) {
                    Status.Ready, is Status.Connected -> prefs.mode = "keyboard"
                    Status.Unsupported -> prefs.mode = "app"
                    else -> Unit
                }
            }
        }
    }

    // ---------------------------------------------------------------- modes

    fun openHome() {
        prefs.mode = "app"
        dropHelper()
        bt.stop()
        keyboardTalkStart.value = null
        _ui.update { it.copy(screen = Screen.Home, view = null, laptop = null, way = null, online = false, askPinFor = null) }
        if (link == null && linkJob?.isActive != true) _ui.update { it.copy(link = LinkState.Idle) }
        findingSince = 0L // Bluetooth only starts looking now: give it its few seconds
        startFinding()
    }

    fun openKeyboard() {
        closeLink()
        stopFinding()
        dropHelper()
        _ui.update { it.copy(screen = Screen.Keyboard, view = null, laptop = null, way = null, online = false, link = LinkState.Idle) }
        bt.start()
    }

    fun openWifi() {
        closeLink()
        finder.stop()
        bt.stop()
        _ui.update { it.copy(screen = Screen.Connect, view = null, laptop = null, way = null, online = false, link = LinkState.Idle) }
        startFinding()
    }

    /** The app came to the front or went to the background: searching costs battery, so only search in front. */
    fun onFront() {
        inFront = true
        bt.inFront = true
        startFinding()
        if (_ui.value.screen == Screen.Connect && _ui.value.helperOpen && scanJob?.isActive != true) startScan()
    }

    fun onBackground() {
        inFront = false
        bt.inFront = false
        stopFinding()
        scanJob?.cancel()
    }

    // ---------------------------------------------------------------- finding laptops with PuppeTier

    /**
     * Android 17: an older version of PuppeTier was allowed Bluetooth but not the local network. They're one permission
     * group, so asking shows nothing; ask once by ourselves. True only that one time.
     */
    fun askLocalNetworkOnce(): Boolean {
        if (LocalNetwork.allowed(app) || !bt.hasPermission() || prefs.askedLocalNetwork) return false
        prefs.askedLocalNetwork = true
        return true
    }

    /** Called whenever a screen that lists laptops is shown or comes back to the front. */
    fun startFinding() {
        val screen = _ui.value.screen
        if (!inFront || (screen != Screen.Home && screen != Screen.Connect)) return
        lan.start()
        if (screen == Screen.Home && bt.hasPermission()) finder.start()
        if (findingSince == 0L) {
            findingSince = System.currentTimeMillis()
            viewModelScope.launch {
                delay(LAST_WAY_WAIT + 100)
                connectToLast()
            }
        }
    }

    /** Bluetooth was switched on or off, or its search stopped by itself. The Wi-Fi search carries on either way. */
    fun checkBluetoothSearch() {
        if (finder.bluetoothOn) startFinding() else finder.stop()
    }

    private fun stopFinding() {
        findingSince = 0L
        finder.stop()
        lan.stop()
    }

    /** Last time's laptop is here: connect without asking, but only in a way that doesn't make the laptop ask either. */
    private fun connectToLast() {
        val ui = _ui.value
        val last = prefs.lastPc ?: return
        if (!autoConnect || link != null || linkJob?.isActive == true || findingSince == 0L) return
        if (ui.screen != Screen.Home || ui.link != LinkState.Idle) return
        val laptop = ui.nearby.firstOrNull { it.name == last } ?: return
        val ways = waysTo(laptop).filter { isAllowed(laptop, it) }
        val usual = prefs.lastWay(last) ?: Way.Bluetooth
        // The way that worked last time gets a few seconds to show up before another one is used.
        if (usual !in ways && System.currentTimeMillis() - findingSince < LAST_WAY_WAIT) return
        if (ways.isNotEmpty()) connectTo(laptop, auto = true)
    }

    /** The ways to reach a laptop right now, best first: the one used last time, then Bluetooth, then Wi-Fi. */
    private fun waysTo(laptop: NearbyLaptop): List<Way> {
        val usual = laptop.name?.let(prefs::lastWay)
        return laptop.ways.sortedBy { if (it == usual) -1 else it.ordinal }
    }

    /** Connecting this way won't make the laptop ask for Allow. */
    private fun isAllowed(laptop: NearbyLaptop, way: Way): Boolean = when (way) {
        Way.Bluetooth -> laptop.name != null && prefs.allowedOverBluetooth(laptop.name)
        Way.Wifi -> laptop.lan != null && prefs.linkKeyGood(laptop.lan.id)
    }

    /** Is there any way left to get back to this laptop without it asking for Allow? */
    private fun mayReturn(laptop: NearbyLaptop): Boolean {
        val id = laptop.lan?.id ?: laptop.name?.let(prefs::lanId)
        return isAllowed(laptop, Way.Bluetooth) || (id != null && prefs.linkKeyGood(id))
    }

    // ---------------------------------------------------------------- connecting to PuppeTier for Windows

    private enum class Outcome { Answered, NotAllowed, NoAnswer, NotReached }

    /**
     * Connects to a laptop in the best way there is, then in the other one if that fails.
     * @param only use this way and no other (the Wi-Fi screen).
     * @param auto nobody tapped: never use a way that would make the laptop ask.
     */
    fun connectTo(laptop: NearbyLaptop, only: Way? = null, auto: Boolean = false) {
        closeLink()
        val first = only ?: waysTo(laptop).firstOrNull() ?: return
        _ui.update { it.copy(link = LinkState.Connecting(laptop.label, first)) }
        linkJob = viewModelScope.launch {
            val tried = mutableSetOf<Way>()
            var outcome = Outcome.NotReached
            var mustAllow = false
            while (true) {
                // Look again each time: the other way may have shown up meanwhile.
                val now = _ui.value.nearby.firstOrNull(laptop::isSame) ?: laptop
                val way = waysTo(now).firstOrNull { it !in tried && (only == null || it == only) && (!auto || isAllowed(now, it)) } ?: break
                tried += way
                _ui.update { it.copy(link = LinkState.Connecting(now.label, way)) }
                val started = System.currentTimeMillis()
                outcome = attempt(now, way, quiet = auto)
                // Android's first Bluetooth connection sometimes fails for no reason: once more, unless that was
                // a long wait and Wi-Fi can take over.
                val quick = System.currentTimeMillis() - started < 6000
                if (outcome == Outcome.NotReached && way == Way.Bluetooth && (quick || only != null || now.lan == null)) {
                    delay(600)
                    outcome = attempt(now, way, quiet = auto)
                }
                if (outcome == Outcome.Answered) return@launch
                if (outcome == Outcome.NotAllowed) mustAllow = true
            }
            autoConnect = false
            _ui.update { it.copy(link = LinkState.Failed(if (mustAllow) "${laptop.label} needs to allow this phone again. Tap it in the list, then click Allow on the laptop." else whyNot(laptop.label, outcome, tried))) }
        }
    }

    private fun whyNot(laptop: String, outcome: Outcome, tried: Set<Way>) = when {
        outcome == Outcome.NoAnswer ->
            "$laptop didn't answer. Quit PuppeTier on the laptop (tray icon → Quit), open it again, then retry."
        tried.size > 1 ->
            "Couldn't connect to $laptop, over Bluetooth or over Wi-Fi. Is PuppeTier still open on it? If it is, try this phone's hotspot or a USB cable, or type this phone's address on the laptop: open “Wi-Fi, hotspot or USB cable” here to see it."
        tried == setOf(Way.Wifi) ->
            "This phone sees $laptop, but the laptop couldn't get through. A firewall or a guest Wi-Fi can block that. Type this phone's address on the laptop (it's under “Still not there?” on the Wi-Fi screen), or use this phone's hotspot or a USB cable."
        else ->
            "Couldn't connect to $laptop. Is PuppeTier still open on it? You can also use Wi-Fi, a hotspot or a USB cable."
    }

    /** A laptop called this phone by its address and the user said yes. */
    fun acceptAsking() {
        val dial = lan.takeAsking() ?: return
        val laptop = NearbyLaptop(null, LanPeer(dial.id, dial.name, dial.color, dial.pc), dial.name, dial.color, dial.pc)
        closeLink()
        _ui.update { it.copy(link = LinkState.Connecting(dial.name, Way.Wifi)) }
        linkJob = viewModelScope.launch {
            val events = LinkEvents(laptop, Way.Wifi, called = true)
            val l = wifiLink(dial, events)
            if (l == null || greet(l, events) != Outcome.Answered) {
                _ui.update { it.copy(link = LinkState.Failed("${dial.name} hung up. Click Connect on the laptop once more.")) }
            }
        }
    }

    fun cancelLink() {
        autoConnect = false
        closeLink()
        _ui.update { it.copy(link = LinkState.Idle) }
    }

    /**
     * One try, one way. The laptop must answer the hello: being connected isn't enough.
     * @param quiet nobody tapped: a laptop that wants to ask for Allow counts as "no" for this way.
     */
    private suspend fun attempt(laptop: NearbyLaptop, way: Way, quiet: Boolean, patience: Long = 20_000): Outcome {
        val dial = if (way == Way.Wifi) laptop.lan?.let { lan.takeAsking(it.id) } else null
        val events = LinkEvents(laptop, way, quiet, called = dial != null)
        val l = when (way) {
            Way.Bluetooth -> laptop.ble?.takeIf { bt.hasPermission() && finder.bluetoothOn }?.let(finder::device)?.let { BleLink(app, it, events) }
            Way.Wifi -> (dial ?: laptop.lan?.let { lan.call(it.id) })?.let { wifiLink(it, events) }
        } ?: return Outcome.NotReached
        if (way == Way.Wifi) return greet(l, events, patience)
        var outcome = Outcome.NotReached
        finder.held = true
        try {
            outcome = greet(l, events, patience)
        } finally {
            finder.held = false
            if (outcome != Outcome.Answered) startFinding() // also when the user cancelled; only on screens that list laptops
        }
        return outcome
    }

    private fun wifiLink(dial: LanDial, events: LinkEvents): LaptopLink? = runCatching {
        LanLink(dial, prefs.linkKey(dial.id), onKey = { prefs.saveLinkKey(dial.id, it) }, listener = events)
    }.getOrElse { dial.close(); null }

    /** Introduces this phone over a fresh link and waits for the laptop's answer. */
    private suspend fun greet(l: LaptopLink, events: LinkEvents, patience: Long = 20_000): Outcome {
        link = l
        val opened = withTimeoutOrNull(patience) { l.open(hello()) } == true
        val answered = opened && withTimeoutOrNull(8000) { events.answered.await() } == true
        if (answered) return Outcome.Answered
        if (link === l) link = null
        l.close()
        return if (events.mustAllow) Outcome.NotAllowed else if (opened) Outcome.NoAnswer else Outcome.NotReached
    }

    private fun hello() = JSONObject()
        .put("t", "hello")
        .put("id", prefs.installId)
        .put("name", bt.friendly.text)
        .put("device", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")

    /** What one link reports, passed on to the main thread and only while it's still the link in use. */
    private inner class LinkEvents(
        private val laptop: NearbyLaptop,
        private val way: Way,
        private val quiet: Boolean = false,
        private val called: Boolean = false,
    ) : LaptopLink.Listener {
        /** A quiet attempt ended because the laptop wants to ask its user first. */
        var mustAllow = false
            private set

        /** True once the laptop answered the hello, whatever it said. False if it hung up first. */
        val answered = CompletableDeferred<Boolean>()

        override fun onAuth(link: LaptopLink, auth: Auth) = onMain(link) {
            // Over a network a "no" proves nothing about who said it, so it doesn't end a talk either.
            if (quiet && !answered.isCompleted && (auth.state == "pending" || (way == Way.Wifi && auth.state == "denied"))) {
                val named = laptop.copy(name = auth.laptop.ifBlank { laptop.label })
                doubt(named, way)
                if (way == Way.Bluetooth) learnOther(named, way, auth)
                mustAllow = true
                this@RemoteViewModel.link = null
                link.close()
                answered.complete(false)
            } else {
                if (auth.state == "ok") byAddress = called
                this@RemoteViewModel.onAuth(laptop, way, auth)
                answered.complete(true)
            }
        }

        override fun onView(link: LaptopLink, view: RemoteView) = onMain(link) { this@RemoteViewModel.onView(view) }

        override fun onClosed(link: LaptopLink) = onMain(link) {
            this@RemoteViewModel.link = null
            // Before the first answer it's the attempt that failed; whoever started it decides what's next.
            if (!answered.complete(false)) onLinkClosed(laptop)
        }

        private fun onMain(from: LaptopLink, action: () -> Unit) {
            viewModelScope.launch { if (from === this@RemoteViewModel.link) action() }
        }
    }

    /** The laptop wants to ask about this phone (again): don't connect this way by ourselves until it has said yes. */
    private fun doubt(laptop: NearbyLaptop, way: Way) {
        val name = laptop.name ?: return
        if (way == Way.Bluetooth) prefs.setAllowedOverBluetooth(name, false)
        else (laptop.lan?.id ?: prefs.lanId(name))?.let { prefs.doubtLinkKey(it, true) }
    }

    /** "Forget" on the laptop covers both ways. It says so over the way that's connected, so a talk never ends up asking again. */
    private fun learnOther(laptop: NearbyLaptop, way: Way, auth: Auth) {
        val other = if (way == Way.Bluetooth) Way.Wifi else Way.Bluetooth
        when (auth.other) {
            false -> doubt(laptop, other)
            // Allowed after all: an old doubt would keep this phone from switching over when this way drops.
            true -> laptop.name?.let { name ->
                if (other == Way.Bluetooth) prefs.setAllowedOverBluetooth(name, true)
                else (laptop.lan?.id ?: prefs.lanId(name))?.let { prefs.doubtLinkKey(it, false) }
            }
            null -> {}
        }
    }

    private fun onAuth(found: NearbyLaptop, way: Way, auth: Auth) {
        val name = auth.laptop.ifBlank { found.label }
        val laptop = found.copy(name = name, color = auth.color ?: found.color, pc = auth.pc ?: found.pc)
        if (way == Way.Bluetooth) learnOther(laptop, way, auth)
        when (auth.state) {
            "ok" -> {
                // Before the rest: what an older version knew about Bluetooth would be overwritten.
                if (way == Way.Bluetooth || prefs.allowedOverBluetooth(name)) prefs.setAllowedOverBluetooth(name, true)
                prefs.mode = "app"
                prefs.lastPc = name
                prefs.saveWay(name, way)
                if (way == Way.Wifi) laptop.lan?.let { prefs.saveLanId(name, it.id); prefs.doubtLinkKey(it.id, false) }
                if (way == Way.Wifi) learnOther(laptop, way, auth)
                autoConnect = true
                stopFinding()
                dropHelper()
                _ui.update {
                    it.copy(
                        screen = Screen.Remote, link = LinkState.Idle, online = true, reconnectHint = null, way = way, askPinFor = null,
                        laptop = Laptop(name, laptop.pc ?: name, 0), laptopColor = auth.color,
                    )
                }
                watch(laptop)
            }
            "pending" -> {
                doubt(laptop, way)
                watch(laptop, waiting = true)
                // "Forget" was clicked on the laptop while presenting: this phone has to be allowed again.
                val wasRemote = _ui.value.screen == Screen.Remote
                _ui.update { it.copy(link = LinkState.WaitingForAllow(name, auth.color, auth.code)) }
                if (wasRemote) leaveRemote()
            }
            "denied" -> {
                autoConnect = false
                closeLink(keepJob = true)
                if (_ui.value.screen == Screen.Remote) leaveRemote()
                _ui.update { it.copy(link = LinkState.Blocked(name)) }
            }
        }
    }

    private fun onView(view: RemoteView) {
        _ui.update {
            val before = it.view
            // After reconnecting, a laptop may leave out the slide list because it sent it before.
            val whole = if (view.slides.isEmpty() && before != null && before.slidesKey == view.slidesKey) view.copy(slides = before.slides) else view
            it.copy(view = whole, online = true, clockOffset = view.serverNow - System.currentTimeMillis())
        }
    }

    private fun onLinkClosed(laptop: NearbyLaptop) {
        val state = _ui.value
        if (state.screen == Screen.Remote) {
            // Out of range or the laptop slept: keep trying quietly while the presenter carries on.
            _ui.update { it.copy(online = false, reconnectHint = null) }
            reconnect(laptop)
        } else if (state.link is LinkState.WaitingForAllow) {
            _ui.update { it.copy(link = LinkState.Failed("${laptop.label} closed the connection.")) }
        }
    }

    /** Back to the list of laptops, keeping whatever [UiState.link] says. */
    private fun leaveRemote() {
        _ui.update { it.copy(screen = Screen.Home, online = false, view = null, laptop = null, way = null) }
        startFinding()
    }

    /** Notices a laptop that went quiet (PuppeTier quit, laptop asleep) even when the connection itself still looks fine. */
    private fun watch(laptop: NearbyLaptop, waiting: Boolean = false) {
        val l = link ?: return
        watchdog?.cancel()
        watchdog = viewModelScope.launch {
            while (link === l) {
                delay(2000)
                if (link === l && (l.pings || !waiting) && System.currentTimeMillis() - l.lastHeard > 9000) {
                    link = null
                    l.close()
                    onLinkClosed(laptop)
                    return@launch
                }
            }
        }
    }

    /**
     * The connection dropped while presenting: try again until it works, over Wi-Fi or Bluetooth, whichever reaches the
     * laptop. Only ways the laptop already allowed, so it never asks anything in the middle of a talk. Nothing the laptop
     * answers here ends the talk on this phone, except "blocked" over Bluetooth.
     */
    private fun reconnect(laptop: NearbyLaptop) {
        linkJob?.cancel()
        linkJob = viewModelScope.launch {
            var tries = 0
            val since = System.currentTimeMillis()
            while (_ui.value.screen == Screen.Remote && link == null) {
                if (inFront) lan.start()
                // The laptop may have a new Bluetooth address, or was never seen over Bluetooth: look for it by name.
                val look = inFront && (tries >= 3 || laptop.ble == null) && bt.hasPermission() && finder.start()
                delay(if (tries == 0) 500L else 2000L)
                // That search is off while connecting over Bluetooth, so give it some time first.
                if (look) for (i in 1..8) {
                    val seen = _ui.value.nearby.firstOrNull(laptop::isSame)
                    val calling = lan.asking.value?.id
                    if (seen != null || (calling != null && calling == laptop.lan?.id)) break
                    delay(500)
                }
                tries++
                // A laptop on the same network announces itself every 2 s. Listen for that before trying Bluetooth, which
                // can take long to give up when it's switched off.
                val wifiMay = (laptop.lan?.id ?: laptop.name?.let(prefs::lanId))?.let(prefs::linkKeyGood) == true
                if (wifiMay && inFront) for (i in 1..10) {
                    if (_ui.value.nearby.firstOrNull(laptop::isSame)?.lan != null) break
                    delay(250)
                }
                val now = _ui.value.nearby.firstOrNull(laptop::isSame)
                val target = laptop.copy(ble = now?.ble ?: laptop.ble, lan = now?.lan ?: laptop.lan)
                val hint = when {
                    !mayReturn(target) -> "${target.label} needs to allow this phone again: tap Switch laptop in the ⋮ menu, then tap it in the list."
                    byAddress && now?.lan == null && System.currentTimeMillis() - since > 10_000 ->
                        "Click Connect on the laptop again, with this phone's address. If the laptop went to sleep, wake it up first."
                    else -> null
                }
                _ui.update { it.copy(reconnectHint = hint) }
                val wifiAllowed = isAllowed(target, Way.Wifi)
                val wifiHere = now?.lan != null || (target.lan != null && lan.asking.value?.id == target.lan.id)
                if (wifiAllowed && wifiHere && attempt(target, Way.Wifi, quiet = true) == Outcome.Answered) return@launch
                if (target.ble != null && isAllowed(target, Way.Bluetooth)) {
                    // Out of Bluetooth range, don't wait long when the laptop is there on Wi-Fi right now.
                    if (attempt(target, Way.Bluetooth, quiet = true, patience = if (wifiMay && (now?.lan != null || tries <= 2)) 6000 else 20_000) == Outcome.Answered) return@launch
                }
            }
        }
    }

    private fun closeLink(keepJob: Boolean = false) {
        if (!keepJob) {
            linkJob?.cancel()
            linkJob = null
        }
        watchdog?.cancel()
        val l = link
        link = null
        l?.close()
    }

    // ---------------------------------------------------------------- the older Wi-Fi helper (advanced)

    /** Opens or closes its section on the Wi-Fi screen. It's only searched for while that's open. */
    fun toggleHelper() {
        val open = !_ui.value.helperOpen
        _ui.update { it.copy(helperOpen = open) }
        if (open) startScan() else scanJob?.cancel()
    }

    fun startScan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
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
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            _ui.update { it.copy(connecting = laptop) }
            val c = LaptopClient(laptop, pin)
            when (c.ping()) {
                200 -> {
                    prefs.savePin(laptop.host, pin)
                    prefs.lastLaptop = laptop
                    prefs.mode = "wifi"
                    closeLink()
                    stopFinding()
                    client = c
                    scanJob?.cancel()
                    _ui.update { it.copy(screen = Screen.Remote, link = LinkState.Idle, way = Way.Wifi, laptop = laptop, laptopColor = null, askPinFor = null, pinError = null, connecting = null, view = null) }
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

    private fun dropHelper() {
        generation++
        connectJob?.cancel()
        retryJob?.cancel()
        stream?.cancel()
        stream = null
        client = null
        scanJob?.cancel()
        _ui.update { it.copy(connecting = null) }
    }

    /** Leave the current laptop and pick another one. */
    fun switchLaptop() {
        if (client != null) {
            dropHelper()
            _ui.update { it.copy(screen = Screen.Connect, helperOpen = true, online = false, view = null, laptop = null, way = null) }
            startFinding()
            startScan()
            return
        }
        autoConnect = false
        closeLink()
        _ui.update { it.copy(link = LinkState.Idle) }
        leaveRemote()
    }

    // ---------------------------------------------------------------- presenting

    fun send(cmd: String, extra: Map<String, Any?> = emptyMap()) {
        if (cmd == "next" || cmd == "back") _presses.tryEmit(cmd)
        if (_ui.value.screen == Screen.Keyboard) {
            if (cmd == "next" && bt.isConnected && keyboardTalkStart.value == null) keyboardTalkStart.value = System.currentTimeMillis()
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

    /** A slide picture. If the connection drops halfway it's asked for again once it's back, instead of staying empty. */
    suspend fun thumb(index: Int, key: String): ImageBitmap? {
        while (true) {
            val l = link
            val c = client
            val picture = l?.thumb(index, key) ?: c?.thumb(index, key)
            val stillThere = if (l != null) l === link else c != null && _ui.value.online
            if (picture != null || stillThere || _ui.value.screen != Screen.Remote) return picture
            delay(500)
            _ui.first { it.online || it.screen != Screen.Remote }
        }
    }

    fun setVolumeKeys(on: Boolean) {
        prefs.volumeKeys = on
        _ui.update { it.copy(volumeKeys = on) }
    }

    /** A slideshow is on the big screen right now: no interruptions (updates wait, risky actions ask first). */
    val isLive get() = _ui.value.screen == Screen.Remote && _ui.value.view?.ready == true

    val onRemote get() = _ui.value.screen == Screen.Remote || (_ui.value.screen == Screen.Keyboard && bt.isConnected)
    val volumeKeysActive get() = onRemote && _ui.value.volumeKeys

    override fun onCleared() {
        generation++
        stream?.cancel()
        link?.close()
        finder.stop()
        lan.stop()
        bt.stop()
    }

    private companion object {
        /** How long to wait for the way that worked last time before connecting another way. */
        const val LAST_WAY_WAIT = 4000L
    }
}
