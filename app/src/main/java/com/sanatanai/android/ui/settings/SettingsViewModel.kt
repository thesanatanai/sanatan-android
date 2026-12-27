package com.sanatanai.android.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sanatanai.android.data.ChatStore
import com.sanatanai.android.data.Prefs
import com.sanatanai.android.data.SanatanApi
import com.sanatanai.android.data.SessionManager
import com.sanatanai.android.data.SessionState
import com.sanatanai.android.ui.Notice
import com.sanatanai.android.ui.toNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    /** Null until loaded. */
    val memories: List<String>? = null,
    val savingName: Boolean = false,
    val signingOut: Boolean = false,
    val notice: Notice? = null,
)

class SettingsViewModel(
    private val api: SanatanApi,
    private val session: SessionManager,
    private val prefs: Prefs,
    private val store: ChatStore,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private var memoriesJob: Job? = null
    private val userId: String get() = (session.state.value as? SessionState.SignedIn)?.user?.id.orEmpty()

    init {
        // Forget the previous person's data as soon as they sign out.
        viewModelScope.launch {
            session.state.collect {
                if (it is SessionState.SignedOut) {
                    memoriesJob?.cancel()
                    _state.value = SettingsUiState()
                }
            }
        }
    }

    /** Shows the stored memories at once, then updates them from the server. */
    fun loadMemories() {
        memoriesJob?.cancel()
        memoriesJob = viewModelScope.launch {
            val owner = userId
            val stored = store.memories(owner)
            if (stored != null) _state.update { it.copy(memories = stored) }
            try {
                val memories = api.memories()
                _state.update { it.copy(memories = memories) }
                store.saveMemories(owner, memories)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(memories = it.memories ?: emptyList(), notice = e.toNotice()) }
            }
        }
    }

    fun saveName(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || _state.value.savingName) return
        viewModelScope.launch {
            _state.update { it.copy(savingName = true) }
            try {
                session.updateUser(api.updateMe(name = clean))
                _state.update { it.copy(savingName = false, notice = Notice.Saved) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(savingName = false, notice = e.toNotice()) }
            }
        }
    }

    /** The language switches at once on the device and is then saved on the account. */
    fun setLanguage(language: String) {
        prefs.setLanguage(language)
        viewModelScope.launch {
            try {
                session.updateUser(api.updateMe(locale = language))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The device keeps the choice even if saving it on the account fails.
            }
        }
    }

    fun deleteMemory(memory: String) {
        viewModelScope.launch {
            try {
                api.deleteMemory(memory)
                _state.update { s -> s.copy(memories = s.memories?.filterNot { it == memory }, notice = Notice.MemoryDeleted) }
                _state.value.memories?.let { store.saveMemories(userId, it) }
                // A fetch still running may predate the deletion, so start it again.
                if (memoriesJob?.isActive == true) loadMemories()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
        }
    }

    fun signOut(everywhere: Boolean) {
        if (_state.value.signingOut) return
        _state.update { it.copy(signingOut = true) }
        viewModelScope.launch {
            session.signOut(everywhere)
            _state.update { it.copy(signingOut = false) }
        }
    }

    fun deleteAccount() {
        if (_state.value.signingOut) return
        _state.update { it.copy(signingOut = true) }
        viewModelScope.launch {
            try {
                api.deleteAccount()
                session.forget()
                _state.update { it.copy(signingOut = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(signingOut = false, notice = e.toNotice()) }
            }
        }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }
}
