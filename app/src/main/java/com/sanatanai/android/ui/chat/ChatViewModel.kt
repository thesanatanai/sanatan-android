package com.sanatanai.android.ui.chat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sanatanai.android.core.StreamEvent
import com.sanatanai.android.data.Attachment
import com.sanatanai.android.data.AttachmentReader
import com.sanatanai.android.data.AttachmentResult
import com.sanatanai.android.data.ChatDetail
import com.sanatanai.android.data.ChatSummary
import com.sanatanai.android.data.MAX_ATTACHMENTS
import com.sanatanai.android.data.OutgoingMessage
import com.sanatanai.android.data.Prefs
import com.sanatanai.android.data.SanatanApi
import com.sanatanai.android.data.SessionManager
import com.sanatanai.android.data.SessionState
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

data class ChatUiState(
    /** The first load of the chat list. */
    val loading: Boolean = true,
    val loadError: Notice? = null,
    val chats: List<ChatSummary> = emptyList(),
    val currentId: String? = null,
    val messages: List<UiMessage> = emptyList(),
    val loadingMessages: Boolean = false,
    val sending: Boolean = false,
    val enhancing: Boolean = false,
    val deepThink: Boolean = false,
    val pending: List<Attachment> = emptyList(),
    val notice: Notice? = null,
) {
    val currentTitle: String? get() = chats.firstOrNull { it.id == currentId }?.title
}

class ChatViewModel(
    private val api: SanatanApi,
    private val session: SessionManager,
    private val prefs: Prefs,
    private val attachments: AttachmentReader,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState(deepThink = prefs.deepThink.value))
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var nextKey = 1L
    private var streamJob: Job? = null
    private var loadJob: Job? = null
    private var streamGeneration = 0
    private var loadedFor: String? = null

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
        _state.value = ChatUiState(deepThink = prefs.deepThink.value)
    }

    // --- chats -----------------------------------------------------------------------------

    fun loadChats() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, loadError = null) }
            try {
                val chats = api.chats()
                val first = chats.firstOrNull()
                val detail = first?.let { api.chat(it.id) }
                _state.update {
                    it.copy(
                        loading = false,
                        chats = chats,
                        currentId = first?.id,
                        messages = detail?.toUi().orEmpty(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val notice = e.toNotice().let { if (it == Notice.Generic) Notice.LoadChats else it }
                _state.update { it.copy(loading = false, loadError = notice) }
            }
        }
    }

    fun openChat(id: String) {
        val current = _state.value
        if (id == current.currentId && !current.loadingMessages) return
        streamJob?.cancel()
        loadJob?.cancel()
        _state.update {
            it.copy(currentId = id, messages = emptyList(), loadingMessages = true, sending = false, pending = emptyList())
        }
        loadJob = viewModelScope.launch {
            try {
                val detail = api.chat(id)
                _state.update { if (it.currentId == id) it.copy(messages = detail.toUi(), loadingMessages = false) else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { if (it.currentId == id) it.copy(loadingMessages = false, notice = e.toNotice()) else it }
            }
        }
    }

    fun newChat() {
        val s = _state.value
        if (s.currentId != null && s.messages.isEmpty()) return // already looking at an empty chat
        streamJob?.cancel()
        loadJob?.cancel()
        viewModelScope.launch {
            try {
                val id = api.createChat()
                val chats = api.chats()
                _state.update {
                    it.copy(
                        chats = chats,
                        currentId = id,
                        messages = emptyList(),
                        loadingMessages = false,
                        sending = false,
                        pending = emptyList(),
                    )
                }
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
                val chats = api.chats() // the server always keeps at least one chat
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

    private suspend fun refreshChats() {
        try {
            val chats = api.chats()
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
        streamJob = viewModelScope.launch {
            try {
                api.streamReply(chatId, OutgoingMessage(clean, files), thinking).collect { event ->
                    when (event) {
                        is StreamEvent.Text -> updateMessage(modelMessage.key) { it.copy(text = it.text + event.text) }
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
                showNotice(if (e is com.sanatanai.android.data.NetworkException) Notice.Offline else Notice.EnhanceFailed)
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

    private fun ChatDetail.toUi(): List<UiMessage> = messages.map { m ->
        UiMessage(
            key = nextKey++,
            role = if (m.role == "model") Role.Model else Role.User,
            text = m.text,
            attachments = m.attachmentTypes.map { UiAttachment(it.ifBlank { "file" }) },
        )
    }
}
