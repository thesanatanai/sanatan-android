package com.sanatanai.main.ui.chat

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sanatanai.main.data.User
import com.sanatanai.main.ui.LocalStrings
import com.sanatanai.main.ui.Notice
import com.sanatanai.main.ui.common.ReadAloud
import com.sanatanai.main.ui.common.newPhotoUri
import com.sanatanai.main.ui.common.ThinkingDots
import com.sanatanai.main.ui.text
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: ChatViewModel,
    user: User,
    language: String,
    onOpenSettings: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }
    var draft by rememberSaveable { mutableStateOf("") }
    // An enhanced prompt that arrived after the draft had changed.
    var suggestion by rememberSaveable { mutableStateOf<String?>(null) }
    // Search belongs to one chat: opening another closes it.
    val search = remember(state.viewKey) { ChatSearchState() }
    SideEffect { search.update(state.messages) }
    BackHandler(enabled = search.open) { search.close() }

    state.notice?.let { notice ->
        LaunchedEffect(notice) {
            snackbar.showSnackbar(notice.text(strings))
            vm.noticeShown()
        }
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) {
            draft = if (draft.isBlank()) spoken else draft.trimEnd() + " " + spoken
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addAttachments(uris)
    }

    // "*/*": Android has no type of its own for a .sanatan file, and the server checks the content.
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importChat(uri)
    }
    // Not "application/zip": the file picker would add ".zip" to the name.
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
        vm::saveExport,
    )

    // A message that could not be sent comes back, ahead of anything typed since.
    state.returnedText?.let { text ->
        LaunchedEffect(text) {
            draft = if (draft.isBlank()) text else "$text $draft"
            vm.textReturned()
        }
    }

    state.exportName?.let { name ->
        LaunchedEffect(name) {
            try {
                exportPicker.launch(name)
            } catch (e: ActivityNotFoundException) {
                vm.saveExport(null)
                vm.showNotice(Notice.ExportFailed)
            }
            vm.exportPickerOpened()
        }
    }

    val reader = remember { ReadAloud(context) { vm.showNotice(Notice.ReadAloudUnavailable) } }
    DisposableEffect(reader) { onDispose { reader.release() } }
    DisposableEffect(state.viewKey) { onDispose { reader.stop() } }

    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photo
        if (taken && uri != null) vm.addAttachments(listOf(Uri.parse(uri)))
        photo = null
    }

    fun takePhoto() {
        try {
            val uri = newPhotoUri(context)
            photo = uri.toString()
            camera.launch(uri)
        } catch (e: ActivityNotFoundException) {
            vm.showNotice(Notice.CameraUnavailable)
        }
    }

    fun startVoice() {
        reader.stop() // or the microphone would hear it
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (language == "hi") "hi-IN" else "en-IN")
        try {
            speech.launch(intent)
        } catch (e: ActivityNotFoundException) {
            vm.showNotice(Notice.VoiceUnavailable)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatDrawer(
                chats = state.chats,
                currentId = state.currentId,
                user = user,
                onNewChat = {
                    vm.newChat()
                    scope.launch { drawerState.close() }
                },
                onOpenChat = {
                    vm.openChat(it)
                    scope.launch { drawerState.close() }
                },
                onRename = vm::renameChat,
                onDelete = vm::deleteChat,
                onExport = {
                    vm.exportChat(it)
                    scope.launch { drawerState.close() }
                },
                onImport = {
                    scope.launch { drawerState.close() }
                    try {
                        importPicker.launch(arrayOf("*/*"))
                    } catch (e: ActivityNotFoundException) {
                        vm.showNotice(Notice.ImportFailed)
                    }
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
            )
        },
    ) {
        Scaffold(
            topBar = {
                if (search.open) SearchTopBar(search) else TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                    ),
                    title = {
                        Text(
                            state.currentTitle?.takeIf { it.isNotBlank() } ?: strings.untitledChat,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = strings.menu)
                        }
                    },
                    actions = {
                        if (state.messages.isNotEmpty()) {
                            IconButton(onClick = { search.open = true }) {
                                Icon(Icons.Filled.Search, contentDescription = strings.searchChat)
                            }
                        }
                        IconButton(onClick = vm::newChat, enabled = !state.offline) {
                            Icon(Icons.Filled.Add, contentDescription = strings.newChat)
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
                    .consumeWindowInsets(padding)
                    .imePadding(),
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.loading -> CenteredSpinner()
                        state.loadError != null -> LoadFailed(state.loadError!!.text(strings), onRetry = vm::loadChats)
                        state.loadingMessages -> CenteredSpinner()
                        state.unavailable -> LoadFailed(
                            if (state.offline) strings.chatNotSaved else strings.chatUpdateFailed,
                            onRetry = vm::retryUpdate,
                        )
                        state.messages.isEmpty() -> EmptyChat(
                            name = user.name.trim().substringBefore(' ').ifBlank { strings.guestName },
                            onPrompt = vm::sendSuggestion,
                        )
                        // Keyed by chat, so each one opens at its newest message.
                        else -> key(state.viewKey) {
                            MessageList(
                                state.messages,
                                search.target,
                                reading = reader.speaking,
                                onRead = { reader.toggle(it.key, it.text) },
                                onChatButton = vm::sendSuggestion,
                                onRetry = vm::retry,
                            )
                        }
                    }
                }
                if (!state.loading && state.loadError == null) {
                    if (state.offline) {
                        OfflineStatus(onRetry = vm::retryUpdate)
                    } else if (state.sync != ChatSync.UpToDate && !state.loadingMessages && !state.unavailable) {
                        SyncStatus(failed = state.sync == ChatSync.Failed, onRetry = vm::retryUpdate)
                    }
                    suggestion?.let { better ->
                        PromptSuggestion(
                            better,
                            onUse = {
                                draft = better
                                suggestion = null
                            },
                            onDismiss = { suggestion = null },
                        )
                    }
                    Composer(
                        draft = draft,
                        onDraft = { draft = it },
                        sending = state.sending,
                        locked = state.offline || state.sync != ChatSync.UpToDate,
                        enhancing = state.enhancing,
                        deepThink = state.deepThink,
                        pending = state.pending,
                        onSend = {
                            if (vm.send(draft)) {
                                draft = ""
                                suggestion = null
                            }
                        },
                        onStop = vm::stop,
                        // Some providers list a .json file as plain binary; AttachmentReader checks what was picked.
                        onAttach = {
                            picker.launch(
                                arrayOf("image/*", "application/pdf", "text/*", "application/json", "application/octet-stream"),
                            )
                        },
                        onCamera = ::takePhoto,
                        onVoice = ::startVoice,
                        onEnhance = {
                            val original = draft
                            suggestion = null
                            // Typing done while waiting is kept: the result is then only offered.
                            vm.enhance(original) { if (draft == original) draft = it else suggestion = it }
                        },
                        onDeepThink = vm::setDeepThink,
                        onRemoveAttachment = vm::removeAttachment,
                    )
                }
            }
        }
    }
}

/** Why sending is paused: the stored chat is still being updated, or the update failed. */
@Composable
private fun SyncStatus(failed: Boolean, onRetry: () -> Unit) {
    val strings = LocalStrings.current
    Column(Modifier.fillMaxWidth()) {
        if (!failed) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (failed) strings.chatUpdateFailed else strings.chatUpdating,
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (failed) TextButton(onClick = onRetry) { Text(strings.retry) }
        }
    }
}

@Composable
private fun PromptSuggestion(text: String, onUse: () -> Unit, onDismiss: () -> Unit) {
    val strings = LocalStrings.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Text(
            strings.promptSuggestion,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(strings.dismiss) }
            TextButton(onClick = onUse) { Text(strings.useSuggestion) }
        }
    }
}

@Composable
private fun OfflineStatus(onRetry: () -> Unit) {
    val strings = LocalStrings.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            strings.offlineReadOnly,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text(strings.retry) }
    }
}

@Composable
private fun CenteredSpinner() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ThinkingDots() }
}

@Composable
private fun LoadFailed(message: String, onRetry: () -> Unit) {
    val strings = LocalStrings.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onRetry) { Text(strings.retry) }
    }
}
