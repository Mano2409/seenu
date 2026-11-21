package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jarvis.assistant.ui.SeenuTheme
import com.jarvis.assistant.ui.WakeUi
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import java.lang.ref.WeakReference

/**
 * Full-screen wake-up screen (shows over the lock screen and turns the screen on).
 * Loop: say "Mano, wake up! Amma is calling you." -> listen ~5 s -> repeat,
 * until you say "I'm awake" (or tap the button).
 */
class WakeScreenActivity : ComponentActivity() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var words: String
    /** Text under the title ("Listening…", "I heard: …"); Compose redraws when it changes. */
    private var heard by mutableStateOf("")

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var usingOnDevice = false
    private var micAllowed = false

    private var running = false
    private var finishedByUser = false
    private var listening = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Seenu is always dark: light status/navigation bar icons.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Back button does nothing here: only "I'm awake" closes this screen.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })

        store = Store(this)
        words = WakeUp.wakeWords(store)
        micAllowed = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        heard = if (micAllowed) "Say \"I'm awake\" to stop." else "Tap the button to stop."
        val caller = store.lastWakeCaller.ifBlank { "Your family" }
        com.jarvis.assistant.ui.Seenu.accent = com.jarvis.assistant.ui.Seenu.accentFor(store.accent)
        setContent {
            SeenuTheme {
                WakeUi(caller = caller, name = store.myName.ifBlank { "Mano" }, heard = heard, onAwake = { userIsAwake("you tapped I'm awake") })
            }
        }

        AlarmVolume.raise(this)
        tts = TextToSpeech(this) { status ->
            if (status != TextToSpeech.SUCCESS) {
                JarvisLog.add(this, "Wake-up voice: text-to-speech did not start")
                return@TextToSpeech
            }
            setupTts()
            ttsReady = true
            main.post { if (running) speakThenListen() }
        }
    }

    override fun onResume() {
        super.onResume()
        running = true
        if (ttsReady) speakThenListen()
    }

    override fun onPause() {
        super.onPause()
        running = false
        main.removeCallbacksAndMessages(null)
        tts?.stop()
        recognizer?.cancel()
        listening = false
        if (finishedByUser) finish() // you are awake; nothing left to do here
    }

    override fun onStop() {
        super.onStop()
        // Screen turned off / Home pressed without saying "I'm awake": come back soon.
        if (!finishedByUser && !isChangingConfigurations) WakeUp.relaunchWakeScreenLater(applicationContext)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        tts?.shutdown()
        recognizer?.destroy()
        AlarmVolume.restore(this)
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    // ---------- Talking ----------

    private fun setupTts() {
        val t = tts ?: return
        JarvisVoice.configureTurn(this, t, store, 0) // your voice, a bit deeper and calmer
        t.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM) // loud, even if the phone is silent
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                main.post {
                    when (utteranceId) {
                        "wake" -> listen()
                        "bye" -> finish()
                    }
                }
            }
            @Deprecated("old API")
            override fun onError(utteranceId: String?) {
                main.postDelayed({ if (utteranceId == "bye") finish() else listen() }, 500)
            }
        })
    }

    private fun speakThenListen() {
        if (!running || finishedByUser) return
        if (System.currentTimeMillis() > store.wakeScreenUntil) {
            JarvisLog.add(this, "Wake-up screen stopped after 15 minutes (safety limit)")
            WakeUp.endWakeScreen(this, "15 minute limit")
            return
        }
        val t = tts ?: return
        JarvisVoice.configureTurn(this, t, store, turn++) // take turns between your ⭐ voices
        t.speak(words, TextToSpeech.QUEUE_FLUSH, null, "wake")
    }

    private var turn = 0

    // ---------- Listening ----------

    private fun listen() {
        if (!running || finishedByUser) return
        if (!micAllowed) { // no microphone permission: only the button works
            main.postDelayed({ speakThenListen() }, 3000)
            return
        }
        val r = recognizer ?: createRecognizer() ?: run {
            main.postDelayed({ speakThenListen() }, 3000)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        listening = true
        heard = "🎤 Listening… say \"I'm awake\""
        r.startListening(intent)
    }

    private fun createRecognizer(): SpeechRecognizer? {
        val r = when {
            !usedFallback && SpeechRecognizer.isOnDeviceRecognitionAvailable(this) -> {
                usingOnDevice = true
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            }
            SpeechRecognizer.isRecognitionAvailable(this) -> {
                usingOnDevice = false
                SpeechRecognizer.createSpeechRecognizer(this)
            }
            else -> {
                JarvisLog.add(this, "No speech recognition on this phone; use the button")
                micAllowed = false
                return null
            }
        }
        r.setRecognitionListener(listener)
        recognizer = r
        return r
    }

    private var usedFallback = false

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            checkHeard(partialResults, final = false)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            checkHeard(results, final = true)
        }

        override fun onError(error: Int) {
            listening = false
            if (!running || finishedByUser) return
            val languageProblem = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED
            if (usingOnDevice && languageProblem && !usedFallback) {
                // Offline model missing: switch to the phone's normal recognizer once.
                usedFallback = true
                recognizer?.destroy()
                recognizer = null
                JarvisLog.add(this@WakeScreenActivity, "Offline speech model missing; using normal speech recognition")
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                micAllowed = false
                JarvisLog.add(this@WakeScreenActivity, "Microphone permission missing; only the button works")
            }
            heard = "I didn't hear \"I'm awake\"."
            main.postDelayed({ speakThenListen() }, 800)
        }
    }

    private fun checkHeard(bundle: Bundle?, final: Boolean) {
        if (finishedByUser) return
        val texts = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val best = texts.firstOrNull().orEmpty()
        if (best.isNotBlank()) heard = "I heard: \"$best\""
        val awake = texts.firstOrNull { WakeRules.isAwakePhrase(it) }
        when {
            awake != null -> userIsAwake("you said \"$awake\"")
            final -> main.postDelayed({ speakThenListen() }, 800)
        }
    }

    // ---------- Done ----------

    private fun userIsAwake(how: String) {
        if (finishedByUser) return
        finishedByUser = true
        main.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        WakeUp.endWakeScreen(this, how, closeScreen = false) // this screen closes itself after "Good morning"
        val caller = store.lastWakeCaller.ifBlank { "your family" }
        heard = "Good morning! 🌞"
        if (ttsReady) {
            tts?.speak("Very good. Have a great day. Please call $caller back.", TextToSpeech.QUEUE_FLUSH, null, "bye")
            main.postDelayed({ finish() }, 8000) // in case the "done" event never comes
        } else {
            finish()
        }
    }

    /** Called when you answer a call or the 9 AM timer ends wake-up mode. */
    fun closeQuietly() {
        finishedByUser = true
        finish()
    }

    // ---------- Screen ----------

    companion object {
        private var current: WeakReference<WakeScreenActivity>? = null
        fun closeIfOpen() {
            current?.get()?.closeQuietly()
        }
    }
}
