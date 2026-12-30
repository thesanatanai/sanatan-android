package com.sanatanai.main.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.sanatanai.main.BuildConfig
import com.sanatanai.main.InstallResultReceiver
import com.sanatanai.main.core.AppRelease
import com.sanatanai.main.core.checksumFor
import com.sanatanai.main.core.newestUpdate
import com.sanatanai.main.core.parseReleases
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class UpdateFailure { Offline, Check, Download, Verify, Install }

/** Where the in-app updater is. The UI only reads this; [UpdateManager] moves it forward. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState

    /** [progress] is 0..1, or null while the size is not known yet. */
    data class Downloading(val release: AppRelease, val progress: Float?) : UpdateState

    /** Downloaded and checked; waiting for the person to install it. */
    data class Ready(val release: AppRelease) : UpdateState
    data class NeedsPermission(val release: AppRelease) : UpdateState
    data class Installing(val release: AppRelease) : UpdateState
    data class Failed(val failure: UpdateFailure, val release: AppRelease?) : UpdateState
}

private class UpdateException(val failure: UpdateFailure) : Exception(failure.name)

/**
 * Keeps the app on the newest **stable** GitHub release of [repo].
 *
 * 1. It asks GitHub for the repository's releases (at most every six hours on its own, or whenever the
 *    person taps *Check for updates*). Drafts and pre-releases are ignored.
 * 2. When a higher version exists it either downloads it in the background (the default, on an unmetered
 *    network) or asks the person first.
 * 3. The APK must match the SHA-256 that GitHub reports for it (or the one in `SHA256SUMS.txt`) and must be
 *    a package with this app's own id; otherwise it is thrown away.
 * 4. It is handed to Android's package installer. Android itself refuses an APK that was not signed with
 *    the same key as the installed app, so a swapped file can never replace the app.
 *
 * Android does not let an ordinary app install itself silently. The first update shows the system's
 * confirmation screen; on Android 12 and newer, later updates made through this updater can go through
 * without one.
 */
class UpdateManager(
    private val context: Context,
    private val prefs: Prefs,
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val repo: String = BuildConfig.UPDATE_REPO,
    private val currentVersion: String = BuildConfig.VERSION_NAME,
    enabled: Boolean = BuildConfig.UPDATES_ENABLED,
) {
    /** False in debug builds and when no repository is configured: nothing below ever runs then. */
    val enabled: Boolean = enabled && REPO_PATTERN.matches(repo)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Whether a dialog about the current state should be on screen. "Later" and "Hide" turn it off. */
    private val _promptVisible = MutableStateFlow(false)
    val promptVisible: StateFlow<Boolean> = _promptVisible.asStateFlow()

    @Volatile
    private var installing: AppRelease? = null

    /** Android's "install this update?" screen, held until the app is in front. Main thread only. */
    private var confirmation: Intent? = null
    private var inForeground = false

    private val updatesDir get() = File(context.cacheDir, "updates")

    /** Called when the app starts. Does nothing if it already checked recently. */
    fun checkOnLaunch() {
        if (!enabled) return
        val sinceLast = System.currentTimeMillis() - prefs.lastUpdateCheck
        if (sinceLast in 0 until CHECK_INTERVAL_MS) return
        runCheck(userInitiated = false)
    }

    /** The *Check for updates* button. */
    fun checkNow() {
        if (enabled) runCheck(userInitiated = true)
    }

    /** The *Update now* and *Install* buttons: downloads if needed, then installs. */
    fun update() {
        if (!enabled) return
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Ready -> s.release
            is UpdateState.NeedsPermission -> s.release
            is UpdateState.Failed -> s.release
            else -> return
        } ?: return checkNow()

        _promptVisible.value = true
        if (!canInstall()) {
            _state.value = UpdateState.NeedsPermission(release)
            return
        }
        scope.launch {
            val cached = cachedApk(release)
            if (cached != null) install(release, cached) else download(release, installAfter = true)
        }
    }

    fun hidePrompt() {
        _promptVisible.value = false
    }

    /** Opens Android's "install unknown apps" page for this app. */
    fun openInstallSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /**
     * The app is in front again. Shows an install confirmation that arrived meanwhile, and carries on
     * if the person allowed installs on the settings page.
     */
    fun onResume() {
        inForeground = true
        openConfirmation(context)
        if (_state.value is UpdateState.NeedsPermission && canInstall()) update()
    }

    fun onPause() {
        inForeground = false
    }

    /** Called by [InstallResultReceiver] with what Android says about the install. */
    fun onInstallResult(receiverContext: Context, intent: Intent) {
        val release = installing ?: (_state.value as? UpdateState.Installing)?.release
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android wants the person to confirm. Show its screen; the result arrives here again.
                // Android silently drops a screen opened from the background, so there it waits for onResume().
                val confirm = confirmationIntent(intent)
                if (confirm == null) {
                    failed(UpdateFailure.Install, release, userInitiated = true, prompt = true)
                    return
                }
                confirmation = confirm
                if (inForeground) openConfirmation(receiverContext)
            }
            // The new version is now in place and this process is about to be replaced.
            PackageInstaller.STATUS_SUCCESS -> {
                confirmation = null
                installing = null
                _promptVisible.value = false
                _state.value = UpdateState.Idle
            }
            // The person dismissed Android's confirmation. Keep the file so they can install it later.
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                confirmation = null
                _promptVisible.value = false
                _state.value = release?.let { UpdateState.Ready(it) } ?: UpdateState.Idle
            }
            else -> {
                confirmation = null
                failed(UpdateFailure.Install, release, userInitiated = true, prompt = true)
            }
        }
    }

    private fun openConfirmation(from: Context) {
        val confirm = confirmation ?: return
        confirmation = null
        try {
            from.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            val release = installing ?: (_state.value as? UpdateState.Installing)?.release
            failed(UpdateFailure.Install, release, userInitiated = true, prompt = true)
        }
    }

    // --- Checking -------------------------------------------------------------------------------------

    private fun runCheck(userInitiated: Boolean) {
        if (isBusy()) return
        _state.value = UpdateState.Checking
        scope.launch {
            try {
                val releases = fetchReleases()
                prefs.setLastUpdateCheck(System.currentTimeMillis())
                val newest = newestUpdate(releases, currentVersion)
                if (newest == null) {
                    _state.value = if (userInitiated) UpdateState.UpToDate else UpdateState.Idle
                } else {
                    found(newest, userInitiated)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NetworkException) {
                failed(UpdateFailure.Offline, null, userInitiated, prompt = false)
            } catch (e: UpdateException) {
                failed(e.failure, null, userInitiated, prompt = false)
            } catch (e: Exception) {
                failed(UpdateFailure.Check, null, userInitiated, prompt = false)
            }
        }
    }

    private suspend fun found(release: AppRelease, userInitiated: Boolean) {
        val cached = cachedApk(release)
        when {
            cached != null -> {
                _state.value = UpdateState.Ready(release)
                _promptVisible.value = true
            }
            !userInitiated && prefs.autoUpdate.value && !isMetered() && canInstall() ->
                download(release, installAfter = false)
            else -> {
                _state.value = UpdateState.Available(release)
                _promptVisible.value = true
            }
        }
    }

    private fun isBusy(): Boolean = when (_state.value) {
        UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> true
        else -> false
    }

    private suspend fun fetchReleases(): List<AppRelease> {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases?per_page=20")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()
        return parseReleases(fetchText(request), repo)
    }

    private suspend fun fetchText(request: Request): String =
        client.newCall(request).await().use { response ->
            withContext(Dispatchers.IO) {
                val text = try {
                    response.body?.string().orEmpty()
                } catch (e: IOException) {
                    throw NetworkException(e)
                }
                if (!response.isSuccessful) throw UpdateException(UpdateFailure.Check)
                text
            }
        }

    // --- Downloading ----------------------------------------------------------------------------------

    private suspend fun download(release: AppRelease, installAfter: Boolean) {
        _state.value = UpdateState.Downloading(release, null)
        try {
            val file = fetchApk(release) { progress -> _state.value = UpdateState.Downloading(release, progress) }
            if (installAfter) {
                install(release, file)
            } else {
                _state.value = UpdateState.Ready(release)
                _promptVisible.value = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NetworkException) {
            failed(UpdateFailure.Offline, release, installAfter, prompt = true)
        } catch (e: UpdateException) {
            failed(e.failure, release, installAfter, prompt = true)
        } catch (e: Exception) {
            failed(UpdateFailure.Download, release, installAfter, prompt = true)
        }
    }

    /** Downloads the APK next to the app's cache and returns it only if it passes every check. */
    private suspend fun fetchApk(release: AppRelease, onProgress: (Float?) -> Unit): File = withContext(Dispatchers.IO) {
        val expected = release.apk.sha256 ?: fetchChecksum(release)

        val dir = updatesDir.apply { mkdirs() }
        val target = apkFile(release)
        dir.listFiles()?.forEach { if (it != target) it.delete() }
        val part = File(dir, target.name + ".part")
        val digest = MessageDigest.getInstance("SHA-256")

        client.newCall(Request.Builder().url(release.apk.url).build()).await().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) throw UpdateException(UpdateFailure.Download)
            val total = body.contentLength().takeIf { it > 0 } ?: release.apk.size.takeIf { it > 0 }
            try {
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var lastStep = -1
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                            done += read
                            if (total != null) {
                                val step = (done * 100 / total).toInt().coerceIn(0, 100)
                                if (step != lastStep) {
                                    lastStep = step
                                    onProgress(step / 100f)
                                }
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                part.delete()
                throw NetworkException(e)
            }
        }

        if (digest.digest().toHex() != expected || !isOurPackage(part)) {
            part.delete()
            throw UpdateException(UpdateFailure.Verify)
        }
        target.delete()
        if (!part.renameTo(target)) throw UpdateException(UpdateFailure.Download)
        target
    }

    private suspend fun fetchChecksum(release: AppRelease): String {
        val sums = release.checksums ?: throw UpdateException(UpdateFailure.Verify)
        val text = fetchText(Request.Builder().url(sums.url).build())
        return checksumFor(text, release.apk.name) ?: throw UpdateException(UpdateFailure.Verify)
    }

    /** A file from an earlier download that is still intact, so it need not be fetched again. */
    private suspend fun cachedApk(release: AppRelease): File? = withContext(Dispatchers.IO) {
        val expected = release.apk.sha256 ?: return@withContext null
        val file = apkFile(release)
        if (file.isFile && file.length() > 0 && sha256Of(file) == expected && isOurPackage(file)) file else null
    }

    private fun apkFile(release: AppRelease) = File(updatesDir, "sanatan-ai-${release.version}.apk")

    private fun isOurPackage(file: File): Boolean {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.path, 0)
        }
        return info?.packageName == context.packageName
    }

    // --- Installing -----------------------------------------------------------------------------------

    private suspend fun install(release: AppRelease, file: File) {
        installing = release
        _state.value = UpdateState.Installing(release)
        try {
            withContext(Dispatchers.IO) { commitInstall(file) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(UpdateFailure.Install, release, userInitiated = true, prompt = true)
        }
    }

    /** Streams [file] into a package-installer session and commits it. Android reports back to [InstallResultReceiver]. */
    private fun commitInstall(file: File) {
        val installer = context.packageManager.packageInstaller
        // Sessions left over from an interrupted attempt count against a small limit.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("sanatan-ai.apk", 0, file.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            // Android adds the confirmation screen to this intent, so it has to be mutable from Android 12.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val result = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
            session.commit(PendingIntent.getBroadcast(context, id, result, flags).intentSender)
        }
    }

    private fun confirmationIntent(result: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            result.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            result.getParcelableExtra(Intent.EXTRA_INTENT)
        }

    // --- Small helpers --------------------------------------------------------------------------------

    private fun failed(failure: UpdateFailure, release: AppRelease?, userInitiated: Boolean, prompt: Boolean) {
        // A background attempt that fails stays quiet; the next launch simply tries again.
        _state.value = if (userInitiated) UpdateState.Failed(failure, release) else UpdateState.Idle
        _promptVisible.value = userInitiated && prompt
    }

    private fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    private fun isMetered(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private companion object {
        const val CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000
        val REPO_PATTERN = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    }
}
