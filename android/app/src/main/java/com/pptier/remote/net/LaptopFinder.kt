package com.pptier.remote.net

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.os.ParcelUuid
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/** A laptop running PuppeTier for Windows, and every way this phone can reach it right now. */
data class NearbyLaptop(
    /** Its Bluetooth address, when it was found over Bluetooth. */
    val ble: String?,
    /** Its announcement on a shared Wi-Fi, hotspot or cable. */
    val lan: LanPeer?,
    /** The laptop's friendly name, e.g. "Blue Kiwi". Null until it has been read. */
    val name: String?,
    val color: String?,
    /** The Windows computer name, e.g. "REIN". */
    val pc: String?,
) {
    val label get() = name ?: "Laptop with PuppeTier"
    /** Stays the same while a second way to the same laptop appears or goes. */
    val key get() = if (name != null) "$name|$pc" else ble.orEmpty()
    val ways get() = listOfNotNull(Way.Bluetooth.takeIf { ble != null }, Way.Wifi.takeIf { lan != null })
    fun isSame(other: NearbyLaptop) = key == other.key
}

/** One list out of both searches: a laptop found over Bluetooth and over Wi-Fi is one laptop. */
internal fun mergeLaptops(bluetooth: List<NearbyLaptop>, lan: List<LanPeer>): List<NearbyLaptop> {
    val overWifi = lan.map { NearbyLaptop(null, it, it.name, it.color, it.pc) }
    val both = bluetooth.map { b -> if (b.name == null) b else b.copy(lan = overWifi.firstOrNull(b::isSame)?.lan) }
    return (both + overWifi.filter { w -> both.none(w::isSame) }).distinctBy { it.key }
}

/** Looks for laptops running PuppeTier for Windows over Bluetooth while the home screen is open. */
@SuppressLint("MissingPermission") // started only after Bluetooth permissions are granted
class LaptopFinder(private val context: Context, private val scope: CoroutineScope) {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    private class Entry(var device: BluetoothDevice, var seen: Long, var info: NearbyLaptop, var reading: Boolean = false, var tries: Int = 0)

    private val entries = LinkedHashMap<String, Entry>()
    private val toRead = Channel<String>(Channel.UNLIMITED)
    private var jobs = emptyList<Job>()
    private var running = false
    /** On while connecting over Bluetooth: older phones fail to connect when they're searching at the same time. */
    var held = false
        set(value) { field = value; if (value) stop() }

    private val _laptops = MutableStateFlow<List<NearbyLaptop>>(emptyList())
    val laptops: StateFlow<List<NearbyLaptop>> = _laptops.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    /** False on the rare phone or tablet without Bluetooth. */
    val hasBluetooth: Boolean get() = adapter != null
    val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    fun device(address: String): BluetoothDevice? = synchronized(entries) { entries[address]?.device }
        ?: runCatching { adapter?.getRemoteDevice(address) }.getOrNull()

    /**
     * Android 8 to 11 only let apps find Bluetooth devices while the phone's Location switch is on.
     * Without it a search silently finds nothing.
     */
    val needsLocationOn: Boolean get() {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.R) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.getSystemService(LocationManager::class.java)?.isLocationEnabled == false
        } else {
            @Suppress("DEPRECATION")
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF) == Settings.Secure.LOCATION_MODE_OFF
        }
    }

    fun start(): Boolean {
        if (!bluetoothOn) { stop(); return false }
        if (running) return true
        if (held) return false
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return false
        // Start clean: names still being read when the search last stopped are read again, laptops long gone are dropped.
        while (toRead.tryReceive().isSuccess) Unit
        synchronized(entries) {
            entries.values.removeAll { System.currentTimeMillis() - it.seen > 12_000 }
            entries.values.forEach { it.reading = false }
        }
        publish()
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(BleLink.SERVICE)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(filters, settings, scanCallback) }.onFailure { return false }
        running = true
        _searching.value = true
        jobs = listOf(
            // A laptop that hasn't advertised for a while has gone (closed PuppeTier, walked away).
            scope.launch {
                while (true) {
                    delay(2000)
                    val now = System.currentTimeMillis()
                    val gone = synchronized(entries) { entries.entries.removeAll { now - it.value.seen > 12_000 } }
                    if (gone) publish()
                }
            },
            // Read each new laptop's name, one at a time.
            scope.launch {
                for (address in toRead) {
                    val e = synchronized(entries) { entries[address]?.takeIf { it.info.name == null } } ?: continue
                    var answered = false
                    var info: JSONObject? = null
                    try {
                        info = BleLink(context, e.device, null).readInfo()
                        answered = true
                    } finally {
                        // Also when the search stops halfway: otherwise this laptop would never get its name.
                        synchronized(entries) {
                            e.reading = false
                            if (answered) e.tries++
                            info?.let { i -> e.info = e.info.copy(name = i.optString("name").ifBlank { null }, color = i.optString("color"), pc = i.optString("pc").ifBlank { null }) }
                        }
                    }
                    publish()
                }
            },
        )
        return true
    }

    fun stop() {
        if (running) {
            running = false
            _searching.value = false
            runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
            jobs.forEach { it.cancel() }
            jobs = emptyList()
        }
        // Nothing in the list can be reached any more.
        if (!bluetoothOn) {
            synchronized(entries) { entries.clear() }
            publish()
        }
    }

    private fun publish() {
        // A laptop that got a new Bluetooth address shows up twice for a moment: the newest one is real.
        _laptops.value = synchronized(entries) {
            entries.values.groupBy { it.info.key }.values.map { same -> same.maxBy { it.seen }.info }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val address = result.device.address
            var read = false
            synchronized(entries) {
                val e = entries[address]
                if (e == null) {
                    entries[address] = Entry(result.device, System.currentTimeMillis(), NearbyLaptop(address, null, null, null, null), reading = true)
                    read = true
                } else {
                    e.seen = System.currentTimeMillis()
                    e.device = result.device
                    if (e.info.name == null && !e.reading && e.tries < 4) { e.reading = true; read = true }
                }
            }
            if (read) { toRead.trySend(address); publish() }
        }

        override fun onScanFailed(errorCode: Int) {
            running = false
            _searching.value = false
            jobs.forEach { it.cancel() }
            jobs = emptyList()
        }
    }
}
