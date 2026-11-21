package com.jarvis.assistant

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import java.util.Calendar

/**
 * Morning wake-up mode.
 * From 5 to 9 AM, the 2nd call from Mom or Dad (normal or WhatsApp) turns silent off
 * and sets full volume. The sound goes back when you answer or make a call, or at 9 AM.
 */
object WakeUp {
    const val WHATSAPP = "com.whatsapp"
    private const val CHANNEL = "wakeup"
    private const val NOTIFICATION_ID = 9
    private const val RESTORE_REQUEST = 1

    // Android can send the same "ringing" event twice; ignore repeats within 10 s.
    private var lastRingDigits: String? = null
    private var lastRingTime = 0L

    // WhatsApp updates the same call notification many times; count each call once.
    private val whatsAppCallKeys = mutableSetOf<String>()

    // ---------- Normal phone calls ----------

    /** Last phone state we saw: so we do not open the wake-up screen during a call. */
    private var phoneIdle = true

    /** Mom/Dad call that is ringing now (for the missed-call SMS), and whether you answered it. */
    private var ringingContact: WakeContact? = null
    private var answered = false

    fun onPhoneRinging(context: Context, number: String?) {
        phoneIdle = false
        if (number.isNullOrBlank()) return // the copy of the event without a number
        val now = System.currentTimeMillis()
        val d = WakeRules.digits(number)
        if (d == lastRingDigits && now - lastRingTime < 10_000) return
        lastRingDigits = d
        lastRingTime = now

        val store = Store(context)
        val contact = WakeRules.findByNumber(store.contacts, number)
        ringingContact = contact
        answered = false
        if (contact == null || !store.enabled) return // not Mom/Dad, or wake-up mode off
        handleCall(context, store, contact, "phone call")
        if (store.active) {
            // This Mom/Dad call is ringing loudly. If it ends unanswered, Seenu talks to you.
            store.wakeCallRinging = true
            store.lastWakeCaller = contact.name
        }
    }

    /** You answered a call or started one. */
    fun onPhoneOffHook(context: Context) {
        phoneIdle = false
        answered = true
        Replies.cancelPendingSms(context) // you called back / took the call: no "busy" SMS
        SoundController.stopRingtone()
        val store = Store(context)
        store.wakeCallRinging = false
        endWakeScreen(context, "you took a call")
        if (store.active) store.restoreAfterCall = true
    }

    /** The call ended (or stopped ringing). */
    fun onPhoneIdle(context: Context) {
        phoneIdle = true
        val missed = ringingContact?.takeIf { !answered }
        ringingContact = null
        answered = false
        if (missed != null) Replies.onMissedCall(context, missed)

        SoundController.stopRingtone()
        val store = Store(context)
        if (store.active && store.restoreAfterCall) {
            SoundController.restore(context, store, "you took a call")
        } else if (store.active && store.wakeCallRinging) {
            store.wakeCallRinging = false
            if (store.speakIfMissed) startWakeScreen(context, store)
        }
    }

    // ---------- Wake-up screen ("Mano, wake up!") ----------

    private const val SCREEN_CHANNEL = "wakeup_screen"
    private const val SCREEN_NOTIFICATION_ID = 10
    private const val WAKE_SCREEN_MAX_MS = 15 * 60 * 1000L
    private val relaunchHandler = android.os.Handler(android.os.Looper.getMainLooper())

    fun wakeWords(store: Store): String =
        store.wakeWords.replace("{caller}", store.lastWakeCaller.ifBlank { "Your family" })

    /** Mom/Dad's loud call was not answered: open the wake-up screen and keep it coming back. */
    fun startWakeScreen(context: Context, store: Store) {
        if (store.wakeScreenUntil <= System.currentTimeMillis()) {
            store.wakeScreenUntil = System.currentTimeMillis() + WAKE_SCREEN_MAX_MS
            JarvisLog.add(context, "No answer. Seenu is talking to wake you up.")
        }
        postWakeScreen(context)
    }

    /** Shows the screen over the lock screen (full-screen notification turns the screen on). */
    private fun postWakeScreen(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(SCREEN_CHANNEL, "Wake-up screen", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // no alarm sound; Seenu talks instead
            }
        )
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, WakeScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = Notification.Builder(context, SCREEN_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Wake up!")
            .setContentText(wakeWords(Store(context)))
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(open, true)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            nm.cancel(SCREEN_NOTIFICATION_ID) // re-post so the full-screen launch happens again
            nm.notify(SCREEN_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            JarvisLog.add(context, "Could not show wake-up screen: ${e.message}")
        }
        // If the phone is unlocked and in use, Android shows only a small banner for the
        // notification. With "Display over other apps" we can open the screen directly.
        if (android.provider.Settings.canDrawOverlays(context)) {
            try {
                context.startActivity(
                    Intent(context, WakeScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                JarvisLog.add(context, "Could not open wake-up screen directly: ${e.message}")
            }
        }
    }

    /** Screen was turned off / left without "I'm awake": show it again in 5 seconds. */
    fun relaunchWakeScreenLater(context: Context) {
        relaunchHandler.removeCallbacksAndMessages(null)
        relaunchHandler.postDelayed({
            val store = Store(context)
            if (store.wakeScreenUntil > System.currentTimeMillis() && phoneIdle) postWakeScreen(context)
        }, 5000)
    }

    /** Stops the wake-up screen for good (you are awake, you took a call, or the 9 AM timer). */
    fun endWakeScreen(context: Context, reason: String, closeScreen: Boolean = true) {
        relaunchHandler.removeCallbacksAndMessages(null)
        val store = Store(context)
        val wasOn = store.wakeScreenUntil > 0
        store.wakeScreenUntil = 0
        context.getSystemService(NotificationManager::class.java).cancel(SCREEN_NOTIFICATION_ID)
        if (closeScreen) WakeScreenActivity.closeIfOpen()
        if (wasOn) JarvisLog.add(context, "Wake-up talking stopped: $reason")
    }

    // ---------- WhatsApp calls ----------

    fun onWhatsAppPosted(context: Context, sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val isCallCategory = n.category == Notification.CATEGORY_CALL

        if (!WakeRules.looksLikeIncomingWhatsAppCall(text)) {
            if (isCallCategory && whatsAppCallKeys.add("seen:" + sbn.key)) {
                // Helps us during testing if WhatsApp uses other words.
                JarvisLog.add(context, "WhatsApp call notification with text \"$text\" (not counted)")
            }
            return
        }
        if (extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return
        if (!whatsAppCallKeys.add(sbn.key)) return // same call, notification only updated

        val store = Store(context)
        if (!store.enabled) return
        val contact = WakeRules.findByName(store.contacts, title)
        if (contact == null) {
            JarvisLog.add(context, "WhatsApp call from someone who is not Mom/Dad (ignored)")
            return
        }
        handleCall(context, store, contact, "WhatsApp call")
    }

    fun onWhatsAppRemoved(sbn: StatusBarNotification) {
        if (whatsAppCallKeys.remove(sbn.key)) SoundController.stopRingtone()
        whatsAppCallKeys.remove("seen:" + sbn.key)
    }

    // ---------- Shared logic ----------

    private fun handleCall(context: Context, store: Store, contact: WakeContact, source: String) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (!store.ignoreTimeWindow && !WakeRules.inTimeWindow(hour, store.startHour, store.endHour)) {
            JarvisLog.add(context, "${contact.name}: $source outside ${store.startHour}-${store.endHour} h (ignored)")
            return
        }
        val (times, reached) = WakeRules.registerCall(store.callTimes, System.currentTimeMillis(), store.callsNeeded)
        store.callTimes = times
        JarvisLog.add(context, "${contact.name}: $source, call ${times.size} of ${store.callsNeeded}")

        if (reached && !store.active) {
            turnOn(context, store, "call ${times.size} from ${contact.name}")
            if (store.active && store.ringtoneFallback) SoundController.playRingtone(context)
        }
    }

    /** Turns the sound on now. Also used by the "Test" button in the app. */
    fun turnOn(context: Context, store: Store, why: String) {
        val error = SoundController.turnSoundOn(context, store)
        if (error != null) {
            JarvisLog.add(context, "Could NOT turn sound on ($why): $error")
            return
        }
        store.callTimes = emptyList()
        JarvisLog.add(context, "SOUND ON: silent off, full volume ($why)")
        scheduleRestore(context, store)
        showSoundOnNotification(context)
    }

    /** At the end of the window (9 AM), put the sound back. In test mode outside the window: after 15 min. */
    private fun scheduleRestore(context: Context, store: Store) {
        val now = System.currentTimeMillis()
        val end = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, store.endHour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val at = if (end > now) end else now + 15 * 60 * 1000L
        val am = context.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, restoreIntent(context, "timer"))
    }

    private fun restoreIntent(context: Context, reason: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            if (reason == "timer") RESTORE_REQUEST else RESTORE_REQUEST + 1,
            Intent(context, RestoreReceiver::class.java).putExtra(RestoreReceiver.EXTRA_REASON, reason),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun showSoundOnNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Wake-up mode", NotificationManager.IMPORTANCE_LOW)
        )
        val restore = Notification.Action.Builder(
            null, "Restore silent", restoreIntent(context, "you tapped Restore")
        ).build()
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Seenu: sound is ON")
            .setContentText("Mom/Dad called again, so silent mode is off.")
            .addAction(restore)
            .setOngoing(true)
            .build()
        try {
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notification permission not given; the sound change still worked.
        }
    }

    fun cancelSoundOnNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }
}
