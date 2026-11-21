package com.jarvis.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Goes up by 1 every time the app comes back to the screen, so screens re-read settings. */
val LocalResumeTick = compositionLocalOf { 0 }

private val Sharp = RoundedCornerShape(4.dp)

/**
 * The LeetX-style backdrop: near-black with a faint 32dp grid and a very soft orange glow at the bottom.
 * Everything is built once per size in drawWithCache, so it costs almost nothing per frame.
 */
fun Modifier.gridBackground(): Modifier = drawWithCache {
    val step = 32.dp.toPx()
    val line = Color.White.copy(alpha = 0.035f)
    val orangeGlow = Brush.radialGradient(
        listOf(Seenu.accent.c1.copy(alpha = 0.07f), Color.Transparent),
        center = Offset(0f, size.height * 0.85f), radius = size.width * 0.8f,
    )
    onDrawBehind {
        drawRect(Seenu.Void)
        drawRect(orangeGlow)
        var x = 0f
        while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
        var y = 0f
        while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y), 1f); y += step }
    }
}

/** "—— // EYEBROW" line, then a huge Anton title in the gradient. */
@Composable
fun PageHeader(title: String, eyebrow: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 8.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(22.dp).height(1.dp).background(Seenu.Muted))
            Spacer(Modifier.width(8.dp))
            MonoLabel("// $eyebrow")
        }
        Text(
            title.uppercase(),
            style = TextStyle(brush = Seenu.Gradient, fontFamily = Seenu.Anton, fontSize = 52.sp, lineHeight = 56.sp),
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Small spaced-out monospace label, e.g. "// WAKE-UP MODE". */
@Composable
fun MonoLabel(text: String, color: Color = Seenu.Muted, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = color, fontFamily = Seenu.Mono, fontSize = 11.sp, letterSpacing = 2.sp, modifier = modifier)
}

/**
 * One page: grid backdrop edge to edge, content inside the safe drawing area
 * (status bar, navigation bar, cutouts AND the keyboard) via rulers, so no double padding.
 * The big header scrolls away with the content.
 */
@Composable
fun SeenuPage(
    title: String,
    eyebrow: String,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().gridBackground(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxSize().fitInside(WindowInsetsRulers.SafeDrawing.current), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp) // readable width on tablets and unfolded foldables
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (onBack != null) BackLink(onBack)
                PageHeader(title, eyebrow)
                content()
            }
        }
    }
}

@Composable
fun BackLink(onBack: () -> Unit) {
    TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 0.dp)) {
        Text("← BACK", fontFamily = Seenu.Mono, letterSpacing = 2.sp, color = Seenu.Muted)
    }
}

/** Three little window dots, like a terminal window. */
@Composable
fun WindowDots() {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (c in listOf(Color(0xFFFF5F57), Color(0xFFFEBC2E), Color(0xFF28C840))) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(c))
        }
    }
}

/** A terminal-window card: dots + title strip on top, then the content. */
@Composable
fun SectionCard(
    title: String,
    subtitle: String? = null,
    container: Color = Seenu.Panel,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Sharp)
            .background(container)
            .border(1.dp, Seenu.Line, Sharp),
    ) {
        Row(
            Modifier.fillMaxWidth().background(Seenu.PanelHigh).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WindowDots()
            Spacer(Modifier.width(14.dp))
            Text(title.uppercase(), style = MaterialTheme.typography.titleMedium, fontSize = 13.sp, color = Seenu.Text)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Seenu.Line))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Seenu.Muted)
            }
            content()
        }
    }
}

/** Switch colours: neon green when on, grey when off. */
@Composable
fun seenuSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Seenu.Void,
    checkedTrackColor = Seenu.Neon,
    checkedBorderColor = Seenu.Neon,
    uncheckedThumbColor = Seenu.Muted,
    uncheckedTrackColor = Seenu.Void,
    uncheckedBorderColor = Color(0xFF3A3A44),
)

/** A label (and optional small text) with a switch on the right. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, description: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = Seenu.Muted)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = seenuSwitchColors())
    }
}

/** Done / not done line in the setup checklist, with a Fix button when it is not done. */
@Composable
fun CheckRow(label: String, ok: Boolean, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            if (ok) "[✓]" else "[✗]",
            fontFamily = Seenu.Mono, fontWeight = FontWeight.Bold,
            color = if (ok) Seenu.Neon else Seenu.Red,
            modifier = Modifier.padding(end = 10.dp),
        )
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok) Seenu.Text else Seenu.Red,
        )
        if (!ok) TextButton(onClick = onFix) { Text("FIX") }
    }
}

/** Small number box, e.g. hours. */
@Composable
fun NumberField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { new -> onValueChange(new.filter { it.isDigit() }.take(2)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

/** Buttons side by side with a little gap. */
@Composable
fun ButtonRow(content: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

// ---------- Buttons ----------

/** Main action: the orange -> amber -> gold gradient with dark text, sharp corners. */
@Composable
fun GradientButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = Sharp,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent, contentColor = Seenu.accent.onGradient,
            disabledContainerColor = Seenu.PanelHigh, disabledContentColor = Seenu.Muted,
        ),
        modifier = if (enabled) modifier.clip(Sharp).background(Seenu.GradientH) else modifier,
        content = content,
    )
}

/** Second action: dark cyan "terminal" button. */
@Composable
fun SeenuTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = Sharp,
        border = BorderStroke(1.dp, if (enabled) Seenu.CyanLine else Seenu.Line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Seenu.CyanBg, contentColor = Seenu.Cyan,
            disabledContainerColor = Seenu.Panel, disabledContentColor = Seenu.Muted,
        ),
        content = content,
    )
}

/** Quiet action: transparent with a thin grey border. */
@Composable
fun SeenuOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = Sharp,
        border = BorderStroke(1.dp, Seenu.Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Seenu.Text, disabledContentColor = Seenu.Muted),
        content = content,
    )
}
