package com.sanatanai.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.logEvent

/** Reports to Google Analytics that [name] is on screen. Send only fixed names, never anything a person typed. */
@Composable
fun TrackScreen(name: String) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(name) {
        FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.SCREEN_VIEW) {
            param(FirebaseAnalytics.Param.SCREEN_NAME, name)
        }
    }
}
