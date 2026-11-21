package com.jarvis.assistant

import android.content.Context
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A small event log you can read inside the app (newest first). */
object JarvisLog {
    private const val KEY = "log"
    private const val MAX_LINES = 80

    @Synchronized
    fun add(context: Context, message: String) {
        Log.i("Seenu", message)
        val p = prefs(context)
        val time = SimpleDateFormat("dd MMM HH:mm:ss", Locale.US).format(Date())
        val old = (p.getString(KEY, "") ?: "").lines().filter { it.isNotBlank() }
        val updated = (listOf("$time  $message") + old).take(MAX_LINES)
        p.edit().putString(KEY, updated.joinToString("\n")).apply()
    }

    fun read(context: Context): String = prefs(context).getString(KEY, "") ?: ""

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("jarvis_log", Context.MODE_PRIVATE)
}
