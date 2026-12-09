package com.darkwisp.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.darkwisp.app.repo.NSpamFeedbackRepository

/** Handles the private, local-only "Report as spam" action from the Android notification shade. */
class NSpamFeedbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        intent ?: return
        val eventId = intent.getStringExtra(EXTRA_EVENT_ID)?.takeIf { it.isNotBlank() } ?: return
        val authorPubkey = intent.getStringExtra(EXTRA_AUTHOR_PUBKEY)?.takeIf { it.isNotBlank() } ?: return
        val userPubkey = intent.getStringExtra(EXTRA_USER_PUBKEY)
        val preview = intent.getStringExtra(EXTRA_PREVIEW)

        runCatching {
            NSpamFeedbackRepository(context.applicationContext, userPubkey)
                .reportFromNotification(eventId, authorPubkey, preview)
        }.onSuccess {
            Toast.makeText(context, R.string.nspam_report_saved, Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, R.string.nspam_report_failed, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val ACTION_REPORT_SPAM = "com.isolabellart.darkwispenhanced.action.REPORT_SPAM"
        const val EXTRA_EVENT_ID = "nspam_event_id"
        const val EXTRA_AUTHOR_PUBKEY = "nspam_author_pubkey"
        const val EXTRA_USER_PUBKEY = "nspam_user_pubkey"
        const val EXTRA_PREVIEW = "nspam_preview"
    }
}
