package com.jarvis.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * What Gemini decided: urgent (alert you, don't reply) or a reply text.
 * [tellMe] = note for you when Mom/Dad ask you to DO something ("Amma wants you to call her"), else "".
 * [askMe]  = question for you when Mom/Dad ask something Seenu doesn't know ("Amma asks: did you eat?"), else "".
 */
data class AiAnswer(val urgent: Boolean, val reply: String, val tellMe: String = "", val askMe: String = "")

/** Follow-up after you answered: does your answer answer Mom's question, and what to tell her. */
data class FollowUp(val answers: Boolean, val reply: String)

/**
 * Asks Gemini (free API key) to write short replies to Mom/Dad in the same language.
 * Runs on a background thread. Returns null on any problem, then Seenu uses the normal template.
 */
object Gemini {
    // Fastest free model; Google recommends it for short replies/translation. Hydrogen "thinks" for 12-25+ s.
    const val MODEL = "gemini-3.5-flash-lite"
    private const val URL_BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 25_000

    /** Last error, shown in the app's test box. */
    @Volatile var lastError: String = ""

    // ---------- 1) Reply to Mom/Dad's message ----------

    fun ask(
        apiKey: String,
        me: String,
        caller: String,
        status: Status,
        untilHour: Int?,
        recentMessages: List<String>,
        note: String = "",
    ): AiAnswer? {
        if (apiKey.isBlank() || recentMessages.isEmpty()) return null
        val statusText = if (untilHour != null) "${status.en} until ${ReplyRules.hourEn(untilHour)}" else status.en
        val noteText = if (note.isNotBlank()) {
            "Today's notes from $me, each with the time he wrote it (newest last; use the time when it helps):\n$note"
        } else "No other facts for today."
        val system = """
            You are Seenu, a friendly assistant that answers WhatsApp messages for $me while $me is busy.
            You are writing to $caller, who is $me's parent. Talk ABOUT $me in the third person (he/him). Never pretend to be $me.
            Facts: $me is $statusText. He will call or reply ${if (untilHour != null) "after ${ReplyRules.hourEn(untilHour)}" else "soon"}.
            $noteText
            Rules:
            - Reply in the SAME language as $caller's last message, and ONLY that language:
              English message -> reply fully in English.
              Tanglish message (Tamil words in English letters) -> reply fully in Tanglish, no English sentences.
              Tamil letters -> reply in Tanglish.
            - Answer what $caller ACTUALLY said, like a caring person would:
              greeting -> greet back warmly; a request ("call me") -> say you will tell $me;
              a question you can answer from the facts -> answer it.
            - NEVER give false information. Use ONLY the facts above. Never guess.
              No new facts, times, places, plans or promises beyond the facts above.
            - If $caller asks something about $me that the facts do NOT answer (did he eat, is he coming home,
              did he reach, etc.): say you don't know and you will ask $me and tell them
              (Tanglish: "Theriyadhu Amma, Mano kitta kettu solren."), and put the question for $me in "ask_me".
              "ask_me" must ALWAYS be translated to simple ENGLISH, like "Amma asks: did you eat?"
              (never copy the Tanglish words).
            - PRIVACY: never say or guess who $me is talking to, chatting with, or with; his other chats,
              calls, contacts, apps, phone or online activity. If asked, politely say you don't know and
              $me will tell them himself. Do NOT put privacy questions in "ask_me".
            - Do not start every reply the same way. Vary the wording. Do not repeat an earlier Seenu reply.
              Mention the status only when it helps, and NOT again if it was already said in the recent chat.
            - If the last message is ONLY emoji (❤️😘😂🥰 etc.), reply in a short, playful, loving way,
              mostly with emoji and at most a few words, like "😄❤️ Mano kitta solren Amma!" or "🥰🥰".
              Do not mention the status for emoji.
            - 1 or 2 short, warm sentences. Under 150 characters. An emoji is fine sometimes.
            - Never talk about money, payments, UPI, bank, OTP or passwords.
            - If the message is about an emergency, health problem, accident, danger, or says it is urgent,
              set "urgent" to true and "reply" to "".
            - "tell_me": if $caller asks $me to DO something (call back, buy something, come home, bring something),
              write a short note for $me in simple English, like "Amma wants you to call her.". Otherwise "".
            Examples (status "in class until 4 PM", no other facts):
            - "Enga irukka da?" -> {"urgent": false, "reply": "Amma, Mano 4 mani varaikum class la irukaan. Apram call panuvaan.", "tell_me": "", "ask_me": ""}
            - "Mano saptan nu kettu solu" -> {"urgent": false, "reply": "Theriyadhu Amma, Mano kitta kettu solren.", "tell_me": "", "ask_me": "Amma asks: did you eat?"}
            - "Is he coming home for dinner?" -> {"urgent": false, "reply": "I don't know yet, Amma. I'll ask Mano and tell you.", "tell_me": "", "ask_me": "Amma asks: are you coming home for dinner?"}
            - "Good morning kanna" -> {"urgent": false, "reply": "Good morning Amma! 🌞 Mano class la irukaan, apram message panuvaan.", "tell_me": "", "ask_me": ""}
            - "❤️❤️" -> {"urgent": false, "reply": "🥰❤️ Mano kitta solren Amma!", "tell_me": "", "ask_me": ""}
            - "😂😂" -> {"urgent": false, "reply": "😄😄", "tell_me": "", "ask_me": ""}
            - "Call me when you are free" -> {"urgent": false, "reply": "Sure Amma, I'll tell Mano to call you after 4 PM.", "tell_me": "Amma wants you to call her when you are free.", "ask_me": ""}
            - "Mano yaar kitta pesitu irukaan?" -> {"urgent": false, "reply": "Adhu enakku theriyadhu Amma. Mano ve ungaluku solluvaan.", "tell_me": "", "ask_me": ""}
            - "Varum bodhu paal vaangitu vaa" -> {"urgent": false, "reply": "Seri Amma, paal vaanga solren.", "tell_me": "Amma wants you to buy milk on the way home.", "ask_me": ""}
            Example with notes "1:00 PM — ate lunch" and "6:30 PM — leaving college, home by 7":
            - "Saptiya? eppo varuva?" -> {"urgent": false, "reply": "Aama Amma, 1 mani ku saaptaan. 7 mani ku veetuku varuvaan.", "tell_me": "", "ask_me": ""}
            Answer ONLY with JSON: {"urgent": true or false, "reply": "...", "tell_me": "...", "ask_me": "..."}
        """.trimIndent()
        val user = "Recent WhatsApp chat, oldest first. Answer $caller's LAST message:\n" +
            recentMessages.joinToString("\n")
        val json = callJson(apiKey, system, user) ?: return null
        return AiAnswer(
            json.optBoolean("urgent", false),
            json.optString("reply", "").trim(),
            json.optString("tell_me", "").trim().take(120),
            json.optString("ask_me", "").trim().take(120)
        )
    }

    // ---------- 2) Follow-up: you answered Mom's question ----------

    /**
     * Earlier, [caller] asked [theirMessage] and Seenu said it would ask you.
     * Now you wrote [myAnswer] at [answerTime]. Should Seenu tell them, and what?
     */
    fun followUp(
        apiKey: String,
        me: String,
        caller: String,
        theirMessage: String,
        question: String,
        myAnswer: String,
        answerTime: String,
        minutesAgo: Long,
    ): FollowUp? {
        if (apiKey.isBlank()) return null
        val system = """
            You are Seenu, a friendly assistant for $me. Earlier, $caller ($me's parent) sent: "$theirMessage".
            You told $caller you would ask $me. The question for $me was: "$question".
            Now $me wrote this note at $answerTime ($minutesAgo minutes ago): "$myAnswer".
            Decide if $me's note answers $caller's question.
            - If yes: write a short, warm message to $caller giving the answer, in the SAME language as
              $caller's message (Tanglish stays Tanglish, English stays English). Talk about $me in the third person.
              If it happened within the last 20 minutes, say "just now" (Tanglish: "ippo dhaan").
              Use ONLY what $me wrote. Never add anything else.
            - If no (the note is about something else): answers = false, reply = "".
            Examples:
            - question "Amma asks: did you eat?", note "ate lunch" 2 minutes ago, message "Mano saptan nu kettu solu"
              -> {"answers": true, "reply": "Amma, Mano ippo dhaan saaptaan. 😊"}
            - question "Amma asks: did you eat?", note "going to library"
              -> {"answers": false, "reply": ""}
            Answer ONLY with JSON: {"answers": true or false, "reply": "..."}
        """.trimIndent()
        val json = callJson(apiKey, system, "Decide now.") ?: return null
        return FollowUp(json.optBoolean("answers", false), json.optString("reply", "").trim())
    }

    // ---------- Shared ----------

    /** Sends the request (with retries) and returns Gemini's JSON answer, or null. */
    private fun callJson(apiKey: String, system: String, user: String): JSONObject? {
        fun body(withThinking: Boolean) = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", user)))))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.8) // more variety, so replies don't all sound the same
                put("maxOutputTokens", 2048)
                put("responseMimeType", "application/json")
                if (withThinking) put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
            })
        }
        var result = post(apiKey, body(withThinking = true))
        // If this model does not accept the thinking setting, try once without it.
        if (result == null && lastError.startsWith("HTTP 400")) result = post(apiKey, body(withThinking = false))
        // Free model is sometimes busy (503) or rate-limited (429): wait a moment and try once more.
        if (result == null && (lastError.startsWith("HTTP 503") || lastError.startsWith("HTTP 429"))) {
            Thread.sleep(1500)
            result = post(apiKey, body(withThinking = true))
        }
        return result?.let { parse(it) }
    }

    private fun post(apiKey: String, body: JSONObject): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$URL_BASE$MODEL:generateContent").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            if (code != 200) {
                val err = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                lastError = "HTTP $code: " + (runCatching {
                    JSONObject(err).getJSONObject("error").getString("message")
                }.getOrNull() ?: err.take(200))
                return null
            }
            lastError = ""
            conn.inputStream.bufferedReader().readText()
        } catch (e: Exception) {
            lastError = "No connection: ${e.javaClass.simpleName}"
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Takes the model's JSON object out of the response. */
    private fun parse(response: String): JSONObject? {
        var finish = "?"
        var text = ""
        return try {
            val candidate = JSONObject(response).getJSONArray("candidates").getJSONObject(0)
            finish = candidate.optString("finishReason", "?")
            val parts = candidate.getJSONObject("content").getJSONArray("parts")
            text = (0 until parts.length()).map { parts.getJSONObject(it) }
                .filter { !it.optBoolean("thought", false) }
                .joinToString("") { it.optString("text") }
                .trim()
            // Take the {...} part even if Gemini adds ```json fences or extra words around it.
            JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))
        } catch (e: Exception) {
            lastError = "Could not read Gemini's answer (finish: $finish, text: \"${text.take(80)}\")"
            null
        }
    }

    /** Whole words only, so "hours." or "pray" are not blocked by mistake. */
    private val blocked = Regex(
        "https?://|www\\.|₹|\\b(rs|rupees?|money|pay|paid|payment|upi|gpay|phonepe|paytm|bank|otp|password|pin)\\b",
        RegexOption.IGNORE_CASE
    )

    /**
     * Safety check on a Gemini reply. Returns the final text (with the
     * [Seenu auto-reply] label), or null if it must not be sent.
     */
    fun checkedText(reply: String): String? {
        val r = reply.replace("\n", " ").trim()
        if (r.isBlank() || r.length > 220) return null
        if (blocked.containsMatchIn(r)) return null
        return if (r.startsWith(ReplyRules.PREFIX)) r else "${ReplyRules.PREFIX} $r"
    }

    fun checkedReply(answer: AiAnswer): String? = checkedText(answer.reply)
}
