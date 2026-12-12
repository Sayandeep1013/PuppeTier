package com.pptier.remote.net

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

internal const val KIND_JSON = 1
internal const val KIND_PICTURE = 2

/** How the phone reaches a laptop with PuppeTier. "Wi-Fi" is any shared network: Wi-Fi, a hotspot or a USB cable. */
enum class Way(val label: String) { Bluetooth("Bluetooth"), Wifi("Wi-Fi") }

/** The laptop's answer to this phone's hello. */
data class Auth(
    /** "ok", "pending" (waiting for Allow on the laptop) or "denied". */
    val state: String,
    val laptop: String,
    val color: String?,
    /** The Windows computer name. */
    val pc: String?,
    /** Wi-Fi only: the 4 digits both screens show while the laptop asks. */
    val code: String?,
    /** Has the laptop allowed this phone the other way (Wi-Fi, Bluetooth) as well? Null: it didn't say. */
    val other: Boolean? = null,
)

/**
 * A live connection to PuppeTier for Windows. What is said is the same over Bluetooth and Wi-Fi
 * (docs/specs/windows-app.md); [BleLink] and [LanLink] only differ in how the bytes travel.
 */
abstract class LaptopLink(protected val listener: Listener?) {

    /** Called on a background thread. */
    interface Listener {
        fun onAuth(link: LaptopLink, auth: Auth)
        fun onView(link: LaptopLink, view: RemoteView)
        /** The link ended by itself (not through [close]). */
        fun onClosed(link: LaptopLink)
    }

    abstract val way: Way

    /** When the laptop last said anything. It pings every 3 s, so long silence means PuppeTier quit or went out of range. */
    @Volatile var lastHeard = 0L
        protected set

    /** True once the laptop has pinged on this link. Versions before 1.1 don't ping a phone that's still waiting for Allow. */
    @Volatile var pings = false
        private set

    private val rid = AtomicInteger()
    private val replies = ConcurrentHashMap<Int, CompletableDeferred<String?>>()
    private val pictureWaiters = ConcurrentHashMap<String, CompletableDeferred<ImageBitmap?>>()
    private val pictures = LruCache<String, ImageBitmap>(160)
    private var slides: JSONArray? = null

    /** Connects and introduces this phone. True once the hello is on its way; the answer arrives as [Listener.onAuth]. */
    abstract suspend fun open(hello: JSONObject): Boolean

    abstract fun close()

    protected abstract suspend fun write(msg: JSONObject): Boolean

    // ---------------------------------------------------------------- talking

    /** Sends a presenter command. Returns null on success, or a message for the presenter. */
    suspend fun send(cmd: String, extra: Map<String, Any?>): String? {
        val id = rid.incrementAndGet()
        val reply = CompletableDeferred<String?>()
        replies[id] = reply
        val msg = JSONObject().put("t", "cmd").put("rid", id).put("cmd", cmd)
        extra.forEach { (k, v) -> msg.put(k, v) }
        if (!write(msg)) { replies.remove(id); return "Not connected to the laptop" }
        val answer = withTimeoutOrNull(6000) { reply.await() }
        replies.remove(id)
        return if (reply.isCompleted) answer else "The laptop didn't answer"
    }

    suspend fun thumb(index: Int, key: String): ImageBitmap? {
        val cacheKey = "$key#$index"
        while (true) {
            pictures.get(cacheKey)?.let { return it }
            var mine = false
            val waiter = pictureWaiters.getOrPut(cacheKey) { mine = true; CompletableDeferred() }
            if (mine) {
                var sent = false
                try {
                    sent = write(JSONObject().put("t", "thumb").put("slide", index).put("key", key))
                } finally {
                    // Never asked for (the link is gone, or this request was cancelled): don't let anyone wait for it.
                    if (!sent) { pictureWaiters.remove(cacheKey, waiter); waiter.cancel() }
                }
                if (!sent) return null
            }
            val arrived = withTimeoutOrNull(10_000) { waiter.join(); true } == true
            if (!arrived) { pictureWaiters.remove(cacheKey, waiter); return null }
            // Cancelled means whoever was asking gave up before it went out: ask for it ourselves.
            if (!waiter.isCancelled) return waiter.await()
        }
    }

    /** The link is gone: nobody has to wait for an answer any more. */
    protected fun dropWaiters() {
        replies.values.forEach { it.complete("Lost the connection to the laptop") }
        pictureWaiters.values.forEach { it.complete(null) }
    }

    // ---------------------------------------------------------------- listening

    /** One whole message from the laptop. */
    protected fun onMessage(kind: Int, payload: ByteArray) {
        lastHeard = System.currentTimeMillis()
        when (kind) {
            KIND_JSON -> runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull()?.let(::onJson)
            KIND_PICTURE -> onPicture(payload)
        }
    }

    private fun onJson(o: JSONObject) {
        when (o.optString("t")) {
            "ping" -> pings = true
            "auth" -> onAuthMessage(o)
            "res" -> replies.remove(o.optInt("rid"))?.complete(if (o.isNull("error")) null else o.optString("error"))
            "view" -> {
                // The slide list only travels when the deck changes; keep the last one.
                if (o.has("slides")) slides = o.optJSONArray("slides") else slides?.let { o.put("slides", it) }
                runCatching { RemoteView.parse(o) }.onSuccess { listener?.onView(this, it) }
            }
        }
    }

    /** Wi-Fi checks the laptop's proof here before believing it. */
    protected open fun onAuthMessage(o: JSONObject) = tellAuth(o, null)

    protected fun tellAuth(o: JSONObject, code: String?) {
        listener?.onAuth(this, Auth(o.optString("state"), o.optString("laptop"), o.optString("color").ifBlank { null }, o.optString("pc").ifBlank { null }, code,
            if (o.has("other")) o.optBoolean("other") else null))
    }

    /** [slide u16][key length u8][key][jpeg]. No jpeg means the laptop couldn't make this picture. */
    private fun onPicture(b: ByteArray) {
        if (b.size < 3) return
        val index = ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
        val keyLen = b[2].toInt() and 0xFF
        val start = 3 + keyLen
        if (b.size < start) return
        val cacheKey = "${String(b, 3, keyLen, Charsets.UTF_8)}#$index"
        val bmp = if (b.size == start) null else BitmapFactory.decodeByteArray(b, start, b.size - start)?.asImageBitmap()
        if (bmp != null) pictures.put(cacheKey, bmp)
        pictureWaiters.remove(cacheKey)?.complete(bmp)
    }
}
