package com.jarvis.assistant

/** A person whose calls can wake you up (Mom, Dad). */
data class WakeContact(val name: String, val number: String)

/**
 * Pure rules for morning wake-up mode. No Android code here, so it can be
 * tested on the laptop (see WakeRulesTest).
 */
object WakeRules {

    /** Calls from Mom/Dad count together only if they come within this time. */
    const val COUNT_WINDOW_MS = 30 * 60 * 1000L

    /** True if [hour] (0-23) is inside [startHour, endHour). Example: 5..9 means 5:00 to 8:59. */
    fun inTimeWindow(hour: Int, startHour: Int, endHour: Int): Boolean =
        hour >= startHour && hour < endHour

    /** Last 10 digits of a phone number, so "+91 98765 43210" and "098765-43210" match. */
    fun digits(number: String): String = number.filter { it.isDigit() }.takeLast(10)

    fun sameNumber(a: String, b: String): Boolean {
        val x = digits(a)
        val y = digits(b)
        return x.length >= 7 && x == y
    }

    fun normalName(name: String): String = name.trim().lowercase().replace(Regex("\\s+"), " ")

    fun findByNumber(contacts: List<WakeContact>, number: String): WakeContact? =
        contacts.firstOrNull { sameNumber(it.number, number) }

    /** WhatsApp notifications show the contact name, not the number. */
    fun findByName(contacts: List<WakeContact>, name: String): WakeContact? {
        val n = normalName(name)
        if (n.isEmpty()) return null
        return contacts.firstOrNull { normalName(it.name) == n }
    }

    /**
     * Adds a call at [now] to the earlier call times, drops calls older than
     * [COUNT_WINDOW_MS], and says whether the number of calls reached [callsNeeded].
     */
    fun registerCall(previous: List<Long>, now: Long, callsNeeded: Int): Pair<List<Long>, Boolean> {
        val kept = previous.filter { now - it in 0..COUNT_WINDOW_MS } + now
        return kept to (kept.size >= callsNeeded.coerceAtLeast(1))
    }

    private val awakePhrases = listOf(
        "awake", "woke", "i'm up", "i am up", "im up", "i got up", "stop", "enough", "okay seenu", "ok seenu", "okay jarvis", "ok jarvis"
    )

    /** True if what you said means "I'm awake", e.g. "I'm awake", "I woke up", "stop". */
    fun isAwakePhrase(heard: String): Boolean {
        val t = heard.lowercase()
        return awakePhrases.any { t.contains(it) }
    }

    /** WhatsApp incoming-call notification text looks like "Incoming voice call". */
    fun looksLikeIncomingWhatsAppCall(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("incoming") && t.contains("call")
    }
}
