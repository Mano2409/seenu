package com.jarvis.assistant

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telephony.TelephonyManager

/**
 * The one background part of Seenu. Android itself keeps a notification listener
 * running, so we use it to:
 *  - see WhatsApp incoming-call notifications, and
 *  - listen for normal phone calls ringing / answered / ended.
 */
class JarvisListener : NotificationListenerService() {

    private var phoneReceiver: BroadcastReceiver? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        registerPhoneReceiver()
        JarvisLog.add(this, "Seenu is listening")
        // Catch up: answer Mom/Dad messages that arrived while Seenu was restarting.
        if (!Store(this).masterOn) return
        try {
            activeNotifications?.filter { it.packageName == WakeUp.WHATSAPP || it.packageName == Replies.MESSAGES }
                ?.forEach { Replies.onChatNotification(this, it) }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        unregisterPhoneReceiver()
        JarvisLog.add(this, "Seenu was stopped by the system; asking to restart")
        requestRebind(ComponentName(this, JarvisListener::class.java))
    }

    override fun onDestroy() {
        unregisterPhoneReceiver()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Store(this).masterOn) return // main switch OFF: do nothing
        // Privacy: look only at WhatsApp and Google Messages, ignore every other app.
        when (sbn.packageName) {
            WakeUp.WHATSAPP -> {
                WakeUp.onWhatsAppPosted(this, sbn)    // WhatsApp calls (wake-up mode)
                Replies.onChatNotification(this, sbn) // WhatsApp messages (replies to Mom & Dad)
            }
            Replies.MESSAGES -> Replies.onChatNotification(this, sbn) // SMS / RCS from Mom & Dad
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName != WakeUp.WHATSAPP) return
        WakeUp.onWhatsAppRemoved(sbn)
    }

    private fun registerPhoneReceiver() {
        if (phoneReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!Store(context).masterOn) return // main switch OFF: do nothing
                @Suppress("DEPRECATION") // still the only way to get the caller's number here
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                    TelephonyManager.EXTRA_STATE_RINGING -> WakeUp.onPhoneRinging(context, number)
                    TelephonyManager.EXTRA_STATE_OFFHOOK -> WakeUp.onPhoneOffHook(context)
                    TelephonyManager.EXTRA_STATE_IDLE -> WakeUp.onPhoneIdle(context)
                }
            }
        }
        registerReceiver(
            receiver,
            IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
            Context.RECEIVER_EXPORTED
        )
        phoneReceiver = receiver
    }

    private fun unregisterPhoneReceiver() {
        phoneReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        phoneReceiver = null
    }
}
