package com.darkwisp.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.darkwisp.app.repo.NotificationServiceController

class PostillaNotificationBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        runCatching { NotificationServiceController.startIfConfigured(context) }
            .onFailure { Log.w("PostillaNotifBoot", "Background notification service could not be restarted", it) }
    }
}
