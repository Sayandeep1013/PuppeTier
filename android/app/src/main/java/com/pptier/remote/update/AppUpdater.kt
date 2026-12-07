package com.pptier.remote.update

import androidx.activity.ComponentActivity
import kotlinx.coroutines.flow.StateFlow

/** Where an update stands. Every state has something sensible to show and (at most) one action. */
sealed interface UpdateState {
    /** Nothing checked yet. */
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val version: String) : UpdateState
    data class Available(val version: String, val notes: String) : UpdateState
    data class Downloading(val version: String, val progress: Float) : UpdateState
    /** Android has to let PuppeTier install apps first (GitHub build only). */
    data class NeedsPermission(val version: String) : UpdateState
    /** Android's own confirmation is on screen (GitHub build) or Play is installing. */
    data class Installing(val version: String) : UpdateState
    /** Play build: downloaded in the background, a restart finishes it. */
    data object ReadyToRestart : UpdateState
    /** Updates aren't handled by this copy of the app (e.g. a Play build that didn't come from Play). */
    data class Unavailable(val reason: String) : UpdateState
    data class Failed(val message: String, val version: String? = null) : UpdateState
}

/**
 * Keeps PuppeTier up to date. One implementation per store: the GitHub APK downloads and installs its own update,
 * the Play build asks Google Play. The screens only see this interface.
 */
interface AppUpdater {
    val state: StateFlow<UpdateState>

    /** Where updates come from, for the About sheet ("GitHub", "Google Play"). */
    val source: String

    /** At most every few hours, silently: only a found update changes what the user sees. */
    fun checkQuietly()

    /** The user asked: show Checking, then the answer. */
    fun check()

    /** Download and install the update that was found. */
    fun install(activity: ComponentActivity)

    /** Play build: apply a downloaded update now (restarts the app). */
    fun restart() {}

    /** Back from Android settings or the install dialog: carry on where we left off. */
    fun onResume(activity: ComponentActivity) {}

    /** Hide a failure or "up to date" message. */
    fun dismiss()
}

/** "v1.2.3" or "1.2.3-beta" → [1, 2, 3]. */
internal fun versionParts(v: String): List<Int> =
    v.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

/** True when [candidate] is a newer version than [current]. */
internal fun isNewer(candidate: String, current: String): Boolean {
    val a = versionParts(candidate)
    val b = versionParts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}
