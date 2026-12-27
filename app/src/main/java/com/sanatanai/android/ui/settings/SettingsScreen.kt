package com.sanatanai.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sanatanai.android.BuildConfig
import com.sanatanai.android.data.Prefs
import com.sanatanai.android.data.ThemeMode
import com.sanatanai.android.data.UpdateManager
import com.sanatanai.android.data.UpdateState
import com.sanatanai.android.data.User
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.chat.Initials
import com.sanatanai.android.ui.common.SacredButton
import com.sanatanai.android.ui.common.privacyUrl
import com.sanatanai.android.ui.common.sanatanFieldColors
import com.sanatanai.android.ui.common.sanatanSegmentedColors
import com.sanatanai.android.ui.common.termsUrl
import com.sanatanai.android.ui.text
import com.sanatanai.android.ui.theme.cardColor
import com.sanatanai.android.ui.update.updateStatusText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel, prefs: Prefs, updater: UpdateManager, user: User, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val language by prefs.language.collectAsStateWithLifecycle()
    val theme by prefs.theme.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val uriHandler = LocalUriHandler.current
    val snackbar = remember { SnackbarHostState() }
    var name by rememberSaveable(user.id) { mutableStateOf(user.name) }

    LaunchedEffect(Unit) { vm.loadMemories() }

    state.notice?.let { notice ->
        LaunchedEffect(notice) {
            snackbar.showSnackbar(notice.text(strings))
            vm.noticeShown()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text(strings.settingsTitle, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section(null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Initials(user.name.ifBlank { user.email }, size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            user.name.ifBlank { strings.guestName },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            user.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text(strings.nameLabel) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    colors = sanatanFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                SacredButton(
                    onClick = { vm.saveName(name) },
                    enabled = name.isNotBlank() && name.trim() != user.name && !state.savingName,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.savingName) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text(strings.save, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            Section(strings.languageLabel) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = language == "en",
                        onClick = { vm.setLanguage("en") },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        colors = sanatanSegmentedColors(),
                    ) { Text("English") }
                    SegmentedButton(
                        selected = language == "hi",
                        onClick = { vm.setLanguage("hi") },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        colors = sanatanSegmentedColors(),
                    ) { Text("हिन्दी") }
                }
            }

            Section(strings.themeLabel) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val options = listOf(
                        ThemeMode.System to strings.themeAuto,
                        ThemeMode.Light to strings.themeLight,
                        ThemeMode.Dark to strings.themeDark,
                    )
                    options.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = theme == mode,
                            onClick = { prefs.setTheme(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            colors = sanatanSegmentedColors(),
                        ) { Text(label) }
                    }
                }
            }

            Section(strings.memoryTitle) {
                Text(
                    strings.memoryHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when (val memories = state.memories) {
                    null -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    else -> if (memories.isEmpty()) {
                        Text(strings.noMemories, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        memories.forEachIndexed { index, memory ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    memory,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(onClick = { vm.deleteMemory(memory) }) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = strings.remove,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (updater.enabled) {
                val update by updater.state.collectAsStateWithLifecycle()
                val autoUpdate by prefs.autoUpdate.collectAsStateWithLifecycle()
                Section(strings.updatesTitle) {
                    updateStatusText(update, strings)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                    val busy = update is UpdateState.Checking ||
                        update is UpdateState.Downloading ||
                        update is UpdateState.Installing
                    val (label, action) = when (val current = update) {
                        is UpdateState.Available -> strings.updateNow to updater::update
                        is UpdateState.Ready -> strings.updateInstall to updater::update
                        is UpdateState.NeedsPermission -> strings.updateOpenSettings to updater::openInstallSettings
                        is UpdateState.Failed ->
                            if (current.release != null) strings.retry to updater::update
                            else strings.checkForUpdates to updater::checkNow
                        else -> strings.checkForUpdates to updater::checkNow
                    }
                    OutlinedButton(
                        onClick = action,
                        enabled = !busy,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text(label, style = MaterialTheme.typography.labelLarge) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(strings.updateAuto, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                strings.updateAutoHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = autoUpdate, onCheckedChange = prefs::setAutoUpdate)
                    }
                }
            }

            Section(strings.legalTitle) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { uriHandler.openUri(termsUrl(language)) }) { Text(strings.termsLink) }
                    TextButton(onClick = { uriHandler.openUri(privacyUrl(language)) }) { Text(strings.privacyLink) }
                }
                Text(
                    "${strings.version} ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                OutlinedButton(
                    onClick = { vm.signOut(everywhere = false) },
                    enabled = !state.signingOut,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(strings.signOut, style = MaterialTheme.typography.labelLarge) }
                TextButton(
                    onClick = { vm.signOut(everywhere = true) },
                    enabled = !state.signingOut,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(strings.signOutEverywhere, color = MaterialTheme.colorScheme.error) }
                var confirming by rememberSaveable { mutableStateOf(false) }
                TextButton(
                    onClick = { confirming = true },
                    enabled = !state.signingOut,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(strings.deleteAccount, color = MaterialTheme.colorScheme.error) }
                if (confirming) {
                    AlertDialog(
                        onDismissRequest = { confirming = false },
                        title = { Text(strings.deleteAccountTitle) },
                        text = { Text(strings.deleteAccountMessage) },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    confirming = false
                                    vm.deleteAccount()
                                },
                            ) { Text(strings.deleteAccount, color = MaterialTheme.colorScheme.error) }
                        },
                        dismissButton = { TextButton(onClick = { confirming = false }) { Text(strings.cancel) } },
                    )
                }
            }
        }
    }
}

/** A titled group of settings on a quiet bordered card. */
@Composable
private fun Section(title: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = cardColor(),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}
