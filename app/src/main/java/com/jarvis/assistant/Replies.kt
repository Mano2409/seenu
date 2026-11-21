package com.jarvis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import java.util.Calendar

/**
 * Replies to Mom & Dad:
 *  A) missed call -> SMS (after 30 s, unless you call back first)
 *  B) WhatsApp message -> reply in the same language, from the notification
 *  C) urgent words -> no reply, loud alert to you
 */
object Replies {
    private const val SMS_DELAY_MS = 30_000L
    private const val SMS_COOLDOWN_MS = 30 * 60_000L   // max 1 SMS per person per 30 min
    private const val CHAT_WINDOW_MS = 60 * 60_000L    // replies allowed for 60 min after the SMS
    private const val MAX_REPLIES = 15                 // per person per 60 min (stops runaway loops)
    private const val REPLY_GAP_MS = 30_000L           // wait at least 30 s between replies to one person

    /** Newest WhatsApp notification per person, and who has a delayed reply waiting. */
    private val latestSbn = mutableMapOf<String, StatusBarNotification>()
    private val retryScheduled = mutableSetOf<String>()
    private const val URGENT_COOLDOWN_MS = 5 * 60_000L
    private const val URGENT_CHANNEL = "urgent"

    private val main = Handler(Looper.getMainLooper())
    private var pendingSms: Runnable? = null

    /** Logs why a message got no reply (logcat tag JarvisReplies), for debugging over USB. */
    private fun skip(reason: String) {
        android.util.Log.i("JarvisReplies", "skip: $reason")
    }

    // ---------- A) Missed call -> SMS ----------

    fun onMissedCall(context: Context, contact: WakeContact) {
        val store = Store(context)
        if (!store.smsEnabled) return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (store.enabled && WakeRules.inTimeWindow(hour, store.startHour, store.endHour)) {
            JarvisLog.add(context, "${contact.name}: missed call in the morning, wake-up mode handles it (no SMS)")
            return
        }
        val chat = Chat(context, contact)
        val now = System.currentTimeMillis()
        if (now - chat.lastSmsAt < SMS_COOLDOWN_MS) {
            JarvisLog.add(context, "${contact.name}: missed call, SMS already sent in the last 30 min")
            return
        }
        cancelPendingSms(context, log = false)
        val job = Runnable {
            pendingSms = null
            sendMissedCallSms(context, contact)
        }
        pendingSms = job
        main.postDelayed(job, SMS_DELAY_MS)
        JarvisLog.add(context, "${contact.name}: missed call. SMS in 30 seconds unless you call back.")
    }

    /** You started or answered a call: do not send the waiting SMS. */
    fun cancelPendingSms(context: Context, log: Boolean = true) {
        val job = pendingSms ?: return
        main.removeCallbacks(job)
        pendingSms = null
        if (log) JarvisLog.add(context, "Waiting SMS cancelled: you made or took a call")
    }

    private fun sendMissedCallSms(context: Context, contact: WakeContact) {
        val store = Store(context)
        val chat = Chat(context, contact)
        val (status, until) = currentStatus(store)
        val text = ReplyRules.withLabel(
            ReplyRules.missedCallSms(chat.lang, store.myName, contact.name, status, until), store.replyLabel
        )
        try {
            val sms = smsManager(context)
            val parts = sms.divideMessage(text)
            val sent = PendingIntent.getBroadcast(
                context, 20,
                Intent(context, SmsSentReceiver::class.java).putExtra(SmsSentReceiver.EXTRA_NAME, contact.name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            sms.sendMultipartTextMessage(contact.number, null, parts, ArrayList(parts.map { sent }), null)
            val now = System.currentTimeMillis()
            chat.lastSmsAt = now
            chat.openUntil = now + CHAT_WINDOW_MS
            JarvisLog.add(context, "${contact.name}: SMS sent (${chat.lang.name.lowercase()})")
        } catch (e: Exception) {
            JarvisLog.add(context, "${contact.name}: SMS could NOT be sent: ${e.message}")
        }
    }

    private fun smsManager(context: Context): SmsManager {
        val base = context.getSystemService(SmsManager::class.java)
        val subId = SmsManager.getDefaultSmsSubscriptionId()
        return if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) base.createForSubscriptionId(subId) else base
    }

    // ---------- B) WhatsApp message -> reply ----------

    const val MESSAGES = "com.google.android.apps.messaging" // Google Messages (SMS + RCS)

    /** A chat notification from WhatsApp or Google Messages (SMS/RCS). Seenu replies with its Reply button. */
    fun onChatNotification(context: Context, sbn: StatusBarNotification) {
        val store = Store(context)
        val channel = if (sbn.packageName == MESSAGES) "SMS" else "WhatsApp"
        val enabled = if (channel == "SMS") store.smsRepliesEnabled else store.whatsAppRepliesEnabled
        if (!enabled) return skip("$channel replies switched off")
        val n = sbn.notification ?: return skip("$channel: empty notification")
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return skip("$channel: summary notification")
        if (n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_MISSED_CALL) return skip("$channel: call notification")
        val extras = n.extras ?: return skip("$channel: no extras")
        if (extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return skip("$channel: group chat") // never in groups

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return skip("$channel: no title")
        val title = rawTitle.replace(Regex("\\s*\\(\\d+ (new )?messages?\\)$"), "")
        val contact = WakeRules.findByName(store.contacts, title) ?: return skip("$channel: not Mom/Dad") // name not logged: privacy
        val replyAction = n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() } ?: return skip("${contact.name}: no reply button in notification")
        lastReplyAction[WakeRules.digits(contact.number)] = replyAction // for follow-ups later
        val last = lastMessage(extras, sbn.postTime) ?: return skip("${contact.name}: could not read message")
        val chat = Chat(context, contact)
        val now = System.currentTimeMillis()

        if (last.fromMe) {
            // You typed yourself (not Seenu's own text): Seenu stops for this chat.
            if (last.text != chat.lastSentText && chat.openUntil > now) {
                chat.openUntil = 0
                JarvisLog.add(context, "${contact.name}: you replied yourself, Seenu stops")
            }
            return skip("${contact.name}: newest message is from you")
        }
        if (last.time <= chat.lastHandledTime) return skip("${contact.name}: already handled") // notification only updated
        val d = WakeRules.digits(contact.number)
        latestSbn[d] = sbn
        val recent = recentMessages(extras, contact.name, store.myName).ifEmpty { listOf("${contact.name}: ${last.text}") }
        handleIncoming(
            context, store, contact, chat, last.text, last.time, recent, channel,
            send = { text -> sendDirectReply(context, replyAction, text) },
            retry = { latestSbn[d]?.let { onChatNotification(context, it) } },
        )
    }

    // ---------- Shared: decide and reply (WhatsApp or SMS) ----------

    private fun handleIncoming(
        context: Context, store: Store, contact: WakeContact, chat: Chat,
        message: String, time: Long, recent: List<String>, channel: String,
        send: (String) -> Boolean, retry: () -> Unit,
    ) {
        val now = System.currentTimeMillis()
        val d = WakeRules.digits(contact.number)
        val lang = ReplyRules.detectLanguage(message)
        chat.lang = lang // remembered for the next SMS
        val topic = ReplyRules.detectTopic(message)

        if (topic == Topic.URGENT) {
            chat.lastHandledTime = time
            alertUrgent(context, contact, chat)
            return
        }
        val busy = store.statusActive(now)
        val calledSeenu = ReplyRules.mentionsSeenu(message) // "Seenu, Mano enga?"
        val missedCallWindow = !store.replyOnlyWhenCalled && chat.openUntil > now
        if (!busy && !calledSeenu && !missedCallWindow) { // they wrote to YOU: you reply yourself
            chat.lastHandledTime = time
            return skip("${contact.name}: didn't call Seenu and no status, you reply yourself")
        }
        if (calledSeenu && !busy) JarvisLog.add(context, "${contact.name} called Seenu by name")
        if (ReplyRules.isAck(message)) { // "ok" / "seri" / 👍: nothing to answer, let the chat end
            chat.lastHandledTime = time
            return skip("${contact.name}: just ok/👍, no reply needed")
        }
        val wait = REPLY_GAP_MS - (now - chat.lastReplyAt)
        if (wait > 0) {
            // Too soon after Seenu's last reply: wait, then answer the NEWEST message (don't drop it).
            if (retryScheduled.add(d)) {
                main.postDelayed({
                    retryScheduled.remove(d)
                    retry()
                }, wait + 500)
            }
            return skip("${contact.name}: too soon after last reply, waiting ${wait / 1000} s")
        }
        chat.lastHandledTime = time

        if (now - chat.windowStart > CHAT_WINDOW_MS) {
            chat.windowStart = now
            chat.repliesInWindow = 0
        }
        if (chat.repliesInWindow >= MAX_REPLIES) {
            JarvisLog.add(context, "${contact.name}: reply limit reached (15 per hour), not replying")
            return
        }

        val (status, until) = currentStatus(store)
        val template = if (ReplyRules.isEmojiOnly(message)) "${ReplyRules.PREFIX} 😊❤️" // emoji -> emoji back
        else ReplyRules.reply(topic, lang, store.myName, contact.name, status, until) ?: return
        chat.lastReplyAt = now // reserve now, so a quick update does not reply twice

        val key = store.geminiKey
        val localNote = ReplyRules.requestNote(message, contact.name) // e.g. "Amma wants you to call."
        if (!store.geminiEnabled || key.isBlank()) {
            finishReply(context, contact, chat, channel, send, template, "template", lang, topic, message, localNote)
            return
        }
        // Ask Gemini on a background thread (internet), then send on the main thread.
        Thread {
            val ai = Gemini.ask(key, store.myName, contact.name, status, until, recent, store.familyNote)
            val checked = ai?.let { Gemini.checkedReply(it) }
            main.post {
                when {
                    ai != null && ai.urgent -> alertUrgent(context, contact, chat)
                    checked != null -> {
                        finishReply(
                            context, contact, chat, channel, send, checked, "Gemini", lang, topic, message,
                            ai.tellMe.ifBlank { localNote }
                        )
                        if (ai.askMe.isNotBlank()) askMe(context, contact, chat, ai.askMe, message)
                    }
                    else -> {
                        val why = if (ai == null) Gemini.lastError.ifBlank { "no answer" } else "reply failed safety check"
                        finishReply(
                            context, contact, chat, channel, send, template, "template ($why)", lang, topic, message, localNote
                        )
                    }
                }
            }
        }.start()
    }

    private fun finishReply(
        context: Context, contact: WakeContact, chat: Chat, channel: String, send: (String) -> Boolean,
        rawText: String, source: String, lang: Lang, topic: Topic, theirMessage: String, tellMe: String,
    ) {
        val text = ReplyRules.withLabel(rawText, Store(context).replyLabel) // your label choice
        if (send(text)) {
            chat.lastSentText = text
            chat.lastReplyAt = System.currentTimeMillis()
            chat.repliesInWindow = chat.repliesInWindow + 1
            lastChannel[WakeRules.digits(contact.number)] = channel
            JarvisLog.add(
                context,
                "${contact.name}: $channel (${lang.name.lowercase()}, ${topic.name.lowercase()}) -> replied by $source"
            )
            if (tellMe.isNotBlank()) showSilentPopup(context, contact, tellMe, theirMessage, text)
        } else {
            JarvisLog.add(context, "${contact.name}: $channel reply failed")
        }
    }

    /** Which way Mom/Dad last wrote (WhatsApp or SMS), so follow-ups use the same way. */
    private val lastChannel = mutableMapOf<String, String>()

    // ---------- Ask Mano: "Amma asks: did you eat?" -> your answer -> tell Amma ----------

    private const val PENDING_MAX_MS = 3 * 60 * 60_000L // forget a question after 3 hours
    private val lastReplyAction = mutableMapOf<String, Notification.Action>()

    /** Saves Mom/Dad's question and shows you a silent popup with a reply box. */
    private fun askMe(context: Context, contact: WakeContact, chat: Chat, question: String, theirMessage: String) {
        chat.pendingQuestion = question
        chat.pendingMessage = theirMessage
        chat.pendingAt = System.currentTimeMillis()
        JarvisLog.add(context, "${contact.name}: asked you a question. Waiting for your answer (3 h).")
        showAskPopup(context, contact, question, theirMessage)
    }

    fun showAskPopup(context: Context, contact: WakeContact, question: String, theirMessage: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        createSilentChannel(nm)
        val input = RemoteInput.Builder(AnswerReceiver.KEY_ANSWER).setLabel("Your answer for ${contact.name}").build()
        val answerIntent = PendingIntent.getBroadcast(
            context, 50 + (contact.number.hashCode() and 0xff),
            Intent(context, AnswerReceiver::class.java).putExtra(AnswerReceiver.EXTRA_DIGITS, WakeRules.digits(contact.number)),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT // mutable: the reply box adds your text
        )
        val reply = Notification.Action.Builder(null, "Answer", answerIntent).addRemoteInput(input).build()
        val popup = PopupData(true, WakeRules.digits(contact.number), contact.name, question, theirMessage, "")
        val details = "${contact.name} wrote: \"$theirMessage\"\nType your answer — Seenu will tell ${contact.name}. Or just ignore this."
        val notification = Notification.Builder(context, REQUEST_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("❓ $question")
            .setContentText(details)
            .setStyle(Notification.BigTextStyle().bigText(details))
            .setContentIntent(popupIntent(context, popup))
            .addAction(reply)
            .setAutoCancel(true)
            .setTimeoutAfter(PENDING_MAX_MS)
            .build()
        try {
            nm.notify(askNotificationId(contact), notification)
            PopupActivity.showIfPhoneInUse(context, popup)
        } catch (_: SecurityException) {
        }
    }

    fun askNotificationId(contact: WakeContact) = 70 + (contact.number.hashCode() and 0xff)
    fun tellNotificationId(contact: WakeContact) = 60 + (contact.number.hashCode() and 0xff)

    /** Tapping a Seenu notification opens the Seenu popup window. */
    private fun popupIntent(context: Context, d: PopupData): PendingIntent = PendingIntent.getActivity(
        context, (if (d.ask) 80 else 90) + (d.digits.hashCode() and 0xff),
        PopupActivity.intent(context, d),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * You added info or answered a popup. For each open question from Mom/Dad,
     * ask Gemini if your text answers it; if yes, tell them (WhatsApp, or SMS if WhatsApp is not possible).
     */
    fun tryFollowUps(context: Context, myText: String, timeLabel: String) {
        val app = context.applicationContext
        val store = Store(app)
        val key = store.geminiKey
        if (!store.masterOn || key.isBlank() || myText.isBlank()) return
        val now = System.currentTimeMillis()
        store.contacts.forEach { contact ->
            val chat = Chat(app, contact)
            if (chat.pendingQuestion.isBlank()) return@forEach
            if (now - chat.pendingAt > PENDING_MAX_MS) {
                chat.pendingQuestion = ""
                return@forEach
            }
            val question = chat.pendingQuestion
            val theirMessage = chat.pendingMessage
            Thread {
                val f = Gemini.followUp(key, store.myName, contact.name, theirMessage, question, myText, timeLabel, 0)
                val text = f?.takeIf { it.answers }?.let { Gemini.checkedText(it.reply) }
                main.post {
                    if (text == null) {
                        if (f == null) JarvisLog.add(app, "${contact.name}: could not check your answer (${Gemini.lastError})")
                        return@post
                    }
                    if (chat.pendingQuestion != question) return@post // already answered meanwhile
                    chat.pendingQuestion = ""
                    sendFollowUp(app, contact, chat, text)
                    app.getSystemService(NotificationManager::class.java).cancel(askNotificationId(contact))
                }
            }.start()
        }
    }

    /** You typed a quick reply in the Seenu popup: send it as-is (WhatsApp if possible, else SMS). */
    fun sendMyMessage(context: Context, contact: WakeContact, text: String) {
        val app = context.applicationContext
        sendFollowUp(app, contact, Chat(app, contact), text, label = false)
    }

    /** Sends a later message to Mom/Dad: WhatsApp if their chat notification is still there, else SMS. */
    private fun sendFollowUp(context: Context, contact: WakeContact, chat: Chat, rawText: String, label: Boolean = true) {
        val text = if (label) ReplyRules.withLabel(rawText, Store(context).replyLabel) else rawText // your label choice
        val action = lastReplyAction[WakeRules.digits(contact.number)]
        if (action != null && sendDirectReply(context, action, text)) {
            chat.lastSentText = text
            JarvisLog.add(context, "${contact.name}: told them your answer (${lastChannel[WakeRules.digits(contact.number)] ?: "chat"})")
            return
        }
        try {
            val sms = smsManager(context)
            sms.sendMultipartTextMessage(contact.number, null, sms.divideMessage(text), null, null)
            JarvisLog.add(context, "${contact.name}: told them your answer by SMS (WhatsApp chat not open)")
        } catch (e: Exception) {
            JarvisLog.add(context, "${contact.name}: could not send your answer: ${e.message}")
        }
    }

    private fun createSilentChannel(nm: NotificationManager) {
        nm.createNotificationChannel(
            NotificationChannel(REQUEST_CHANNEL, "Requests from Mom & Dad (silent popup)", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    // ---------- Silent popup: "Amma wants you to call her" ----------

    private const val REQUEST_CHANNEL = "requests_silent"

    /** Pops up on screen, but with NO sound and NO vibration (you may be in class). */
    fun showSilentPopup(context: Context, contact: WakeContact, tellMe: String, theirMessage: String, jarvisReply: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(REQUEST_CHANNEL, "Requests from Mom & Dad (silent popup)", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
        val seenuSaid = jarvisReply.removePrefix(ReplyRules.PREFIX).trim()
        val popup = PopupData(false, WakeRules.digits(contact.number), contact.name, tellMe, theirMessage, seenuSaid)
        val details = "${contact.name} wrote: \"$theirMessage\"\nSeenu replied: \"${jarvisReply.removePrefix(ReplyRules.PREFIX).trim()}\""
        val notification = Notification.Builder(context, REQUEST_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("💬 $tellMe")
            .setContentText(details)
            .setStyle(Notification.BigTextStyle().bigText(details))
            .setAutoCancel(true)
            .setContentIntent(popupIntent(context, popup)) // tap: Seenu popup (reply box + Open WhatsApp)
            .build()
        try {
            nm.notify(tellNotificationId(contact), notification)
            JarvisLog.add(context, "${contact.name}: silent popup for you: $tellMe")
            PopupActivity.showIfPhoneInUse(context, popup)
        } catch (_: SecurityException) {
        }
    }

    /** Last few messages of the chat, labelled, for Gemini's context. */
    @Suppress("DEPRECATION")
    private fun recentMessages(extras: Bundle, caller: String, me: String): List<String> {
        val bundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return emptyList()
        val mePerson = extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
        return bundles.takeLast(4).mapNotNull { it as? Bundle }.mapNotNull { b ->
            val text = b.getCharSequence("text")?.toString() ?: return@mapNotNull null
            val person = b.getParcelable<Person>("sender_person")
            val isMe = (b.getCharSequence("sender") == null && person == null) ||
                (person != null && mePerson != null && person.name == mePerson.name)
            if (isMe) "$me (or Seenu): $text" else "$caller: $text"
        }
    }

    private fun sendDirectReply(context: Context, action: Notification.Action, text: String): Boolean {
        val inputs = action.remoteInputs ?: return false
        val intent = Intent()
        val results = Bundle()
        inputs.forEach { results.putCharSequence(it.resultKey, text) }
        RemoteInput.addResultsToIntent(inputs, intent, results)
        return try {
            action.actionIntent.send(context, 0, intent)
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        }
    }

    private data class Message(val text: String, val time: Long, val fromMe: Boolean)

    /** Newest message in a WhatsApp chat notification (MessagingStyle), and whether you sent it. */
    @Suppress("DEPRECATION")
    private fun lastMessage(extras: Bundle, postTime: Long): Message? {
        val me = extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
        val bundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        val b = bundles?.lastOrNull() as? Bundle
        if (b == null) {
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return null
            return Message(text, postTime, fromMe = false)
        }
        val text = b.getCharSequence("text")?.toString() ?: return null
        val time = b.getLong("time", postTime)
        val sender = b.getCharSequence("sender")
        val senderPerson = b.getParcelable<Person>("sender_person")
        val fromMe = (sender == null && senderPerson == null) ||
            (senderPerson != null && me != null &&
                ((me.key != null && me.key == senderPerson.key) || me.name == senderPerson.name))
        return Message(text, time, fromMe)
    }

    // ---------- C) Urgent -> loud alert ----------

    private fun alertUrgent(context: Context, contact: WakeContact, chat: Chat) {
        val now = System.currentTimeMillis()
        if (now - chat.lastUrgentAt < URGENT_COOLDOWN_MS) return
        chat.lastUrgentAt = now
        JarvisLog.add(context, "${contact.name}: URGENT message. Seenu did not reply and alerted you.")
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(URGENT_CHANNEL, "Urgent from Mom & Dad", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build() // rings even on silent
                )
                enableVibration(true)
                setBypassDnd(true)
            }
        )
        val open = context.packageManager.getLaunchIntentForPackage(WakeUp.WHATSAPP)?.let {
            PendingIntent.getActivity(context, 30, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = Notification.Builder(context, URGENT_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("⚠️ ${contact.name} says it's URGENT")
            .setContentText("Open WhatsApp and reply now. Seenu did not answer.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setAutoCancel(true)
            .apply { if (open != null) setContentIntent(open) }
            .build()
        try {
            nm.notify(40 + (contact.number.hashCode() and 0xff), notification)
        } catch (_: SecurityException) {
        }
    }

    // ---------- Shared ----------

    /** Your status now, or "busy" if none. Returns (status, end hour or null). */
    fun currentStatus(store: Store): Pair<Status, Int?> {
        val now = System.currentTimeMillis()
        if (!store.statusActive(now)) return ReplyRules.AWAY to null // no status: honest "away from the phone"
        val hour = Calendar.getInstance().apply { timeInMillis = store.statusUntil }.get(Calendar.HOUR_OF_DAY)
        return ReplyRules.status(store.statusKey) to hour
    }

    /** Per-person memory (last SMS, chat window, language, ...). Kept on the phone only. */
    private class Chat(context: Context, contact: WakeContact) {
        private val p = context.applicationContext.getSharedPreferences("jarvis_chat", Context.MODE_PRIVATE)
        private val k = WakeRules.digits(contact.number)

        var lastSmsAt: Long by long("sms")
        var openUntil: Long by long("open")
        var lastHandledTime: Long by long("handled")
        var lastReplyAt: Long by long("reply")
        var windowStart: Long by long("window")
        var lastUrgentAt: Long by long("urgent")
        var repliesInWindow: Int
            get() = p.getInt("count_$k", 0)
            set(v) { p.edit().putInt("count_$k", v).commit() }
        var lastSentText: String
            get() = p.getString("sent_$k", "") ?: ""
            set(v) { p.edit().putString("sent_$k", v).commit() }
        var lang: Lang
            get() = if (p.getString("lang_$k", "") == Lang.TANGLISH.name) Lang.TANGLISH else Lang.ENGLISH
            set(v) { p.edit().putString("lang_$k", v.name).commit() }

        /** Open question for you ("Amma asks: did you eat?"), her original message, and when. */
        var pendingQuestion: String
            get() = p.getString("pq_$k", "") ?: ""
            set(v) { p.edit().putString("pq_$k", v).commit() }
        var pendingMessage: String
            get() = p.getString("pm_$k", "") ?: ""
            set(v) { p.edit().putString("pm_$k", v).commit() }
        var pendingAt: Long by long("pat")

        private fun long(name: String) = object : kotlin.properties.ReadWriteProperty<Any?, Long> {
            override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = p.getLong("${name}_$k", 0L)
            override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Long) {
                p.edit().putLong("${name}_$k", value).commit()
            }
        }
    }
}
