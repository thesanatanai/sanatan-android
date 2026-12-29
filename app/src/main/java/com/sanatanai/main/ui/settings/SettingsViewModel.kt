package com.sanatanai.main.ui.settings

import android.content.Context
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sanatanai.main.BuildConfig
import com.sanatanai.main.core.SaveQueue
import com.sanatanai.main.data.ApiException
import com.sanatanai.main.data.ChatStore
import com.sanatanai.main.data.ConfirmAction
import com.sanatanai.main.data.Prefs
import com.sanatanai.main.data.Proof
import com.sanatanai.main.data.SanatanApi
import com.sanatanai.main.data.SessionManager
import com.sanatanai.main.data.SessionState
import com.sanatanai.main.data.User
import com.sanatanai.main.ui.Notice
import com.sanatanai.main.ui.signin.requestGoogleIdToken
import com.sanatanai.main.ui.toNotice
import com.sanatanai.main.ui.toVerificationNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Verification(
    val action: ConfirmAction,
    val email: String,
    val otp: String = "",
    /** True once a code was asked for and may be on its way. */
    val codeSent: Boolean = false,
    val sending: Boolean = false,
    val error: Notice? = null,
)

data class SettingsUiState(
    /** Null until loaded. */
    val memories: List<String>? = null,
    val signingOut: Boolean = false,
    /** Not null while the person is asked to prove who they are. */
    val verification: Verification? = null,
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

    /** Verifying with Google only appears when a web client ID was configured at build time. */
    val googleEnabled: Boolean = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    private var memoriesJob: Job? = null
    /** Memories being deleted, so that a fetch does not show them again. */
    private val deleting = HashSet<String>()
    private val profile = SaveQueue<String>()
    private val userId: String get() = (session.state.value as? SessionState.SignedIn)?.user?.id.orEmpty()

    init {
        // Forget the previous person's data as soon as they sign out.
        viewModelScope.launch {
            session.state.collect {
                if (it is SessionState.SignedOut) {
                    memoriesJob?.cancel()
                    deleting.clear()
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
            if (stored != null) _state.update { it.copy(memories = stored - deleting) }
            try {
                val memories = api.memories()
                _state.update { it.copy(memories = memories - deleting) }
                store.saveMemories(owner, memories)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(memories = it.memories ?: emptyList(), notice = e.toNotice()) }
            }
        }
    }

    private val user: User? get() = (session.state.value as? SessionState.SignedIn)?.user

    private fun editUser(change: (User) -> User) {
        user?.let { session.updateUser(change(it)) }
    }

    /** The new name shows at once, and the old one comes back if the server could not save it. */
    fun saveName(name: String) {
        val clean = name.trim()
        val old = user?.name ?: return
        if (clean.isEmpty() || clean == old) return
        editUser { it.copy(name = clean) }
        _state.update { it.copy(notice = Notice.Saved) }
        viewModelScope.launch {
            try {
                profile.save("name", from = old, to = clean, revert = { saved -> editUser { it.copy(name = saved) } }) {
                    api.updateMe(name = it)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
        }
    }

    /** The language switches at once, and switches back if it could not be saved on the account. */
    fun setLanguage(language: String) {
        val old = prefs.language.value
        if (language == old) return
        prefs.setLanguage(language)
        editUser { it.copy(locale = language) }
        viewModelScope.launch {
            try {
                profile.save(
                    "locale",
                    from = old,
                    to = language,
                    revert = { saved ->
                        prefs.setLanguage(saved)
                        editUser { it.copy(locale = saved) }
                    },
                ) { api.updateMe(locale = it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.toNotice()) }
            }
        }
    }

    /** The memory leaves the list at once, and returns to its place if the server could not delete it. */
    fun deleteMemory(memory: String) {
        val index = _state.value.memories?.indexOf(memory) ?: -1
        if (index < 0 || !deleting.add(memory)) return
        val owner = userId
        _state.update { s -> s.copy(memories = s.memories?.minus(memory)) }
        viewModelScope.launch {
            try {
                api.deleteMemory(memory)
                if (owner != userId) return@launch
                _state.update { it.copy(notice = Notice.MemoryDeleted) }
                _state.value.memories?.let { store.saveMemories(owner, it) }
                // A fetch still running may predate the deletion, so start it again.
                if (memoriesJob?.isActive == true) loadMemories()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (owner != userId) return@launch
                _state.update { s ->
                    val memories = s.memories?.let { list ->
                        if (memory in list) list else list.toMutableList().apply { add(index.coerceAtMost(size), memory) }
                    }
                    s.copy(memories = memories, notice = e.toNotice())
                }
            } finally {
                deleting.remove(memory)
            }
        }
    }

    fun signOut() {
        if (_state.value.signingOut) return
        _state.update { it.copy(signingOut = true) }
        viewModelScope.launch {
            session.signOut()
            _state.update { it.copy(signingOut = false) }
        }
    }

    /**
     * Asks the person to prove who they are. Nothing happens to the account until they do.
     * Without Google there is only one way, so the code is emailed at once.
     */
    fun startVerification(action: ConfirmAction) {
        val email = user?.email ?: return
        if (_state.value.signingOut) return
        _state.update { it.copy(verification = Verification(action, email)) }
        if (!googleEnabled) sendCode()
    }

    fun sendCode() {
        val current = _state.value.verification ?: return
        if (current.sending) return
        editVerification { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            try {
                api.requestConfirmCode(current.action)
                editVerification { it.copy(sending = false, codeSent = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A 429 says an earlier code is still on its way (or that the email is locked).
                val waiting = e is ApiException && e.status == 429
                editVerification {
                    it.copy(sending = false, codeSent = it.codeSent || waiting, error = e.toVerificationNotice())
                }
            }
        }
    }

    fun onOtp(value: String) = editVerification { it.copy(otp = value.filter(Char::isDigit).take(6), error = null) }

    fun cancelVerification() {
        if (!_state.value.signingOut) _state.update { it.copy(verification = null) }
    }

    fun verify() {
        val current = _state.value.verification ?: return
        if (current.otp.length != 6) return
        confirm(current.action) { Proof.Code(current.otp) }
    }

    /** [activityContext] must be an Activity: Google shows its account picker on top of it. */
    fun verifyWithGoogle(activityContext: Context) {
        val current = _state.value.verification ?: return
        if (!googleEnabled) return
        confirm(current.action) {
            val nonce = api.confirmNonce(current.action)
            Proof.Google(requestGoogleIdToken(activityContext, BuildConfig.GOOGLE_WEB_CLIENT_ID, nonce))
        }
    }

    private fun confirm(action: ConfirmAction, prove: suspend () -> Proof) {
        if (_state.value.signingOut) return
        _state.update { it.copy(signingOut = true) }
        editVerification { it.copy(error = null) }
        viewModelScope.launch {
            try {
                val proof = prove()
                when (action) {
                    ConfirmAction.SignOutEverywhere -> session.signOutEverywhere(proof)
                    ConfirmAction.DeleteAccount -> {
                        api.deleteAccount(proof)
                        session.forget()
                    }
                }
                _state.update { it.copy(signingOut = false, verification = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                _state.update { it.copy(signingOut = false) } // the person closed the picker
            } catch (e: GetCredentialException) {
                verificationFailed(Notice.GoogleFailed)
            } catch (e: Exception) {
                verificationFailed(e.toVerificationNotice())
            }
        }
    }

    private fun verificationFailed(notice: Notice) {
        _state.update { it.copy(signingOut = false) }
        editVerification { it.copy(error = notice) }
    }

    private fun editVerification(change: (Verification) -> Verification) {
        _state.update { it.copy(verification = it.verification?.let(change)) }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }
}
