package com.pptier.remote.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/**
 * Finds laptops running the PuppeTier helper: the phone shouts "PPTIER_DISCOVER" to the whole Wi-Fi,
 * and every laptop running the helper answers with its name.
 */
object Discovery {
    private const val PORT = 41234
    private val MESSAGE = "PPTIER_DISCOVER".toByteArray()

    suspend fun scan(listenMs: Long = 1500): List<Laptop> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, Laptop>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 250
                val targets = (broadcastAddresses() + InetAddress.getByName("255.255.255.255")).distinct()
                for (target in targets) runCatching { socket.send(DatagramPacket(MESSAGE, MESSAGE.size, target, PORT)) }

                val buffer = ByteArray(2048)
                val end = System.currentTimeMillis() + listenMs
                while (System.currentTimeMillis() < end) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val host = packet.address?.hostAddress ?: continue
                    runCatching {
                        val o = JSONObject(String(packet.data, 0, packet.length))
                        if (o.optString("app") == "pptier") {
                            found[host] = Laptop(o.optString("name", host), host, o.optInt("port", 3000))
                        }
                    }
                }
            }
        }
        found.values.toList()
    }

    private fun broadcastAddresses(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { nif -> nif.interfaceAddresses.mapNotNull { it.broadcast } }
    }.getOrDefault(emptyList())
}
