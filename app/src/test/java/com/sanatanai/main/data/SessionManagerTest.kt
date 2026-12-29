package com.sanatanai.main.data

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val ANA = User("u1", "Ana", "ana@example.com", "", "en", emptyList())

private fun tokens(n: Int, expiresIn: Long = 900) = AuthTokens("access-$n", expiresIn, "refresh-$n", ANA)

private class MemoryStore(var token: String? = null) : RefreshTokenStore {
    override fun read() = token
    override fun write(token: String) { this.token = token }
    override fun clear() { token = null; profile = null }
    var profile: User? = null
    override fun readProfile() = profile
    override fun writeProfile(user: User) { profile = user }
}

private class FakeAuthApi : AuthApi {
    val refreshCalls = AtomicInteger()
    val refreshArgs = ArrayList<String>()
    var onRefresh: suspend (String) -> AuthTokens = { tokens(2) }
    var loggedOut: String? = null
    var loggedOutAll: String? = null
    var logoutFails = false

    override suspend fun requestOtp(email: String) = 120
    override suspend fun verifyOtp(email: String, otp: String, locale: String) = tokens(1)
    override suspend fun signInWithGoogle(idToken: String, locale: String) = tokens(1)
    override suspend fun refresh(refreshToken: String): AuthTokens {
        refreshCalls.incrementAndGet()
        synchronized(refreshArgs) { refreshArgs += refreshToken }
        return onRefresh(refreshToken)
    }
    override suspend fun logout(refreshToken: String) {
        if (logoutFails) throw NetworkException()
        loggedOut = refreshToken
    }
    var usedProof: Proof? = null
    override suspend fun logoutAll(accessToken: String, proof: Proof) {
        if (proof is Proof.Code && proof.otp != "654321") throw ApiException(400, "otp_invalid", "OTP Invalid")
        loggedOutAll = accessToken
        usedProof = proof
    }
}

class SessionManagerTest {
    private val api = FakeAuthApi()
    private val store = MemoryStore()
    private var clock = 1_000_000L
    private fun manager() = SessionManager(api, store, now = { clock }, raceRetryDelayMs = 1)

    @Test
    fun withoutASavedTokenTheUserIsSignedOut() = runBlocking {
        val m = manager()
        m.restore()
        assertEquals(SessionState.SignedOut, m.state.value)
        assertEquals(0, api.refreshCalls.get())
    }

    @Test
    fun restoreRenewsTheSessionAndSavesTheRotatedToken() = runBlocking {
        store.token = "refresh-0"
        val m = manager()
        m.restore()
        assertEquals(SessionState.SignedIn(ANA), m.state.value)
        assertEquals(listOf("refresh-0"), api.refreshArgs)
        assertEquals("refresh-2", store.token)
        assertEquals("access-2", m.accessToken())
        assertEquals(1, api.refreshCalls.get())
    }

    @Test
    fun aRefusedTokenSignsOutAndIsForgotten() = runBlocking {
        store.token = "refresh-0"
        api.onRefresh = { throw ApiException(401, "invalid_refresh_token", "Please sign in again.") }
        val m = manager()
        m.restore()
        assertEquals(SessionState.SignedOut, m.state.value)
        assertNull(store.token)
    }

    @Test
    fun networkErrorsAndServerTroubleKeepTheSession() = runBlocking {
        for (failure in listOf<Exception>(NetworkException(), ApiException(503, null, "down"), ApiException(429, "rate_limited", "slow"))) {
            store.token = "refresh-0"
            api.onRefresh = { throw failure }
            val m = manager()
            m.restore()
            assertEquals(SessionState.Unavailable, m.state.value)
            assertEquals("refresh-0", store.token)
        }
    }

    @Test
    fun withAStoredProfileAnUnreachableApiOpensOfflineUntilItAnswers() = runBlocking {
        store.token = "refresh-0"
        store.profile = ANA
        api.onRefresh = { throw NetworkException() }
        val m = manager()
        m.restore()
        assertEquals(SessionState.SignedIn(ANA, offline = true), m.state.value)
        m.reconnect()
        assertEquals(SessionState.SignedIn(ANA, offline = true), m.state.value)
        api.onRefresh = { tokens(2) }
        m.reconnect()
        assertEquals(SessionState.SignedIn(ANA), m.state.value)
        m.signOut()
        assertNull(store.profile)
    }

    @Test
    fun aLostRaceWaitsAndRetriesWithTheNewestToken() = runBlocking {
        store.token = "refresh-0"
        var first = true
        api.onRefresh = {
            if (first) {
                first = false
                store.token = "refresh-1" // the winner saved its newer token meanwhile
                throw ApiException(401, "refresh_race", "just replaced")
            }
            tokens(3)
        }
        val m = manager()
        m.restore()
        assertEquals(SessionState.SignedIn(ANA), m.state.value)
        assertEquals(listOf("refresh-0", "refresh-1"), api.refreshArgs)
        assertEquals("refresh-3", store.token)
    }

    @Test
    fun aRaceThatNeverEndsDoesNotSignOut() = runBlocking {
        store.token = "refresh-0"
        api.onRefresh = { throw ApiException(401, "refresh_race", "just replaced") }
        val m = manager()
        m.restore()
        assertEquals(SessionState.Unavailable, m.state.value)
        assertEquals("refresh-0", store.token)
        assertEquals(3, api.refreshCalls.get())
    }

    @Test
    fun manyCallersShareOneRenewal() = runBlocking {
        store.token = "refresh-0"
        api.onRefresh = { delay(20); tokens(2) }
        val m = manager()
        val results = (1..8).map { async { m.accessToken() } }.awaitAll()
        assertEquals(List(8) { "access-2" }, results)
        assertEquals(1, api.refreshCalls.get())
    }

    @Test
    fun aValidTokenIsReusedUntilItIsAboutToEnd() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        assertEquals("access-1", m.accessToken())
        assertEquals(0, api.refreshCalls.get())
        clock += 900_000 // past the 30 second safety margin
        assertEquals("access-2", m.accessToken())
        assertEquals(1, api.refreshCalls.get())
    }

    @Test
    fun aRejectedTokenIsNotRenewedTwice() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        val stale = m.accessToken() // access-1
        api.onRefresh = { tokens(2) }
        assertEquals("access-2", m.accessTokenAfterUnauthorized(stale))
        // A second request that was also rejected with the stale token reuses the new one.
        assertEquals("access-2", m.accessTokenAfterUnauthorized(stale))
        assertEquals(1, api.refreshCalls.get())
    }

    @Test
    fun aSessionRefusedWhileInUseEndsIt() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        clock += 900_000
        api.onRefresh = { throw ApiException(400, "invalid_request", "bad") }
        var thrown = false
        try { m.accessToken() } catch (e: SessionExpiredException) { thrown = true }
        assertTrue(thrown)
        assertEquals(SessionState.SignedOut, m.state.value)
        assertNull(store.token)
    }

    @Test
    fun signingOutAlwaysWorksLocally() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        api.logoutFails = true
        m.signOut()
        assertEquals(SessionState.SignedOut, m.state.value)
        assertNull(store.token)
    }

    @Test
    fun aWrongCodeKeepsTheSession() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        val failure = runCatching { m.signOutEverywhere(Proof.Code("000000")) }.exceptionOrNull()
        assertEquals("otp_invalid", (failure as ApiException).code)
        assertEquals("refresh-1", store.token)
        assertEquals(SessionState.SignedIn(ANA), m.state.value)
    }

    @Test
    fun signOutEverywhereUsesTheAccessToken() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        m.signOutEverywhere(Proof.Code("654321"))
        assertEquals(Proof.Code("654321"), api.usedProof)
        assertEquals("access-1", api.loggedOutAll)
        assertNull(api.loggedOut)
        assertEquals(SessionState.SignedOut, m.state.value)
    }

    @Test
    fun signOutEverywhereCanBeProvedWithGoogle() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        m.signOutEverywhere(Proof.Google("id-token"))
        assertEquals(Proof.Google("id-token"), api.usedProof)
        assertEquals(SessionState.SignedOut, m.state.value)
    }

    @Test
    fun plainSignOutRevokesTheRefreshToken() = runBlocking {
        val m = manager()
        m.verifyOtp("ana@example.com", "123456", "en")
        m.signOut()
        assertEquals("refresh-1", api.loggedOut)
    }
}
