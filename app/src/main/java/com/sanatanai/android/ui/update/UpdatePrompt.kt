package com.sanatanai.android.ui.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sanatanai.android.data.UpdateFailure
import com.sanatanai.android.data.UpdateManager
import com.sanatanai.android.data.UpdateState
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.Strings

/**
 * The dialog that walks the person through an update: available, downloading, ready, permission needed,
 * installing, or failed. It appears over whatever screen is open and "Later" or "Hide" puts it away.
 */
@Composable
fun UpdatePrompt(updater: UpdateManager) {
    if (!updater.enabled) return
    val state by updater.state.collectAsStateWithLifecycle()
    val visible by updater.promptVisible.collectAsStateWithLifecycle()
    val strings = LocalStrings.current

    // Coming back from Android's "install unknown apps" page continues the update.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { updater.onResume() }

    if (!visible) return

    when (val s = state) {
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = updater::hidePrompt,
            title = { Text(strings.updateAvailableTitle) },
            text = { Text(strings.updateAvailableBody.format(s.release.version)) },
            confirmButton = { TextButton(onClick = updater::update) { Text(strings.updateNow) } },
            dismissButton = { TextButton(onClick = updater::hidePrompt) { Text(strings.updateLater) } },
        )

        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = updater::hidePrompt,
            title = { Text(strings.updateAvailableTitle) },
            text = {
                Column {
                    Text(strings.updateDownloading)
                    Spacer(Modifier.height(16.dp))
                    val progress = s.progress
                    if (progress == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = updater::hidePrompt) { Text(strings.updateHide) } },
        )

        is UpdateState.Ready -> AlertDialog(
            onDismissRequest = updater::hidePrompt,
            title = { Text(strings.updateReadyTitle) },
            text = { Text(strings.updateReadyBody.format(s.release.version)) },
            confirmButton = { TextButton(onClick = updater::update) { Text(strings.updateInstall) } },
            dismissButton = { TextButton(onClick = updater::hidePrompt) { Text(strings.updateLater) } },
        )

        is UpdateState.NeedsPermission -> AlertDialog(
            onDismissRequest = updater::hidePrompt,
            title = { Text(strings.updateAvailableTitle) },
            text = { Text(strings.updatePermissionBody) },
            confirmButton = { TextButton(onClick = updater::openInstallSettings) { Text(strings.updateOpenSettings) } },
            dismissButton = { TextButton(onClick = updater::hidePrompt) { Text(strings.updateLater) } },
        )

        is UpdateState.Installing -> AlertDialog(
            onDismissRequest = updater::hidePrompt,
            title = { Text(strings.updateAvailableTitle) },
            text = {
                Column {
                    Text(strings.updateInstalling)
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = updater::hidePrompt) { Text(strings.updateHide) } },
        )

        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = updater::hidePrompt,
            title = { Text(strings.updateFailedTitle) },
            text = { Text(s.failure.message(strings)) },
            confirmButton = { TextButton(onClick = updater::update) { Text(strings.retry) } },
            dismissButton = { TextButton(onClick = updater::hidePrompt) { Text(strings.close) } },
        )

        else -> Unit
    }
}

internal fun UpdateFailure.message(strings: Strings): String = when (this) {
    UpdateFailure.Offline -> strings.updateFailedOffline
    UpdateFailure.Check -> strings.updateFailedCheck
    UpdateFailure.Download -> strings.updateFailedDownload
    UpdateFailure.Verify -> strings.updateFailedVerify
    UpdateFailure.Install -> strings.updateFailedInstall
}

/** The one-line status shown under *Updates* in Settings, or null when there is nothing to say. */
fun updateStatusText(state: UpdateState, strings: Strings): String? = when (state) {
    UpdateState.Idle -> null
    UpdateState.Checking -> strings.updateChecking
    UpdateState.UpToDate -> strings.updateUpToDate
    is UpdateState.Available -> strings.updateAvailableBody.format(state.release.version)
    is UpdateState.Downloading -> strings.updateDownloading
    is UpdateState.Ready -> strings.updateReadyBody.format(state.release.version)
    is UpdateState.NeedsPermission -> strings.updatePermissionBody
    is UpdateState.Installing -> strings.updateInstalling
    is UpdateState.Failed -> state.failure.message(strings)
}
