package com.sanatanai.android.ui.chat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sanatanai.android.core.StreamEvent
import com.sanatanai.android.core.chatFileName
import com.sanatanai.android.data.Attachment
import com.sanatanai.android.data.AttachmentReader
import com.sanatanai.android.data.ApiException
import com.sanatanai.android.data.AttachmentResult
import com.sanatanai.android.data.ChatFiles
import com.sanatanai.android.data.ChatStore
import com.sanatanai.android.data.ChatSummary
import com.sanatanai.android.data.MAX_ATTACHMENTS
import com.sanatanai.android.data.NetworkException
import com.sanatanai.android.data.OutgoingMessage
import com.sanatanai.android.data.Prefs
import com.sanatanai.android.data.SanatanApi
import com.sanatanai.android.data.SessionManager
import com.sanatanai.android.data.SessionState
import com.sanatanai.android.data.StoredMessage
import com.sanatanai.android.data.Thinking
import com.sanatanai.android.ui.Notice
import com.sanatanai.android.ui.toNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Role { User, Model }

/** A file shown on a message. Saved messages only know the type, new ones also know the name. */
data class UiAttachment(val label: String)

data class UiMessage(
    /** Stable id for the list; not the server's. */
    val key: Long,
    val role: Role,
    val text: String,
    val attachments: List<UiAttachment> = emptyList(),
    val streaming: Boolean = false,
    val error: Notice? = null,
)

/** Whether the open chat is confirmed to match the server. Sending is only allowed when it is. */
enum class ChatSync { UpToDate, Updating, Failed }

data class ChatUiState(
    /** The first load of the chat list. */
    val loading: Boolean = true,
    val loadError: Notice? = null,
    val chats: List<ChatSummary> = emptyList(),
    val currentId: String? = null,
    val messages: List<UiMessage> = emptyList(),
    /** Opening a chat and there is nothing to show yet. */
    val loadingMessages: Boolean = false,
    val sync: ChatSync = ChatSync.UpToDate,
    /** The update failed and there is no stored copy to show instead. */
    val unavailable: Boolean = false,
    val sending: Boolean = false,
    val enhancing: Boolean = false,
    val deepThink: Boolean = false,
    val pending: List<Attachment> = emptyList(),
    /** An exported chat is ready: the screen asks where to save it, under this name. */
    val exportName: String? = null,
    val notice: Notice? = null,
) {
    val currentTitle: String? get() = chats.firstOrNull { it.id == currentId }?.title
}

class ChatViewModel(
    private val api: SanatanApi,
    private val session: SessionManager,
    private val prefs: Prefs,
    private val attachments: AttachmentReader,
    private val store: ChatStore,
    private val files: ChatFiles,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState(deepThink = prefs.deepThink.value))
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var nextKey = 1L
    private var streamJob: Job? = null
    private var loadJob: Job? = null
    private var streamGeneration = 0
    private var loadedFor: String? = null
    /** A link's chat that is still waiting for the chat list. */
    private var linkedChat: String? = null
    /** The exported chat waiting for a place to be saved in. */
    private var exported: ByteArray? = null
    private var transferJob: Job? = null
    private val userId: String get() = loadedFor.orEmpty()

    init {
        // The screen follows the session: load when somebody signs in, forget everything on sign-out.
        viewModelScope.launch {
            session.state.collect { s ->
                when (s) {
                    is SessionState.SignedIn -> if (loadedFor != s.user.id) {
                        loadedFor = s.user.id
                        reset()
                        loadChats()
                    }
                    SessionState.SignedOut -> {
                        loadedFor = null
                        reset()
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun reset() {
        streamJob?.cancel()
        loadJob?.cancel()
        transferJob?.cancel()
        linkedChat = null
        exported = null
        _state.value = ChatUiState(deepThink = prefs.deepThink.value)
    }

    // --- chats -----------------------------------------------------------------------------

    fun loadChats() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, loadError = null) }
            try {
                // The first chat always comes from the server; the stored copy is only used when opening a chat.
                val chats = fetchChats()
                // A link may ask for a chat other than the newest one.
                val first = chats.firstOrNull { it.id == linkedChat } ?: chats.firstOrNull()
                val detail = first?.let { api.chat(it.id) }
                _state.update {
                    it.copy(
                        loading = false,
                        chats = chats,
                        currentId = first?.id,
                        messages = detail?.messages?.toUi().orEmpty(),
                        loadingMessages = false,
                        sync = ChatSync.UpToDate,
                        unavailable = false,
                    )
                }
                // Still waiting when it is not in this list, or the link arrived while this chat was loading.
                val waiting = linkedChat
                linkedChat = null
                if (first != null && detail != null) store.saveMessages(userId, first.id, detail.messages)
                if (waiting != null && waiting != first?.id) openLinkedChat(waiting)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val notice = e.toNotice().let { if (it == Notice.Generic) Notice.LoadChats else it }
                _state.update { it.copy(loading = false, loadError = notice) }
            }
        }
    }

    /** Opens the chat a link names, as soon as the chat list is there to find it in. */
    fun openLinkedChat(id: String) {
        val s = _state.value
        if (s.loading || s.loadError != null) {
            linkedChat = id
            if (s.loadError != null) loadChats()
            return
        }
        if (s.chats.any { it.id == id }) {
            openChat(id)
            return
        }
        viewModelScope.launch {
            try {
                val chats = fetchChats() // it may have just been started on the website
                _state.update { it.copy(chats = chats) }
                if (chats.any { it.id == id }) openChat(id) else showNotice(Notice.ChatNotFound)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
        }
    }

    /** Shows the stored copy at once, then updates it from the server. Sending waits for that update. */
    fun openChat(id: String) {
        if (id == _state.value.currentId) {
            retryUpdate() // tapping the open chat again only matters when its update failed
            return
        }
        streamJob?.cancel()
        loadJob?.cancel()
        _state.update {
            it.copy(
                currentId = id,
                messages = emptyList(),
                loadingMessages = true,
                sync = ChatSync.Updating,
                unavailable = false,
                sending = false,
                pending = emptyList(),
            )
        }
        loadJob = viewModelScope.launch {
            val stored = store.messages(userId, id)
            if (stored != null) {
                _state.update { if (it.currentId == id) it.copy(messages = stored.toUi(), loadingMessages = false) else it }
            }
            updateFromServer(id)
        }
    }

    fun retryUpdate() {
        val s = _state.value
        val id = s.currentId ?: return
        if (s.sync != ChatSync.Failed) return
        _state.update { it.copy(sync = ChatSync.Updating, loadingMessages = it.unavailable, unavailable = false) }
        loadJob = viewModelScope.launch { updateFromServer(id) }
    }

    private suspend fun updateFromServer(id: String) {
        try {
            val detail = api.chat(id)
            _state.update {
                if (it.currentId != id) return@update it
                it.copy(
                    messages = detail.messages.toUi(shown = it.messages),
                    loadingMessages = false,
                    sync = ChatSync.UpToDate,
                )
            }
            store.saveMessages(userId, id, detail.messages)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val gone = e is ApiException && e.status == 404
            if (gone) store.deleteChat(userId, id)
            _state.update {
                if (it.currentId != id) return@update it
                it.copy(
                    messages = if (gone) emptyList() else it.messages,
                    unavailable = gone || it.loadingMessages,
                    loadingMessages = false,
                    sync = ChatSync.Failed,
                    notice = e.toNotice(),
                )
            }
            if (gone) refreshChats()
        }
    }

    fun newChat() {
        val s = _state.value
        // Already looking at an empty chat, and the server has confirmed it is empty.
        if (s.currentId != null && s.messages.isEmpty() && s.sync == ChatSync.UpToDate) return
        streamJob?.cancel()
        viewModelScope.launch {
            try {
                val id = api.createChat()
                val chats = fetchChats()
                loadJob?.cancel() // only now: if creating fails, the open chat carries on updating
                _state.update {
                    it.copy(
                        loading = false,
                        loadError = null,
                        chats = chats,
                        currentId = id,
                        messages = emptyList(),
                        loadingMessages = false,
                        sync = ChatSync.UpToDate,
                        unavailable = false,
                        sending = false,
                        pending = emptyList(),
                    )
                }
                store.saveMessages(userId, id, emptyList())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
        }
    }

    fun deleteChat(id: String) {
        viewModelScope.launch {
            try {
                api.deleteChat(id)
                store.deleteChat(userId, id)
                val chats = fetchChats() // the server always keeps at least one chat
                val wasCurrent = id == _state.value.currentId
                _state.update { it.copy(chats = chats) }
                if (wasCurrent) chats.firstOrNull()?.let { openChat(it.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
        }
    }

    fun renameChat(id: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            try {
                api.renameChat(id, clean)
                _state.update { s -> s.copy(chats = s.chats.map { if (it.id == id) it.copy(title = clean) else it }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
        }
    }

    // --- export and import -------------------------------------------------------------------

    /** Fetches the chat first, so the person is only asked for a place when there is something to save. */
    fun exportChat(id: String) {
        if (transferJob?.isActive == true) return
        val title = _state.value.chats.firstOrNull { it.id == id }?.title.orEmpty()
        transferJob = viewModelScope.launch {
            try {
                exported = api.exportChat(id)
                _state.update { it.copy(exportName = chatFileName(title)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val empty = e is ApiException && e.code == "empty_chat"
                showNotice(if (empty) Notice.NothingToExport else e.toNotice())
            }
        }
    }

    fun exportPickerOpened() {
        _state.update { it.copy(exportName = null) }
    }

    /** [uri] is where the person chose to save, or null when they backed out. */
    fun saveExport(uri: Uri?) {
        val content = exported
        exported = null
        if (uri == null) return
        viewModelScope.launch {
            try {
                // Null when the app was closed behind the picker: there is nothing to write any more.
                files.write(uri, checkNotNull(content))
                showNotice(Notice.ChatExported)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                files.discard(uri)
                showNotice(Notice.ExportFailed)
            }
        }
    }

    /** Adds the chat in the file as a new chat and opens it. */
    fun importChat(uri: Uri) {
        if (transferJob?.isActive == true) return
        transferJob = viewModelScope.launch {
            try {
                val file = files.read(uri) ?: return@launch showNotice(Notice.ChatFileTooLarge)
                val id = api.importChat(file)
                showNotice(Notice.ChatImported)
                refreshChats()
                openLinkedChat(id) // copes with the list still loading
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showNotice(
                    when {
                        e is ApiException && e.status == 400 -> Notice.InvalidChatFile
                        e is ApiException && e.status == 413 -> Notice.ChatFileTooLarge
                        e is ApiException || e is NetworkException -> e.toNotice()
                        else -> Notice.ImportFailed // the file could not be read
                    },
                )
            }
        }
    }

    /** The chat list from the server. Stored chats that are no longer on it are dropped. */
    private suspend fun fetchChats(): List<ChatSummary> =
        api.chats().also { chats -> store.keepChats(userId, chats.map { it.id }) }

    private suspend fun refreshChats() {
        try {
            val chats = fetchChats()
            _state.update { it.copy(chats = chats) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The list is a convenience; a failure here is not worth interrupting the person.
        }
    }

    // --- sending ---------------------------------------------------------------------------

    /** Sends the message and streams the answer. Returns false when nothing was sent. */
    fun send(text: String): Boolean {
        val s = _state.value
        val chatId = s.currentId ?: return false
        if (s.sync != ChatSync.UpToDate) return false
        val clean = text.trim()
        if (s.sending || (clean.isEmpty() && s.pending.isEmpty())) return false

        val files = s.pending
        val isFirstMessage = s.messages.isEmpty()
        val userMessage = UiMessage(nextKey++, Role.User, clean, files.map { UiAttachment(it.name) })
        val modelMessage = UiMessage(nextKey++, Role.Model, "", streaming = true)
        val generation = ++streamGeneration
        _state.update {
            it.copy(messages = it.messages + userMessage + modelMessage, sending = true, pending = emptyList())
        }

        if (isFirstMessage && clean.isNotEmpty()) generateTitle(chatId, clean)

        val thinking = if (s.deepThink) Thinking.High else Thinking.Medium
        val owner = userId
        val reply = StringBuilder()
        streamJob = viewModelScope.launch {
            try {
                api.streamReply(chatId, OutgoingMessage(clean, files), thinking).collect { event ->
                    when (event) {
                        is StreamEvent.Text -> {
                            reply.append(event.text)
                            updateMessage(modelMessage.key) { it.copy(text = it.text + event.text) }
                        }
                        StreamEvent.Done -> Unit
                        is StreamEvent.Error -> updateMessage(modelMessage.key) {
                            it.copy(error = if (event.message.isBlank()) Notice.Generic else Notice.Server(event.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e // the person pressed Stop; the server keeps what was written
            } catch (e: Exception) {
                updateMessage(modelMessage.key) { it.copy(error = e.toNotice()) }
            } finally {
                withContext(NonCancellable) {
                    updateMessage(modelMessage.key) { it.copy(streaming = false) }
                    if (generation == streamGeneration) _state.update { it.copy(sending = false) }
                    // A reply means the server has the message, so the stored chat can take both.
                    if (reply.isNotEmpty()) {
                        val turn = listOf(
                            StoredMessage("user", clean, files.map { it.mimeType }),
                            StoredMessage("model", reply.toString(), emptyList()),
                        )
                        store.appendMessages(owner, chatId, turn)
                    }
                    refreshChats()
                }
            }
        }
        return true
    }

    fun stop() {
        streamJob?.cancel()
    }

    private fun updateMessage(key: Long, change: (UiMessage) -> UiMessage) {
        _state.update { s -> s.copy(messages = s.messages.map { if (it.key == key) change(it) else it }) }
    }

    /** Names a new chat from its first message. Runs on its own so Stop does not cancel it. */
    private fun generateTitle(chatId: String, firstMessage: String) {
        viewModelScope.launch {
            try {
                val title = api.titleFor(chatId, firstMessage.take(1000))
                if (title.isNotBlank()) {
                    _state.update { s -> s.copy(chats = s.chats.map { if (it.id == chatId) it.copy(title = title) else it }) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The default title stays.
            }
        }
    }

    // --- composer helpers --------------------------------------------------------------------

    fun setDeepThink(on: Boolean) {
        prefs.setDeepThink(on)
        _state.update { it.copy(deepThink = on) }
    }

    fun enhance(text: String, onResult: (String) -> Unit) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            showNotice(Notice.EnhanceEmpty)
            return
        }
        if (_state.value.enhancing) return
        viewModelScope.launch {
            _state.update { it.copy(enhancing = true) }
            try {
                val better = api.enhance(clean)
                if (better.isNotBlank()) onResult(better) else showNotice(Notice.EnhanceFailed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showNotice(if (e is NetworkException) Notice.Offline else Notice.EnhanceFailed)
            } finally {
                _state.update { it.copy(enhancing = false) }
            }
        }
    }

    fun addAttachments(uris: List<Uri>) {
        viewModelScope.launch {
            for (uri in uris) {
                if (_state.value.pending.size >= MAX_ATTACHMENTS) {
                    showNotice(Notice.FileLimit)
                    break
                }
                when (val result = attachments.read(uri)) {
                    is AttachmentResult.Ok -> _state.update { it.copy(pending = it.pending + result.attachment) }
                    AttachmentResult.TooLarge -> showNotice(Notice.FileLimit)
                    AttachmentResult.Unsupported -> showNotice(Notice.FileUnsupported)
                    AttachmentResult.Failed -> showNotice(Notice.Generic)
                }
            }
        }
    }

    fun removeAttachment(index: Int) {
        _state.update { s -> s.copy(pending = s.pending.filterIndexed { i, _ -> i != index }) }
    }

    fun showNotice(notice: Notice) {
        _state.update { it.copy(notice = notice) }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }

    /** Messages already on screen keep their keys, so an update does not redraw them all. */
    private fun List<StoredMessage>.toUi(shown: List<UiMessage> = emptyList()): List<UiMessage> = mapIndexed { index, m ->
        val role = if (m.role == "model") Role.Model else Role.User
        UiMessage(
            key = shown.getOrNull(index)?.takeIf { it.role == role }?.key ?: nextKey++,
            role = role,
            text = m.text,
            attachments = m.attachmentTypes.map { UiAttachment(it.ifBlank { "file" }) },
        )
    }
}
