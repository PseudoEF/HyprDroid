package dev.hyprdroid.launcher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.hyprdroid.launcher.R

/** Theme changes are rare, so a static local (full recomposition on change) is cheaper than tracked reads. */
val LocalHyprTokens = staticCompositionLocalOf { HyprPresets.LEGACY_DEFAULT }

/** Current tokens inside [HyprTheme]. */
val hyprTokens: HyprTokens @Composable get() = LocalHyprTokens.current

fun rgb(color: Int) = Color(0xFF000000.toInt() or color)

private val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

fun FontChoice.family(): FontFamily = when (this) {
    FontChoice.SYSTEM_SANS -> FontFamily.Default
    FontChoice.SYSTEM_MONO -> FontFamily.Monospace
    FontChoice.JETBRAINS_MONO -> JetBrainsMono
}

/** Material roles derived from tokens so stock components follow the same palette. */
fun HyprTokens.toColorScheme(): ColorScheme {
    val p = palette
    return darkColorScheme(
        primary = rgb(p.accent), secondary = rgb(p.accent2), tertiary = rgb(p.success),
        onPrimary = rgb(p.onAccent), onSecondary = rgb(p.onAccent), onTertiary = rgb(p.onAccent),
        primaryContainer = rgb(p.surfaceAlt), onPrimaryContainer = rgb(p.text),
        secondaryContainer = rgb(p.surfaceAlt), onSecondaryContainer = rgb(p.text),
        tertiaryContainer = rgb(p.surfaceAlt), onTertiaryContainer = rgb(p.text),
        background = rgb(p.background), surface = rgb(p.surface), surfaceVariant = rgb(p.surfaceAlt),
        onBackground = rgb(p.text), onSurface = rgb(p.text), onSurfaceVariant = rgb(p.textMuted),
        outline = rgb(p.outline), error = rgb(p.error),
    )
}

/** Default Material typography unless the tokens ask for another family or scale. */
fun HyprTokens.toTypography(): Typography {
    val base = Typography()
    if (type.ui == FontChoice.SYSTEM_SANS && type.scale == 1f) return base
    val family = type.ui.family()
    fun TextStyle.adapt() = copy(fontFamily = family, fontSize = fontSize * type.scale, lineHeight = lineHeight * type.scale)
    return Typography(
        displayLarge = base.displayLarge.adapt(), displayMedium = base.displayMedium.adapt(), displaySmall = base.displaySmall.adapt(),
        headlineLarge = base.headlineLarge.adapt(), headlineMedium = base.headlineMedium.adapt(), headlineSmall = base.headlineSmall.adapt(),
        titleLarge = base.titleLarge.adapt(), titleMedium = base.titleMedium.adapt(), titleSmall = base.titleSmall.adapt(),
        bodyLarge = base.bodyLarge.adapt(), bodyMedium = base.bodyMedium.adapt(), bodySmall = base.bodySmall.adapt(),
        labelLarge = base.labelLarge.adapt(), labelMedium = base.labelMedium.adapt(), labelSmall = base.labelSmall.adapt(),
    )
}

@Composable
fun HyprTheme(tokens: HyprTokens, content: @Composable () -> Unit) {
    val colors = remember(tokens.palette) { tokens.toColorScheme() }
    val typography = remember(tokens.type) { tokens.toTypography() }
    MaterialTheme(colorScheme = colors, typography = typography) {
        CompositionLocalProvider(LocalHyprTokens provides tokens, LocalContentColor provides rgb(tokens.palette.text), content = content)
    }
}
