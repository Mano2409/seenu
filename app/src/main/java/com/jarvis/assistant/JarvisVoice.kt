package com.jarvis.assistant

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/**
 * Makes Seenu sound like a calm AI butler: a British English voice,
 * a little deeper and a little slower than normal. Offline voices come first.
 */
object JarvisVoice {
    const val PITCH = 0.85f // lower than normal (1.0)
    const val RATE = 0.92f  // a bit slower and calmer than normal (1.0)

    /** Google offline British voices that usually sound male; first one found wins. */
    private val preferred = listOf(
        "en-gb-x-rjs-local", "en-gb-x-gbd-local", "en-gb-x-gbb-local",
        "en-gb-x-rjs-network", "en-gb-x-gbd-network", "en-gb-x-gbb-network"
    )

    /** English voices installed on the phone: British first, then Indian, then others; offline first. */
    fun englishVoices(tts: TextToSpeech): List<Voice> =
        (tts.voices ?: emptySet<Voice>())
            .filter { it.locale.language == "en" }
            .filter { !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(
                compareBy<Voice>(
                    { when (it.locale.country) { "GB" -> 0; "IN" -> 1; else -> 2 } },
                    { it.isNetworkConnectionRequired },
                    { it.name }
                )
            )

    fun pick(tts: TextToSpeech, savedName: String): Voice? = pickFrom(englishVoices(tts), savedName)

    /** Same as [pick], but uses a voice list you already loaded (no slow call to the voice engine). */
    fun pickFrom(all: List<Voice>, savedName: String): Voice? {
        if (savedName.isNotBlank()) all.firstOrNull { it.name == savedName }?.let { return it }
        preferred.forEach { name -> all.firstOrNull { it.name == name }?.let { return it } }
        return all.firstOrNull { it.locale.country == "GB" && !it.isNetworkConnectionRequired }
            ?: all.firstOrNull { it.locale.country == "GB" }
    }

    /** Applies the voice you previewed in the picker. Returns the voice name used. */
    fun configure(tts: TextToSpeech, store: Store): String {
        val v = pick(tts, store.voiceName)
        if (v != null) tts.voice = v else tts.setLanguage(Locale.UK)
        tts.setPitch(PITCH)
        tts.setSpeechRate(RATE)
        return v?.name ?: "British English (default)"
    }

    /**
     * For the wake-up screen: takes turns between your ⭐ voices ([turn] = 0, 1, 2 ...).
     * Without internet, a "-network" voice is swapped for its "-local" copy, or another
     * offline voice of the same accent, so Seenu always talks.
     */
    fun configureTurn(context: Context, tts: TextToSpeech, store: Store, turn: Int): String {
        val names = store.favoriteVoices.ifEmpty { listOf(store.voiceName) }
        val all = englishVoices(tts)
        val wanted: Voice? = all.firstOrNull { it.name == names[turn % names.size] } ?: pick(tts, store.voiceName)
        // Same voice, offline copy: starts speaking instantly (online voices can take seconds).
        val localTwin = wanted?.let { w -> all.firstOrNull { it.name == w.name.replace("-network", "-local") } }
        var v: Voice? = if (wanted != null && wanted.isNetworkConnectionRequired && localTwin != null) localTwin else wanted
        if (v != null && v.isNetworkConnectionRequired && !hasInternet(context)) {
            val country = v.locale.country
            v = all.firstOrNull { it.locale.country == country && !it.isNetworkConnectionRequired }
                ?: all.firstOrNull { !it.isNetworkConnectionRequired }
        }
        if (v != null) tts.voice = v else tts.setLanguage(Locale.UK)
        tts.setPitch(PITCH)
        tts.setSpeechRate(RATE)
        return v?.name ?: "default"
    }

    private fun hasInternet(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Short, readable label for a voice, e.g. "British · offline · en-gb-x-rjs-local". */
    fun label(v: Voice): String {
        val country = when (v.locale.country) { "GB" -> "British"; "IN" -> "Indian"; "US" -> "American"; "AU" -> "Australian"; else -> v.locale.displayCountry }
        val where = if (v.isNetworkConnectionRequired) "needs internet" else "offline"
        return "$country · $where · ${v.name}"
    }
}
