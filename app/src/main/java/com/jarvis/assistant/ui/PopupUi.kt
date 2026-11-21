package com.jarvis.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.PopupData

private val Sharp = RoundedCornerShape(4.dp)

/**
 * Seenu's popup window: dimmed background, a terminal-style card with the request,
 * what Mom/Dad wrote, and a text box. Moves up above the keyboard (fitInside SafeDrawing).
 */
@Composable
fun PopupUi(
    data: PopupData,
    onSend: (String) -> Unit,
    onOpenChat: () -> Unit,
    onClose: () -> Unit,
) {
    var text by rememberSaveable(data) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    if (data.ask) LaunchedEffect(data) { focus.requestFocus() } // questions: keyboard opens right away

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .fitInside(WindowInsetsRulers.SafeDrawing.current)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(Sharp)
                .background(Seenu.Panel)
                .border(1.dp, Seenu.accent.c1.copy(alpha = 0.6f), Sharp),
        ) {
            // Window strip
            Row(
                Modifier.fillMaxWidth().background(Seenu.PanelHigh).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WindowDots()
                Spacer(Modifier.width(14.dp))
                MonoLabel("seenu · silent popup", modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("✕", color = Seenu.Muted, fontSize = 18.sp) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Seenu.Line))

            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MonoLabel(if (data.ask) "// ${data.name} asks" else "// ${data.name} says", color = Seenu.accent.c1)
                Text(
                    data.title,
                    style = TextStyle(brush = Seenu.Gradient, fontFamily = Seenu.Anton, fontSize = 32.sp, lineHeight = 36.sp),
                )

                Quote("${data.name} wrote", data.theirMessage)
                if (!data.ask && data.seenuReply.isNotBlank()) Quote("Seenu replied", data.seenuReply)

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(if (data.ask) "Your answer for ${data.name}" else "Quick reply to ${data.name} (optional)") },
                    placeholder = { Text(if (data.ask) "e.g. ippo dhaan saapten" else "e.g. 10 mins la call panren") },
                    minLines = 2,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) onSend(text) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientButton(onClick = { onSend(text) }, enabled = text.isNotBlank()) {
                        Text("SEND TO ${data.name.uppercase()}")
                    }
                    if (!data.ask) SeenuTonalButton(onClick = onOpenChat) { Text("OPEN WHATSAPP") }
                    SeenuOutlinedButton(onClick = onClose) { Text(if (data.ask) "IGNORE" else "CLOSE") }
                }
                MonoLabel(
                    if (data.ask) "// ignore it and nothing is sent" else "// no sound · no vibration",
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** "AMMA WROTE" label + the message in a dark box. */
@Composable
private fun Quote(label: String, message: String) {
    if (message.isBlank()) return
    Column(
        Modifier.fillMaxWidth().clip(Sharp).background(Seenu.Void).border(1.dp, Seenu.Line, Sharp).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MonoLabel(label)
        Text(message, style = MaterialTheme.typography.bodyLarge, color = Seenu.Text)
    }
}
