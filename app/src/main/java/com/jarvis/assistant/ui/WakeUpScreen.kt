package com.jarvis.assistant.ui

import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.JarvisVoice
import com.jarvis.assistant.SoundController
import com.jarvis.assistant.Store
import com.jarvis.assistant.WakeScreenActivity
import com.jarvis.assistant.WakeUp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

@Composable
fun WakeUpScreen() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val tick = LocalResumeTick.current

    SeenuPage(title = "Wake-up", eyebrow = "5–9 am · mom & dad calls") {
        WakeModeCard(store, tick)
        WakeVoiceCard(store, tick)
        VoicePickerCard(store)
        WakeTestCard(store, tick)
    }
}

@Composable
private fun WakeModeCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var enabled by remember(tick) { mutableStateOf(store.enabled) }
    var from by rememberSaveable(tick) { mutableStateOf(store.startHour.toString()) }
    var to by rememberSaveable(tick) { mutableStateOf(store.endHour.toString()) }
    var calls by rememberSaveable(tick) { mutableStateOf(store.callsNeeded.toString()) }

    SectionCard(
        title = "Wake-up mode",
        subtitle = "From ${store.startHour}:00 to ${store.endHour}:00, the ${ordinal(store.callsNeeded)} call from Mom or Dad " +
            "within 30 minutes (normal or WhatsApp) turns silent off and sets full volume.",
    ) {
        SwitchRow("Wake-up mode ON", enabled, { enabled = it; store.enabled = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("From", from, { from = it }, Modifier.weight(1f))
            NumberField("To", to, { to = it }, Modifier.weight(1f))
            NumberField("Calls", calls, { calls = it }, Modifier.weight(1f))
        }
        GradientButton(onClick = {
            val s = from.toIntOrNull(); val e = to.toIntOrNull(); val n = calls.toIntOrNull()
            if (s == null || e == null || n == null || s !in 0..23 || e !in 1..24 || s >= e || n !in 1..5) {
                Toast.makeText(context, "Check: hours 0-24, From smaller than To, calls 1-5", Toast.LENGTH_LONG).show()
            } else {
                store.startHour = s; store.endHour = e; store.callsNeeded = n
                Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
            }
        }) { Text("Save times") }
    }
}

@Composable
private fun WakeVoiceCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var speak by remember(tick) { mutableStateOf(store.speakIfMissed) }
    var words by rememberSaveable(tick) { mutableStateOf(store.wakeWords) }

    SectionCard(
        title = "🗣️ Wake-up voice",
        subtitle = "If you don't answer the loud call, Seenu talks until you say \"I'm awake\", \"stop\" or \"OK Seenu\".",
    ) {
        SwitchRow("Talk to wake me up", speak, { speak = it; store.speakIfMissed = it })
        OutlinedTextField(
            value = words, onValueChange = { words = it },
            label = { Text("What Seenu says ({caller} = Mom's or Dad's name)") },
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeenuOutlinedButton(onClick = {
                store.wakeWords = words.trim().ifEmpty { Store.DEFAULT_WAKE_WORDS }
                Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
            }) { Text("Save words") }
            SeenuTonalButton(onClick = {
                if (store.lastWakeCaller.isBlank()) store.lastWakeCaller = store.contacts.firstOrNull()?.name ?: "Amma"
                WakeUp.startWakeScreen(context, store)
                context.startActivity(Intent(context, WakeScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("▶ Test wake-up screen") }
        }
    }
}

/** Pick the voices Seenu uses (⭐ = Seenu takes turns between them). */
@Composable
private fun VoicePickerCard(store: Store) {
    val context = LocalContext.current
    var voiceName by remember { mutableStateOf(store.voiceName) }
    var favorites by remember { mutableStateOf(store.favoriteVoices) }

    // One text-to-speech engine for this card, shut down when the card leaves the screen.
    // The voice list is a slow call to the voice engine, so it is loaded off the main thread
    // (this used to make switching to this tab feel laggy).
    val loaded by produceState(VoiceEngine(null, emptyList())) {
        var engine: TextToSpeech? = null
        try {
            val ok = suspendCancellableCoroutine { cont ->
                engine = TextToSpeech(context.applicationContext) { status ->
                    if (cont.isActive) cont.resume(status == TextToSpeech.SUCCESS)
                }
            }
            val e = engine
            if (ok && e != null) {
                val list = withContext(Dispatchers.IO) { JarvisVoice.englishVoices(e) }
                value = VoiceEngine(e, list)
            }
            awaitCancellation()
        } finally {
            engine?.shutdown()
        }
    }
    val tts = loaded.tts
    val voices = loaded.voices
    // Picked from the list already in memory: no engine call while the screen redraws.
    val chosen = remember(voices, voiceName) { JarvisVoice.pickFrom(voices, voiceName) }

    fun preview(voice: Voice? = chosen) {
        val t = tts ?: return
        if (voice != null) t.voice = voice
        t.setPitch(JarvisVoice.PITCH)
        t.setSpeechRate(JarvisVoice.RATE)
        val caller = store.contacts.firstOrNull()?.name ?: "Amma"
        t.speak(store.wakeWords.replace("{caller}", caller), TextToSpeech.QUEUE_FLUSH, null, "preview")
    }
    fun move(step: Int) {
        if (voices.isEmpty()) return
        val i = voices.indexOfFirst { it.name == chosen?.name }.coerceAtLeast(0)
        val next = voices[(i + step + voices.size) % voices.size]
        voiceName = next.name
        store.voiceName = next.name
        preview(next)
    }

    SectionCard(
        title = "🎙️ Seenu's voice",
        subtitle = when {
            voices.isEmpty() -> "Loading voices…"
            chosen != null -> JarvisVoice.label(chosen)
            else -> "Default voice"
        },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeenuOutlinedButton(onClick = { move(-1) }, enabled = voices.isNotEmpty()) { Text("◀ Previous") }
            SeenuOutlinedButton(onClick = { move(1) }, enabled = voices.isNotEmpty()) { Text("Next ▶") }
            SeenuTonalButton(onClick = { preview() }, enabled = tts != null) { Text("🔊 Preview") }
        }
        val name = chosen?.name
        if (name != null) {
            val isFav = name in favorites
            SeenuOutlinedButton(onClick = {
                favorites = if (isFav) favorites - name else favorites + name
                store.favoriteVoices = favorites
            }) { Text(if (isFav) "☆ Remove from Seenu's voices" else "⭐ Keep this voice") }
        }
        Text(
            if (favorites.isEmpty()) "Seenu uses: the voice shown above."
            else "Seenu takes turns between: " + favorites.joinToString(", "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WakeTestCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var testMode by remember(tick) { mutableStateOf(store.ignoreTimeWindow) }
    var fallback by remember(tick) { mutableStateOf(store.ringtoneFallback) }
    var soundOn by remember(tick) { mutableStateOf(store.active) }

    SectionCard(title = "🧪 Testing") {
        SwitchRow(
            "Test mode", testMode, { testMode = it; store.ignoreTimeWindow = it },
            "Works at any time, not only ${store.startHour}-${store.endHour} h. Turn OFF for real use.",
        )
        SwitchRow("Fallback ringtone", fallback, { fallback = it; store.ringtoneFallback = it }, "Seenu plays the ringtone itself.")
        Text(
            if (soundOn) "Status: Seenu has turned the sound ON." else "Status: normal (Seenu has not changed your sound).",
            fontWeight = FontWeight.Bold,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeenuTonalButton(onClick = {
                WakeUp.turnOn(context, store, "test button"); soundOn = store.active
            }) { Text("🔊 Sound ON now") }
            SeenuOutlinedButton(onClick = {
                SoundController.restore(context, store, "you tapped Restore in the app"); soundOn = store.active
            }) { Text("🔕 Restore sound") }
        }
    }
}

private fun ordinal(n: Int) = when (n) { 1 -> "1st"; 2 -> "2nd"; 3 -> "3rd"; else -> "${n}th" }

/** The voice engine once it is ready, plus its English voices (loaded off the main thread). */
private class VoiceEngine(val tts: TextToSpeech?, val voices: List<Voice>)
