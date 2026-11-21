package com.jarvis.assistant

import android.content.Context
import android.media.AudioManager

/**
 * Seenu speaks through the alarm speaker so it is loud. This turns that volume
 * to full while Seenu is talking, and puts your old alarm volume back afterwards.
 */
object AlarmVolume {
    fun raise(context: Context) {
        val store = Store(context)
        val am = context.getSystemService(AudioManager::class.java)
        if (store.savedAlarmVolume < 0) store.savedAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
        am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
    }

    fun restore(context: Context) {
        val store = Store(context)
        val saved = store.savedAlarmVolume
        if (saved < 0) return
        context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, saved, 0)
        store.savedAlarmVolume = -1
    }
}
