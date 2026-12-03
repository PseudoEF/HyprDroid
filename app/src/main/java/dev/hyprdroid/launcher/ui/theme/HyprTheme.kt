package dev.hyprdroid.launcher.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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

/** Palette roles as Compose colours. Components use roles, never literal colours. */
@Immutable
data class HyprColors(
    val background: Color, val surface: Color, val surfaceAlt: Color, val outline: Color,
    val text: Color, val textMuted: Color, val accent: Color, val accent2: Color, val onAccent: Color,
    val success: Color, val warning: Color, val error: Color,
)

fun HyprPalette.toColors() = HyprColors(rgb(background), rgb(surface), rgb(surfaceAlt), rgb(outline), rgb(text), rgb(textMuted),
    rgb(accent), rgb(accent2), rgb(onAccent), rgb(success), rgb(warning), rgb(error))

/** Corner roles as ready shapes. */
@Immutable
data class HyprShapeSet(val tile: Shape, val panel: Shape, val sheet: Shape, val item: Shape, val control: Shape, val chip: Shape)

fun HyprShapes.toShapeSet() = HyprShapeSet(RoundedCornerShape(tileDp.dp), RoundedCornerShape(panelDp.dp), RoundedCornerShape(sheetDp.dp),
    RoundedCornerShape(itemDp.dp), RoundedCornerShape(controlDp.dp), RoundedCornerShape(chipDp.dp))

private val LocalHyprColors = staticCompositionLocalOf { HyprPresets.LEGACY_DEFAULT.palette.toColors() }
private val LocalHyprShapes = staticCompositionLocalOf { HyprPresets.LEGACY_DEFAULT.shape.toShapeSet() }

/** Entry point for components: `Hypr.colors.accent`, `Hypr.shapes.tile`, `Hypr.tokens.space.gapInnerDp`. */
object Hypr {
    val tokens: HyprTokens @Composable @ReadOnlyComposable get() = LocalHyprTokens.current
    val colors: HyprColors @Composable @ReadOnlyComposable get() = LocalHyprColors.current
    val shapes: HyprShapeSet @Composable @ReadOnlyComposable get() = LocalHyprShapes.current
    val monoFamily: FontFamily @Composable @ReadOnlyComposable get() = LocalHyprTokens.current.type.mono.family()
}

@Composable
fun HyprTheme(tokens: HyprTokens, content: @Composable () -> Unit) {
    val scheme = remember(tokens.palette) { tokens.toColorScheme() }
    val typography = remember(tokens.type) { tokens.toTypography() }
    val colors = remember(tokens.palette) { tokens.palette.toColors() }
    val shapes = remember(tokens.shape) { tokens.shape.toShapeSet() }
    MaterialTheme(colorScheme = scheme, typography = typography) {
        CompositionLocalProvider(LocalHyprTokens provides tokens, LocalHyprColors provides colors, LocalHyprShapes provides shapes,
            LocalContentColor provides colors.text, content = content)
    }
}

/**
 * Static linear gradient at a CSS-style angle (0 = upwards, 90 = to the right), sized to the
 * drawn shape. The shader is created per size, never per frame.
 */
class AngleGradient(private val colors: List<Color>, private val angleDeg: Int) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val radians = Math.toRadians(angleDeg.toDouble())
        val dx = sin(radians).toFloat()
        val dy = -cos(radians).toFloat()
        val half = (abs(dx) * size.width + abs(dy) * size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        return LinearGradientShader(center - Offset(dx * half, dy * half), center + Offset(dx * half, dy * half), colors)
    }
    override fun equals(other: Any?) = other is AngleGradient && other.colors == colors && other.angleDeg == angleDeg
    override fun hashCode() = colors.hashCode() * 31 + angleDeg
}

/** Border brush for focused tiles: accent, or a static accent → accent2 gradient. */
fun HyprTokens.activeBorderBrush(colors: HyprColors): Brush = when (border.activeStyle) {
    BorderStyle.SOLID -> SolidColor(colors.accent)
    BorderStyle.GRADIENT -> AngleGradient(listOf(colors.accent, colors.accent2), border.gradientAngle)
}
