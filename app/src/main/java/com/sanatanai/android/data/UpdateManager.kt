package com.sanatanai.android.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.sanatanai.android.BuildConfig
import com.sanatanai.android.core.AppRelease
import com.sanatanai.android.core.newestUpdate
import com.sanatanai.android.core.parseReleases
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class UpdateFailure { Offline, Check, Open }

/** Where the update check is. The UI only reads this; [UpdateManager] moves it forward. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Failed(val failure: UpdateFailure, val release: AppRelease?) : UpdateState
}

private class UpdateException(val failure: UpdateFailure) : Exception(failure.name)

/**
 * Tells the person when [repo] has a newer **stable** GitHub release.
 *
 * It asks GitHub for the releases (at most every six hours on its own, or on *Check for updates*) and, when
 * there is a higher version, *Update now* opens that release's APK in the browser. The app deliberately does
 * not download or install packages itself: an app that installs other packages looks like a "dropper" to
 * Google Play Protect, which can block the whole APK as harmful. Do not add REQUEST_INSTALL_PACKAGES back.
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

    /** The *Update now* button: the browser downloads the APK and Android's own installer takes over. */
    fun update() {
        if (!enabled) return
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release
            else -> return
        } ?: return checkNow()

        // The address was already limited to this repository's release downloads by parseReleases.
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.apk.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            _state.value = UpdateState.Available(release)
            _promptVisible.value = false
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(UpdateFailure.Open, release)
            _promptVisible.value = true
        }
    }

    fun hidePrompt() {
        _promptVisible.value = false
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
                    _state.value = UpdateState.Available(newest)
                    _promptVisible.value = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NetworkException) {
                failed(UpdateFailure.Offline, userInitiated)
            } catch (e: UpdateException) {
                failed(e.failure, userInitiated)
            } catch (e: Exception) {
                failed(UpdateFailure.Check, userInitiated)
            }
        }
    }

    private fun isBusy(): Boolean = _state.value == UpdateState.Checking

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

    private fun failed(failure: UpdateFailure, userInitiated: Boolean) {
        // A background check that fails stays quiet; the next launch simply tries again.
        _state.value = if (userInitiated) UpdateState.Failed(failure, null) else UpdateState.Idle
    }

    private companion object {
        const val CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000
        val REPO_PATTERN = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    }
}
