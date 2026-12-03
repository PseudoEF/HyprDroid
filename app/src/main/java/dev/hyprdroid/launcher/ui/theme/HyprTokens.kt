package dev.hyprdroid.launcher.ui.theme

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Design tokens: the whole look of the shell as plain data (ADR 0003).
 * Colours are opaque 0xRRGGBB values; translucency comes only from [HyprAlphas].
 * The model has no Compose dependency so it can be validated, tested and serialised.
 */
data class HyprTokens(
    val id: String,
    val palette: HyprPalette,
    val alpha: HyprAlphas = HyprAlphas(),
    val border: HyprBorders = HyprBorders(),
    val shape: HyprShapes = HyprShapes(),
    val space: HyprSpacing = HyprSpacing(),
    val type: HyprType = HyprType(),
    val motion: HyprMotion = HyprMotion(),
    val terminal: HyprTerminal = HyprTerminal.from(palette),
    val icons: HyprIcons = HyprIcons(),
    val wallpaper: HyprWallpaper = HyprWallpaper(),
) {
    fun validated(): HyprTokens = copy(
        id = id.takeIf { HyprLimits.ID.matches(it) } ?: throw IllegalArgumentException("Invalid theme id"),
        palette = palette.validated(), alpha = alpha.validated(), border = border.validated(),
        shape = shape.validated(), space = space.validated(), type = type.validated(),
        motion = motion.validated(), terminal = terminal.validated(), wallpaper = wallpaper.validated(),
    )

    /** Main readability pair; the appearance editor warns below [HyprLimits.MIN_TEXT_CONTRAST]. */
    val textContrast: Double get() = contrastRatio(palette.text, palette.surface)
}

data class HyprPalette(
    val background: Int, val surface: Int, val surfaceAlt: Int, val outline: Int,
    val text: Int, val textMuted: Int, val accent: Int, val accent2: Int, val onAccent: Int,
    val success: Int, val warning: Int, val error: Int,
) {
    fun all() = listOf(background, surface, surfaceAlt, outline, text, textMuted, accent, accent2, onAccent, success, warning, error)
    fun validated() = also { require(all().all { it ushr 24 == 0 }) { "Palette colours are opaque RGB" } }
}

data class HyprAlphas(val surface: Float = 1f, val panelOutline: Float = .7f, val tileOutline: Float = .5f, val dock: Float = 1f, val tile: Float = 1f) {
    fun validated() = HyprAlphas(surface.clamp(.5f, 1f), panelOutline.clamp(0f, 1f), tileOutline.clamp(0f, 1f), dock.clamp(.5f, 1f), tile.clamp(.5f, 1f))
}

enum class BorderStyle { SOLID, GRADIENT }

/** Static borders only: a gradient is a fixed brush, never an animation. */
data class HyprBorders(val activeDp: Int = 1, val inactiveDp: Int = 1, val activeStyle: BorderStyle = BorderStyle.SOLID, val gradientAngle: Int = 135) {
    fun validated() = copy(activeDp = activeDp.coerceIn(0, 4), inactiveDp = inactiveDp.coerceIn(0, 4), gradientAngle = gradientAngle.mod(360))
}

/** Corner roles: tile (tiling windows), panel (bars, docks), sheet (full panels), item (app cards), control, chip. */
data class HyprShapes(val tileDp: Int = 12, val panelDp: Int = 22, val sheetDp: Int = 24, val itemDp: Int = 18, val controlDp: Int = 10, val chipDp: Int = 6) {
    fun validated(): HyprShapes {
        val tile = tileDp.coerceIn(0, 28)
        return HyprShapes(tile, panelDp.coerceIn(0, 28), sheetDp.coerceIn(0, 28), itemDp.coerceIn(0, 28), controlDp.coerceIn(0, max(tile, 4)), chipDp.coerceIn(0, 12))
    }
}

/**
 * [gapInnerDp] separates neighbouring tiles (inner edges only), [gapOuterDp] is the home screen margin.
 * Gaps and paddings change the look only; touch targets keep their own 48 dp minimum.
 */
data class HyprSpacing(val gapInnerDp: Int = 8, val gapOuterDp: Int = 12, val tilePaddingDp: Int = 12) {
    fun validated() = HyprSpacing(gapInnerDp.coerceIn(0, 24), gapOuterDp.coerceIn(0, 24), tilePaddingDp.coerceIn(4, 24))
}

enum class FontChoice { SYSTEM_SANS, SYSTEM_MONO, JETBRAINS_MONO }

data class HyprType(val ui: FontChoice = FontChoice.SYSTEM_SANS, val mono: FontChoice = FontChoice.SYSTEM_MONO, val scale: Float = 1f, val clockWeight: Int = 500) {
    fun validated() = copy(mono = if (mono == FontChoice.SYSTEM_SANS) FontChoice.SYSTEM_MONO else mono,
        scale = scale.clamp(.85f, 1.3f), clockWeight = (clockWeight.coerceIn(100, 900) / 100) * 100)
}

enum class WorkspaceTransition { SLIDE, FADE, NONE }

/** [scale] multiplies component durations; 0 disables motion. The system animator scale still wins. */
data class HyprMotion(val scale: Float = 1f, val workspaceTransition: WorkspaceTransition = WorkspaceTransition.SLIDE) {
    fun validated() = copy(scale = scale.clamp(0f, 2f))
}

enum class CursorStyle { BLOCK, BAR, UNDERLINE }

/** App icon mask; SYSTEM keeps the icon exactly as Android provides it. */
enum class IconShape { SYSTEM, CIRCLE, SQUIRCLE, ROUNDED, SQUARE }
/** ORIGINAL keeps app colours; MONOCHROME uses the Android 13+ monochrome layer (or luminance) on a plate. */
enum class IconStyle { ORIGINAL, MONOCHROME }
enum class IconTint { TEXT, ACCENT }

/** Original procedural wallpaper drawn from the palette; shown only when the user picks "theme wallpaper". */
enum class WallpaperStyle { NONE, SOLID, GLOW, GRID, RAIN, STARS }

/**
 * Theme wallpaper. Static by default: animation redraws the whole screen and costs battery, so it is
 * opt-in with a user-chosen frame rate (VF-7 measurements).
 */
data class HyprWallpaper(val style: WallpaperStyle = WallpaperStyle.STARS, val animated: Boolean = false, val fps: Int = DEFAULT_FPS) {
    fun validated() = copy(fps = fps.coerceIn(MIN_FPS, MAX_FPS))
    companion object { const val DEFAULT_FPS = 12; const val MIN_FPS = 1; const val MAX_FPS = 30 }
}

data class HyprIcons(val shape: IconShape = IconShape.SYSTEM, val style: IconStyle = IconStyle.ORIGINAL, val tint: IconTint = IconTint.TEXT)

data class HyprTerminal(val prompt: Int, val input: Int, val output: Int, val system: Int, val error: Int, val cursor: Int, val cursorStyle: CursorStyle = CursorStyle.BLOCK) {
    fun validated() = also { require(listOf(prompt, input, output, system, error, cursor).all { it ushr 24 == 0 }) { "Terminal colours are opaque RGB" } }
    companion object {
        fun from(p: HyprPalette) = HyprTerminal(prompt = p.accent, input = p.accent2, output = p.text, system = p.textMuted, error = p.error, cursor = p.accent)
    }
}

object HyprLimits {
    val ID = Regex("[a-z0-9][a-z0-9-]{0,39}")
    const val MIN_TEXT_CONTRAST = 4.5
}

private fun Float.clamp(low: Float, high: Float) = if (isNaN()) low else coerceIn(low, high)

/** WCAG 2.x contrast ratio between two opaque RGB colours. */
fun contrastRatio(a: Int, b: Int): Double {
    fun channel(c: Int): Double { val s = c / 255.0; return if (s <= .03928) s / 12.92 else ((s + .055) / 1.055).pow(2.4) }
    fun luminance(c: Int) = .2126 * channel(c shr 16 and 0xFF) + .7152 * channel(c shr 8 and 0xFF) + .0722 * channel(c and 0xFF)
    val la = luminance(a); val lb = luminance(b)
    return (max(la, lb) + .05) / (min(la, lb) + .05)
}
