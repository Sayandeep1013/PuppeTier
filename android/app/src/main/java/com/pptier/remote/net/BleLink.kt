package com.pptier.remote.net

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The phone side of the link to PuppeTier for Windows: Bluetooth Low Energy, no pairing, no Wi-Fi.
 * Protocol: docs/specs/windows-app.md.
 */
@SuppressLint("MissingPermission") // callers check Bluetooth permissions first
class BleLink(private val context: Context, val device: BluetoothDevice, private val listener: Listener?) {

    interface Listener {
        /** "ok", "pending" (waiting for Allow on the laptop) or "denied". */
        fun onAuth(state: String, laptop: String, color: String?)
        fun onView(view: RemoteView)
        fun onClosed()
    }

    private var gatt: BluetoothGatt? = null
    private val ops = Mutex()
    @Volatile private var pending: CompletableDeferred<Pair<Int, ByteArray?>>? = null
    private val linked = CompletableDeferred<Boolean>()
    private var command: BluetoothGattCharacteristic? = null
    @Volatile private var closed = false

    private val rid = AtomicInteger()
    private val replies = ConcurrentHashMap<Int, CompletableDeferred<String?>>()
    private val pictureWaiters = ConcurrentHashMap<String, CompletableDeferred<ImageBitmap?>>()
    private val pictures = LruCache<String, ImageBitmap>(160)

    private val inbox = ByteArrayOutputStream()
    private var inboxKind = 0
    private var nextPiece = 0
    private var skipping = false
    private var slides: JSONArray? = null

    /** When the laptop last said anything. It pings every 3 s, so long silence means PuppeTier quit or went out of range. */
    @Volatile var lastHeard = 0L
        private set

    /** What the laptop says about itself: {"name":"Blue Kiwi","color":"#3BA7F5","pc":"REIN"}. */
    var info: JSONObject? = null
        private set

    // ---------------------------------------------------------------- connecting

    /** Just reads the laptop's name, then hangs up. Used to label laptops in the list. */
    suspend fun readInfo(): JSONObject? {
        val ok = connectAndDiscover()
        close()
        return if (ok) info else null
    }

    /** Connects, subscribes to updates and introduces this phone. */
    suspend fun open(hello: JSONObject): Boolean {
        lastHeard = System.currentTimeMillis()
        if (!connectAndDiscover()) { close(); return false }
        val g = gatt ?: return false
        val service = g.getService(SERVICE) ?: run { close(); return false }
        val events = service.getCharacteristic(EVENTS)
        command = service.getCharacteristic(COMMAND)
        if (events == null || command == null) { close(); return false }
        Log.d(TAG, "subscribe: ${g.setCharacteristicNotification(events, true)}")
        val cccd = events.getDescriptor(CCCD) ?: run { close(); return false }
        if (op { writeDescriptor(g, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }.first != BluetoothGatt.GATT_SUCCESS) { close(); return false }
        return write(hello)
    }

    private suspend fun connectAndDiscover(): Boolean {
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        if (withTimeoutOrNull(12_000) { linked.await() } != true) return false
        val g = gatt ?: return false
        // Android remembers a device's service layout. When PuppeTier restarts on the laptop the layout changes,
        // and writes would go to slots that no longer exist. Forget it and look again every time.
        runCatching { BluetoothGatt::class.java.getMethod("refresh").invoke(g) }
        kotlinx.coroutines.delay(150)
        if (op { g.discoverServices() }.first != BluetoothGatt.GATT_SUCCESS) return false
        op { g.requestMtu(517) } // bigger chunks: faster slide pictures. Fine if refused.
        val infoChar = g.getService(SERVICE)?.getCharacteristic(INFO) ?: return false
        val (status, bytes) = op { g.readCharacteristic(infoChar) }
        if (status != BluetoothGatt.GATT_SUCCESS || bytes == null) return false
        info = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
        return info?.optString("app") == "pptier"
    }

    fun close() {
        closed = true
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        pending?.complete(-3 to null)
        replies.values.forEach { it.complete("Lost the connection to the laptop") }
        pictureWaiters.values.forEach { it.complete(null) }
    }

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
        pictures.get(cacheKey)?.let { return it }
        var mine = false
        val waiter = pictureWaiters.getOrPut(cacheKey) { mine = true; CompletableDeferred() }
        if (mine && !write(JSONObject().put("t", "thumb").put("slide", index).put("key", key))) {
            pictureWaiters.remove(cacheKey)
            return null
        }
        val bmp = withTimeoutOrNull(10_000) { waiter.await() }
        pictureWaiters.remove(cacheKey)
        return bmp
    }

    private suspend fun write(msg: JSONObject): Boolean {
        val g = gatt ?: return false
        val c = command ?: return false
        return op { writeCharacteristic(g, c, msg.toString().toByteArray(Charsets.UTF_8)) }.first == BluetoothGatt.GATT_SUCCESS
    }

    // ---------------------------------------------------------------- incoming

    /** Messages arrive split into notifications: [kind][flags: 1 = last][piece number] + payload. */
    private fun onFrame(b: ByteArray) {
        if (b.size < 3) return
        synchronized(inbox) {
            val piece = b[2].toInt() and 0xFF
            val last = (b[1].toInt() and 1) == 1
            if (piece == 0) { inbox.reset(); inboxKind = b[0].toInt(); nextPiece = 0; skipping = false }
            if (skipping || piece != nextPiece) {
                // A piece went missing: drop this message rather than show garbage. The next update replaces it.
                if (!skipping) Log.w(TAG, "lost piece $nextPiece, dropping message")
                skipping = !last
                inbox.reset()
                return
            }
            nextPiece++
            inbox.write(b, 3, b.size - 3)
            if (!last) return
            val msg = inbox.toByteArray()
            inbox.reset()
            if (inboxKind == KIND_JSON) onJson(String(msg, Charsets.UTF_8)) else onPicture(msg)
        }
    }

    private fun onJson(text: String) {
        lastHeard = System.currentTimeMillis()
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (o.optString("t")) {
            "auth" -> listener?.onAuth(o.optString("state"), o.optString("laptop"), o.optString("color").ifBlank { null })
            "res" -> replies.remove(o.optInt("rid"))?.complete(if (o.isNull("error")) null else o.optString("error"))
            "view" -> {
                // The slide list only travels when the deck changes; keep the last one.
                if (o.has("slides")) slides = o.optJSONArray("slides") else slides?.let { o.put("slides", it) }
                runCatching { RemoteView.parse(o) }.onSuccess { listener?.onView(it) }
            }
        }
    }

    private fun onPicture(b: ByteArray) {
        lastHeard = System.currentTimeMillis()
        if (b.size < 3) return
        val index = ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
        val keyLen = b[2].toInt() and 0xFF
        if (b.size < 3 + keyLen) return
        val key = String(b, 3, keyLen, Charsets.UTF_8)
        val bmp = BitmapFactory.decodeByteArray(b, 3 + keyLen, b.size - 3 - keyLen)?.asImageBitmap()
        val cacheKey = "$key#$index"
        if (bmp != null) pictures.put(cacheKey, bmp)
        pictureWaiters.remove(cacheKey)?.complete(bmp)
    }

    // ---------------------------------------------------------------- GATT plumbing

    /** Android runs one GATT operation at a time: start one, wait for its callback. */
    private suspend fun op(start: () -> Boolean): Pair<Int, ByteArray?> = ops.withLock {
        Log.d(TAG, "op start")
        if (closed && gatt == null) return@withLock -3 to null
        val done = CompletableDeferred<Pair<Int, ByteArray?>>()
        pending = done
        val started = runCatching(start).getOrDefault(false)
        if (!started) { pending = null; return@withLock -1 to null }
        withTimeoutOrNull(8000) { done.await() } ?: (-2 to null)
    }

    private fun finish(status: Int, value: ByteArray? = null) {
        pending?.complete(status to value)
    }

    private fun writeCharacteristic(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; c.value = value; g.writeCharacteristic(c) }
        }

    private fun writeDescriptor(g: BluetoothGatt, d: BluetoothGattDescriptor, value: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run { d.value = value; g.writeDescriptor(d) }
        }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> linked.complete(true)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    linked.complete(false)
                    pending?.complete(-3 to null)
                    val wasOpen = !closed
                    closed = true
                    runCatching { g.close() }
                    replies.values.forEach { it.complete("Lost the connection to the laptop") }
                    if (wasOpen) listener?.onClosed()
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = finish(status)
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = finish(status)
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = finish(status)
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = finish(status)

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) = finish(status, value)

        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) finish(status, c.value)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = onFrame(value)

        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onFrame(c.value)
        }
    }

    companion object {
        val SERVICE: UUID = UUID.fromString("6b1f0001-5d2a-4a5e-9e3c-707074696572")
        private val INFO: UUID = UUID.fromString("6b1f0002-5d2a-4a5e-9e3c-707074696572")
        private val COMMAND: UUID = UUID.fromString("6b1f0003-5d2a-4a5e-9e3c-707074696572")
        private val EVENTS: UUID = UUID.fromString("6b1f0004-5d2a-4a5e-9e3c-707074696572")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val KIND_JSON = 1
        private const val TAG = "PPTierBle"
    }
}
