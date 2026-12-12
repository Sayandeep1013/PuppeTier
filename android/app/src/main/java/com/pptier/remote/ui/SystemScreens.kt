package com.pptier.remote.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.pptier.remote.BuildConfig

/** Where the laptop app and the guide live. */
internal val PAGE = "github.com/${BuildConfig.GITHUB_REPO}"

/** Opens the first of these Android screens that this phone has. */
private fun Context.openFirst(vararg intents: Intent) {
    for (i in intents) if (runCatching { startActivity(i) }.isSuccess) return
}

internal fun Context.openAppSettings() = openFirst(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
    Intent(Settings.ACTION_SETTINGS),
)

internal fun Context.openWifiSettings() = openFirst(Intent(Settings.ACTION_WIFI_SETTINGS), Intent(Settings.ACTION_SETTINGS))

internal fun Context.openVpnSettings() = openFirst(Intent(Settings.ACTION_VPN_SETTINGS), Intent(Settings.ACTION_SETTINGS))

/** Android has no official way to open the hotspot page; this one works on most phones, the next page is one tap away from it. */
internal fun Context.openHotspotSettings() = openFirst(
    Intent("android.settings.TETHER_SETTINGS"),
    Intent(Settings.ACTION_WIRELESS_SETTINGS),
    Intent(Settings.ACTION_SETTINGS),
)

internal fun Context.openLocationSettings() = openFirst(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), Intent(Settings.ACTION_SETTINGS))

/** Sends the link to the laptop app to yourself, by mail, chat or Nearby Share. */
internal fun Context.shareLaptopApp() {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "PuppeTier for Windows: https://$PAGE")
    openFirst(Intent.createChooser(send, "Send the link to your laptop"))
}

/** Asks for permissions. See [rememberPermissionAsker]. */
internal class PermissionAsker(
    /** Android won't show its question any more: only the app's settings page can change the answer. */
    val blocked: Boolean,
    private val launch: (quietly: Boolean) -> Unit,
) {
    fun ask() = launch(false)
    /** Nobody tapped anything, so never jump to the settings. */
    fun askQuietly() = launch(true)
}

/**
 * After "Don't allow" twice Android answers "no" by itself without showing anything, and an Allow button seems dead.
 * This opens the app's settings page then.
 */
@Composable
internal fun rememberPermissionAsker(permissions: () -> Array<String>, onAnswer: () -> Unit): PermissionAsker {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var blocked by remember { mutableStateOf(false) }
    var askedAt by remember { mutableLongStateOf(0L) }
    var quiet by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val denied = answers.filterValues { !it }.keys
        val mayAskAgain = activity == null || denied.any { activity.shouldShowRequestPermissionRationale(it) }
        // Nobody answers a question within half a second: Android never showed it.
        blocked = denied.isNotEmpty() && !mayAskAgain && SystemClock.elapsedRealtime() - askedAt < 500
        if (blocked && !quiet) context.openAppSettings()
        onAnswer()
    }
    return PermissionAsker(blocked) { quietly ->
        quiet = quietly
        askedAt = SystemClock.elapsedRealtime()
        launcher.launch(permissions())
    }
}
