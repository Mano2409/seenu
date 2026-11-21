package com.jarvis.assistant

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/** Turns silent off / full volume, and puts your old sound settings back. */
object SoundController {

    fun hasDndAccess(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    /** Returns null when it worked, or a short error text. */
    fun turnSoundOn(context: Context, store: Store): String? {
        if (!hasDndAccess(context)) return "Do Not Disturb access is not given"
        val am = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)

        if (!store.active) {
            // Remember how the phone was, so we can put it back later.
            store.savedRingerMode = am.ringerMode
            store.savedRingVolume = am.getStreamVolume(AudioManager.STREAM_RING)
            store.savedNotificationVolume = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            store.savedInterruptionFilter = nm.currentInterruptionFilter
        }
        return try {
            if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) // Do Not Disturb off
            }
            am.ringerMode = AudioManager.RINGER_MODE_NORMAL // silent / vibrate off
            am.setStreamVolume(AudioManager.STREAM_RING, am.getStreamMaxVolume(AudioManager.STREAM_RING), 0)
            try {
                am.setStreamVolume(
                    AudioManager.STREAM_NOTIFICATION,
                    am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION), 0
                )
            } catch (_: SecurityException) {
                // Some phones link this to the ring volume; ignore.
            }
            store.active = true
            null
        } catch (e: SecurityException) {
            "Android blocked the change: ${e.message}"
        }
    }

    /** Puts the saved sound settings back, unless you changed the sound yourself in the meantime. */
    fun restore(context: Context, store: Store, reason: String) {
        stopRingtone()
        WakeUp.endWakeScreen(context, reason)
        store.wakeCallRinging = false
        if (!store.active) return
        val am = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        store.active = false
        store.restoreAfterCall = false
        WakeUp.cancelSoundOnNotification(context)

        val stillOurs = am.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            am.getStreamVolume(AudioManager.STREAM_RING) == am.getStreamMaxVolume(AudioManager.STREAM_RING)
        if (!stillOurs) {
            JarvisLog.add(context, "Sound not restored ($reason): you changed the sound yourself, so Seenu left it.")
            return
        }
        try {
            if (store.savedRingVolume > 0) {
                am.setStreamVolume(AudioManager.STREAM_RING, store.savedRingVolume, 0)
            }
            if (store.savedNotificationVolume > 0) {
                try {
                    am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, store.savedNotificationVolume, 0)
                } catch (_: SecurityException) {
                }
            }
            if (store.savedRingerMode >= 0) am.ringerMode = store.savedRingerMode
            val filter = store.savedInterruptionFilter
            if (filter > 0 && filter != NotificationManager.INTERRUPTION_FILTER_ALL && hasDndAccess(context)) {
                nm.setInterruptionFilter(filter)
            }
            JarvisLog.add(context, "Sound restored to your old setting ($reason).")
        } catch (e: SecurityException) {
            JarvisLog.add(context, "Could not restore sound: ${e.message}")
        }
    }

    // ---- Fallback: play the ringtone ourselves ----

    private var ringtone: Ringtone? = null
    private val handler = Handler(Looper.getMainLooper())

    fun playRingtone(context: Context) {
        stopRingtone()
        val r = RingtoneManager.getRingtone(context, Settings.System.DEFAULT_RINGTONE_URI) ?: return
        r.audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        r.isLooping = true
        r.play()
        ringtone = r
        handler.postDelayed({ stopRingtone() }, 60_000) // never longer than 1 minute
    }

    fun stopRingtone() {
        handler.removeCallbacksAndMessages(null)
        ringtone?.stop()
        ringtone = null
    }
}
