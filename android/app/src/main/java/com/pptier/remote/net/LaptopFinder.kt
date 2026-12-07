package com.pptier.remote.net

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A laptop running PuppeTier for Windows, found over Bluetooth. */
data class NearbyLaptop(
    val address: String,
    /** The laptop's friendly name, e.g. "Blue Kiwi". Null until it has been read. */
    val name: String?,
    val color: String?,
    /** The Windows computer name, e.g. "REIN". */
    val pc: String?,
) {
    val label get() = name ?: "Laptop with PuppeTier"
}

/** Looks for laptops running PuppeTier for Windows while the home screen is open. */
@SuppressLint("MissingPermission") // started only after Bluetooth permissions are granted
class LaptopFinder(private val context: Context, private val scope: CoroutineScope) {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    private class Entry(var device: BluetoothDevice, var seen: Long, var info: NearbyLaptop, var reading: Boolean = false, var tries: Int = 0)

    private val entries = LinkedHashMap<String, Entry>()
    private val toRead = Channel<String>(Channel.UNLIMITED)
    private var jobs = emptyList<Job>()
    private var running = false

    private val _laptops = MutableStateFlow<List<NearbyLaptop>>(emptyList())
    val laptops: StateFlow<List<NearbyLaptop>> = _laptops.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    fun device(address: String): BluetoothDevice? = synchronized(entries) { entries[address]?.device }
        ?: runCatching { adapter?.getRemoteDevice(address) }.getOrNull()

    fun start(): Boolean {
        if (running) return true
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return false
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
                    val e = synchronized(entries) { entries[address] } ?: continue
                    val info = BleLink(context, e.device, null).readInfo()
                    synchronized(entries) {
                        e.reading = false
                        e.tries++
                        if (info != null) e.info = e.info.copy(name = info.optString("name"), color = info.optString("color"), pc = info.optString("pc"))
                    }
                    publish()
                }
            },
        )
        return true
    }

    fun stop() {
        if (!running) return
        running = false
        _searching.value = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        jobs.forEach { it.cancel() }
        jobs = emptyList()
    }

    private fun publish() {
        _laptops.value = synchronized(entries) { entries.values.map { it.info } }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val address = result.device.address
            var read = false
            synchronized(entries) {
                val e = entries[address]
                if (e == null) {
                    entries[address] = Entry(result.device, System.currentTimeMillis(), NearbyLaptop(address, null, null, null), reading = true)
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
        }
    }
}
