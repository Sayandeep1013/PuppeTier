package com.pptier.remote.net

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import kotlin.concurrent.thread

/** A laptop has called this phone: the open connection and its first message, not answered yet. */
class LanDial(
    internal val socket: Socket,
    internal val firstBody: ByteArray,
    internal val commit: ByteArray,
    val id: String,
    val name: String,
    val color: String?,
    val pc: String?,
) {
    fun close() { runCatching { socket.close() } }
}

/** Frames on the wire: [length u32][body]. */
internal object LanFrames {
    const val HANDSHAKE_MAX = 8 * 1024
    const val MAX = 4 * 1024 * 1024

    fun read(input: DataInputStream, max: Int): ByteArray {
        val size = input.readInt()
        if (size < 0 || size > max) throw IOException("frame of $size bytes")
        return ByteArray(size).also(input::readFully)
    }

    fun write(output: DataOutputStream, body: ByteArray) {
        // One write, so a small message travels as one packet.
        val frame = ByteArray(4 + body.size)
        for (i in 0 until 4) frame[i] = (body.size ushr (24 - 8 * i)).toByte()
        body.copyInto(frame, 4)
        output.write(frame)
        output.flush()
    }
}

/**
 * The link to PuppeTier for Windows over Wi-Fi, a hotspot or a USB cable. The laptop dials the phone
 * (see [LanFinder]); from the second message on everything is encrypted. Protocol: docs/specs/wifi-link.md.
 *
 * @param key what this laptop gave us when it allowed this phone over Wi-Fi, or null the first time.
 * @param onKey a new key to remember for this laptop.
 */
class LanLink(
    private val dial: LanDial,
    private var key: ByteArray?,
    private val onKey: (ByteArray) -> Unit,
    listener: LaptopLink.Listener?,
) : LaptopLink(listener) {
    override val way get() = Way.Wifi

    private val socket = dial.socket
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var closed = false
    /** The handshake is done and the hello is out. Before that there's no key to send anything with. */
    @Volatile private var ready = false

    private lateinit var transcript: ByteArray
    private lateinit var toLaptop: LanCrypto.Channel
    private lateinit var fromLaptop: LanCrypto.Channel
    private lateinit var code: String

    /** The laptop asked its user on this connection: only then may an "ok" bring a new key instead of a proof. */
    private var asked = false
    /** The laptop proved it's the one we know, or was just allowed with the code on both screens. */
    private var trusted = false

    override suspend fun open(hello: JSONObject): Boolean = withContext(Dispatchers.IO) {
        lastHeard = System.currentTimeMillis()
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 10_000
            handshake()
            hello.put("id", LanCrypto.phoneId(hello.getString("id"), dial.id))
            key?.let { hello.put("proof", LanCrypto.base64(LanCrypto.hmac(it, "phone".toByteArray(), transcript))) }
            sendFrame(hello)
            socket.soTimeout = 20_000 // the laptop pings every 3 s
        } catch (e: Exception) {
            Log.w(TAG, "couldn't open: ${e.message}")
            close()
            return@withContext false
        }
        if (closed) return@withContext false
        ready = true
        thread(isDaemon = true, name = "PuppeTier Wi-Fi") { listen() }
        scope.launch {
            while (true) {
                delay(5000)
                if (!write(JSONObject().put("t", "ping"))) break
            }
        }
        true
    }

    private fun handshake() {
        val mine = LanCrypto.newKeyPair()
        val body2 = JSONObject().put("t", "lan2").put("v", 1).put("pub", LanCrypto.base64(mine.public.encoded)).toString().toByteArray(Charsets.UTF_8)
        LanFrames.write(output, body2)
        val body3 = LanFrames.read(input, LanFrames.HANDSHAKE_MAX)
        val third = JSONObject(String(body3, Charsets.UTF_8))
        if (third.optString("t") != "lan3") throw IOException("unexpected message")
        val theirs = LanCrypto.unbase64(third.getString("pub"))
        if (!LanCrypto.same(LanCrypto.sha256(theirs), dial.commit)) throw IOException("the laptop's key changed")
        transcript = LanCrypto.sha256(
            "puppetier-lan-1".toByteArray(Charsets.UTF_8),
            LanCrypto.sha256(dial.firstBody), LanCrypto.sha256(body2), LanCrypto.sha256(body3),
        )
        val secret = LanCrypto.agree(mine.private, theirs)
        toLaptop = LanCrypto.Channel(LanCrypto.hkdf(secret, transcript, "phone>laptop", 32))
        fromLaptop = LanCrypto.Channel(LanCrypto.hkdf(secret, transcript, "laptop>phone", 32))
        code = LanCrypto.code(secret, transcript)
    }

    private fun listen() {
        try {
            while (!closed) {
                val plain = fromLaptop.open(LanFrames.read(input, LanFrames.MAX))
                if (plain.isEmpty()) continue
                val kind = plain[0].toInt()
                val payload = plain.copyOfRange(1, plain.size)
                // Until it has proved who it is, the laptop can only answer the hello.
                if (trusted || (kind == KIND_JSON && isAuthOrPing(payload))) onMessage(kind, payload)
            }
        } catch (e: Exception) {
            if (!closed) Log.w(TAG, "link ended: ${e.message}")
        }
        ended()
    }

    private fun isAuthOrPing(payload: ByteArray): Boolean =
        runCatching { JSONObject(String(payload, Charsets.UTF_8)).optString("t") }.getOrNull() in setOf("auth", "ping")

    override fun onAuthMessage(o: JSONObject) {
        when (o.optString("state")) {
            "ok" -> {
                val known = key
                val proof = o.optString("proof")
                val fresh = o.optString("key")
                val proved = known != null && proof.isNotEmpty() && runCatching {
                    LanCrypto.same(LanCrypto.unbase64(proof), LanCrypto.hmac(known, "laptop".toByteArray(), transcript))
                }.getOrDefault(false)
                if (asked && fresh.isNotEmpty()) {
                    val new = runCatching { LanCrypto.unbase64(fresh) }.getOrNull()
                    if (new == null || new.size != 32) return hangUp("bad key")
                    key = new
                    onKey(new)
                } else if (!proved && !(trusted && !asked)) {
                    return hangUp("the laptop didn't prove who it is")
                }
                asked = false
                trusted = true
                tellAuth(o, null)
            }
            "pending" -> {
                asked = true
                trusted = false
                tellAuth(o, code)
            }
            else -> tellAuth(o, null)
        }
    }

    private fun hangUp(why: String) {
        Log.w(TAG, "hanging up: $why")
        ended()
    }

    /** The connection ended by itself. */
    private fun ended() {
        val wasOpen = synchronized(this) { !closed.also { closed = true } }
        shut()
        if (wasOpen) listener?.onClosed(this)
    }

    override fun close() {
        closed = true
        shut()
    }

    private fun shut() {
        dial.close()
        scope.cancel()
        dropWaiters()
    }

    override suspend fun write(msg: JSONObject): Boolean = withContext(Dispatchers.IO) {
        if (closed || !ready) return@withContext false
        try {
            sendFrame(msg)
            true
        } catch (e: Exception) {
            Log.w(TAG, "couldn't send: ${e.message}")
            ended()
            false
        }
    }

    /** One at a time: the counter in the nonce has to match the order on the wire. */
    private fun sendFrame(msg: JSONObject) = synchronized(output) {
        val json = msg.toString().toByteArray(Charsets.UTF_8)
        LanFrames.write(output, toLaptop.seal(byteArrayOf(KIND_JSON.toByte()) + json))
    }

    private companion object {
        const val TAG = "PPTierLan"
    }
}
