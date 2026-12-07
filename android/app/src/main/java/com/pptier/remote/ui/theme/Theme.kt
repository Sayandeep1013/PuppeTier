@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.pptier.remote.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight

private val Light = lightColorScheme(
    primary = Color(0xFF4F46E5), onPrimary = Color.White,
    primaryContainer = Color(0xFFE2DFFF), onPrimaryContainer = Color(0xFF14105E),
    secondary = Color(0xFF7A5900), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDF9E), onSecondaryContainer = Color(0xFF261A00),
    tertiary = Color(0xFF006C4C), tertiaryContainer = Color(0xFF89F8C7), onTertiaryContainer = Color(0xFF002114),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFC3C0FF), onPrimary = Color(0xFF231C8F),
    primaryContainer = Color(0xFF3A33C8), onPrimaryContainer = Color(0xFFE2DFFF),
    secondary = Color(0xFFF9BD22), onSecondary = Color(0xFF402D00),
    secondaryContainer = Color(0xFF5C4200), onSecondaryContainer = Color(0xFFFFDF9E),
    tertiary = Color(0xFF6CDBAC), tertiaryContainer = Color(0xFF005138), onTertiaryContainer = Color(0xFF89F8C7),
)

private fun emphasized(t: Typography) = t.copy(
    displayLarge = t.displayLarge.copy(fontWeight = FontWeight.Black),
    displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Black),
    displaySmall = t.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
    headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
    headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
    labelLarge = t.labelLarge.copy(fontWeight = FontWeight.Bold),
)

private fun colorful(c: Color): Boolean {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    return hsv[1] > 0.18f
}

/** Material 3 Expressive: phone's own colours (Android 12+), springy expressive motion, bold type. */
@Composable
fun PPTierTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val dynamic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    // Some phones (Nothing, monochrome wallpapers) give a grey palette: then the app uses its own colours.
    val scheme = dynamic?.takeIf { colorful(it.primary) && colorful(it.secondaryContainer) } ?: if (dark) Dark else Light
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = emphasized(Typography()),
        content = content,
    )
}
