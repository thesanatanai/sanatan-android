package com.sanatanai.main.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a signed-in person is asked to prove themselves again for, by the API's name for it. */
enum class ConfirmAction(val wire: String) { SignOutEverywhere("logout_all"), DeleteAccount("delete_account") }

/** The proof: the code emailed for that action, or a Google ID token made with its nonce. */
sealed interface Proof {
    data class Code(val otp: String) : Proof
    data class Google(val idToken: String) : Proof
}

/** The auth endpoints, called in bearer mode (`X-Auth-Mode: bearer`). */
interface AuthApi {
    /** Returns the number of seconds until another code may be requested. */
    suspend fun requestOtp(email: String): Int
    suspend fun verifyOtp(email: String, otp: String, locale: String): AuthTokens
    suspend fun signInWithGoogle(idToken: String, locale: String): AuthTokens
    suspend fun refresh(refreshToken: String): AuthTokens
    suspend fun logout(refreshToken: String)
    suspend fun logoutAll(accessToken: String, proof: Proof)
}

/** Where the refresh token lives between launches. */
interface RefreshTokenStore {
    fun read(): String?
    fun write(token: String)

    /** Forgets the token and the profile. */
    fun clear()

    /** Who the session belongs to, so the app can open offline. Memories are not part of it. */
    fun readProfile(): User?
    fun writeProfile(user: User)
}

sealed interface SessionState {
    /** Checking the saved session. */
    data object Loading : SessionState
    data object SignedOut : SessionState

    /** There is a saved session but the API could not be reached. The token is kept. */
    data object Unavailable : SessionState
    /** [offline]: the saved session could not be renewed yet, and [user] is the stored profile. */
    data class SignedIn(val user: User, val offline: Boolean = false) : SessionState
}

/**
 * Owns the session: the access token (memory only), the refresh token (via [store]) and the
 * rules from the API's "Keeping a client signed in" guide:
 *
 *  - A refresh token works once, so renewals happen one at a time and the new token is saved
 *    before anything else.
 *  - `refresh_race` is not the end of the session: wait a moment and renew with the newest token.
 *  - Only a definitive refusal (400 or 401) signs the person out. Network errors, 5xx and 429 never do.
 */
class SessionManager(
    private val api: AuthApi,
    private val store: RefreshTokenStore,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val raceRetryDelayMs: Long = 400,
) {
    private val lock = Mutex()

    @Volatile private var accessToken: String? = null
    @Volatile private var expiresAt = 0L

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** Called once at launch: renews the saved session, if there is one. */
    suspend fun restore() {
        if (store.read() == null) {
            _state.value = SessionState.SignedOut
            return
        }
        _state.value = SessionState.Loading
        try {
            val tokens = lock.withLock { refreshLocked() }
            _state.value = SessionState.SignedIn(tokens.user)
        } catch (e: SessionExpiredException) {
            // refreshLocked already moved the state to SignedOut.
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The session is kept. With a stored profile, saved chats can be read meanwhile.
            val profile = store.readProfile()
            _state.value = if (profile == null) SessionState.Unavailable else SessionState.SignedIn(profile, offline = true)
        }
    }

    /** Tries to renew a session that was opened offline. It stays offline when that fails again. */
    suspend fun reconnect() {
        if ((_state.value as? SessionState.SignedIn)?.offline != true) return
        try {
            lock.withLock { refreshLocked() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Still unreachable, or refused, in which case refreshLocked has signed out.
        }
    }

    suspend fun requestOtp(email: String): Int = api.requestOtp(email)

    suspend fun verifyOtp(email: String, otp: String, locale: String): User =
        begin(api.verifyOtp(email, otp, locale))

    suspend fun signInWithGoogle(idToken: String, locale: String): User =
        begin(api.signInWithGoogle(idToken, locale))

    private suspend fun begin(tokens: AuthTokens): User {
        lock.withLock { accept(tokens) }
        _state.value = SessionState.SignedIn(tokens.user)
        return tokens.user
    }

    /** A valid access token, renewing the session first when the current one is about to end. */
    suspend fun accessToken(): String {
        fresh()?.let { return it }
        return lock.withLock { fresh() ?: refreshLocked().accessToken }
    }

    /**
     * Call after a 401 with the token that was rejected. If another request has already renewed
     * the session the new token is returned without spending the refresh token again.
     */
    suspend fun accessTokenAfterUnauthorized(rejected: String): String = lock.withLock {
        val current = accessToken
        if (current != null && current != rejected) current else refreshLocked().accessToken
    }

    /** Keeps the signed-in state in step with edits made in settings. */
    fun updateUser(user: User) {
        val current = _state.value as? SessionState.SignedIn ?: return
        store.writeProfile(user)
        _state.value = current.copy(user = user)
    }

    /** Signs out this device. It always works locally, even offline. */
    suspend fun signOut() {
        val refreshToken = store.read()
        try {
            if (refreshToken != null) api.logout(refreshToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The session then expires by itself.
        }
        lock.withLock { endSession() }
    }

    /**
     * Ends every session of the account, this one included. [proof] shows it is really the person.
     * Unlike [signOut] it throws when the server did not do it, and this device stays signed in.
     */
    suspend fun signOutEverywhere(proof: Proof) {
        val token = accessToken()
        try {
            api.logoutAll(token, proof)
        } catch (e: ApiException) {
            if (e.status != 401) throw e
            api.logoutAll(accessTokenAfterUnauthorized(token), proof)
        }
        lock.withLock { endSession() }
    }

    /** Drops the session on this device, for when the server no longer has the account. */
    suspend fun forget() {
        lock.withLock { endSession() }
    }

    private fun fresh(): String? = accessToken?.takeIf { now() < expiresAt }

    private fun accept(tokens: AuthTokens) {
        store.write(tokens.refreshToken) // the old one is spent: save the new one first
        store.writeProfile(tokens.user)
        accessToken = tokens.accessToken
        expiresAt = now() + maxOf(0L, tokens.expiresInSeconds * 1000 - EXPIRY_MARGIN_MS)
    }

    private fun endSession() {
        store.clear()
        accessToken = null
        expiresAt = 0
        _state.value = SessionState.SignedOut
    }

    /** Must be called with [lock] held. */
    private suspend fun refreshLocked(): AuthTokens {
        var races = 0
        while (true) {
            val refreshToken = store.read()
            if (refreshToken == null) {
                endSession()
                throw SessionExpiredException()
            }
            try {
                val tokens = api.refresh(refreshToken)
                accept(tokens)
                // Any renewal that gets through ends the offline state.
                if ((_state.value as? SessionState.SignedIn)?.offline == true) {
                    _state.value = SessionState.SignedIn(tokens.user)
                }
                return tokens
            } catch (e: ApiException) {
                if (e.code == "refresh_race") {
                    // Another renewal won. Its newer token is now saved: try again with that one.
                    if (++races < MAX_RACE_RETRIES) {
                        delay(raceRetryDelayMs)
                        continue
                    }
                    throw e
                }
                if (e.status == 400 || e.status == 401) {
                    endSession()
                    throw SessionExpiredException()
                }
                throw e
            }
        }
    }

    private companion object {
        const val EXPIRY_MARGIN_MS = 30_000L
        const val MAX_RACE_RETRIES = 3
    }
}
