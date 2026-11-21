package com.jarvis.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The "Wake up!" screen, LeetX style. The grid backdrop goes edge-to-edge behind the
 * system bars; the text and the button stay inside the safe area (safeDrawingPadding).
 */
@Composable
fun WakeUi(caller: String, name: String, heard: String, onAwake: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().gridBackground(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = 520.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MonoLabel("// wake-up call · $caller", color = Seenu.Neon)
            Text("WAKE UP,", fontFamily = Seenu.Anton, fontSize = 72.sp, lineHeight = 74.sp, color = Seenu.Text)
            Text(
                "${name.uppercase()}.",
                style = TextStyle(brush = Seenu.Gradient, fontFamily = Seenu.Anton, fontSize = 72.sp, lineHeight = 74.sp),
            )
            Text("$caller is calling you.", fontSize = 22.sp, color = Seenu.Text)
            Text(heard, fontFamily = Seenu.Mono, fontSize = 14.sp, color = Seenu.Muted)
            GradientButton(onClick = onAwake, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(76.dp)) {
                Text("I'M AWAKE", fontFamily = Seenu.Anton, fontSize = 30.sp, letterSpacing = 1.sp)
            }
        }
    }
}
