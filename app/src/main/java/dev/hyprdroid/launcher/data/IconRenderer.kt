package dev.hyprdroid.launcher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.ui.theme.IconShape
import dev.hyprdroid.launcher.ui.theme.IconStyle
import dev.hyprdroid.launcher.ui.theme.IconTint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * How the catalogue draws app icons. Part of the icon cache key, so a theme change re-renders
 * each icon once and the cache drops the previous variant. [plate] and [tint] are opaque RGB.
 */
internal data class IconRender(val shape: IconShape, val style: IconStyle, val plate: Int = 0, val tint: Int = 0) {
    val variant: String get() = if (this == SYSTEM) "system" else "$shape/$style/%06X/%06X".format(plate, tint)

    companion object {
        val SYSTEM = IconRender(IconShape.SYSTEM, IconStyle.ORIGINAL)

        fun of(tokens: HyprTokens): IconRender {
            val icons = tokens.icons
            if (icons.shape == IconShape.SYSTEM && icons.style == IconStyle.ORIGINAL) return SYSTEM
            val p = tokens.palette
            return IconRender(icons.shape, icons.style, p.surfaceAlt, if (icons.tint == IconTint.ACCENT) p.accent else p.text)
        }
    }
}

/** Renders launcher icons on a worker thread; never called from the UI thread. */
internal object IconRenderer {
    /** Adaptive layers are 108 units with a 72-unit safe zone: draw them at 1.5× to fill the mask. */
    private const val LAYER_SCALE = 1.5f
    private const val LEGACY_INSET = 0.18f

    fun render(drawable: Drawable, size: Int, render: IconRender): Bitmap {
        if (render == IconRender.SYSTEM) return drawable.toBitmap(size, size)
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val mask = shapePath(render.shape, size.toFloat())
        canvas.save()
        canvas.clipPath(mask)
        val adaptive = drawable as? AdaptiveIconDrawable
        when (render.style) {
            IconStyle.ORIGINAL -> {
                if (adaptive != null) {
                    adaptive.background?.let { drawLayer(canvas, it, size) }
                    adaptive.foreground?.let { drawLayer(canvas, it, size) }
                } else {
                    canvas.drawColor(opaque(render.plate))
                    drawInset(canvas, drawable, size, null)
                }
            }
            IconStyle.MONOCHROME -> {
                canvas.drawColor(opaque(render.plate))
                val monochrome = if (Build.VERSION.SDK_INT >= 33) adaptive?.monochrome else null
                if (monochrome != null) {
                    val layer = monochrome.mutate()
                    layer.setTint(opaque(render.tint))
                    drawLayer(canvas, layer, size)
                } else {
                    // No monochrome layer: map luminance to the tint so the glyph keeps its shape.
                    val filter = luminanceTint(render.tint)
                    if (adaptive?.foreground != null) {
                        val layer = adaptive.foreground!!.mutate()
                        layer.colorFilter = filter
                        drawLayer(canvas, layer, size)
                        layer.colorFilter = null
                    } else drawInset(canvas, drawable, size, filter)
                }
            }
        }
        canvas.restore()
        return bitmap
    }

    private fun drawLayer(canvas: Canvas, layer: Drawable, size: Int) {
        val extra = ((LAYER_SCALE - 1f) / 2f * size).toInt()
        layer.setBounds(-extra, -extra, size + extra, size + extra)
        layer.draw(canvas)
    }

    private fun drawInset(canvas: Canvas, drawable: Drawable, size: Int, filter: ColorMatrixColorFilter?) {
        val inset = (size * LEGACY_INSET).toInt()
        val source = drawable.toBitmap(size - 2 * inset, size - 2 * inset)
        canvas.drawBitmap(source, inset.toFloat(), inset.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter })
    }

    private fun opaque(rgb: Int) = rgb or (0xFF shl 24)

    /** Grey value of each pixel scaled onto [tint]; alpha is preserved. */
    private fun luminanceTint(tint: Int): ColorMatrixColorFilter {
        val r = (tint shr 16 and 0xFF) / 255f; val g = (tint shr 8 and 0xFF) / 255f; val b = (tint and 0xFF) / 255f
        val lum = floatArrayOf(.2126f, .7152f, .0722f)
        return ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            lum[0] * r, lum[1] * r, lum[2] * r, 0f, 0f,
            lum[0] * g, lum[1] * g, lum[2] * g, 0f, 0f,
            lum[0] * b, lum[1] * b, lum[2] * b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )))
    }

    fun shapePath(shape: IconShape, size: Float): Path = Path().apply {
        when (shape) {
            IconShape.SYSTEM, IconShape.CIRCLE -> addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
            IconShape.SQUARE -> addRect(RectF(0f, 0f, size, size), Path.Direction.CW)
            IconShape.ROUNDED -> addRoundRect(RectF(0f, 0f, size, size), size * .22f, size * .22f, Path.Direction.CW)
            IconShape.SQUIRCLE -> {
                // Superellipse |x|^4 + |y|^4 = 1, sampled finely enough for launcher icon sizes.
                val half = size / 2f
                for (step in 0..72) {
                    val t = step / 72.0 * 2 * Math.PI
                    val c = cos(t); val s = sin(t)
                    val x = half + half * (sign(c) * abs(c).pow(0.5)).toFloat()
                    val y = half + half * (sign(s) * abs(s).pow(0.5)).toFloat()
                    if (step == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
        }
    }
}
