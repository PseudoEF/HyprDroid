package dev.hyprdroid.launcher.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import dev.hyprdroid.launcher.ui.theme.Hypr
import dev.hyprdroid.launcher.ui.theme.HyprColors
import dev.hyprdroid.launcher.ui.theme.WallpaperStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** One precomputed particle: x/y in 0..1, speed and phase. Positions never allocate per frame. */
internal data class Particle(val x: Float, val y: Float, val speed: Float, val phase: Float, val size: Float)

/** Deterministic particles so every launch of a theme looks the same. */
internal fun particles(count: Int, seed: Long): List<Particle> {
    var state = seed
    fun next(): Float { state = (state * 6364136223846793005L + 1442695040888963407L); return ((state ushr 33).toFloat() / (1L shl 31).toFloat()) }
    return List(count) { Particle(next(), next(), .4f + next() * .6f, next() * 2f * PI.toFloat(), next()) }
}

/** Frame interval of animated theme wallpapers: about 20 fps, enough for slow ambient motion. */
internal const val WALLPAPER_FRAME_MS = 50L

/**
 * Original HyprDroid wallpapers drawn from theme colours. They animate only while [animate] is true
 * (same policy as GIF wallpapers: visible desktop, resumed, screen on, no Battery Saver); otherwise
 * the last frame stays still and no work is scheduled.
 */
@Composable
internal fun ProceduralWallpaper(style: WallpaperStyle, animate: Boolean) {
    val colors = Hypr.colors
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animate, style) {
        if (!animate) return@LaunchedEffect
        while (true) {
            seconds = (SystemClock.uptimeMillis() % 3_600_000L) / 1000f
            delay(WALLPAPER_FRAME_MS)
        }
    }
    val rain = remember { particles(90, 7L) }
    val stars = remember { particles(140, 11L) }
    Canvas(Modifier.fillMaxSize().testTag("theme-wallpaper-${style.name}")) {
        drawRect(colors.background)
        when (style) {
            WallpaperStyle.NONE, WallpaperStyle.SOLID -> Unit
            WallpaperStyle.GLOW -> glow(colors, seconds)
            WallpaperStyle.GRID -> grid(colors, seconds)
            WallpaperStyle.RAIN -> rain(colors, rain, seconds)
            WallpaperStyle.STARS -> stars(colors, stars, seconds)
        }
    }
}

private fun DrawScope.glow(colors: HyprColors, t: Float) {
    val w = size.width; val h = size.height
    fun blob(color: Color, cx: Float, cy: Float, radius: Float) =
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .42f), Color.Transparent), Offset(cx, cy), radius), radius, Offset(cx, cy))
    blob(colors.accent, w * (.78f + .08f * sin(t / 9f)), h * (.18f + .05f * cos(t / 11f)), w * .95f)
    blob(colors.accent2, w * (.12f + .07f * cos(t / 13f)), h * (.82f + .04f * sin(t / 10f)), w * .9f)
    blob(colors.accent, w * (.4f + .1f * sin(t / 17f)), h * (.5f + .08f * cos(t / 15f)), w * .55f)
}

private fun DrawScope.grid(colors: HyprColors, t: Float) {
    val w = size.width; val h = size.height
    val horizon = h * .58f
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, colors.accent.copy(alpha = .16f), Color.Transparent), horizon - h * .12f, horizon + h * .04f))
    val line = colors.accent.copy(alpha = .42f)
    val stroke = (size.minDimension / 400f).coerceAtLeast(1f)
    drawLine(colors.accent.copy(alpha = .7f), Offset(0f, horizon), Offset(w, horizon), stroke * 1.5f)
    // Converging verticals.
    for (i in -10..10) {
        val bottomX = w / 2f + i * w * .16f
        drawLine(line, Offset(w / 2f + i * w * .02f, horizon), Offset(bottomX, h), stroke)
    }
    // Horizontals rush towards the viewer; depth z in 0..1 maps to perspective spacing.
    val phase = (t / 2.4f) % 1f
    for (i in 0 until 12) {
        val z = ((i + phase) / 12f)
        val y = horizon + (h - horizon) * z * z
        drawLine(line.copy(alpha = .15f + .4f * z), Offset(0f, y), Offset(w, y), stroke)
    }
}

private fun DrawScope.rain(colors: HyprColors, drops: List<Particle>, t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(colors.background, colors.surfaceAlt.copy(alpha = .9f))))
    val stroke = (size.minDimension / 540f).coerceAtLeast(1f)
    for (d in drops) {
        val length = h * (.03f + .05f * d.size)
        val y = ((d.y + t * d.speed * .35f) % 1.15f) * h - length
        val x = d.x * w
        drawLine(colors.text.copy(alpha = .08f + .14f * d.size), Offset(x, y), Offset(x, y + length), stroke)
    }
}

private fun DrawScope.stars(colors: HyprColors, points: List<Particle>, t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(colors.background, colors.surfaceAlt.copy(alpha = .6f), colors.background)))
    for (p in points) {
        val twinkle = .35f + .65f * ((sin(t * p.speed * 1.4f + p.phase) + 1f) / 2f)
        val color = if (p.size > .85f) colors.accent2 else colors.text
        drawCircle(color.copy(alpha = .15f + .55f * twinkle * p.size), radius = (size.minDimension / 500f) * (1f + 2.2f * p.size), center = Offset(p.x * w, p.y * h))
    }
}
