package com.jarvis.assistant.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.JarvisLog
import com.jarvis.assistant.Replies
import com.jarvis.assistant.ReplyRules
import com.jarvis.assistant.SoundController
import com.jarvis.assistant.Store
import com.jarvis.assistant.WakeUp
import java.util.Calendar

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val tick = LocalResumeTick.current

    SeenuPage(title = "Seenu", eyebrow = "your family helper") {
        MasterSwitchCard(store, tick)
        StatusCard(store, tick)
        TodayInfoCard(store, tick)
    }
}

/** The big main switch: everything ON or everything OFF. */
@Composable
private fun MasterSwitchCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var on by remember(tick) { mutableStateOf(store.masterOn) }
    fun toggle(newValue: Boolean) {
        store.masterOn = newValue
        on = newValue
        if (!newValue) {
            // Undo anything Seenu is doing right now.
            Replies.cancelPendingSms(context, log = false)
            WakeUp.endWakeScreen(context, "Seenu switched OFF")
            SoundController.restore(context, store, "Seenu switched OFF")
        }
        JarvisLog.add(context, if (newValue) "Seenu switched ON (main button)" else "Seenu switched OFF (main button)")
        Toast.makeText(context, if (newValue) "Seenu is ON" else "Seenu is OFF — it will do nothing", Toast.LENGTH_SHORT).show()
    }
    // ON = the big gradient panel, OFF = dark panel with a red border.
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (on) Modifier.background(Seenu.Gradient)
                else Modifier.background(Seenu.Panel).border(1.dp, Seenu.Red, shape)
            )
            .toggleable(value = on, role = Role.Switch, onValueChange = ::toggle)
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            MonoLabel(
                if (on) "● live · main switch" else "○ stopped · main switch",
                color = if (on) Seenu.accent.onGradient.copy(alpha = 0.75f) else Seenu.Red,
            )
            Text(
                if (on) "SEENU IS ON" else "SEENU IS OFF",
                fontFamily = Seenu.Anton, fontSize = 40.sp, lineHeight = 44.sp,
                color = if (on) Seenu.accent.onGradient else Seenu.Text,
                modifier = Modifier.padding(vertical = 2.dp),
            )
            Text(
                if (on) "Wake-up, replies, SMS and popups are working." else "Nothing works until you turn it on.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (on) Seenu.accent.onGradient.copy(alpha = 0.85f) else Seenu.Muted,
            )
        }
        Switch(
            checked = on, onCheckedChange = null, // the whole panel is the switch
            colors = SwitchDefaults.colors(
                checkedThumbColor = Seenu.accent.c3, checkedTrackColor = Seenu.Void,
                checkedBorderColor = Seenu.Void,
                uncheckedThumbColor = Seenu.Red, uncheckedTrackColor = Seenu.Void,
                uncheckedBorderColor = Seenu.Red,
            ),
        )
    }
}

/** Your status (Class, Work, …) and until when. Replies use it. */
@Composable
private fun StatusCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var statusKey by remember(tick) { mutableStateOf(if (store.statusActive()) store.statusKey else "") }
    var summary by remember(tick) { mutableStateOf(statusSummary(store)) }
    var untilText by rememberSaveable { mutableStateOf("") }

    SectionCard(title = "📍 Your status", subtitle = summary) {
        NumberField("Until hour (0-23). Empty = 2 hours", untilText, { untilText = it }, Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReplyRules.statuses.forEach { s ->
                FilterChip(
                    selected = statusKey == s.key,
                    onClick = {
                        store.statusUntil = untilMillis(untilText.toIntOrNull())
                        store.statusKey = s.key
                        statusKey = s.key
                        summary = statusSummary(store)
                        JarvisLog.add(context, "Status set: ${s.en}")
                    },
                    label = { Text(s.label) },
                )
            }
        }
        if (statusKey.isNotEmpty()) {
            SeenuOutlinedButton(onClick = {
                store.statusKey = ""
                store.statusUntil = 0
                statusKey = ""
                summary = statusSummary(store)
            }) { Text("Clear status") }
        }
    }
}

private fun statusSummary(store: Store): String {
    if (!store.statusActive()) {
        return if (store.replyOnlyWhenCalled) "None. Seenu replies only when they say \"Seenu\" (and says you're away from the phone)."
        else "None. Replies say you're away from the phone."
    }
    val (s, until) = Replies.currentStatus(store)
    return "Now: ${s.en}" + (until?.let { " until ${ReplyRules.hourEn(it)}" } ?: "")
}

/** Hour 0-23 today (or tomorrow if already past); null = 2 hours from now. */
private fun untilMillis(hour: Int?): Long {
    val now = System.currentTimeMillis()
    if (hour == null || hour !in 0..23) return now + 2 * 60 * 60 * 1000L
    val c = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_MONTH, 1)
    return c.timeInMillis
}

/** Today's info for Mom & Dad. Each line gets the time automatically. */
@Composable
private fun TodayInfoCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var note by remember(tick) { mutableStateOf(store.familyNote) }
    var draft by rememberSaveable { mutableStateOf("") }
    val lines = ReplyRules.noteLines(note)

    fun nowHm(): Pair<Int, Int> = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) }

    /** Adds a line with the time, remembers it for next time, and tells Amma if she asked. */
    fun addNow(text: String, showToast: Boolean) {
        val t = text.trim()
        if (t.isEmpty()) return
        val (h, m) = nowHm()
        store.addTodayInfo(t, h, m)
        note = store.familyNote
        if (showToast) Toast.makeText(context, "Added: ${ReplyRules.noteLines(note).last()}", Toast.LENGTH_SHORT).show()
        Replies.tryFollowUps(context, t, ReplyRules.timeLabel(h, m))
    }
    fun add() {
        addNow(draft, showToast = false)
        draft = ""
    }

    // Suggestions: your own habits around this hour first, then ideas for this time of day.
    val suggestions = remember(note, tick) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        ReplyRules.suggestNotes(store.noteHistory, hour, java.time.LocalDate.now().toEpochDay(), note)
    }

    SectionCard(
        title = "📝 Today's info for Mom & Dad",
        subtitle = "Seenu uses this to answer them. The time is added for you. Clears at midnight.",
    ) {
        if (lines.isEmpty()) {
            Text("Nothing yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            // Small, bounded list (a few lines): a plain Column is cheaper than a lazy list.
            lines.forEachIndexed { i, line ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(line, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    IconButton(onClick = {
                        store.familyNote = ReplyRules.removeNoteLine(note, i)
                        note = store.familyNote
                    }) { Text("✕") }
                }
            }
        }
        if (suggestions.isNotEmpty()) {
            MonoLabel("// quick add · tap one")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { s ->
                    SuggestionChip(
                        onClick = { addNow(s, showToast = true) },
                        label = { Text("${ReplyRules.emojiFor(s)}  $s") },
                    )
                }
            }
        }
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("Or type it: e.g. going to library") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton(onClick = ::add, enabled = draft.isNotBlank()) { Text("➕ Add") }
            SeenuTonalButton(onClick = {
                addNow(ReplyRules.mealFor(nowHm().first), showToast = true)
            }) { Text("🍛 I ate now") }
            if (lines.isNotEmpty()) {
                SeenuOutlinedButton(onClick = {
                    store.familyNote = ""
                    note = ""
                }) { Text("Clear all") }
            }
        }
    }
}
