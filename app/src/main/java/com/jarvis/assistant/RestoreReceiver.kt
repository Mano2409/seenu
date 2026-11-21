package com.jarvis.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Puts your sound back: at 9 AM (timer) or when you tap "Restore silent". */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reason = intent.getStringExtra(EXTRA_REASON) ?: "timer"
        SoundController.restore(context, Store(context), reason)
    }

    companion object {
        const val EXTRA_REASON = "reason"
    }
}
