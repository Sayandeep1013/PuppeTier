package com.pptier.remote

import android.content.Context
import com.pptier.remote.net.Laptop

/** Remembers the last laptop, each laptop's PIN and the presenter's settings. */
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

    /** "bt" (Bluetooth keyboard, the default) or "wifi" (PPTier for Windows). */
    var mode: String
        get() = sp.getString("mode", "bt") ?: "bt"
        set(v) = sp.edit().putString("mode", v).apply()

    var volumeKeys: Boolean
        get() = sp.getBoolean("volume_keys", true)
        set(v) = sp.edit().putBoolean("volume_keys", v).apply()
}
