package com.jarvis.assistant.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.R

/*
 * Seenu's look, inspired by LeetX: near-black "void" with a faint grid, huge condensed
 * headings (Anton), small monospace labels (JetBrains Mono), sharp 4dp corners,
 * a gradient accent you can pick (Electric / Matrix) and neon green for "on".
 */
/**
 * One accent colour set you can pick in Setup: three gradient stops, a dark background for
 * selected tabs/chips, the text colour on that background, and the text colour on the gradient.
 */
class Accent(
    val key: String,
    val label: String,
    val c1: Color,
    val c2: Color,
    val c3: Color,
    val dim: Color,
    val onDim: Color,
    val onGradient: Color,
) {
    val gradient = Brush.linearGradient(listOf(c1, c2, c3))
    val gradientH = Brush.horizontalGradient(listOf(c1, c2, c3))
}

object Seenu {
    val Void = Color(0xFF050509)        // background
    val Panel = Color(0xFF0B0B12)       // cards
    val PanelHigh = Color(0xFF12121B)   // card header strip, fields
    val Line = Color(0xFF28282B)        // thin borders
    val Text = Color(0xFFF4F4FA)        // main text
    val Muted = Color(0xFFA0A0B0)       // secondary text
    val Neon = Color(0xFF39FF88)        // "on", done, stats
    val Cyan = Color(0xFF1FB6FF)
    val CyanBg = Color(0xFF081722)
    val CyanLine = Color(0xFF0F4C6B)
    val Red = Color(0xFFFF3B30)         // OFF / urgent

    val Electric = Accent(
        "electric", "⚡ Electric", Color(0xFF1FB6FF), Color(0xFF3D5AFE), Color(0xFF7C4DFF),
        dim = Color(0xFF0D1640), onDim = Color(0xFF9DB8FF), onGradient = Color.White,
    )
    val Matrix = Accent(
        "matrix", "🟩 Matrix", Color(0xFF39FF88), Color(0xFF00E5C0), Color(0xFF1FB6FF),
        dim = Color(0xFF0A1E16), onDim = Color(0xFF39FF88), onGradient = Void,
    )
    val Accents = listOf(Electric, Matrix)
    fun accentFor(key: String): Accent = Accents.firstOrNull { it.key == key } ?: Electric // old "fire" setting becomes Electric

    /** The accent in use. Everything that reads it redraws when you pick another one. */
    var accent by mutableStateOf(Electric)

    /** The signature gradient of the current accent. */
    val Gradient: Brush get() = accent.gradient
    val GradientH: Brush get() = accent.gradientH

    val Anton = FontFamily(Font(R.font.anton))
    val Mono = FontFamily(
        Font(R.font.jetbrains_mono, FontWeight.Normal),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
    )
}

private fun schemeFor(a: Accent) = darkColorScheme(
    primary = a.c1,
    onPrimary = a.onGradient,
    primaryContainer = a.dim,
    onPrimaryContainer = a.onDim,
    secondary = a.c2,
    onSecondary = Seenu.Void,
    secondaryContainer = a.dim,
    onSecondaryContainer = a.onDim,
    tertiary = Seenu.Neon,
    onTertiary = Color(0xFF00210F),
    tertiaryContainer = Color(0xFF0A1E16),
    onTertiaryContainer = Seenu.Neon,
    background = Seenu.Void,
    onBackground = Seenu.Text,
    surface = Seenu.Void,
    onSurface = Seenu.Text,
    surfaceVariant = Seenu.PanelHigh,
    onSurfaceVariant = Seenu.Muted,
    surfaceContainerLowest = Seenu.Void,
    surfaceContainerLow = Seenu.Panel,
    surfaceContainer = Color(0xFF08080D),  // bottom tab bar
    surfaceContainerHigh = Seenu.PanelHigh,
    surfaceContainerHighest = Color(0xFF1A1A24),
    surfaceBright = Color(0xFF22222C),
    surfaceDim = Seenu.Void,
    inverseSurface = Seenu.Text,
    inverseOnSurface = Seenu.Void,
    inversePrimary = a.c3,
    outline = Color(0xFF3A3A44),
    outlineVariant = Seenu.Line,
    error = Seenu.Red,
    onError = Color.White,
    errorContainer = Color(0xFF2A0A08),
    onErrorContainer = Color(0xFFFFB4A8),
    scrim = Color.Black,
)

/** Big headings in Anton, labels and buttons in JetBrains Mono, body text in the clean system font. */
private val SeenuType = Typography().let { t ->
    t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = Seenu.Anton),
        displayMedium = t.displayMedium.copy(fontFamily = Seenu.Anton),
        displaySmall = t.displaySmall.copy(fontFamily = Seenu.Anton),
        headlineLarge = t.headlineLarge.copy(fontFamily = Seenu.Anton),
        headlineMedium = t.headlineMedium.copy(fontFamily = Seenu.Anton),
        headlineSmall = t.headlineSmall.copy(fontFamily = Seenu.Anton),
        titleLarge = t.titleLarge.copy(fontFamily = Seenu.Anton),
        titleMedium = t.titleMedium.copy(fontFamily = Seenu.Mono, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp),
        labelLarge = t.labelLarge.copy(fontFamily = Seenu.Mono, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
        labelMedium = t.labelMedium.copy(fontFamily = Seenu.Mono, letterSpacing = 1.sp),
        labelSmall = t.labelSmall.copy(fontFamily = Seenu.Mono, letterSpacing = 1.sp),
    )
}

private val SeenuShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

@Composable
fun SeenuTheme(content: @Composable () -> Unit) {
    val accent = Seenu.accent
    val colors = remember(accent) { schemeFor(accent) }
    MaterialTheme(colorScheme = colors, typography = SeenuType, shapes = SeenuShapes, content = content)
}
