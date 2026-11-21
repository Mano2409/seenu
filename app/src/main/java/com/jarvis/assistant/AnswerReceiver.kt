package com.jarvis.assistant

import android.app.NotificationManager
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * You typed an answer in the "❓ Amma asks: did you eat?" notification's reply box.
 * (The Seenu popup window uses [answer] directly.)
 */
class AnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_ANSWER)?.toString()?.trim()
        val digits = intent.getStringExtra(EXTRA_DIGITS) ?: return
        val contact = Store(context).contacts.firstOrNull { WakeRules.digits(it.number) == digits } ?: return
        context.getSystemService(NotificationManager::class.java).cancel(Replies.askNotificationId(contact))
        if (text.isNullOrEmpty()) return
        answer(context, contact, text)
    }

    companion object {
        const val KEY_ANSWER = "answer"
        const val EXTRA_DIGITS = "digits"

        /** Saves your answer to today's info (with the time) and tells Mom/Dad if it answers their question. */
        fun answer(context: Context, contact: WakeContact, text: String) {
            val store = Store(context)
            val c = Calendar.getInstance()
            val h = c.get(Calendar.HOUR_OF_DAY)
            val m = c.get(Calendar.MINUTE)
            store.addTodayInfo(text, h, m)
            JarvisLog.add(context, "You answered ${contact.name}'s question; added to today's info")
            Replies.tryFollowUps(context, text, ReplyRules.timeLabel(h, m))
        }
    }
}
