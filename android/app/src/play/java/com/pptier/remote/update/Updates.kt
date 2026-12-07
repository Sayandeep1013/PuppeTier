package com.pptier.remote.update

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.requestAppUpdateInfo
import com.pptier.remote.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The Play Store build: Google Play delivers updates; the app only asks Play and shows the progress. */
object Updates {
    fun create(app: Application, scope: CoroutineScope): AppUpdater = PlayUpdater(app, scope)
}

private const val QUIET_EVERY_MS = 6 * 60 * 60 * 1000L

private class PlayUpdater(app: Application, private val scope: CoroutineScope) : AppUpdater {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val state: StateFlow<UpdateState> = _state.asStateFlow()
    override val source = "Google Play"

    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val manager = AppUpdateManagerFactory.create(app)
    private val current = BuildConfig.VERSION_NAME
    private var info: AppUpdateInfo? = null
    private var job: Job? = null
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var launcherOwner: ComponentActivity? = null

    private val listener = InstallStateUpdatedListener { s ->
        _state.value = when (s.installStatus()) {
            InstallStatus.PENDING, InstallStatus.DOWNLOADING -> {
                val total = s.totalBytesToDownload()
                UpdateState.Downloading("", if (total > 0) s.bytesDownloaded().toFloat() / total else 0f)
            }
            InstallStatus.DOWNLOADED -> UpdateState.ReadyToRestart
            InstallStatus.INSTALLING -> UpdateState.Installing("")
            InstallStatus.INSTALLED -> UpdateState.UpToDate(current)
            InstallStatus.FAILED -> UpdateState.Failed("Google Play couldn't download the update. Try again later.")
            InstallStatus.CANCELED -> info?.let { available(it) } ?: UpdateState.Idle
            else -> _state.value
        }
    }

    init {
        manager.registerListener(listener)
    }

    private fun available(i: AppUpdateInfo) = UpdateState.Available("", "A new version of PuppeTier is on Google Play.")

    /** Asks Play. Null when this copy didn't come from Play (sideloaded, emulator) or Play can't be reached. */
    private suspend fun ask(): AppUpdateInfo? = runCatching { manager.requestAppUpdateInfo() }.getOrNull()

    override fun checkQuietly() {
        if (System.currentTimeMillis() - prefs.getLong("last_check", 0) < QUIET_EVERY_MS) return
        if (job?.isActive == true) return
        job = scope.launch {
            val i = ask() ?: return@launch
            prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
            info = i
            when {
                i.installStatus() == InstallStatus.DOWNLOADED -> _state.value = UpdateState.ReadyToRestart
                i.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && i.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) ->
                    _state.value = available(i)
            }
        }
    }

    override fun check() {
        if (job?.isActive == true) return
        _state.value = UpdateState.Checking
        job = scope.launch {
            val i = ask()
            info = i
            _state.value = when {
                i == null -> UpdateState.Unavailable("Updates come from Google Play. Open PuppeTier in the Play Store to check.")
                i.installStatus() == InstallStatus.DOWNLOADED -> UpdateState.ReadyToRestart
                i.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE -> available(i)
                else -> UpdateState.UpToDate(current)
            }
        }
    }

    override fun install(activity: ComponentActivity) {
        val i = info ?: return check()
        if (launcherOwner !== activity) {
            launcher?.unregister()
            launcherOwner = activity
            launcher = activity.activityResultRegistry.register("puppetier-play-update", ActivityResultContracts.StartIntentSenderForResult()) { result ->
                // Declined in Play's sheet: keep offering it.
                if (result.resultCode != Activity.RESULT_OK) info?.let { _state.value = available(it) }
            }
        }
        val l = launcher ?: return
        val started = runCatching {
            manager.startUpdateFlowForResult(i, l, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build())
        }.getOrDefault(false)
        if (!started) _state.value = UpdateState.Failed("Google Play couldn't start the update. Open PuppeTier in the Play Store instead.")
    }

    override fun restart() {
        manager.completeUpdate()
    }

    override fun onResume(activity: ComponentActivity) {
        // A download that finished while PuppeTier was in the background.
        scope.launch {
            val i = ask() ?: return@launch
            if (i.installStatus() == InstallStatus.DOWNLOADED) _state.value = UpdateState.ReadyToRestart
        }
    }

    override fun dismiss() {
        val s = _state.value
        if (s is UpdateState.Failed || s is UpdateState.UpToDate || s is UpdateState.Available || s is UpdateState.Unavailable) {
            _state.value = UpdateState.Idle
        }
    }
}
