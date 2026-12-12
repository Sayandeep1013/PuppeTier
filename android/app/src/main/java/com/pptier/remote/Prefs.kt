package com.pptier.remote

import android.content.Context
import android.util.Base64
import com.pptier.remote.net.Laptop
import com.pptier.remote.net.Way

/** Remembers the last laptop, how it was reached, what it allowed and the presenter's settings. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("pptier", Context.MODE_PRIVATE)

    var lastLaptop: Laptop?
        get() {
            val host = sp.getString("last_host", null) ?: return null
            return Laptop(sp.getString("last_name", host) ?: host, host, sp.getInt("last_port", 3000))
        }
        set(value) {
            sp.edit().apply {
                if (value == null) remove("last_host").remove("last_name").remove("last_port")
                else putString("last_host", value.host).putString("last_name", value.name).putInt("last_port", value.port)
            }.apply()
        }

    fun pinFor(host: String): String? = sp.getString("pin_$host", null)
    fun savePin(host: String, pin: String) = sp.edit().putString("pin_$host", pin).apply()
    fun forgetPin(host: String) = sp.edit().remove("pin_$host").apply()

    /** "app" (PuppeTier for Windows, the default), "keyboard" (Bluetooth keyboard) or "wifi" (the older Wi-Fi helper). */
    var mode: String
        get() = sp.getString("mode2", "app") ?: "app"
        set(v) = sp.edit().putString("mode2", v).apply()

    /** Lets a laptop recognise this phone next time, so it only has to be allowed once. */
    val installId: String
        get() = sp.getString("install_id", null) ?: java.util.UUID.randomUUID().toString().also { sp.edit().putString("install_id", it).apply() }

    /** The friendly name of the last laptop we presented from ("Blue Kiwi"): reconnect to it by itself. */
    var lastPc: String?
        get() = sp.getString("last_pc", null)
        set(v) = sp.edit().putString("last_pc", v).apply()

    /** The way that last worked with this laptop. Null before 1.1, when there was only Bluetooth. */
    fun lastWay(laptop: String): Way? = sp.getString("way_$laptop", null)?.let { w -> Way.entries.firstOrNull { it.name == w } }
    fun saveWay(laptop: String, way: Way) = sp.edit().putString("way_$laptop", way.name).apply()

    /** Has this laptop allowed this phone over Bluetooth? (Over Wi-Fi the answer is a [linkKey].) */
    fun allowedOverBluetooth(laptop: String): Boolean =
        laptop in sp.getStringSet("ble_allowed", emptySet()).orEmpty() || (laptop == lastPc && lastWay(laptop) == null)

    fun setAllowedOverBluetooth(laptop: String, allowed: Boolean) {
        val now = sp.getStringSet("ble_allowed", emptySet()).orEmpty()
        sp.edit().putStringSet("ble_allowed", if (allowed) now + laptop else now - laptop).apply()
        // Being asked again also overrules what an older version remembered.
        if (!allowed && laptop == lastPc && lastWay(laptop) == null) lastPc = null
    }

    /** What a laptop gave this phone when it was allowed over Wi-Fi: it proves both sides are who they say they are. */
    fun linkKey(laptopId: String): ByteArray? =
        sp.getString("lan_key_$laptopId", null)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }

    fun saveLinkKey(laptopId: String, key: ByteArray) {
        sp.edit().putString("lan_key_$laptopId", Base64.encodeToString(key, Base64.NO_WRAP)).apply()
        doubtLinkKey(laptopId, false)
    }

    /**
     * The laptop asked for Allow although this phone has a key: "Forget" was clicked there, or something else on the
     * network pretends to be it. The key is kept, but not used for connecting by itself until the laptop says yes again.
     */
    fun doubtLinkKey(laptopId: String, doubt: Boolean) {
        val now = sp.getStringSet("lan_doubt", emptySet()).orEmpty()
        sp.edit().putStringSet("lan_doubt", if (doubt) now + laptopId else now - laptopId).apply()
    }

    fun linkKeyGood(laptopId: String): Boolean =
        linkKey(laptopId) != null && laptopId !in sp.getStringSet("lan_doubt", emptySet()).orEmpty()

    /** The id a laptop uses over Wi-Fi, for when it's only reached over Bluetooth. */
    fun lanId(laptop: String): String? = sp.getString("lan_id_$laptop", null)
    fun saveLanId(laptop: String, laptopId: String) = sp.edit().putString("lan_id_$laptop", laptopId).apply()

    /** Android 17's local network permission was asked for once by itself (it comes with "Nearby devices"). */
    var askedLocalNetwork: Boolean
        get() = sp.getBoolean("asked_lan", false)
        set(v) = sp.edit().putBoolean("asked_lan", v).apply()

    var volumeKeys: Boolean
        get() = sp.getBoolean("volume_keys", true)
        set(v) = sp.edit().putBoolean("volume_keys", v).apply()
}
