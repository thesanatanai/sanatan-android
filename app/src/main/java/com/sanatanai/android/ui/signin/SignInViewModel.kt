package com.sanatanai.android.ui.signin

import android.content.Context
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sanatanai.android.BuildConfig
import com.sanatanai.android.data.Prefs
import com.sanatanai.android.data.SessionManager
import com.sanatanai.android.data.SessionState
import com.sanatanai.android.ui.Notice
import com.sanatanai.android.ui.toNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SignInStep { Email, Otp }

data class SignInUiState(
    val step: SignInStep = SignInStep.Email,
    val email: String = "",
    val otp: String = "",
    val loading: Boolean = false,
    val error: Notice? = null,
    /** Seconds until another code may be requested. */
    val cooldown: Int = 0,
)

class SignInViewModel(
    private val session: SessionManager,
    private val prefs: Prefs,
) : ViewModel() {

    private val _state = MutableStateFlow(SignInUiState())
    val state: StateFlow<SignInUiState> = _state.asStateFlow()

    /** Google sign-in only appears when a web client ID was configured at build time. */
    val googleEnabled: Boolean = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    private var timer: Job? = null

    init {
        // Start from a clean form the next time the screen is shown (after signing out).
        viewModelScope.launch {
            session.state.collect {
                if (it is SessionState.SignedIn) {
                    timer?.cancel()
                    _state.value = SignInUiState()
                }
            }
        }
    }

    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null) }

    fun onOtp(value: String) = _state.update { it.copy(otp = value.filter(Char::isDigit).take(6), error = null) }

    fun requestOtp() {
        val s = _state.value
        val email = s.email.trim()
        if (!EMAIL.matches(email)) {
            _state.update { it.copy(error = Notice.InvalidEmail) }
            return
        }
        if (s.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val wait = session.requestOtp(email)
                _state.update { it.copy(step = SignInStep.Otp, email = email, otp = "", loading = false, cooldown = wait) }
                startTimer()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toNotice()) }
            }
        }
    }

    fun verify() {
        val s = _state.value
        if (s.otp.length != 6) {
            _state.update { it.copy(error = Notice.InvalidOtp) }
            return
        }
        if (s.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                session.verifyOtp(s.email, s.otp, prefs.language.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toNotice()) }
            }
        }
    }

    fun useAnotherEmail() {
        timer?.cancel()
        _state.update { it.copy(step = SignInStep.Email, otp = "", error = null, cooldown = 0) }
    }

    /** [activityContext] must be an Activity: Google shows its account picker on top of it. */
    fun signInWithGoogle(activityContext: Context) {
        if (!googleEnabled || _state.value.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val token = requestGoogleIdToken(activityContext, BuildConfig.GOOGLE_WEB_CLIENT_ID)
                session.signInWithGoogle(token, prefs.language.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                _state.update { it.copy(loading = false) } // the person closed the picker
            } catch (e: GetCredentialException) {
                _state.update { it.copy(loading = false, error = Notice.SignInFailed) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toNotice()) }
            }
        }
    }

    private fun startTimer() {
        timer?.cancel()
        timer = viewModelScope.launch {
            while (_state.value.cooldown > 0) {
                delay(1000)
                _state.update { it.copy(cooldown = (it.cooldown - 1).coerceAtLeast(0)) }
            }
        }
    }

    private companion object {
        val EMAIL = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")
    }
}
