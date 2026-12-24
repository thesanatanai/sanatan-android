package com.sanatanai.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sanatanai.android.core.chatIdFromLink
import com.sanatanai.android.ui.SanatanRoot

class MainActivity : ComponentActivity() {
    private val container get() = (application as SanatanApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Not again after a rotation, or when the app is reopened from Recents with the old link.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            openLink(intent)
        }
        setContent { SanatanRoot(container) }
    }

    /** A link tapped while the app is already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openLink(intent)
    }

    private fun openLink(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        chatIdFromLink(intent.dataString)?.let { container.linkedChat.value = it }
    }
}
