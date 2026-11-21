package com.jarvis.assistant.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.Gemini
import com.jarvis.assistant.Replies
import com.jarvis.assistant.ReplyRules
import com.jarvis.assistant.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RepliesScreen() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val tick = LocalResumeTick.current

    SeenuPage(title = "Replies", eyebrow = "talks to amma & appa for you") {
        ReplySwitchesCard(store, tick)
        LabelCard(store, tick)
        GeminiCard(store, tick)
        TryItCard(store)
    }
}

@Composable
private fun ReplySwitchesCard(store: Store, tick: Int) {
    var missedSms by remember(tick) { mutableStateOf(store.smsEnabled) }
    var whatsApp by remember(tick) { mutableStateOf(store.whatsAppRepliesEnabled) }
    var sms by remember(tick) { mutableStateOf(store.smsRepliesEnabled) }
    var onlyCalled by remember(tick) { mutableStateOf(store.replyOnlyWhenCalled) }
    SectionCard(
        title = "When Seenu replies",
        subtitle = (if (onlyCalled) "When Amma or Appa say \"Seenu\" (e.g. \"Seenu, Mano enga?\"), or while your status is on. "
            else "When they say \"Seenu\", while your status is on, or for 1 hour after a missed call. ") +
            "Same language as they wrote. Urgent messages: no reply, loud alert to you.",
    ) {
        SwitchRow(
            "🗣️ Only when they call Seenu", onlyCalled, { onlyCalled = it; store.replyOnlyWhenCalled = it },
            if (onlyCalled) "Other messages are for you: Seenu stays quiet." else "OFF: also replies for 1 hour after a missed call.",
        )
        SwitchRow("📞 Missed call → SMS", missedSms, { missedSms = it; store.smsEnabled = it }, "Not from 5 to 9 AM (wake-up mode).")
        SwitchRow("🟢 WhatsApp messages", whatsApp, { whatsApp = it; store.whatsAppRepliesEnabled = it }, "Needs WhatsApp notifications ON.")
        SwitchRow("✉️ SMS / chat in Google Messages", sms, { sms = it; store.smsRepliesEnabled = it })
    }
}

@Composable
private fun LabelCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var label by remember(tick) { mutableStateOf(store.replyLabel) }
    var custom by rememberSaveable { mutableStateOf("") }
    var name by remember(tick) { mutableStateOf(store.myName) }
    val example = ReplyRules.withLabel("${store.myName} class la irukaan, 5 mani ku apram pesuvaan.", label)

    SectionCard(title = "🏷️ How messages look", subtitle = "Example: $example") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReplyRules.labels.forEach { (value, title) ->
                FilterChip(
                    selected = label == value,
                    onClick = { label = value; store.replyLabel = value },
                    label = { Text(title) },
                )
            }
            if (ReplyRules.labels.none { it.first == label }) {
                FilterChip(selected = true, onClick = {}, label = { Text(label) })
            }
        }
        OutlinedTextField(
            value = custom, onValueChange = { custom = it },
            label = { Text("Your own label, e.g. Seenu:") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        SeenuOutlinedButton(onClick = {
            label = custom.trim(); store.replyLabel = label
            Toast.makeText(context, "Messages now start with: ${label.ifBlank { "(nothing)" }}", Toast.LENGTH_SHORT).show()
        }, enabled = custom.isNotBlank()) { Text("Use this label") }
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("Your name (used in replies)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        SeenuOutlinedButton(onClick = {
            store.myName = name.trim().ifEmpty { "Mano" }
            Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
        }) { Text("Save name") }
    }
}

@Composable
private fun GeminiCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var enabled by remember(tick) { mutableStateOf(store.geminiEnabled) }
    var hasKey by remember(tick) { mutableStateOf(store.geminiKey.isNotBlank()) }
    var keyDraft by remember { mutableStateOf("") } // never saved to screen state: it's a secret

    SectionCard(
        title = "🤖 Gemini AI replies",
        subtitle = if (hasKey) "Key saved ✅ on this phone only." else "Paste your free key from aistudio.google.com.",
    ) {
        SwitchRow("Use Gemini to write replies", enabled, { enabled = it; store.geminiEnabled = it }, "If it fails, Seenu uses simple templates.")
        OutlinedTextField(
            value = keyDraft, onValueChange = { keyDraft = it.trim() },
            label = { Text(if (hasKey) "Paste a new key to change" else "API key") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        ButtonRow {
            GradientButton(onClick = {
                if (keyDraft.length < 20) {
                    Toast.makeText(context, "That doesn't look like an API key", Toast.LENGTH_SHORT).show()
                } else {
                    store.geminiKey = keyDraft; hasKey = true; keyDraft = ""
                    Toast.makeText(context, "Key saved on this phone", Toast.LENGTH_SHORT).show()
                }
            }, enabled = keyDraft.isNotEmpty()) { Text("Save key") }
            if (hasKey) SeenuOutlinedButton(onClick = { store.geminiKey = ""; hasKey = false }) { Text("Remove key") }
        }
        Text(
            "Free key note: Google may use these messages to improve its AI.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Type a message like Mom would and see what Seenu would answer. Sends nothing. */
@Composable
private fun TryItCard(store: Store) {
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    SectionCard(title = "🧪 Try it", subtitle = "Sends nothing. Just shows the reply.") {
        OutlinedTextField(
            value = message, onValueChange = { message = it },
            label = { Text("Message like Amma, e.g. Enga irukka da?") }, modifier = Modifier.fillMaxWidth(),
        )
        GradientButton(enabled = message.isNotBlank() && !busy, onClick = {
            val msg = message
            val lang = ReplyRules.detectLanguage(msg)
            val topic = ReplyRules.detectTopic(msg)
            val (s, u) = Replies.currentStatus(store)
            val caller = store.contacts.firstOrNull()?.name ?: "Amma"
            val template = ReplyRules.reply(topic, lang, store.myName, caller, s, u)
            val head = "Language: ${lang.name.lowercase()} · Topic: ${topic.name.lowercase()}"
            val templateLine = "Template: " + (template?.let { ReplyRules.withLabel(it, store.replyLabel) }
                ?: "⚠️ URGENT: no reply, your phone alerts you loudly.")
            result = "$head\n$templateLine"
            val key = store.geminiKey
            if (template != null && store.geminiEnabled && key.isNotBlank()) {
                busy = true
                result = "$head\n$templateLine\n\nGemini: thinking…"
                scope.launch {
                    // Network call off the main thread.
                    val (secs, shown) = withContext(Dispatchers.IO) {
                        val started = System.currentTimeMillis()
                        val ai = Gemini.ask(key, store.myName, caller, s, u, listOf("$caller: $msg"), store.familyNote)
                        val text = when {
                            ai == null -> "❌ ${Gemini.lastError} (template would be used)"
                            ai.urgent -> "⚠️ URGENT: no reply, your phone alerts you."
                            else -> Gemini.checkedReply(ai)?.let { ReplyRules.withLabel(it, store.replyLabel) }
                                ?: "❌ Failed the safety check (template used)"
                        }
                        (System.currentTimeMillis() - started) / 1000.0 to text
                    }
                    result = "$head\n$templateLine\n\nGemini (%.1f s): %s".format(secs, shown)
                    busy = false
                }
            }
        }) { Text(if (busy) "Thinking…" else "What would Seenu reply?") }
        if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodyMedium)
    }
}
