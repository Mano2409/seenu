package com.jarvis.assistant

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jarvis.assistant.ui.PopupUi
import com.jarvis.assistant.ui.Seenu
import com.jarvis.assistant.ui.SeenuTheme

/**
 * Seenu's own popup window (silent, floats over other apps), in Seenu's look:
 *  - ASK:  "Amma asks: did you eat?" + a text box. Your answer goes to today's info and to Amma.
 *  - TELL: "Amma wants you to call her" + a text box to send her a quick reply yourself.
 * The notification stays too; tapping it opens this window again.
 */
class PopupActivity : ComponentActivity() {

    private var data by mutableStateOf<PopupData?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val store = Store(this)
        Seenu.accent = Seenu.accentFor(store.accent)
        data = PopupData.from(intent) ?: run { finish(); return }
        setContent {
            SeenuTheme {
                val d = data ?: return@SeenuTheme
                PopupUi(
                    data = d,
                    onSend = { text -> send(d, text) },
                    onOpenChat = { openChat(d) },
                    onClose = { close(d) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        PopupData.from(intent)?.let { data = it } // a newer popup replaces this one
    }

    private fun contactOf(d: PopupData) = Store(this).contacts.firstOrNull { WakeRules.digits(it.number) == d.digits }

    private fun send(d: PopupData, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val contact = contactOf(d) ?: run { finish(); return }
        if (d.ask) {
            AnswerReceiver.answer(this, contact, clean)
            Toast.makeText(this, "Saved. Seenu will tell ${contact.name}.", Toast.LENGTH_SHORT).show()
        } else {
            Replies.sendMyMessage(this, contact, clean)
            Toast.makeText(this, "Sent to ${contact.name}", Toast.LENGTH_SHORT).show()
        }
        close(d)
    }

    private fun openChat(d: PopupData) {
        packageManager.getLaunchIntentForPackage(WakeUp.WHATSAPP)?.let { startActivity(it) }
        close(d)
    }

    private fun close(d: PopupData) {
        contactOf(d)?.let { c ->
            getSystemService(NotificationManager::class.java)
                .cancel(if (d.ask) Replies.askNotificationId(c) else Replies.tellNotificationId(c))
        }
        finish()
    }

    companion object {
        fun intent(context: Context, d: PopupData): Intent =
            Intent(context, PopupActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("ask", d.ask)
                .putExtra("digits", d.digits)
                .putExtra("name", d.name)
                .putExtra("title", d.title)
                .putExtra("theirMessage", d.theirMessage)
                .putExtra("seenuReply", d.seenuReply)

        /**
         * Opens the popup right now if you are using the phone (screen on and unlocked).
         * Otherwise you only get the silent notification, and tapping it opens the popup.
         */
        fun showIfPhoneInUse(context: Context, d: PopupData) {
            val power = context.getSystemService(PowerManager::class.java)
            val lock = context.getSystemService(KeyguardManager::class.java)
            if (!power.isInteractive || lock.isKeyguardLocked || !Settings.canDrawOverlays(context)) return
            try {
                context.startActivity(intent(context, d))
            } catch (e: Exception) {
                JarvisLog.add(context, "Popup window could not open (${e.javaClass.simpleName}); notification only")
            }
        }
    }
}

/** What the popup shows. ask = true: question with an answer box; false: a request to tell you. */
data class PopupData(
    val ask: Boolean,
    val digits: String,
    val name: String,
    val title: String,
    val theirMessage: String,
    val seenuReply: String,
) {
    companion object {
        fun from(i: Intent): PopupData? {
            val digits = i.getStringExtra("digits") ?: return null
            return PopupData(
                ask = i.getBooleanExtra("ask", false),
                digits = digits,
                name = i.getStringExtra("name").orEmpty(),
                title = i.getStringExtra("title").orEmpty(),
                theirMessage = i.getStringExtra("theirMessage").orEmpty(),
                seenuReply = i.getStringExtra("seenuReply").orEmpty(),
            )
        }
    }
}
