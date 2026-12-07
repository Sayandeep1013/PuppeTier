package com.pptier.remote.bt

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlin.random.Random

/** A LocalSend-style identity for this phone: "Red Tomato", "Golden Mango"… picked once, kept forever. */
data class FriendlyName(val colorWord: String, val produce: String) {
    val text get() = "$colorWord $produce"
    val bluetoothName get() = "PuppeTier · $text"
    val color: Color get() = COLORS[colorWord] ?: Color(0xFF7C6CF2)

    companion object {
        private val COLORS = linkedMapOf(
            "Red" to Color(0xFFE5393B), "Crimson" to Color(0xFFC2185B), "Coral" to Color(0xFFFF7A59),
            "Orange" to Color(0xFFFF8F1F), "Golden" to Color(0xFFF2B51D), "Lime" to Color(0xFF8BC34A),
            "Green" to Color(0xFF2FB34A), "Mint" to Color(0xFF3CCB9A), "Teal" to Color(0xFF00A6A6),
            "Sky" to Color(0xFF3BA7F5), "Blue" to Color(0xFF3F51E6), "Indigo" to Color(0xFF5B4BDB),
            "Violet" to Color(0xFF8E5CF7), "Purple" to Color(0xFF9C27B0), "Pink" to Color(0xFFF06292),
            "Ruby" to Color(0xFFD81B60), "Amber" to Color(0xFFFFB300), "Jade" to Color(0xFF00A86B),
        )
        private val PRODUCE = listOf(
            "Tomato", "Chili", "Mango", "Kiwi", "Papaya", "Guava", "Lychee", "Cherry", "Peach", "Melon",
            "Pepper", "Radish", "Carrot", "Olive", "Fig", "Grape", "Apple", "Banana", "Coconut", "Pumpkin",
            "Pear", "Plum", "Berry", "Apricot", "Pineapple", "Avocado", "Beetroot", "Onion",
        )

        fun get(context: Context): FriendlyName {
            val sp = context.getSharedPreferences("pptier_bt", Context.MODE_PRIVATE)
            val saved = sp.getString("friendly", null)?.split(' ', limit = 2)
            if (saved != null && saved.size == 2 && saved[0] in COLORS) return FriendlyName(saved[0], saved[1])
            val name = FriendlyName(COLORS.keys.random(Random), PRODUCE.random(Random))
            sp.edit().putString("friendly", name.text).apply()
            return name
        }
    }
}
