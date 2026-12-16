package com.sanatanai.android

import android.content.Context
import com.sanatanai.android.data.ApiHttp
import com.sanatanai.android.data.AttachmentReader
import com.sanatanai.android.data.Prefs
import com.sanatanai.android.data.RemoteAuthApi
import com.sanatanai.android.data.SanatanApi
import com.sanatanai.android.data.SessionManager
import com.sanatanai.android.data.TokenVault
import com.sanatanai.android.data.UpdateManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** The few long-lived objects the app shares. Built once by [SanatanApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val prefs = Prefs(appContext)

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
    val attachments = AttachmentReader(appContext.contentResolver)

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
        scope.launch { session.restore() }
        updater.checkOnLaunch()
    }

    /** Runs again from the "can't reach Sanatan AI" screen. */
    fun retryRestore() {
        scope.launch { session.restore() }
    }
}
