package com.pptier.remote.net

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.DataInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/** Android 17 asks before an app may talk to devices on the same network. It's part of "Nearby devices". */
object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    /** Android 17, where apps built for it need the permission. */
    val needsPermission: Boolean get() = Build.VERSION.SDK_INT >= 37

    /** What to ask for; nothing before Android 17. */
    fun permissions(): Array<String> = if (needsPermission) arrayOf(PERMISSION) else emptyArray()

    fun allowed(context: Context): Boolean =
        !needsPermission || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
}

/** A laptop that announces itself on a network this phone shares with it. */
data class LanPeer(val id: String, val name: String, val color: String?, val pc: String?)

/**
 * Finds laptops running PuppeTier for Windows on the same Wi-Fi, a hotspot or a USB cable.
 * The laptop announces itself and the phone asks to be called: Windows Firewall lets the laptop call out,
 * but would block the phone calling in. Protocol: docs/specs/wifi-link.md.
 */
class LanFinder(private val context: Context, private val scope: CoroutineScope) {
    private class Seen(val peer: LanPeer, val address: InetAddress, val port: Int, val at: Long)

    /** This phone asked a laptop to call; the answer is the incoming connection. */
    private class Call {
        val answer = CompletableDeferred<LanDial>()
        private val numbers = LinkedHashSet<String>()
        private var numberAt = 0L
        private var dial: LanDial? = null
        private var over = false

        /** The laptop answers each number once, so a call that failed on its side needs a fresh one after a while. */
        @Synchronized fun number(): String {
            val now = System.currentTimeMillis()
            if (numbers.isEmpty() || now - numberAt > 4500) { numbers += randomHex(); numberAt = now }
            return numbers.last()
        }

        @Synchronized fun knows(n: String) = n in numbers

        @Synchronized fun offer(d: LanDial): Boolean {
            if (over || dial != null) return false
            dial = d
            answer.complete(d)
            return true
        }

        @Synchronized fun end(used: Boolean) {
            over = true
            if (!used) dial?.close()
        }
    }

    /** One run of the finder: its sockets and everything that reads them. */
    private inner class Session {
        val jobs = CoroutineScope(SupervisorJob(scope.coroutineContext[Job]) + Dispatchers.IO)
        @Volatile var udp: DatagramSocket? = null
        @Volatile var tcp: ServerSocket? = null
        val port get() = tcp?.localPort ?: PORT
        val lock: WifiManager.MulticastLock? = runCatching {
            // Some phones drop broadcasts to save power unless an app says it wants them.
            context.applicationContext.getSystemService(WifiManager::class.java)
                ?.createMulticastLock("PuppeTier")?.apply { setReferenceCounted(false); acquire() }
        }.getOrNull()

        fun close() {
            jobs.cancel()
            runCatching { udp?.close() }
            runCatching { tcp?.close() }
            runCatching { lock?.release() }
        }
    }

    private val connectivity get() = context.getSystemService(ConnectivityManager::class.java)
    private val seen = LinkedHashMap<String, Seen>()
    private val calls = ConcurrentHashMap<String, Call>()
    @Volatile private var session: Session? = null

    private val _laptops = MutableStateFlow<List<LanPeer>>(emptyList())
    val laptops: StateFlow<List<LanPeer>> = _laptops.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    /** A laptop that called by itself (someone typed this phone's address there): ask before answering. */
    private val _asking = MutableStateFlow<LanDial?>(null)
    val asking: StateFlow<LanDial?> = _asking.asStateFlow()

    // ---------------------------------------------------------------- on and off

    /** Safe to call often. */
    @Synchronized fun start(): Boolean {
        if (session != null) return true
        if (!LocalNetwork.allowed(context)) return false
        val s = Session()
        session = s
        _searching.value = true
        s.jobs.launch { hear(s) }
        s.jobs.launch { answer(s) }
        s.jobs.launch {
            // A laptop announces itself every 2 s; a few missed ones mean it's gone.
            while (isActive) {
                delay(2000)
                val now = System.currentTimeMillis()
                val gone = synchronized(seen) { seen.values.removeAll { now - it.at > 9000 } }
                if (gone) publish()
            }
        }
        return true
    }

    @Synchronized fun stop() {
        val s = session ?: return
        session = null
        _searching.value = false
        s.close()
        dismissAsking()
        synchronized(seen) { seen.clear() }
        publish()
    }

    private fun publish() {
        _laptops.value = synchronized(seen) { seen.values.map { it.peer } }
    }

    // ---------------------------------------------------------------- announcements (UDP)

    private suspend fun hear(s: Session) {
        val buffer = ByteArray(2048)
        while (s.jobs.isActive) {
            try {
                openUdp().use { socket ->
                    s.udp = socket
                    if (!s.jobs.isActive) return
                    while (s.jobs.isActive) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        onAnnouncement(s, packet)
                    }
                }
            } catch (e: Exception) {
                if (!s.jobs.isActive) return
                Log.w(TAG, "listening failed: ${e.message}")
            }
            delay(2000)
        }
    }

    private fun openUdp() = DatagramSocket(null as SocketAddress?).apply {
        reuseAddress = true
        broadcast = true
        try { bind(InetSocketAddress(PORT)) } catch (e: Exception) { close(); throw e }
    }

    private fun onAnnouncement(s: Session, packet: DatagramPacket) {
        val from = packet.address as? Inet4Address ?: return
        val o = runCatching { JSONObject(String(packet.data, packet.offset, packet.length, Charsets.UTF_8)) }.getOrNull() ?: return
        if (o.optString("app") != "pptier" || o.optString("t") != "here" || o.optInt("v") != 1) return
        val peer = LanPeer(
            id = o.optString("id").takeIf { it.isNotBlank() && it.length <= 64 } ?: return,
            name = o.optString("name").trim().take(40).ifEmpty { return },
            color = o.optString("color").ifBlank { null },
            pc = o.optString("pc").trim().take(40).ifEmpty { null },
        )
        val entry = Seen(peer, from, packet.port, System.currentTimeMillis())
        synchronized(seen) {
            if (session !== s || (peer.id !in seen && seen.size >= 32)) return
            seen[peer.id] = entry
        }
        publish()
        // Windows lets an answer in for about 3 seconds after each announcement: now is the moment.
        calls[peer.id]?.let { ring(s, entry, it) }
    }

    // ---------------------------------------------------------------- "call me" and the laptop's call (TCP)

    /** Asks a laptop to connect and waits for it. Null if it doesn't within 10 seconds. */
    suspend fun call(id: String): LanDial? {
        val call = Call()
        calls.put(id, call)?.end(used = false)
        var used = false
        try {
            withContext(Dispatchers.IO) {
                val s = session
                val entry = synchronized(seen) { seen[id] }
                if (s != null && entry != null) ring(s, entry, call)
            }
            val dial = withTimeoutOrNull(10_000) { call.answer.await() }
            used = dial != null
            return dial
        } finally {
            calls.remove(id, call)
            call.end(used)
        }
    }

    private fun ring(s: Session, to: Seen, call: Call) {
        val msg = JSONObject().put("app", "pptier").put("v", 1).put("t", "call").put("id", to.peer.id).put("port", s.port).put("n", call.number())
            .toString().toByteArray(Charsets.UTF_8)
        // A socket of its own, from the same port: when this Wi-Fi isn't the phone's main network (a hotspot without
        // internet, say), the answer has to be steered to it. Networks this phone shares itself need no steering.
        // Two networks can use the same addresses (Wi-Fi and a cable to the same router): ask over each of them. The laptop
        // calls once per number, however often it hears it.
        for (network in networksOf(to.address).ifEmpty { listOf(null) }) runCatching {
            openUdp().use { socket ->
                network?.let { n -> runCatching { n.bindSocket(socket) } }
                socket.send(DatagramPacket(msg, msg.size, to.address, to.port))
            }
            Log.i(TAG, "asked the laptop to call, over ${network ?: "the main network"}")
        }.onFailure { Log.w(TAG, "couldn't ask the laptop to call: ${it.message}") }
    }

    /** The Wi-Fi or cable networks this address is on. None for a hotspot or USB tethering made by this phone. */
    @Suppress("DEPRECATION") // the replacement is a callback; this is a quick look
    private fun networksOf(address: InetAddress): List<Network> {
        val cm = connectivity ?: return emptyList()
        return runCatching {
            cm.allNetworks.filter { n ->
                cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) != true &&
                    cm.getLinkProperties(n)?.linkAddresses.orEmpty().any { sameSubnet(it.address, address, it.prefixLength) }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun answer(s: Session) {
        while (s.jobs.isActive) {
            try {
                openTcp().use { server ->
                    s.tcp = server
                    if (!s.jobs.isActive) return
                    while (s.jobs.isActive) {
                        val socket = server.accept()
                        s.jobs.launch { onCall(socket) }
                    }
                }
            } catch (e: Exception) {
                if (!s.jobs.isActive) return
                Log.w(TAG, "waiting for calls failed: ${e.message}")
            }
            delay(2000)
        }
    }

    private fun openTcp(): ServerSocket {
        fun open(port: Int) = ServerSocket().apply {
            reuseAddress = true
            try { bind(InetSocketAddress(port), 8) } catch (e: Exception) { close(); throw e }
        }
        return runCatching { open(PORT) }.getOrElse { open(0) }
    }

    private fun onCall(socket: Socket) {
        val dial = runCatching {
            socket.soTimeout = 5000
            // Unbuffered: the bytes after this message belong to the link.
            val body = LanFrames.read(DataInputStream(socket.getInputStream()), LanFrames.HANDSHAKE_MAX)
            val o = JSONObject(String(body, Charsets.UTF_8))
            if (o.optString("app") != "pptier" || o.optString("t") != "lan1" || o.optInt("v") != 1) return@runCatching null
            val number = if (o.isNull("n")) null else o.optString("n")
            number to LanDial(
                socket, body, LanCrypto.unbase64(o.getString("commit")),
                id = o.getString("id"),
                name = o.optString("name").trim().take(40).ifEmpty { "A laptop" },
                color = o.optString("color").ifBlank { null },
                pc = o.optString("pc").trim().take(40).ifEmpty { null },
            )
        }.getOrNull()
        if (dial == null) { runCatching { socket.close() }; return }
        val (number, laptop) = dial
        val call = calls[laptop.id]
        val taken = when {
            call != null && (number == null || call.knows(number)) -> call.offer(laptop)
            number == null -> ask(laptop)
            else -> false
        }
        if (!taken) laptop.close()
    }

    // ---------------------------------------------------------------- laptops that call by themselves

    private fun ask(dial: LanDial): Boolean {
        val s = session ?: return false
        if (!_asking.compareAndSet(null, dial)) return false
        // The laptop gives up after 60 s.
        s.jobs.launch { delay(55_000); if (_asking.compareAndSet(dial, null)) dial.close() }
        return true
    }

    /** The user said yes (or it's the laptop we're trying to get back to): hand the connection over. */
    fun takeAsking(id: String? = null): LanDial? {
        val dial = _asking.value ?: return null
        if (id != null && dial.id != id) return null
        return if (_asking.compareAndSet(dial, null)) dial else null
    }

    fun dismissAsking() {
        takeAsking()?.close()
    }

    // ---------------------------------------------------------------- this phone's addresses

    /** A VPN on this phone can make Android drop everything from the local network: no laptop is heard then. */
    fun vpnOn(): Boolean = runCatching {
        connectivity?.let { cm -> cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) } == true
    }.getOrDefault(false)

    /** The addresses a laptop on the same Wi-Fi, hotspot or cable can reach this phone at. Not the mobile network's. */
    @Suppress("DEPRECATION")
    fun addresses(): List<String> {
        val cm = connectivity
        val elsewhere = runCatching {
            cm?.allNetworks.orEmpty().filter { n ->
                cm?.getNetworkCapabilities(n)?.let {
                    it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) || it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                } == true
            }.mapNotNull { cm?.getLinkProperties(it)?.interfaceName }.toSet()
        }.getOrDefault(emptySet())
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { nif ->
                    runCatching { nif.isUp && !nif.isLoopback && !nif.isPointToPoint }.getOrDefault(false) &&
                        nif.name !in elsewhere && MOBILE.none { nif.name.startsWith(it) }
                }
                .flatMap { it.inetAddresses.toList() }
                .filter { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress }
                // Home networks first; some campuses hand out public or 100.64.x addresses.
                .sortedBy { !it.isSiteLocalAddress }
                .mapNotNull { it.hostAddress }
                .distinct()
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val TAG = "PPTierLan"
        const val PORT = 41235
        val MOBILE = listOf("rmnet", "ccmni", "pdp", "wwan", "v4-", "clat", "seth", "epdg", "ipsec", "tun", "tap", "wg", "ppp", "dummy")
        private val random = SecureRandom()

        fun randomHex(): String = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(it) }

        fun sameSubnet(a: InetAddress, b: InetAddress, prefix: Int): Boolean {
            val x = a.address
            val y = b.address
            if (x.size != y.size) return false
            for (bit in 0 until prefix.coerceAtMost(x.size * 8)) {
                val mask = 0x80 ushr (bit % 8)
                if ((x[bit / 8].toInt() and mask) != (y[bit / 8].toInt() and mask)) return false
            }
            return true
        }
    }
}
