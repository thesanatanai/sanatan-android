package com.sanatanai.android.ui.update

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sanatanai.android.data.UpdateFailure
import com.sanatanai.android.data.UpdateManager
import com.sanatanai.android.data.UpdateState
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.Strings

/** The dialog that offers a newer release, over whatever screen is open. "Later" puts it away. */
@Composable
fun UpdatePrompt(updater: UpdateManager) {
    if (!updater.enabled) return
    val state by updater.state.collectAsStateWithLifecycle()
    val visible by updater.promptVisible.collectAsStateWithLifecycle()
    val strings = LocalStrings.current

    if (!visible) return

    when (val s = state) {
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = updater::hidePrompt,
            title = { Text(strings.updateAvailableTitle) },
            text = { Text(strings.updateAvailableBody.format(s.release.version)) },
            confirmButton = { TextButton(onClick = updater::update) { Text(strings.updateNow) } },
            dismissButton = { TextButton(onClick = updater::hidePrompt) { Text(strings.updateLater) } },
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
    UpdateFailure.Open -> strings.updateFailedOpen
}

/** The one-line status shown under *Updates* in Settings, or null when there is nothing to say. */
fun updateStatusText(state: UpdateState, strings: Strings): String? = when (state) {
    UpdateState.Idle -> null
    UpdateState.Checking -> strings.updateChecking
    UpdateState.UpToDate -> strings.updateUpToDate
    is UpdateState.Available -> strings.updateAvailableBody.format(state.release.version)
    is UpdateState.Failed -> state.failure.message(strings)
}
