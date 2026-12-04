package dev.hyprdroid.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.R
import dev.hyprdroid.launcher.ui.theme.Hypr
import dev.hyprdroid.launcher.ui.theme.HyprColors
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.ui.theme.toColors

internal fun riceTitle(id: String) = when (id) {
    "monolith" -> "Monolith"; "velvet" -> "Velvet"; "forge" -> "Forge"; "mocha" -> "Mocha"; else -> id
}

/**
 * Settings concept C (owner choice 2026-12-04): the ready-made looks come first. Each card is a
 * miniature home drawn from that preset's own tokens, so the picture always matches what one tap applies.
 */
@Composable
internal fun RiceCarousel(currentId: String?, onApply: (HyprTokens) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).testTag("settings-rice"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HyprPresets.ALL.forEach { preset ->
            val selected = preset.id == currentId
            val title = riceTitle(preset.id)
            Column(
                Modifier.width(116.dp).clip(Hypr.shapes.item)
                    .clickable(role = Role.Button, onClickLabel = tr(R.string.ui_apply)) { if (!selected) onApply(preset) }
                    .semantics { this.selected = selected; contentDescription = tr(R.string.ui_fmt_rice_card, title) }
                    .testTag("settings-rice-${preset.id}")
                    .padding(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RicePreview(preset, selected)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) Hypr.colors.accent else Hypr.colors.text, modifier = Modifier.weight(1f))
                    if (selected) Text("✓", color = Hypr.colors.accent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Phone-shaped miniature: wallpaper, top bar, three tiles and the dock, in the preset's colours and corners. */
@Composable
private fun RicePreview(tokens: HyprTokens, selected: Boolean) {
    val colors = tokens.palette.toColors()
    val frame = Hypr.shapes.item
    Box(Modifier.size(116.dp, 196.dp).clip(frame)
        .border(if (selected) 2.dp else 1.dp, if (selected) Hypr.colors.accent else Hypr.colors.outline, frame)) {
        Canvas(Modifier.fillMaxSize()) { drawMiniHome(colors, tokens.shape.tileDp.dp.toPx() / 3f) }
    }
}

private fun DrawScope.drawMiniHome(c: HyprColors, tileRadius: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(c.surfaceAlt, c.background)))
    drawCircle(Brush.radialGradient(listOf(c.accent.copy(alpha = .35f), Color.Transparent), Offset(w * .85f, h * .18f), w * .7f),
        radius = w * .7f, center = Offset(w * .85f, h * .18f))
    val pad = w * .07f
    val bar = h * .055f
    drawRoundRect(c.surface.copy(alpha = .92f), Offset(pad, pad), Size(w - 2 * pad, bar), CornerRadius(bar / 2))
    for (i in 0..2) drawCircle(if (i == 0) c.accent else c.textMuted.copy(alpha = .6f), bar * .22f,
        Offset(pad + bar * (.7f + i * .8f), pad + bar / 2))
    val top = pad * 2 + bar
    val dockH = h * .075f
    val bottom = h - pad * 2 - dockH
    val gap = pad * .6f
    val leftW = (w - 2 * pad - gap) * .58f
    val rightW = w - 2 * pad - gap - leftW
    val half = (bottom - top - gap) / 2
    val r = CornerRadius(tileRadius)
    fun tile(x: Float, y: Float, tw: Float, th: Float, active: Boolean) {
        drawRoundRect(c.surface.copy(alpha = .94f), Offset(x, y), Size(tw, th), r)
        drawRoundRect(if (active) c.accent else c.outline, Offset(x, y), Size(tw, th), r, style = Stroke(if (active) 2.2f else 1.2f))
    }
    tile(pad, top, leftW, bottom - top, active = true)
    tile(pad + leftW + gap, top, rightW, half, active = false)
    tile(pad + leftW + gap, top + half + gap, rightW, half, active = false)
    // Terminal lines in the active tile.
    for (i in 0..3) {
        val y = top + pad + i * pad * .9f
        drawLine(if (i == 0) c.accent else c.textMuted.copy(alpha = .7f), Offset(pad * 2, y),
            Offset(pad * 2 + leftW * (if (i == 0) .35f else .62f - i * .08f), y), 2.4f, StrokeCap.Round)
    }
    val dockW = w * .62f
    drawRoundRect(c.surface.copy(alpha = .92f), Offset((w - dockW) / 2, h - pad - dockH), Size(dockW, dockH), CornerRadius(dockH / 2))
    listOf(c.accent, c.accent2, c.success, c.warning).forEachIndexed { i, dot ->
        drawCircle(dot, dockH * .28f, Offset((w - dockW) / 2 + dockW * (.2f + i * .2f), h - pad - dockH / 2))
    }
}

/** Vector glyph for a settings section, drawn in the theme colour (no bitmap or third-party icon set). */
@Composable
internal fun SectionGlyph(section: String, modifier: Modifier = Modifier) {
    val tint = Hypr.colors.accent
    Box(modifier.size(40.dp).clip(Hypr.shapes.control).padding(0.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(tint.copy(alpha = .16f))
            val s = size.minDimension
            val stroke = Stroke(s * .06f, cap = StrokeCap.Round)
            val o = s * .27f
            val e = s - o
            when (section) {
                SettingsSection.DESKTOP -> {
                    val g = s * .06f
                    val cell = (e - o - g) / 2
                    for (x in 0..1) for (y in 0..1) drawRoundRect(tint, Offset(o + x * (cell + g), o + y * (cell + g)), Size(cell, cell), CornerRadius(s * .04f), style = stroke)
                }
                SettingsSection.WALLPAPER -> {
                    drawRoundRect(tint, Offset(o, o), Size(e - o, e - o), CornerRadius(s * .05f), style = stroke)
                    drawCircle(tint, s * .05f, Offset(e - s * .14f, o + s * .14f))
                    drawLine(tint, Offset(o + s * .04f, e - s * .06f), Offset(o + s * .2f, o + s * .24f), stroke.width, StrokeCap.Round)
                    drawLine(tint, Offset(o + s * .2f, o + s * .24f), Offset(e - s * .04f, e - s * .06f), stroke.width, StrokeCap.Round)
                }
                SettingsSection.PANELS -> {
                    drawRoundRect(tint, Offset(o, o), Size(s * .12f, e - o), CornerRadius(s * .04f), style = stroke)
                    drawRoundRect(tint, Offset(e - s * .12f, o), Size(s * .12f, e - o), CornerRadius(s * .04f), style = stroke)
                    drawLine(tint, Offset(s * .42f, e - s * .02f), Offset(s * .58f, e - s * .02f), stroke.width, StrokeCap.Round)
                }
                SettingsSection.TILES -> {
                    drawRoundRect(tint, Offset(o, o), Size(e - o, e - o), CornerRadius(s * .05f), style = stroke)
                    drawLine(tint, Offset(s * .5f, o), Offset(s * .5f, e), stroke.width)
                    drawLine(tint, Offset(s * .5f, s * .5f), Offset(e, s * .5f), stroke.width)
                }
                SettingsSection.SYSTEM -> {
                    drawCircle(tint, s * .1f, Offset(s / 2, s / 2), style = stroke)
                    for (i in 0 until 8) {
                        val a = Math.toRadians(i * 45.0)
                        val inner = s * .17f
                        val outer = s * .24f
                        drawLine(tint, Offset(s / 2 + inner * Math.cos(a).toFloat(), s / 2 + inner * Math.sin(a).toFloat()),
                            Offset(s / 2 + outer * Math.cos(a).toFloat(), s / 2 + outer * Math.sin(a).toFloat()), stroke.width, StrokeCap.Round)
                    }
                }
                else -> {
                    drawArc(tint, 40f, 290f, false, Offset(o, o), Size(e - o, e - o), style = stroke)
                    drawLine(tint, Offset(e, o + s * .02f), Offset(e, o + s * .16f), stroke.width, StrokeCap.Round)
                }
            }
        }
    }
}
