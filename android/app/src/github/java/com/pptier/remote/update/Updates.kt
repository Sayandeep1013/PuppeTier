package com.pptier.remote.update

import android.annotation.SuppressLint
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import com.pptier.remote.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** The GitHub build: finds new releases on GitHub and installs them from inside the app. */
object Updates {
    fun create(app: Application, scope: CoroutineScope): AppUpdater = GitHubUpdater(app, scope)
}

private const val ASSET = "PuppeTier-Android.apk"
private const val QUIET_EVERY_MS = 6 * 60 * 60 * 1000L

private class GitHubUpdater(private val app: Application, private val scope: CoroutineScope) : AppUpdater {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val state: StateFlow<UpdateState> = _state.asStateFlow()
    override val source = "GitHub"

    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val current = BuildConfig.VERSION_NAME
    private var release: Release? = null
    private var job: Job? = null
    /** Waiting for the user to allow installs in Settings; continue when they come back. */
    private var resumeAfterPermission = false

    private data class Release(val version: String, val notes: String, val url: String, val size: Long)

    init {
        InstallResults.listener = { ok, message ->
            val version = release?.version
            val r = release
            _state.value = when {
                ok -> UpdateState.UpToDate(version ?: current)
                // Cancelled in Android's dialog: the update is still there to install later.
                message == null && r != null -> UpdateState.Available(r.version, r.notes)
                else -> UpdateState.Failed(message ?: "The update wasn't installed.", version)
            }
        }
    }

    override fun checkQuietly() {
        if (System.currentTimeMillis() - prefs.getLong("last_check", 0) < QUIET_EVERY_MS) return
        if (job?.isActive == true) return
        job = scope.launch {
            val r = runCatching { fetchLatest() }.getOrNull() ?: return@launch
            prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
            if (isNewer(r.version, current) && _state.value !is UpdateState.Downloading) {
                release = r
                _state.value = UpdateState.Available(r.version, r.notes)
            }
        }
    }

    override fun check() {
        if (job?.isActive == true) return
        _state.value = UpdateState.Checking
        job = scope.launch {
            _state.value = runCatching { fetchLatest() }.fold(
                onSuccess = { r ->
                    prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
                    if (r != null && isNewer(r.version, current)) {
                        release = r
                        UpdateState.Available(r.version, r.notes)
                    } else UpdateState.UpToDate(current)
                },
                onFailure = { UpdateState.Failed("Couldn't reach GitHub. Check the internet connection and try again.") },
            )
        }
    }

    override fun dismiss() {
        val s = _state.value
        if (s is UpdateState.Failed || s is UpdateState.UpToDate || s is UpdateState.Available) _state.value = UpdateState.Idle
    }

    override fun install(activity: ComponentActivity) {
        val r = release ?: return check()
        if (!app.packageManager.canRequestPackageInstalls()) {
            resumeAfterPermission = true
            _state.value = UpdateState.NeedsPermission(r.version)
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            )
            return
        }
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                val apk = download(r)
                if (!sameSigner(apk)) {
                    apk.delete()
                    _state.value = UpdateState.Failed("The download isn't signed by PuppeTier, so it wasn't installed.", r.version)
                    return@launch
                }
                _state.value = UpdateState.Installing(r.version)
                withContext(Dispatchers.IO) { installApk(apk) }
            } catch (e: Exception) {
                _state.value = UpdateState.Failed("The download stopped. Check the internet connection and try again.", r.version)
            }
        }
    }

    override fun onResume(activity: ComponentActivity) {
        val s = _state.value
        if (s is UpdateState.NeedsPermission && resumeAfterPermission) {
            if (app.packageManager.canRequestPackageInstalls()) {
                resumeAfterPermission = false
                install(activity)
            }
            // Still not allowed: the card keeps explaining, with its button to open Settings again.
        }
    }

    // ------------------------------------------------------------ steps

    private suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest")
            .header("User-Agent", "PuppeTier-Updater")
            .header("Accept", "application/vnd.github+json")
            .build()
        http.newCall(req).execute().use { res ->
            if (res.code == 404) return@withContext null // no release published yet
            if (!res.isSuccessful) error("HTTP ${res.code}")
            val o = JSONObject(res.body.string())
            val tag = o.optString("tag_name")
            val assets = o.optJSONArray("assets") ?: return@withContext null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name") == ASSET) {
                    return@withContext Release(
                        version = tag.removePrefix("v"),
                        notes = shortNotes(o.optString("body")),
                        url = a.getString("browser_download_url"),
                        size = a.optLong("size"),
                    )
                }
            }
            null
        }
    }

    private suspend fun download(r: Release): File = withContext(Dispatchers.IO) {
        val dir = File(app.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, ASSET)
        _state.value = UpdateState.Downloading(r.version, 0f)
        val req = Request.Builder().url(r.url).header("User-Agent", "PuppeTier-Updater").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code}")
            val body = res.body
            val total = body.contentLength().takeIf { it > 0 } ?: r.size
            var done = 0L
            var shown = -1
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != shown) {
                            shown = pct
                            _state.value = UpdateState.Downloading(r.version, pct / 100f)
                        }
                    }
                }
            }
        }
        file
    }

    /** The new APK must be signed by the same key as this app: anything else is not ours. */
    @Suppress("DEPRECATION")
    @SuppressLint("PackageManagerGetSignatures")
    private fun sameSigner(apk: File): Boolean {
        val pm = app.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
        if (archive.packageName != app.packageName) return false
        val installed = pm.getPackageInfo(app.packageName, flags)
        val a = signers(archive)
        val b = signers(installed)
        return a.isNotEmpty() && a == b
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val s = info.signingInfo ?: return emptySet()
            if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        } else info.signatures
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.orEmpty().map { md.digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }

    private fun installApk(apk: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("PuppeTier", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(app, InstallResultReceiver::class.java)
            // Mutable: the installer adds the status and the confirmation intent.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(app, id, intent, flags)
            session.commit(pending.intentSender)
        }
    }
}

/**
 * The release notes' opening summary for the update card: the lines before the first heading, as plain text.
 * Markdown tables, HTML, links and emphasis are dropped, so the card never shows raw Markdown.
 */
private fun shortNotes(body: String): String =
    body.lines()
        .map { it.trim() }
        .let { all -> all.indexOfFirst { it.startsWith("#") }.let { h -> if (h > 0) all.take(h) else all } }
        .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("|") && !it.startsWith("<") && !it.startsWith("```") && !it.startsWith("**Full Changelog") }
        .map { line ->
            line.replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1").replace("**", "").replace("`", "")
                .let { if (it.startsWith("- ") || it.startsWith("* ")) "• " + it.drop(2) else it }
        }
        .take(4)
        .joinToString("\n")
        .let { if (it.length > 400) it.take(399).trimEnd() + "…" else it }

/** Hands results from the system installer back to the updater. */
internal object InstallResults {
    /** ok = installed; not ok with no message = the user cancelled. */
    var listener: ((ok: Boolean, message: String?) -> Unit)? = null
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else InstallResults.listener?.invoke(false, "Android didn't show the install screen. Try again.")
            }
            PackageInstaller.STATUS_SUCCESS -> InstallResults.listener?.invoke(true, null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallResults.listener?.invoke(false, null)
            else -> {
                val msg = when (status) {
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough free space on this phone for the update."
                    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        "This update doesn't fit the installed app. Install it from the PuppeTier download page instead."
                    else -> "The update wasn't installed."
                }
                InstallResults.listener?.invoke(false, msg)
            }
        }
    }
}
