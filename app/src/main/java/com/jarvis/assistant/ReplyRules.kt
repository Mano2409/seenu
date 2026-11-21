package com.jarvis.assistant

/** Which language Mom/Dad wrote in, so Seenu answers the same way. */
enum class Lang { ENGLISH, TANGLISH }

/** What the message is about. URGENT = Seenu does not reply, it alerts you. */
enum class Topic { URGENT, WHERE, WHEN, FOOD, OTHER }

/** A status you set, in both languages. Example: "in class" / "class la irukaan". */
data class Status(val key: String, val label: String, val en: String, val ta: String)

/**
 * Pure reply rules: language detection, topic detection and reply text.
 * No Android code, so it is tested on the laptop (ReplyRulesTest).
 */
object ReplyRules {
    const val PREFIX = "[Seenu auto-reply]"

    /** Label choices for messages Seenu sends: none, a small robot, or the full label. */
    val labels = listOf("" to "None", "🤖" to "🤖", PREFIX to "[Seenu auto-reply]")

    /** Replaces the built-in "[Seenu auto-reply]" with the label you chose ("" = no label). */
    fun withLabel(text: String, label: String): String {
        val body = text.trim().removePrefix(PREFIX).trim()
        return if (label.isBlank()) body else "$label $body"
    }

    val statuses = listOf(
        Status("busy", "Busy", "busy", "busy ah irukaan"),
        Status("class", "Class", "in class", "class la irukaan"),
        Status("work", "Work", "at work", "office la irukaan"),
        Status("meeting", "Meeting", "in a meeting", "meeting la irukaan"),
        Status("driving", "Driving", "driving", "vandi ottitu irukaan"),
        Status("sleeping", "Sleeping", "sleeping", "thoongitu irukaan"),
    )

    fun status(key: String): Status = statuses.firstOrNull { it.key == key } ?: statuses[0]

    /** Used when you set no status (e.g. Amma called Seenu by name): honest, no made-up "busy". */
    val AWAY = Status("away", "Away", "away from the phone", "phone kitta illa")

    /** Amma/Appa called Seenu by name: "Seenu, Mano enga?", "seenukitta kelu", "சீனு". */
    private val seenuName = Regex("(?i)(?<![a-z])(s+h?ee+nu+|chee+nu+)")
    fun mentionsSeenu(message: String): Boolean = seenuName.containsMatchIn(message) || "சீனு" in message

    // ---------- "I ate now" button ----------

    /** "1:20 PM" for hour 13, minute 20. */
    fun timeLabel(hour: Int, minute: Int): String {
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        return "%d:%02d %s".format(h12, minute, if (hour < 12) "AM" else "PM")
    }

    /** Today's info is one line per entry: "1:20 PM — ate lunch". */
    fun noteLines(note: String): List<String> = note.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** Adds an entry with the time you wrote it. */
    fun addNote(note: String, text: String, hour: Int, minute: Int): String {
        val t = text.replace("\n", " ").trim()
        if (t.isEmpty()) return note
        return (noteLines(note) + "${timeLabel(hour, minute)} — $t").joinToString("\n")
    }

    fun removeNoteLine(note: String, index: Int): String =
        noteLines(note).filterIndexed { i, _ -> i != index }.joinToString("\n")

    /** Which meal it is at this hour. */
    fun mealFor(hour: Int): String = when {
        hour < 11 -> "ate breakfast"
        hour < 16 -> "ate lunch"
        hour < 19 -> "had snacks"
        else -> "ate dinner"
    }

    fun isMeal(text: String) = text in listOf("ate breakfast", "ate lunch", "had snacks", "ate dinner")

    /** "I ate now" button: adds "1:15 PM — ate lunch", replacing an older entry for the same meal. */
    fun addMeal(note: String, hour: Int, minute: Int): String {
        val meal = mealFor(hour)
        val kept = noteLines(note).filterNot { it.endsWith("— $meal") }.joinToString("\n")
        return addNote(kept, meal, hour, minute)
    }

    // ---------- Quick suggestions for today's info ----------

    /** Something you wrote in today's info before: the words, around which hour, how often, last day used. */
    data class NoteUse(val text: String, val hour: Int, val count: Int, val day: Long)

    private const val MAX_HISTORY = 40

    /** Remembers what you wrote and when, so tomorrow it can be suggested at the same time. */
    fun recordNoteUse(history: List<NoteUse>, text: String, hour: Int, day: Long): List<NoteUse> {
        val t = text.replace("\n", " ").trim().lowercase()
        if (t.isEmpty() || t.length > 60) return history
        val i = history.indexOfFirst { it.text == t && hourGap(it.hour, hour) <= 2 }
        val updated = if (i >= 0) {
            val old = history[i]
            history.toMutableList().also { it[i] = NoteUse(t, hour, old.count + 1, day) }
        } else {
            history + NoteUse(t, hour, 1, day)
        }
        // Keep the most useful ones: used often and recently.
        return updated.sortedByDescending { it.count * 10 + it.day }.take(MAX_HISTORY)
    }

    /** Hours apart on a 24 h clock (23 and 1 are 2 apart). */
    fun hourGap(a: Int, b: Int): Int = minOf((a - b + 24) % 24, (b - a + 24) % 24)

    /** Good ideas for this time of day when Seenu has not learned your habits yet. */
    fun defaultSuggestions(hour: Int): List<String> = when (hour) {
        in 5..9 -> listOf("woke up", "getting ready", mealFor(hour), "going to college")
        in 10..12 -> listOf("in class", "studying", "in a meeting")
        in 13..15 -> listOf(mealFor(hour), "in class", "studying")
        in 16..18 -> listOf("on the way home", "reached home", mealFor(hour), "studying")
        in 19..21 -> listOf("studying", mealFor(hour), "reached home")
        else -> listOf("sleeping", "going to sleep", "studying")
    } + listOf("studying", "sleeping")

    /**
     * Up to [max] suggestions: first the things YOU usually write around this hour
     * (more often and more recently = higher), then normal ideas for this time of day.
     * Skips things already in today's info.
     */
    fun suggestNotes(history: List<NoteUse>, hour: Int, today: Long, note: String, max: Int = 6): List<String> {
        val already = noteLines(note).map { it.substringAfter("— ").lowercase() }.toSet()
        fun closeness(h: Int) = when (hourGap(h, hour)) { 0 -> 1.0; 1 -> 0.8; 2 -> 0.5; else -> 0.0 }
        fun recency(d: Long) = when (today - d) { in 0..7 -> 1.0; in 8..30 -> 0.6; else -> 0.3 }
        val learned = history
            .map { it to it.count * closeness(it.hour) * recency(it.day) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first.text }
        return (learned + defaultSuggestions(hour)).distinct().filter { it !in already }.take(max)
    }

    /** A little emoji for a suggestion chip (only for show; the note itself has no emoji). */
    fun emojiFor(text: String): String {
        val t = text.lowercase()
        return when {
            "sleep" in t -> "😴"
            "study" in t || "library" in t || "exam" in t -> "📚"
            "class" in t || "college" in t || "school" in t -> "🏫"
            "ate" in t || "lunch" in t || "dinner" in t || "breakfast" in t || "snack" in t -> "🍛"
            "way" in t || "going" in t || "travel" in t || "bus" in t -> "🚌" // before "home": "on the way home"
            "home" in t -> "🏠"
            "woke" in t -> "☀️"
            "ready" in t || "bath" in t -> "🚿"
            "meeting" in t || "work" in t || "office" in t -> "💼"
            "gym" in t || "walk" in t || "play" in t -> "💪"
            else -> "📝"
        }
    }

    // ---------- Emoji and "ok" messages ----------

    /** Only emoji / symbols, no letters or numbers (e.g. "❤️😘", "😂😂"). */
    fun isEmojiOnly(text: String): Boolean {
        val t = text.trim()
        return t.isNotEmpty() && t.none { it.isLetterOrDigit() }
    }

    private val acks = setOf(
        "ok", "okay", "okk", "okkk", "k", "kk", "seri", "sari", "sariii", "serii", "hmm", "hm", "hmmm", "mm",
        "ok ma", "ok da", "ok pa", "seri da", "seri ma", "sari da", "fine", "done", "thanks", "thank you", "tq"
    )
    private val ackEmoji = setOf("👍", "👌", "🙏", "👍🏻", "👍🏼", "🙏🏻", "🙏🏼", "✅", "🆗")

    /** Just "ok" / "seri" / 👍 — nothing to answer, so Seenu stays quiet (no endless back-and-forth). */
    fun isAck(text: String): Boolean {
        val t = text.trim().lowercase().trimEnd('.', '!', ' ')
        if (t in acks) return true
        return isEmojiOnly(t) && t.replace(" ", "").let { s -> ackEmoji.any { s.replace(it, "").isEmpty() } }
    }

    // ---------- Language ----------

    private val tanglishWords = setOf(
        "enga", "engae", "enge", "engey", "engay", "yenga", "yanga", "yengae", "irukka", "iruka", "irukiya", "irukinga", "irukeenga", "iruken", "irukaan",
        "eppo", "epo", "eppadi", "epdi", "sapta", "saptiya", "saapta", "saaptiya", "sapdu", "saapdu",
        "sapadu", "saapadu", "saapaadu", "vaa", "vaada", "vada", "vandhu", "vara", "varra", "varuviya",
        "varen", "po", "poi", "ponga", "paaru", "pannu", "panna", "panra", "panniya", "aachu", "achu",
        "illa", "illai", "seri", "sari", "enna", "ennachu", "yen", "yenna", "kanna", "chellam", "da", "di",
        "ma", "pa", "thambi", "veetuku", "veetukku", "veedu", "kelambu", "kilambu", "kelambitiya",
        "theriyuma", "sollu", "sollunga", "nalla", "nallaa", "romba", "konjam", "ippo", "ipo", "inniku",
        "innaiku", "naalaiku", "nalaiku", "pesu", "pesunga", "mudinja", "thoongu", "thoongitiya",
        "ezhundhiru", "kooptu", "koopdu", "edu", "edukala", "yaaru", "evlo", "aana", "unakku", "unaku",
        "nee", "naan", "nan", "namma", "avan", "avanga", "ungalukku", "avasaram", "udane", "seekiram", "sikiram",
        "saptan", "saaptan", "saptaan", "saaptaan", "saapten", "sapten", "saptiyaa", "eiruka", "irukan",
        "pannitu", "vanthutiya", "vandhutiya", "poitiya", "kelambitya", "thoongitiya", "aaa", "ahh"
    )

    private fun words(text: String): List<String> =
        Regex("[a-zA-Z']+").findAll(text.lowercase()).map { it.value }.toList()

    /** Tamil letters or common Tanglish words -> Tanglish. Otherwise English. */
    fun detectLanguage(text: String): Lang {
        if (text.any { it in '஀'..'௿' }) return Lang.TANGLISH
        return if (words(text).any { it in tanglishWords }) Lang.TANGLISH else Lang.ENGLISH
    }

    // ---------- Topic ----------

    private val urgent = listOf(
        "urgent", "emergency", "hospital", "accident", "ambulance", "sos", "help me", "call me now",
        "call now", "immediately", "avasaram", "avasara", "udane", "udanae", "seekiram call", "sikiram call"
    )
    private val where = listOf(
        "where", "enga", "engae", "enge", "engey", "engay", "yenga", "yanga", "yengae", "location"
    )
    private val whenWords = listOf(
        "when", "what time", "eppo", "epo", "call me", "call pannu", "call panu", "call panna", "call back", "koopdu",
        "kooptu", "pesu", "pesanum", "come home", "coming home", "veetuku", "veetukku", "varuviya", "varra",
        "kelambu", "kilambu"
    )
    private val food = listOf(
        "eat", "ate", "eaten", "lunch", "dinner", "breakfast", "food", "sapta", "saptiya", "saapta",
        "saaptiya", "sapdu", "saapdu", "sapadu", "saapadu", "saapaadu", "tiffin"
    )

    /** Phrases with a space are matched inside the text; single words must be a whole word. */
    private fun matches(text: String, list: List<String>): Boolean {
        val t = text.lowercase()
        val w = words(text).toSet()
        return list.any { if (' ' in it) t.contains(it) else it in w }
    }

    private val callRequest = listOf(
        "call me", "call back", "call pannu", "call panu", "call panna", "call pannu", "phone pannu", "phone panna",
        "koopdu", "kooptu", "call solu", "call sollu", "pesa solu", "pesa sollu"
    )

    /** Note for you when Mom/Dad ask you to call (used if Gemini is off or fails). "" if not a request. */
    fun requestNote(text: String, caller: String): String =
        if (matches(text, callRequest)) "$caller wants you to call." else ""

    fun detectTopic(text: String): Topic = when {
        matches(text, urgent) -> Topic.URGENT
        matches(text, where) -> Topic.WHERE
        matches(text, whenWords) -> Topic.WHEN
        matches(text, food) -> Topic.FOOD
        else -> Topic.OTHER
    }

    // ---------- Reply text ----------

    fun hourEn(h: Int): String = when {
        h == 0 || h == 24 -> "12 AM"
        h < 12 -> "$h AM"
        h == 12 -> "12 PM"
        else -> "${h - 12} PM"
    }

    fun hourTa(h: Int): String = "${if (h % 12 == 0) 12 else h % 12} mani"

    /**
     * Reply to a WhatsApp message. Returns null for URGENT (Seenu must not answer that).
     * [me] = your name, [untilHour] = end of your status (0-23) or null.
     */
    fun reply(topic: Topic, lang: Lang, me: String, caller: String, status: Status, untilHour: Int?): String? {
        if (topic == Topic.URGENT) return null
        val u = untilHour
        val text = if (lang == Lang.ENGLISH) when (topic) {
            Topic.WHERE ->
                if (u != null) "Hi $caller, $me is ${status.en} until ${hourEn(u)}. He will call you after."
                else "Hi $caller, $me is ${status.en} right now. He will call you soon."
            Topic.WHEN ->
                if (u != null) "$me will call you after ${hourEn(u)}."
                else "$me will call you back soon."
            Topic.FOOD -> "$me is ${status.en} now. I will remind him to eat. He will reply soon."
            else -> "$me is ${status.en} now. He will reply soon."
        } else when (topic) {
            Topic.WHERE ->
                if (u != null) "$caller, $me ${hourTa(u)} varaikum ${status.ta}. Apram call panuvaan."
                else "$caller, $me ippo ${status.ta}. Seekiram call panuvaan."
            Topic.WHEN ->
                if (u != null) "$me ${hourTa(u)} ku apram call panuvaan."
                else "$me seekiram call panuvaan."
            Topic.FOOD -> "$me ippo ${status.ta}. Saapda solren. Seekiram reply panuvaan."
            else -> "$me ippo ${status.ta}. Seekiram reply panuvaan."
        }
        return "$PREFIX $text"
    }

    /** The SMS after a missed call. */
    fun missedCallSms(lang: Lang, me: String, caller: String, status: Status, untilHour: Int?): String {
        val u = untilHour
        val text = if (lang == Lang.ENGLISH) {
            if (u != null) "Hi $caller, $me is ${status.en} until ${hourEn(u)}. He will call you back after that."
            else "Hi $caller, $me is ${status.en} right now. He will call you back soon."
        } else {
            if (u != null) "$caller, $me ${hourTa(u)} varaikum ${status.ta}. Apram call panuvaan."
            else "$caller, $me ippo ${status.ta}. Seekiram call panuvaan."
        }
        return "$PREFIX $text"
    }
}
