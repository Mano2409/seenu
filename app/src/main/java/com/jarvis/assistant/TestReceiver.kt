package com.jarvis.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Test hook for the laptop (adb only: protected by the DUMP permission, which normal apps can't have).
 *   adb shell am broadcast -n com.jarvis.assistant/.TestReceiver --es msg "yanga iruka da"
 * Writes what Seenu would reply (template + Gemini) to logcat (tag JarvisTest). Sends nothing.
 */
class TestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        // Wake-up screen test:  --ez wake true   (start)   /   --ez endwake true   (stop)
        if (intent.getBooleanExtra("wake", false)) {
            val store = Store(app)
            if (store.lastWakeCaller.isBlank()) store.lastWakeCaller = store.contacts.firstOrNull()?.name ?: "Amma"
            WakeUp.startWakeScreen(app, store)
            Log.i(TAG, "WAKE SCREEN STARTED (overlay allowed: ${android.provider.Settings.canDrawOverlays(app)})")
            Log.i(TAG, "DONE")
            pending.finish()
            return
        }
        if (intent.getBooleanExtra("endwake", false)) {
            WakeUp.endWakeScreen(app, "laptop test ended")
            Log.i(TAG, "DONE")
            pending.finish()
            return
        }
        // Status check / clear from the laptop:  --ez showstatus true   |   --ez clearstatus true
        // Test mode (wake-up at any hour) from the laptop:  --ez testmode false
        if (intent.hasExtra("testmode")) {
            val s = Store(app)
            s.ignoreTimeWindow = intent.getBooleanExtra("testmode", false)
            JarvisLog.add(app, "Test mode ${if (s.ignoreTimeWindow) "ON" else "OFF"} (from laptop)")
            Log.i(TAG, "TESTMODE=${s.ignoreTimeWindow} wakeWindow=${s.startHour}-${s.endHour} wakeEnabled=${s.enabled}")
            Log.i(TAG, "DONE")
            pending.finish()
            return
        }
        if (intent.getBooleanExtra("clearstatus", false) || intent.getBooleanExtra("showstatus", false)) {
            val s = Store(app)
            if (intent.getBooleanExtra("clearstatus", false)) {
                s.statusKey = ""
                s.statusUntil = 0
                JarvisLog.add(app, "Status cleared (from laptop)")
            }
            Log.i(TAG, "STATUS active=${s.statusActive()} key='${s.statusKey}' onlyWhenCalled=${s.replyOnlyWhenCalled} masterOn=${s.masterOn}")
            Log.i(TAG, "DONE")
            pending.finish()
            return
        }
        // Popup look test (opens the window only, sends nothing):  --es demopopup ask|tell
        intent.getStringExtra("demopopup")?.let { kind ->
            val name = Store(app).contacts.firstOrNull()?.name ?: "Amma"
            val d = if (kind == "ask") PopupData(true, "0", name, "$name asks: did you eat?", "Mano saptana nu kettu solu", "")
            else PopupData(false, "0", name, "$name wants you to call her", "Mano ku call panna solu", "Seenu: Amma, Mano class la irukaan. Apram call panuvaan 🙂")
            app.startActivity(PopupActivity.intent(app, d)) // digits "0" = no real contact, so Send does nothing
            Log.i(TAG, "DEMO POPUP ($kind) OPENED")
            Log.i(TAG, "DONE")
            pending.finish()
            return
        }
        // Follow-up test:  --es followup "ate lunch" --es q "Amma asks: did you eat?" --es msg "Mano saptan nu kettu solu"
        intent.getStringExtra("followup")?.let { answer ->
            Thread {
                try {
                    val store = Store(app)
                    val f = Gemini.followUp(
                        store.geminiKey, store.myName, "Amma", intent.getStringExtra("msg") ?: "",
                        intent.getStringExtra("q") ?: "", answer, "now", 0
                    )
                    Log.i(TAG, "FOLLOW-UP for \"$answer\": " + (f?.let { "answers=${it.answers} reply=${it.reply}" } ?: "ERROR ${Gemini.lastError}"))
                    Log.i(TAG, "DONE")
                } finally {
                    pending.finish()
                }
            }.start()
            return
        }
        val msg = intent.getStringExtra("msg") ?: run { pending.finish(); return }
        Thread {
            try {
                val store = Store(app)
                val lang = ReplyRules.detectLanguage(msg)
                val topic = ReplyRules.detectTopic(msg)
                val (s, u) = Replies.currentStatus(store)
                val caller = store.contacts.firstOrNull()?.name ?: "Amma"
                val template = ReplyRules.reply(topic, lang, store.myName, caller, s, u)
                Log.i(TAG, "MSG: $msg")
                Log.i(TAG, "LANG: $lang  TOPIC: $topic")
                Log.i(TAG, "TEMPLATE: ${template ?: "URGENT (no reply)"}")
                val key = store.geminiKey
                if (key.isBlank()) {
                    Log.i(TAG, "GEMINI: no key saved")
                } else {
                    val started = System.currentTimeMillis()
                    val ai = Gemini.ask(key, store.myName, caller, s, u, listOf("$caller: $msg"), intent.getStringExtra("note") ?: store.familyNote)
                    val secs = (System.currentTimeMillis() - started) / 1000.0
                    val shown = when {
                        ai == null -> "ERROR ${Gemini.lastError}"
                        ai.urgent -> "URGENT (no reply)"
                        else -> Gemini.checkedReply(ai)?.let { ReplyRules.withLabel(it, store.replyLabel) }
                            ?: "FAILED SAFETY CHECK: ${ai.reply}"
                    }
                    Log.i(TAG, "GEMINI (%.1f s): %s".format(secs, shown))
                    if (!ai?.askMe.isNullOrBlank()) {
                        Log.i(TAG, "ASK YOU (popup with reply box): ${ai?.askMe}")
                        if (intent.getBooleanExtra("popup", false)) {
                            Replies.showAskPopup(app, store.contacts.firstOrNull() ?: WakeContact(caller, "0"), ai!!.askMe, msg)
                        }
                    }
                    val tellMe = ai?.tellMe?.ifBlank { null } ?: ReplyRules.requestNote(msg, caller)
                    if (tellMe.isNotBlank()) {
                        Log.i(TAG, "POPUP FOR YOU: $tellMe")
                        if (intent.getBooleanExtra("popup", false) && ai != null) {
                            Replies.showSilentPopup(
                                app, store.contacts.firstOrNull() ?: WakeContact(caller, "0"), tellMe, msg,
                                Gemini.checkedReply(ai) ?: ""
                            )
                        }
                    }
                }
                Log.i(TAG, "DONE")
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val TAG = "JarvisTest"
    }
}
