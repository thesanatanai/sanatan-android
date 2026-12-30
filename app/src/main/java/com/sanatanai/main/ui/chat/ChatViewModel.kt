package com.sanatanai.main.ui.chat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sanatanai.main.core.SaveQueue
import com.sanatanai.main.core.StreamEvent
import com.sanatanai.main.core.chatFileName
import com.sanatanai.main.data.Attachment
import com.sanatanai.main.data.AttachmentReader
import com.sanatanai.main.data.ApiException
import com.sanatanai.main.data.AttachmentResult
import com.sanatanai.main.data.ChatFiles
import com.sanatanai.main.data.ChatStore
import com.sanatanai.main.data.ChatSummary
import com.sanatanai.main.data.MAX_ATTACHMENTS
import com.sanatanai.main.data.NetworkException
import com.sanatanai.main.data.OutgoingMessage
import com.sanatanai.main.data.Prefs
import com.sanatanai.main.data.SanatanApi
import com.sanatanai.main.data.SessionManager
import com.sanatanai.main.data.SessionState
import com.sanatanai.main.data.StoredMessage
import com.sanatanai.main.data.Thinking
import com.sanatanai.main.ui.Notice
import com.sanatanai.main.ui.toNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
    /** The message this reply failed to answer can be sent again. */
    val canRetry: Boolean = false,
)

/** A message on its way to the server, kept when it fails so that it can be sent again. */
private data class Turn(
    val chatId: String,
    val userKey: Long,
    val modelKey: Long,
    val text: String,
    val files: List<Attachment>,
    val thinking: Thinking,
)

/**
 * Whether these saved messages already end with [turn] and its answer. The server can finish and save
 * a reply that never reached the phone. [previousReply] is the answer before the turn: an identical
 * message that was sent earlier must not be taken for this one.
 */
private fun List<StoredMessage>.holds(turn: Turn, previousReply: String?): Boolean {
    val answer = lastOrNull()?.takeIf { it.role == "model" } ?: return false
    val question = getOrNull(lastIndex - 1)?.takeIf { it.role == "user" } ?: return false
    if (previousReply != null && answer.text.startsWith(previousReply)) return false
    // The server joins a message onto an unanswered one before it, so only the end has to match.
    return question.text.endsWith(turn.text) &&
        question.attachmentTypes.takeLast(turn.files.size) == turn.files.map { it.mimeType }
}

/** A new chat that is on screen but that the server has not made yet. */
fun isDraftChat(id: String) = id.startsWith(DRAFT_PREFIX)

private const val DRAFT_PREFIX = "draft-"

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
    /** No connection to the server: stored chats can be read, nothing can be changed. */
    val offline: Boolean = false,
    /** An exported chat is ready: the screen asks where to save it, under this name. */
    val exportName: String? = null,
    val notice: Notice? = null,
    /** A message that could not be sent, to be put back into the text box. */
    val returnedText: String? = null,
    /** The draft id a chat was opened under, so that getting its real id does not redraw it. */
    val keptKey: Pair<String, String>? = null,
) {
    /** Identifies the open chat for the screen. */
    val viewKey: String? get() = keptKey?.takeIf { it.first == currentId }?.second ?: currentId

    val currentTitle: String? get() = chats.firstOrNull { it.id == currentId }?.title
}

class ChatViewModel(
    private val api: SanatanApi,
    private val session: SessionManager,
    private val prefs: Prefs,
    private val attachments: AttachmentReader,
    private val store: ChatStore,
    private val files: ChatFiles,
    private val online: StateFlow<Boolean>,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState(deepThink = prefs.deepThink.value))
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var nextKey = 1L
    private var streamJob: Job? = null
    private var loadJob: Job? = null
    private var streamGeneration = 0
    private var failed: Turn? = null
    private var loadedFor: String? = null
    /** A link's chat that is still waiting for the chat list. */
    private var linkedChat: String? = null
    /** The exported chat waiting for a place to be saved in. */
    private var exported: ByteArray? = null
    private var transferJob: Job? = null
    private var reconnectJob: Job? = null
    private val userId: String get() = loadedFor.orEmpty()
    /** New chats shown before the server has made them: draft id to the real one. */
    private val drafts = HashMap<String, CompletableDeferred<String>>()
    /** Chats taken off the screen whose deletion is still running. */
    private val deleting = HashMap<String, ChatSummary>()
    private val titles = SaveQueue<String>()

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
        viewModelScope.launch {
            online.collect { connected ->
                if (loadedFor == null) return@collect
                if (!connected) _state.update { it.copy(offline = true) } else if (_state.value.offline) reconnect()
            }
        }
    }

    private fun sessionOffline() = (session.state.value as? SessionState.SignedIn)?.offline == true

    private fun isOffline() = !online.value || sessionOffline()

    /** Says why nothing can be changed, and returns true, while offline. */
    private fun refuseOffline(): Boolean {
        if (_state.value.offline) showNotice(Notice.Offline)
        return _state.value.offline
    }

    private fun reset() {
        streamJob?.cancel()
        loadJob?.cancel()
        transferJob?.cancel()
        reconnectJob?.cancel()
        linkedChat = null
        exported = null
        failed = null
        drafts.clear()
        deleting.clear()
        _state.value = ChatUiState(deepThink = prefs.deepThink.value)
    }

    // --- chats -----------------------------------------------------------------------------

    fun loadChats() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, loadError = null) }
            if (isOffline()) return@launch showStored()
            try {
                // While connected, the first chat always comes from the server.
                val chats = fetchChats()
                // A link may ask for a chat other than the newest one.
                val first = chats.firstOrNull { it.id == linkedChat } ?: chats.firstOrNull { !isDraftChat(it.id) }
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
                        offline = false,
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
                if (e is NetworkException && store.chats(userId).isNotEmpty()) return@launch showStored()
                val notice = e.toNotice().let { if (it == Notice.Generic) Notice.LoadChats else it }
                _state.update { it.copy(loading = false, loadError = notice) }
            }
        }
    }

    /** The stored copy, to read while the server cannot be reached. */
    private suspend fun showStored() {
        val chats = store.chats(userId)
        val first = chats.firstOrNull { it.id == linkedChat } ?: chats.firstOrNull()
        linkedChat = null
        val messages = first?.let { store.messages(userId, it.id) }
        _state.update {
            it.copy(
                loading = false,
                loadError = null,
                offline = true,
                chats = chats,
                currentId = first?.id,
                messages = messages?.toUi().orEmpty(),
                loadingMessages = false,
                sync = ChatSync.Failed,
                unavailable = first != null && messages == null,
                sending = false,
            )
        }
    }

    /** Leaves the offline view when the server answers again, keeping the open chat open. */
    private fun reconnect() {
        if (!online.value || loadedFor == null || reconnectJob?.isActive == true) return
        reconnectJob = viewModelScope.launch {
            session.reconnect()
            if (sessionOffline() || loadedFor == null) return@launch
            if (_state.value.currentId == null || _state.value.loadError != null) return@launch loadChats()
            try {
                val chats = fetchChats()
                _state.update { it.copy(chats = chats, offline = false) }
                val id = _state.value.currentId
                if (chats.any { it.id == id }) retryUpdate() else chats.firstOrNull()?.let { openChat(it.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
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
        if (isDraftChat(id)) {
            // Nothing to load: the server has not made it yet.
            _state.update {
                it.copy(currentId = id, messages = emptyList(), loadingMessages = false, sync = ChatSync.UpToDate, unavailable = false, sending = false, pending = emptyList())
            }
            return
        }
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
            if (!_state.value.offline) return@launch updateFromServer(id)
            _state.update {
                if (it.currentId != id) return@update it
                it.copy(loadingMessages = false, sync = ChatSync.Failed, unavailable = stored == null)
            }
        }
    }

    fun retryUpdate() {
        val s = _state.value
        if (s.offline) return reconnect()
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
                    unavailable = false,
                    offline = false,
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
        if (refuseOffline()) return
        val s = _state.value
        if (s.currentId != null && isDraftChat(s.currentId)) return // one is already on its way
        // Already looking at an empty chat, and the server has confirmed it is empty.
        if (s.currentId != null && s.messages.isEmpty() && s.sync == ChatSync.UpToDate) return
        streamJob?.cancel()
        startDraft { api.createChat() to emptyList() }
    }

    /**
     * Shows an empty chat at once, while the server makes (or picks) the real one. When that fails,
     * the chat that was open comes back.
     *
     * @param create Returns the real chat's id and messages
     */
    private fun startDraft(create: suspend () -> Pair<String, List<StoredMessage>>) {
        val before = _state.value
        val owner = userId
        val draft = "$DRAFT_PREFIX${nextKey++}"
        val real = CompletableDeferred<String>()
        drafts[draft] = real
        loadJob?.cancel()
        _state.update {
            it.copy(
                loading = false,
                loadError = null,
                chats = listOf(ChatSummary(draft, "New Chat", System.currentTimeMillis())) + it.chats,
                currentId = draft,
                messages = emptyList(),
                loadingMessages = false,
                sync = ChatSync.UpToDate,
                unavailable = false,
                sending = false,
                pending = emptyList(),
            )
        }
        viewModelScope.launch {
            try {
                val (id, messages) = create()
                if (owner != userId) return@launch
                drafts.remove(draft)
                _state.update { s ->
                    // The server hands back an empty chat it already has, which may be in the list.
                    val listed = s.chats.any { it.id == id }
                    val chats = if (listed) {
                        s.chats.filterNot { it.id == draft }
                    } else {
                        s.chats.map { if (it.id == draft) it.copy(id = id) else it }
                    }
                    if (s.currentId != draft) return@update s.copy(chats = chats)
                    s.copy(
                        chats = chats,
                        currentId = id,
                        keptKey = id to draft,
                        messages = s.messages.ifEmpty { messages.toUi() },
                    )
                }
                store.saveMessages(owner, id, messages) // before a waiting message is added to it
                real.complete(id)
                refreshChats()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (owner != userId) return@launch
                drafts.remove(draft)
                val stillOpen = _state.value.currentId == draft
                _state.update { s -> s.copy(chats = s.chats.filterNot { it.id == draft }, notice = e.toNotice()) }
                if (stillOpen && _state.value.chats.any { it.id == before.currentId }) restore(before)
                real.completeExceptionally(e) // last, so a waiting message is returned to the restored chat
            }
        }
    }

    /** Goes back to a chat as it was. One that was loading or being answered is loaded again. */
    private fun restore(before: ChatUiState) {
        val id = before.currentId ?: return
        loadJob?.cancel()
        if (before.sync == ChatSync.UpToDate && before.messages.none { it.streaming }) {
            _state.update {
                it.copy(
                    currentId = id,
                    keptKey = before.keptKey,
                    messages = before.messages,
                    loadingMessages = false,
                    sync = ChatSync.UpToDate,
                    unavailable = false,
                    sending = false,
                    pending = before.pending,
                )
            }
        } else {
            _state.update { it.copy(currentId = null) } // so that opening it is not taken for a retry
            openChat(id)
            _state.update { it.copy(pending = before.pending) }
        }
    }

    /** Takes the chat off the screen at once, and puts it back if the server could not delete it. */
    fun deleteChat(id: String) {
        if (refuseOffline() || id in deleting) return
        val before = _state.value
        val owner = userId
        val index = before.chats.indexOfFirst { it.id == id }
        val removed = before.chats.getOrNull(index) ?: return
        if (isDraftChat(id)) return // it has no menu until it exists
        val wasCurrent = id == before.currentId
        val done = CompletableDeferred<Unit>()
        deleting[id] = removed
        _state.update { s -> s.copy(chats = s.chats.filterNot { it.id == id }) }

        if (wasCurrent) {
            streamJob?.cancel()
            val next = _state.value.chats.firstOrNull { !isDraftChat(it.id) }
            if (next != null) {
                openChat(next.id)
            } else {
                // The server gives a user who has no chats left a new empty one.
                startDraft {
                    done.await()
                    val latest = api.chats().first()
                    latest.id to api.chat(latest.id).messages
                }
            }
        }
        val movedTo = _state.value.currentId

        viewModelScope.launch {
            try {
                titles.await(id) // a rename still on its way must not arrive afterwards
                try {
                    api.deleteChat(id)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e // already deleted elsewhere is as good as deleted
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (owner != userId) return@launch
                deleting.remove(id)
                _state.update { s ->
                    val chats = if (s.chats.any { it.id == id }) {
                        s.chats
                    } else {
                        s.chats.toMutableList().apply { add(index.coerceAtMost(size), removed) }
                    }
                    s.copy(chats = chats, notice = e.toNotice())
                }
                // Back to it, unless the person has gone somewhere else since.
                if (wasCurrent && _state.value.currentId == movedTo) restore(before)
                done.completeExceptionally(e)
                return@launch
            }
            if (owner != userId) return@launch
            deleting.remove(id)
            done.complete(Unit)
            store.deleteChat(owner, id)
            refreshChats()
        }
    }

    /** Gives a chat a new name at once, and takes it back if the server could not save it. */
    fun renameChat(id: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty() || isDraftChat(id) || refuseOffline()) return
        val old = _state.value.chats.firstOrNull { it.id == id }?.title ?: return
        if (clean == old) return
        val owner = userId
        setTitle(id, clean)
        viewModelScope.launch {
            try {
                titles.save(id, from = old, to = clean, revert = { setTitle(id, it) }) { api.renameChat(id, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
            if (owner == userId) storeChats()
        }
    }

    private fun setTitle(id: String, title: String) {
        _state.update { s -> s.copy(chats = s.chats.map { if (it.id == id) it.copy(title = title) else it }) }
    }

    /** Stores the list on screen. A chat stays in the copy until its deletion is confirmed. */
    private suspend fun storeChats() {
        store.saveChats(userId, _state.value.chats.filterNot { isDraftChat(it.id) } + deleting.values)
    }

    // --- export and import -------------------------------------------------------------------

    /** Fetches the chat first, so the person is only asked for a place when there is something to save. */
    fun exportChat(id: String) {
        if (transferJob?.isActive == true || refuseOffline()) return
        val title = _state.value.chats.firstOrNull { it.id == id }?.title.orEmpty()
        if (isDraftChat(id)) return showNotice(Notice.NothingToExport)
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
        if (transferJob?.isActive == true || refuseOffline()) return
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

    /**
     * The chat list from the server, which is also stored. Chats that are no longer on it are dropped.
     * What is returned has the changes still being saved applied, so that a refresh does not bring back
     * a chat being deleted, undo a rename or drop a chat being made.
     */
    private suspend fun fetchChats(): List<ChatSummary> {
        val chats = api.chats()
        store.saveChats(userId, chats)
        store.keepChats(userId, chats.map { it.id })
        return _state.value.chats.filter { it.id in drafts } +
            chats.filterNot { it.id in deleting }.map { chat ->
                titles.pending(chat.id)?.let { chat.copy(title = it) } ?: chat
            }
    }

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

    /** Sends what is in the composer and streams the answer. Returns false when nothing was sent. */
    fun send(text: String): Boolean = send(text, _state.value.pending)

    /** A tapped `<chat-btn>` or sample prompt sends only its own words. Picked files stay in the composer. */
    fun sendSuggestion(text: String) {
        send(text, emptyList())
    }

    private fun send(text: String, files: List<Attachment>): Boolean {
        val s = _state.value
        val chatId = s.currentId ?: return false
        if (s.offline || s.sync != ChatSync.UpToDate) return false
        val clean = text.trim()
        if (s.sending || (clean.isEmpty() && files.isEmpty())) return false

        val isFirstMessage = s.messages.isEmpty()
        val thinking = if (s.deepThink) Thinking.High else Thinking.Medium
        val turn = Turn(chatId, userKey = nextKey++, modelKey = nextKey++, clean, files, thinking)
        val userMessage = UiMessage(turn.userKey, Role.User, clean, files.map { UiAttachment(it.name) })
        val modelMessage = UiMessage(turn.modelKey, Role.Model, "", streaming = true)
        val generation = ++streamGeneration
        failed = null // only the latest message can be sent again
        _state.update {
            it.copy(
                messages = it.messages.map { m -> m.copy(canRetry = false) } + userMessage + modelMessage,
                sending = true,
                pending = it.pending - files.toSet(),
            )
        }

        if (isFirstMessage && clean.isNotEmpty()) generateTitle(chatId, clean)

        val draft = drafts[chatId]
        val owner = userId
        streamJob = viewModelScope.launch { deliver(turn, draft, generation, owner) }
        return true
    }

    /**
     * Sends the failed message again, with the files that are still in the composer. The chat is read
     * first: when the server saved an answer after all, that is shown and nothing is sent twice.
     */
    fun retry() {
        val turn = failed ?: return
        val s = _state.value
        if (s.currentId != turn.chatId || s.sending || s.sync != ChatSync.UpToDate || refuseOffline()) return
        val at = s.messages.indexOfFirst { it.key == turn.userKey }
        val reply = s.messages.firstOrNull { it.key == turn.modelKey }
        if (at < 0 || reply == null) return
        val previousReply = s.messages.take(at).lastOrNull { it.role == Role.Model && it.text.isNotBlank() }?.text
        val generation = ++streamGeneration
        val owner = userId
        failed = null
        updateMessage(turn.modelKey) { it.copy(text = "", streaming = true, error = null, canRetry = false) }
        _state.update { it.copy(sending = true) }

        /** Back to the failed reply, when nothing was sent. */
        fun giveUp(error: Notice?) {
            if (generation != streamGeneration) return
            failed = turn
            updateMessage(turn.modelKey) { reply.copy(error = error ?: reply.error) }
            _state.update { it.copy(sending = false) }
        }

        streamJob = viewModelScope.launch {
            val saved = try {
                api.chat(turn.chatId).messages
            } catch (e: CancellationException) {
                giveUp(null) // the person pressed Stop
                throw e
            } catch (e: Exception) {
                return@launch giveUp(e.toNotice())
            }
            if (generation != streamGeneration) return@launch

            if (saved.holds(turn, previousReply)) {
                _state.update {
                    it.copy(
                        messages = saved.toUi(shown = it.messages),
                        sending = false,
                        pending = it.pending - turn.files.toSet(),
                    )
                }
                store.saveMessages(owner, turn.chatId, saved)
                refreshChats()
                return@launch
            }

            // A file taken out of the composer since the failure is not sent.
            val files = turn.files.filter { it in _state.value.pending }
            if (turn.text.isEmpty() && files.isEmpty()) return@launch giveUp(null)
            val next = turn.copy(modelKey = nextKey++, files = files)
            _state.update {
                it.copy(
                    messages = it.messages.map { m ->
                        when (m.key) {
                            next.userKey -> m.copy(attachments = files.map { file -> UiAttachment(file.name) })
                            turn.modelKey -> UiMessage(next.modelKey, Role.Model, "", streaming = true)
                            else -> m
                        }
                    },
                    pending = it.pending - files.toSet(),
                )
            }
            // The first message may have failed to name the chat too.
            if (at == 0 && next.text.isNotEmpty() && _state.value.currentTitle == "New Chat") {
                generateTitle(next.chatId, next.text)
            }
            deliver(next, draft = null, generation, owner)
        }
    }

    /** Streams the answer to [turn] into its reply. [draft] is set while the chat is still being made. */
    private suspend fun deliver(turn: Turn, draft: CompletableDeferred<String>?, generation: Int, owner: String) {
        val reply = StringBuilder()
        var target = turn.chatId
        try {
            if (draft != null) {
                // The chat is still being made. If that fails, what was written goes back.
                target = try {
                    draft.await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update { it.copy(pending = turn.files, returnedText = turn.text.ifEmpty { null }) }
                    return
                }
            }
            api.streamReply(target, OutgoingMessage(turn.text, turn.files), turn.thinking).collect { event ->
                when (event) {
                    is StreamEvent.Text -> {
                        reply.append(event.text)
                        updateMessage(turn.modelKey) { it.copy(text = it.text + event.text) }
                    }
                    StreamEvent.Done -> Unit
                    is StreamEvent.Error -> {
                        updateMessage(turn.modelKey) {
                            it.copy(error = if (event.message.isBlank()) Notice.Generic else Notice.Server(event.message))
                        }
                        // "no_answer" comes after the server has saved the message: sending it again would double it.
                        if (event.code != "no_answer") offerRetry(turn.copy(chatId = target))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e // the person pressed Stop; the server keeps what was written
        } catch (e: Exception) {
            updateMessage(turn.modelKey) { it.copy(error = e.toNotice()) }
            offerRetry(turn.copy(chatId = target))
        } finally {
            withContext(NonCancellable) {
                updateMessage(turn.modelKey) { it.copy(streaming = false) }
                if (generation == streamGeneration) _state.update { it.copy(sending = false) }
                // A reply means the server has the message, so the stored chat can take both.
                if (reply.isNotEmpty()) {
                    val messages = listOf(
                        StoredMessage("user", turn.text, turn.files.map { it.mimeType }),
                        StoredMessage("model", reply.toString(), emptyList()),
                    )
                    store.appendMessages(owner, target, messages)
                }
                refreshChats()
            }
        }
    }

    /** Puts the files of a failed message back into the composer and offers to send it again. */
    private fun offerRetry(turn: Turn) {
        failed = turn
        _state.update { s ->
            s.copy(
                pending = (turn.files + (s.pending - turn.files.toSet())).take(MAX_ATTACHMENTS),
                messages = s.messages.map { if (it.key == turn.modelKey) it.copy(canRetry = true) else it },
            )
        }
    }

    fun stop() {
        streamJob?.cancel()
    }

    private fun updateMessage(key: Long, change: (UiMessage) -> UiMessage) {
        _state.update { s -> s.copy(messages = s.messages.map { if (it.key == key) change(it) else it }) }
    }

    /** Names a new chat from its first message. Runs on its own so Stop does not cancel it. */
    private fun generateTitle(chatId: String, firstMessage: String) {
        val draft = drafts[chatId]
        viewModelScope.launch {
            try {
                val id = draft?.await() ?: chatId
                val title = api.titleFor(id, firstMessage.take(1000))
                // A name the person gave meanwhile wins.
                if (title.isNotBlank() && titles.pending(id) == null) {
                    setTitle(id, title)
                    storeChats()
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

    fun textReturned() {
        _state.update { it.copy(returnedText = null) }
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
