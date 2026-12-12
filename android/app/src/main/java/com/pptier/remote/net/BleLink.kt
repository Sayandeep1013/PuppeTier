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
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * The phone side of the link to PuppeTier for Windows over Bluetooth Low Energy: no pairing, no Wi-Fi.
 * Protocol: docs/specs/windows-app.md.
 */
@SuppressLint("MissingPermission") // callers check Bluetooth permissions first
class BleLink(private val context: Context, private val device: BluetoothDevice, listener: LaptopLink.Listener?) : LaptopLink(listener) {
    override val way get() = Way.Bluetooth

    @Volatile private var gatt: BluetoothGatt? = null
    private val ops = Mutex()
    @Volatile private var pending: CompletableDeferred<Pair<Int, ByteArray?>>? = null
    private val linked = CompletableDeferred<Boolean>()
    private var command: BluetoothGattCharacteristic? = null
    @Volatile private var closed = false

    private val inbox = ByteArrayOutputStream()
    private var inboxKind = 0
    private var nextPiece = 0
    private var skipping = false

    /** What the laptop says about itself: {"name":"Blue Kiwi","color":"#3BA7F5","pc":"REIN"}. */
    private var info: JSONObject? = null

    // ---------------------------------------------------------------- connecting

    /** Just reads the laptop's name, then hangs up (also when cancelled halfway). Used to label laptops in the list. */
    suspend fun readInfo(): JSONObject? = try {
        if (connectAndDiscover()) info else null
    } finally {
        close()
    }

    /** Connects, subscribes to updates and introduces this phone. */
    override suspend fun open(hello: JSONObject): Boolean {
        lastHeard = System.currentTimeMillis()
        if (!connectAndDiscover()) { close(); return false }
        val g = gatt ?: return false
        val service = g.getService(SERVICE) ?: run { close(); return false }
        val events = service.getCharacteristic(EVENTS)
        command = service.getCharacteristic(COMMAND)
        if (events == null || command == null) { close(); return false }
        if (!g.setCharacteristicNotification(events, true)) { close(); return false }
        val cccd = events.getDescriptor(CCCD) ?: run { close(); return false }
        if (op { writeDescriptor(g, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }.first != BluetoothGatt.GATT_SUCCESS) { close(); return false }
        return write(hello)
    }

    private suspend fun connectAndDiscover(): Boolean {
        val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return false
        gatt = g
        if (withTimeoutOrNull(12_000) { linked.await() } != true) return false
        // Android remembers a device's service layout. When PuppeTier restarts on the laptop the layout changes,
        // and writes would go to slots that no longer exist. Forget it and look again every time.
        runCatching { BluetoothGatt::class.java.getMethod("refresh").invoke(g) }
        delay(150)
        if (op { g.discoverServices() }.first != BluetoothGatt.GATT_SUCCESS) return false
        op { g.requestMtu(517) } // bigger chunks: faster slide pictures. Fine if refused.
        val infoChar = g.getService(SERVICE)?.getCharacteristic(INFO) ?: return false
        val (status, bytes) = op { g.readCharacteristic(infoChar) }
        if (status != BluetoothGatt.GATT_SUCCESS || bytes == null) return false
        info = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
        return info?.optString("app") == "pptier"
    }

    override fun close() {
        closed = true
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        linked.complete(false)
        pending?.complete(-3 to null)
        dropWaiters()
    }

    override suspend fun write(msg: JSONObject): Boolean {
        val g = gatt ?: return false
        val c = command ?: return false
        val bytes = msg.toString().toByteArray(Charsets.UTF_8)
        // Whoever asked may lose interest halfway (a slide picture that scrolled away). Android is still writing then,
        // so the next one has to wait its turn all the same.
        val (status, _) = ops.withLock { withContext(NonCancellable) { perform { writeCharacteristic(g, c, bytes) } } }
        return status == BluetoothGatt.GATT_SUCCESS
    }

    // ---------------------------------------------------------------- incoming

    /**
     * Messages arrive split into notifications: [kind][flags: 1 = last][piece number] + payload.
     * Piece 0 always starts a message. Long ones count on from 255 to 1, never back to 0.
     */
    private fun onFrame(b: ByteArray) {
        if (b.size < 3) return
        lastHeard = System.currentTimeMillis() // every piece counts: a big picture can take longer than the watchdog's patience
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
            nextPiece = if (nextPiece == 255) 1 else nextPiece + 1
            inbox.write(b, 3, b.size - 3)
            if (!last) return
            val msg = inbox.toByteArray()
            inbox.reset()
            onMessage(inboxKind, msg)
        }
    }

    // ---------------------------------------------------------------- GATT plumbing

    /** Android runs one GATT operation at a time: start one, wait for its callback. */
    private suspend fun op(start: () -> Boolean): Pair<Int, ByteArray?> = ops.withLock { perform(start) }

    /** Only while holding [ops]. */
    private suspend fun perform(start: () -> Boolean): Pair<Int, ByteArray?> {
        if (closed) return -3 to null
        val done = CompletableDeferred<Pair<Int, ByteArray?>>()
        pending = done
        val started = runCatching(start).getOrDefault(false)
        if (!started) { pending = null; return -1 to null }
        return withTimeoutOrNull(8000) { done.await() } ?: (-2 to null)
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
                    val wasOpen = !closed
                    closed = true
                    pending?.complete(-3 to null)
                    runCatching { g.close() }
                    dropWaiters()
                    if (wasOpen) listener?.onClosed(this@BleLink)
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
        private const val TAG = "PPTierBle"
    }
}
