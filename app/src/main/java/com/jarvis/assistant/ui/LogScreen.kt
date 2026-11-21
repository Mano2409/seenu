package com.jarvis.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.JarvisLog

/** Full activity log (up to 80 lines), newest first. */
@Composable
fun LogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val tick = LocalResumeTick.current
    var reload by remember { mutableIntStateOf(0) }
    val lines = remember(tick, reload) { JarvisLog.read(context).lines().filter { it.isNotBlank() } }
    val listState = rememberLazyListState() // keeps your scroll position on rotation

    Box(Modifier.fillMaxSize().gridBackground(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxSize().fitInside(WindowInsetsRulers.SafeDrawing.current), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "header", contentType = "header") {
                    androidx.compose.foundation.layout.Column {
                        BackLink(onBack)
                        PageHeader("Activity log", "what seenu did")
                        ButtonRow {
                            SeenuOutlinedButton(onClick = { reload++ }) { Text("Refresh") }
                            SeenuOutlinedButton(onClick = { JarvisLog.clear(context); reload++ }) { Text("Clear") }
                        }
                    }
                }
                if (lines.isEmpty()) {
                    item(key = "empty", contentType = "empty") { MonoLabel("// nothing yet") }
                }
                itemsIndexed(
                    lines,
                    key = { index, line -> "$index|$line" },
                    contentType = { _, _ -> "line" },
                ) { _, line ->
                    Text(
                        line, style = MaterialTheme.typography.bodySmall, fontFamily = Seenu.Mono,
                        color = Seenu.Text, modifier = Modifier.padding(vertical = 4.dp),
                    )
                    HorizontalDivider(color = Seenu.Line)
                }
            }
        }
    }
}
