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
internal fun RiceCarousel(
    currentId: String?,
    onApply: (HyprTokens) -> Unit,
    tagPrefix: String = "settings-rice",
    enabled: Boolean = true,
    /** The selected preset has local edits: tapping it again restores the preset. */
    modified: Boolean = false,
    compact: Boolean = false,
) {
    val width = if (compact) 88.dp else 116.dp
    Row(Modifier.horizontalScroll(rememberScrollState()).testTag(tagPrefix), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HyprPresets.ALL.forEach { preset ->
            val selected = preset.id == currentId
            val title = riceTitle(preset.id) + if (selected && modified) tr(R.string.ui_modified) else ""
            Column(
                Modifier.width(width).clip(Hypr.shapes.item)
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = tr(R.string.ui_apply)) {
                        if (!selected || modified) onApply(preset)
                    }
                    .semantics { this.selected = selected; contentDescription = tr(R.string.ui_fmt_rice_card, title) }
                    .testTag("$tagPrefix-${preset.id}")
                    .padding(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RicePreview(preset, selected, width, if (compact) 148.dp else 196.dp)
                Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) Hypr.colors.accent else Hypr.colors.text)
            }
        }
    }
}

/** Phone-shaped miniature: wallpaper, top bar, three tiles and the dock, in the preset's colours and corners. */
@Composable
private fun RicePreview(tokens: HyprTokens, selected: Boolean, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp) {
    val colors = tokens.palette.toColors()
    val frame = Hypr.shapes.item
    Box(Modifier.size(width, height).clip(frame)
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

/** Picture ids for settings rows (see [AppMenuAction.glyph]). */
internal object SettingsGlyph {
    const val THEME = "theme"; const val LAYOUT = "layout"; const val WORKSPACES = "workspaces"; const val EDIT = "edit"
    const val VIEW = "view"; const val ORDER = "order"; const val IMAGE = "image"; const val PHONE = "phone"
    const val DOCK = "dock"; const val PANELS = "panels"; const val TOGGLES = "toggles"; const val TILES = "tiles"
    const val TERMINAL = "terminal"; const val POWER = "power"; const val HOME = "home"; const val INFO = "info"
    const val REFRESH = "refresh"; const val WEATHER = "weather"; const val MEDIA = "media"

    fun forSection(section: String) = when (section) {
        SettingsSection.DESKTOP -> WORKSPACES; SettingsSection.WALLPAPER -> IMAGE; SettingsSection.PANELS -> PANELS
        SettingsSection.TILES -> TILES; SettingsSection.SYSTEM -> INFO; else -> REFRESH
    }
}

/** Vector glyph on a tinted tile, drawn in the theme accent (no bitmap or third-party icon set). */
@Composable
internal fun SettingsGlyphIcon(glyph: String, modifier: Modifier = Modifier) {
    val tint = Hypr.colors.accent
    Box(modifier.size(40.dp).clip(Hypr.shapes.control), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(tint.copy(alpha = .16f))
            val s = size.minDimension
            val w = s * .06f
            val stroke = Stroke(w, cap = StrokeCap.Round)
            val o = s * .27f
            val e = s - o
            val c = s / 2
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, Offset(x1, y1), Offset(x2, y2), w, StrokeCap.Round)
            fun frame(x: Float, y: Float, fw: Float, fh: Float, r: Float = s * .05f) =
                drawRoundRect(tint, Offset(x, y), Size(fw, fh), CornerRadius(r), style = stroke)
            when (glyph) {
                SettingsGlyph.THEME -> {
                    drawCircle(tint, s * .23f, Offset(c, c), style = stroke)
                    listOf(-90.0, 30.0, 150.0).forEach { a ->
                        val r = Math.toRadians(a)
                        drawCircle(tint, s * .05f, Offset(c + s * .11f * Math.cos(r).toFloat(), c + s * .11f * Math.sin(r).toFloat()))
                    }
                }
                SettingsGlyph.LAYOUT -> {
                    frame(o, o, e - o, e - o)
                    line(o + s * .06f, o + s * .09f, e - s * .06f, o + s * .09f)
                    line(c - s * .1f, e - s * .08f, c + s * .1f, e - s * .08f)
                }
                SettingsGlyph.WORKSPACES -> {
                    val g = s * .06f
                    val cell = (e - o - g) / 2
                    for (x in 0..1) for (y in 0..1) frame(o + x * (cell + g), o + y * (cell + g), cell, cell, s * .04f)
                }
                SettingsGlyph.EDIT -> {
                    line(o + s * .04f, e - s * .04f, e - s * .06f, o + s * .06f)
                    line(o + s * .04f, e - s * .04f, o + s * .14f, e - s * .04f)
                    line(o + s * .04f, e - s * .04f, o + s * .04f, e - s * .14f)
                }
                SettingsGlyph.VIEW -> for (i in 0..2) {
                    val y = o + s * .04f + i * s * .17f
                    drawCircle(tint, s * .035f, Offset(o + s * .04f, y))
                    line(o + s * .14f, y, e, y)
                }
                SettingsGlyph.ORDER -> {
                    line(c - s * .1f, o, c - s * .1f, e); line(c - s * .1f, o, c - s * .19f, o + s * .1f); line(c - s * .1f, o, c - s * .01f, o + s * .1f)
                    line(c + s * .1f, o, c + s * .1f, e); line(c + s * .1f, e, c + s * .01f, e - s * .1f); line(c + s * .1f, e, c + s * .19f, e - s * .1f)
                }
                SettingsGlyph.IMAGE -> {
                    frame(o, o, e - o, e - o)
                    drawCircle(tint, s * .05f, Offset(e - s * .14f, o + s * .14f))
                    line(o + s * .04f, e - s * .06f, o + s * .2f, o + s * .24f)
                    line(o + s * .2f, o + s * .24f, e - s * .04f, e - s * .06f)
                }
                SettingsGlyph.PHONE -> {
                    frame(c - s * .15f, o - s * .02f, s * .3f, e - o + s * .04f, s * .06f)
                    line(c - s * .04f, e - s * .06f, c + s * .04f, e - s * .06f)
                }
                SettingsGlyph.DOCK -> {
                    frame(o - s * .03f, c, e - o + s * .06f, s * .16f, s * .08f)
                    for (i in 0..2) drawCircle(tint, s * .035f, Offset(o + s * .08f + i * s * .15f, c + s * .08f))
                    line(o, o + s * .04f, e, o + s * .04f)
                }
                SettingsGlyph.PANELS -> {
                    frame(o, o, s * .12f, e - o, s * .04f)
                    frame(e - s * .12f, o, s * .12f, e - o, s * .04f)
                    line(c - s * .06f, c, c + s * .06f, c)
                }
                SettingsGlyph.TOGGLES -> {
                    frame(o, o, e - o, s * .16f, s * .08f); drawCircle(tint, s * .05f, Offset(e - s * .08f, o + s * .08f))
                    frame(o, e - s * .16f, e - o, s * .16f, s * .08f); drawCircle(tint, s * .05f, Offset(o + s * .08f, e - s * .08f), style = stroke)
                }
                SettingsGlyph.TILES -> {
                    frame(o, o, e - o, e - o)
                    line(c, o, c, e); line(c, c, e, c)
                }
                SettingsGlyph.TERMINAL -> {
                    frame(o - s * .03f, o, e - o + s * .06f, e - o)
                    line(o + s * .07f, c - s * .08f, o + s * .17f, c); line(o + s * .17f, c, o + s * .07f, c + s * .08f)
                    line(c, c + s * .09f, e - s * .07f, c + s * .09f)
                }
                SettingsGlyph.POWER -> {
                    drawArc(tint, -60f, 300f, false, Offset(o, o), Size(e - o, e - o), style = stroke)
                    line(c, o - s * .02f, c, c)
                }
                SettingsGlyph.HOME -> {
                    line(o - s * .02f, c, c, o); line(c, o, e + s * .02f, c)
                    frame(o + s * .06f, c - s * .02f, e - o - s * .12f, e - c + s * .02f, s * .03f)
                }
                SettingsGlyph.MEDIA -> {
                    drawCircle(tint, s * .07f, Offset(o + s * .08f, e - s * .06f))
                    drawCircle(tint, s * .07f, Offset(e - s * .06f, e - s * .12f))
                    line(o + s * .15f, e - s * .06f, o + s * .15f, o + s * .02f)
                    line(e + s * .01f, e - s * .12f, e + s * .01f, o - s * .04f)
                    line(o + s * .15f, o + s * .02f, e + s * .01f, o - s * .04f)
                }
                SettingsGlyph.WEATHER -> {
                    drawCircle(tint, s * .1f, Offset(c - s * .07f, c - s * .08f), style = stroke)
                    drawRoundRect(tint, Offset(o, c), Size(e - o, s * .18f), CornerRadius(s * .09f), style = stroke)
                }
                SettingsGlyph.INFO -> {
                    drawCircle(tint, s * .23f, Offset(c, c), style = stroke)
                    drawCircle(tint, s * .035f, Offset(c, c - s * .1f))
                    line(c, c - s * .01f, c, c + s * .11f)
                }
                else -> {
                    drawArc(tint, 40f, 290f, false, Offset(o, o), Size(e - o, e - o), style = stroke)
                    line(e, o + s * .02f, e, o + s * .16f)
                }
            }
        }
    }
}
