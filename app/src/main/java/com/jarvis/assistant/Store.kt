package com.jarvis.assistant

import android.content.Context

/** All Seenu settings and state, saved on the phone only. */
class Store(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    /** MAIN SWITCH: false = Seenu does nothing at all (no wake-up, no replies, no SMS, no popups). */
    var masterOn: Boolean
        get() = p.getBoolean("masterOn", true)
        set(v) { p.edit().putBoolean("masterOn", v).commit() }

    var enabled: Boolean
        get() = p.getBoolean("enabled", true)
        set(v) = p.edit().putBoolean("enabled", v).apply()

    var startHour: Int
        get() = p.getInt("startHour", 5)
        set(v) = p.edit().putInt("startHour", v).apply()

    var endHour: Int
        get() = p.getInt("endHour", 9)
        set(v) = p.edit().putInt("endHour", v).apply()

    /** How many calls from Mom/Dad turn the sound on. Normal use: 2. */
    var callsNeeded: Int
        get() = p.getInt("callsNeeded", 2)
        set(v) = p.edit().putInt("callsNeeded", v).apply()

    /** Test mode: work at any time of day, not only in the morning window. */
    var ignoreTimeWindow: Boolean
        get() = p.getBoolean("ignoreTimeWindow", false)
        set(v) = p.edit().putBoolean("ignoreTimeWindow", v).apply()

    /** Fallback: Seenu plays your ringtone itself, in case the phone does not start ringing. */
    var ringtoneFallback: Boolean
        get() = p.getBoolean("ringtoneFallback", false)
        set(v) = p.edit().putBoolean("ringtoneFallback", v).apply()

    /** While this time (ms) is in the future, the wake-up screen keeps coming back. 0 = off. */
    var wakeScreenUntil: Long
        get() = p.getLong("wakeScreenUntil", 0L)
        set(v) { p.edit().putLong("wakeScreenUntil", v).commit() }

    /** Talk to you when a loud call from Mom/Dad ends and you did not answer. */
    var speakIfMissed: Boolean
        get() = p.getBoolean("speakIfMissed", true)
        set(v) = p.edit().putBoolean("speakIfMissed", v).apply()

    /** The words Seenu says. {caller} is replaced with the caller's name. */
    var wakeWords: String
        get() = p.getString("wakeWords", null) ?: DEFAULT_WAKE_WORDS
        set(v) = p.edit().putString("wakeWords", v).apply()

    /** Name of the text-to-speech voice you chose. Empty = Seenu picks a British voice. */
    var voiceName: String
        get() = p.getString("voiceName", "") ?: ""
        set(v) = p.edit().putString("voiceName", v).apply()

    /** Voices you kept (⭐). Seenu takes turns between them. Empty = use [voiceName]. */
    var favoriteVoices: List<String>
        get() = (p.getString("favoriteVoices", "") ?: "").split(',').filter { it.isNotBlank() }
        set(v) = p.edit().putString("favoriteVoices", v.joinToString(",")).apply()

    // ---- Replies to Mom & Dad ----

    /** Your name, used in replies: "Mano is in class." */
    var myName: String
        get() = p.getString("myName", null) ?: "Mano"
        set(v) = p.edit().putString("myName", v).apply()

    /** Label at the start of Seenu's messages: "" (none), "🤖" or "[Seenu auto-reply]". */
    var replyLabel: String
        get() = p.getString("replyLabel", "") ?: ""
        set(v) = p.edit().putString("replyLabel", v).apply()

    /** Missed call from Mom/Dad -> SMS. */
    var smsEnabled: Boolean
        get() = p.getBoolean("smsEnabled", true)
        set(v) = p.edit().putBoolean("smsEnabled", v).apply()

    /** Mom/Dad message on WhatsApp -> reply from the notification. */
    var whatsAppRepliesEnabled: Boolean
        get() = p.getBoolean("waReplies", true)
        set(v) = p.edit().putBoolean("waReplies", v).apply()

    /** Free Gemini API key from aistudio.google.com. Stored on this phone only. */
    var geminiKey: String
        get() = p.getString("geminiKey", "") ?: ""
        set(v) = p.edit().putString("geminiKey", v).apply()

    /** Use Gemini to write WhatsApp replies (falls back to templates if it fails). */
    var geminiEnabled: Boolean
        get() = p.getBoolean("geminiEnabled", true)
        set(v) = p.edit().putBoolean("geminiEnabled", v).apply()

    /** Today's facts for Mom & Dad, e.g. "Had lunch at 1 PM. Coming home by 7 PM." Clears at midnight. */
    var familyNote: String
        get() = if (p.getString("familyNoteDay", "") == today()) p.getString("familyNote", "") ?: "" else ""
        set(v) = p.edit().putString("familyNote", v).putString("familyNoteDay", today()).apply()

    /** What you wrote in today's info on past days (to suggest it again around the same time). */
    var noteHistory: List<ReplyRules.NoteUse>
        get() = (p.getString("noteHistory", "") ?: "").lines().mapNotNull { line ->
            val f = line.split('\t')
            if (f.size < 4) null
            else ReplyRules.NoteUse(f[3], f[0].toIntOrNull() ?: return@mapNotNull null, f[1].toIntOrNull() ?: 1, f[2].toLongOrNull() ?: 0)
        }
        set(v) = p.edit().putString("noteHistory", v.joinToString("\n") { "${it.hour}\t${it.count}\t${it.day}\t${clean(it.text)}" }).apply()

    /** Adds a line to today's info ("2:10 PM — studying") and remembers it for future suggestions. */
    fun addTodayInfo(text: String, hour: Int, minute: Int) {
        val t = text.trim()
        if (t.isEmpty()) return
        familyNote = if (ReplyRules.isMeal(t)) ReplyRules.addMeal(familyNote, hour, minute)
        else ReplyRules.addNote(familyNote, t, hour, minute)
        noteHistory = ReplyRules.recordNoteUse(noteHistory, t, hour, java.time.LocalDate.now().toEpochDay())
    }

    /** Seenu's colour set: "electric" or "matrix". */
    var accent: String
        get() = p.getString("accent", "electric") ?: "electric"
        set(v) = p.edit().putString("accent", v).apply()

    private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

    /** Mom/Dad SMS -> Seenu replies by SMS. */
    var smsRepliesEnabled: Boolean
        get() = p.getBoolean("smsReplies", true)
        set(v) = p.edit().putBoolean("smsReplies", v).apply()

    /**
     * ON: Seenu replies only when Mom/Dad say "Seenu" OR your status is on.
     * OFF: also replies for 1 hour after you miss their call.
     */
    var replyOnlyWhenCalled: Boolean
        get() = p.getBoolean("replyOnlyWhenCalled", true)
        set(v) = p.edit().putBoolean("replyOnlyWhenCalled", v).apply()

    /** Your status, e.g. "class". Empty = no status. */
    var statusKey: String
        get() = p.getString("statusKey", "") ?: ""
        set(v) = p.edit().putString("statusKey", v).apply()

    /** When your status ends (ms). */
    var statusUntil: Long
        get() = p.getLong("statusUntil", 0L)
        set(v) = p.edit().putLong("statusUntil", v).apply()

    fun statusActive(now: Long = System.currentTimeMillis()) = statusKey.isNotBlank() && now < statusUntil

    var contacts: List<WakeContact>
        get() = (p.getString("contacts", "") ?: "").lines().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size == 2) WakeContact(parts[0], parts[1]) else null
        }
        set(v) = p.edit().putString("contacts", v.joinToString("\n") {
            "${clean(it.name)}\t${clean(it.number)}"
        }).apply()

    var callTimes: List<Long>
        get() = (p.getString("callTimes", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }
        set(v) = p.edit().putString("callTimes", v.joinToString(",")).apply()

    // ---- State while Seenu has turned the sound on ----

    /** True while Seenu has switched silent off. commit() so it survives the app being killed. */
    var active: Boolean
        get() = p.getBoolean("active", false)
        set(v) { p.edit().putBoolean("active", v).commit() }

    var restoreAfterCall: Boolean
        get() = p.getBoolean("restoreAfterCall", false)
        set(v) { p.edit().putBoolean("restoreAfterCall", v).commit() }

    var savedRingerMode: Int
        get() = p.getInt("savedRingerMode", -1)
        set(v) { p.edit().putInt("savedRingerMode", v).commit() }

    var savedRingVolume: Int
        get() = p.getInt("savedRingVolume", -1)
        set(v) { p.edit().putInt("savedRingVolume", v).commit() }

    var savedNotificationVolume: Int
        get() = p.getInt("savedNotificationVolume", -1)
        set(v) { p.edit().putInt("savedNotificationVolume", v).commit() }

    var savedInterruptionFilter: Int
        get() = p.getInt("savedInterruptionFilter", -1)
        set(v) { p.edit().putInt("savedInterruptionFilter", v).commit() }

    /** True while a Mom/Dad call is ringing loudly; if it ends unanswered, Seenu speaks. */
    var wakeCallRinging: Boolean
        get() = p.getBoolean("wakeCallRinging", false)
        set(v) { p.edit().putBoolean("wakeCallRinging", v).commit() }

    var lastWakeCaller: String
        get() = p.getString("lastWakeCaller", "") ?: ""
        set(v) { p.edit().putString("lastWakeCaller", v).commit() }

    var savedAlarmVolume: Int
        get() = p.getInt("savedAlarmVolume", -1)
        set(v) { p.edit().putInt("savedAlarmVolume", v).commit() }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim()

    companion object {
        const val DEFAULT_WAKE_WORDS = "Good morning, Mano. It's time to wake up. {caller} is calling you."
    }
}
