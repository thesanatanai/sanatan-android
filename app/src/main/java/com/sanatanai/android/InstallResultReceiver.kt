package com.sanatanai.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Android's package installer reports here after the in-app updater commits an update. It only passes
 * the result on to [com.sanatanai.android.data.UpdateManager]; the receiver is not exported, so only
 * this app's own installer session can reach it.
 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? SanatanApp ?: return
        app.container.updater.onInstallResult(context, intent)
    }
}
