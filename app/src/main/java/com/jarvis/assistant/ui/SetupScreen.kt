package com.jarvis.assistant.ui

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.jarvis.assistant.JarvisListener
import com.jarvis.assistant.JarvisLog
import com.jarvis.assistant.SoundController
import com.jarvis.assistant.Store
import com.jarvis.assistant.WakeContact
import com.jarvis.assistant.WakeRules

@Composable
fun SetupScreen(onOpenLog: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val tick = LocalResumeTick.current

    SeenuPage(title = "Setup", eyebrow = "permissions · family") {
        LookCard(store)
        ChecklistCard(tick)
        FamilyCard(store, tick)
        SectionCard(title = "📜 What Seenu did", subtitle = "Every call, reply and SMS, newest first.") {
            SeenuTonalButton(onClick = onOpenLog) { Text("Open activity log") }
        }
    }
}

/** ✅/❌ for every permission Seenu needs, with a Fix button. */
@Composable
private fun ChecklistCard(tick: Int) {
    val context = LocalContext.current
    var recheck by remember { mutableIntStateOf(0) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { recheck++ }
    fun open(action: String, withPackage: Boolean = false) {
        val intent = Intent(action)
        if (withPackage) intent.data = Uri.parse("package:${context.packageName}")
        context.startActivity(intent)
    }
    // Re-read when the screen comes back (after Settings) or after a permission answer.
    val checks = remember(tick, recheck) { readChecks(context) }

    SectionCard(
        title = "Setup checklist",
        subtitle = if (checks.all { it.second }) "All done ✅" else "Tap Fix on each ❌.",
    ) {
        checks.forEach { (label, ok) ->
            CheckRow(label, ok) {
                when (label) {
                    PHONE -> permissions.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG))
                    NOTIF_ACCESS -> open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    DND -> open(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    BATTERY -> open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, withPackage = true)
                    SHOW_NOTIF -> permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    MIC -> permissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    SMS -> permissions.launch(arrayOf(Manifest.permission.SEND_SMS))
                    FULL_SCREEN -> open(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, withPackage = true)
                    OVERLAY -> open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, withPackage = true)
                }
            }
        }
    }
}

private const val PHONE = "Phone & call log"
private const val NOTIF_ACCESS = "Notification access (see calls & messages)"
private const val DND = "Do Not Disturb access (turn silent off)"
private const val BATTERY = "Battery: Unrestricted"
private const val SHOW_NOTIF = "Show notifications"
private const val MIC = "Microphone (hear \"I'm awake\")"
private const val SMS = "Send SMS"
private const val FULL_SCREEN = "Full-screen wake-up screen"
private const val OVERLAY = "Display over other apps"

private fun readChecks(context: Context): List<Pair<String, Boolean>> {
    fun granted(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    val nm = context.getSystemService(NotificationManager::class.java)
    return listOf(
        PHONE to (granted(Manifest.permission.READ_PHONE_STATE) && granted(Manifest.permission.READ_CALL_LOG)),
        NOTIF_ACCESS to nm.isNotificationListenerAccessGranted(ComponentName(context, JarvisListener::class.java)),
        DND to SoundController.hasDndAccess(context),
        BATTERY to context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
        SHOW_NOTIF to granted(Manifest.permission.POST_NOTIFICATIONS),
        MIC to granted(Manifest.permission.RECORD_AUDIO),
        SMS to granted(Manifest.permission.SEND_SMS),
        FULL_SCREEN to nm.canUseFullScreenIntent(),
        OVERLAY to Settings.canDrawOverlays(context),
    )
}

/** Mom & Dad (and other family numbers) Seenu looks after. */
@Composable
private fun FamilyCard(store: Store, tick: Int) {
    val context = LocalContext.current
    var contacts by remember(tick) { mutableStateOf(store.contacts) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use
            val name = c.getString(0) ?: ""
            val number = c.getString(1) ?: ""
            when {
                WakeRules.digits(number).length < 7 -> Toast.makeText(context, "No usable phone number", Toast.LENGTH_SHORT).show()
                WakeRules.findByNumber(contacts, number) != null -> Toast.makeText(context, "$name is already added", Toast.LENGTH_SHORT).show()
                else -> {
                    store.contacts = contacts + WakeContact(name, number)
                    contacts = store.contacts
                    JarvisLog.add(context, "Added family contact: $name")
                }
            }
        }
    }

    SectionCard(title = "👨‍👩‍👦 Mom & Dad", subtitle = "Only these people get wake-up calls, replies and SMS.") {
        if (contacts.isEmpty()) Text("Nobody added yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Small list (2-4 people): plain Column.
        contacts.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                    Text(c.number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = {
                    store.contacts = contacts.filterNot { it == c }
                    contacts = store.contacts
                }) { Text("Remove") }
            }
        }
        GradientButton(onClick = {
            pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        }) { Text("➕ Add from contacts") }
    }
}

/** Pick Seenu's colours. Changes the whole app right away and is saved. */
@Composable
private fun LookCard(store: Store) {
    val current = Seenu.accent
    SectionCard(title = "🎨 Look", subtitle = "Tap a colour. The whole app changes right away.") {
        for (a in Seenu.Accents) {
            val selected = a.key == current.key
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, if (selected) a.c1 else Seenu.Line, RoundedCornerShape(4.dp))
                    .background(if (selected) a.dim else Color.Transparent)
                    .selectable(selected = selected, role = Role.RadioButton) {
                        store.accent = a.key
                        Seenu.accent = a
                    }
                    .padding(12.dp),
            ) {
                Box(Modifier.size(width = 56.dp, height = 28.dp).clip(RoundedCornerShape(4.dp)).background(a.gradientH))
                Text(
                    a.label, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                )
                if (selected) Text("[✓]", fontFamily = Seenu.Mono, color = a.c1)
            }
        }
    }
}
