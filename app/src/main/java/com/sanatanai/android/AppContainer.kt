package com.sanatanai.android

import android.content.Context
import com.sanatanai.android.data.ApiHttp
import com.sanatanai.android.data.AttachmentReader
import com.sanatanai.android.data.ChatFiles
import com.sanatanai.android.data.Connectivity
import com.sanatanai.android.data.Prefs
import com.sanatanai.android.data.RemoteAuthApi
import com.sanatanai.android.data.SanatanApi
import com.sanatanai.android.data.SessionManager
import com.sanatanai.android.data.SessionState
import com.sanatanai.android.data.SqliteChatStore
import com.sanatanai.android.data.TokenVault
import com.sanatanai.android.data.UpdateManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** The few long-lived objects the app shares. Built once by [SanatanApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val prefs = Prefs(appContext)

    /** The chat a tapped link asked for. It waits here, through sign-in if need be, until the chat screen takes it. */
    val linkedChat = MutableStateFlow<String?>(null)

    // Replies are streamed, so the read timeout is long. The server sends a keep-alive every 15 seconds.
    private val http = ApiHttp(
        BuildConfig.API_URL,
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build(),
    )

    val session = SessionManager(RemoteAuthApi(http), TokenVault(appContext))
    val api = SanatanApi(http, session)
    val connectivity = Connectivity(appContext)
    val attachments = AttachmentReader(appContext.contentResolver)
    val chatFiles = ChatFiles(appContext.contentResolver)
    val store = SqliteChatStore(appContext) { (session.state.value as? SessionState.SignedIn)?.user?.id }

    // GitHub gets its own client so nothing meant for the Sanatan AI API (such as a login token) can ever reach it.
    val updater = UpdateManager(
        appContext,
        prefs,
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build(),
        scope,
    )

    init {
        scope.launch { keepStoreInStep() }
        scope.launch { session.restore() }
        updater.checkOnLaunch()
    }

    /** Wipes the local copy on sign-out, and stores the memories of whoever signs in. */
    private suspend fun keepStoreInStep() {
        var synced: String? = null
        session.state.collect { state ->
            when (state) {
                SessionState.SignedOut -> {
                    synced = null
                    store.clear()
                }
                is SessionState.SignedIn -> if (!state.offline && synced != state.user.id) {
                    synced = state.user.id
                    scope.launch { syncMemories(state.user.id) }
                }
                else -> Unit
            }
        }
    }

    private suspend fun syncMemories(userId: String) {
        try {
            store.saveMemories(userId, api.memories())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Settings fetches them again when it opens.
        }
    }

    /** Runs again from the "can't reach Sanatan AI" screen. */
    fun retryRestore() {
        scope.launch { session.restore() }
    }
}
