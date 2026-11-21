package com.jarvis.assistant

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Tells the log whether the missed-call SMS really went out. */
class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra(EXTRA_NAME) ?: "?"
        if (resultCode == Activity.RESULT_OK) {
            JarvisLog.add(context, "$name: SMS delivered to the network")
        } else {
            JarvisLog.add(context, "$name: SMS failed (code $resultCode). Check balance / SIM.")
        }
    }

    companion object {
        const val EXTRA_NAME = "name"
    }
}
