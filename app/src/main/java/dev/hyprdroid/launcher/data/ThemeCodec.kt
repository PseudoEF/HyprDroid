package dev.hyprdroid.launcher.data

import dev.hyprdroid.launcher.ui.theme.HyprAlphas
import dev.hyprdroid.launcher.ui.theme.HyprBorders
import dev.hyprdroid.launcher.ui.theme.HyprIcons
import dev.hyprdroid.launcher.ui.theme.HyprWallpaper
import dev.hyprdroid.launcher.ui.theme.HyprMotion
import dev.hyprdroid.launcher.ui.theme.HyprPalette
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprShapes
import dev.hyprdroid.launcher.ui.theme.HyprSpacing
import dev.hyprdroid.launcher.ui.theme.HyprTerminal
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.ui.theme.HyprType
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

/**
 * `theme_configuration` document, schema 1. Values are data only and overlay a built-in
 * base preset, so a document may omit fields. Unknown keys are ignored; an unknown schema
 * version or malformed value is rejected so the caller never overwrites what it cannot read.
 */
internal object ThemeCodec {
    const val VERSION = 1
    const val KEY = "theme_configuration"
    const val PREVIOUS_KEY = "theme_configuration_previous"
    const val MAX_CHARS = 16 * 1024
    private val HEX = Regex("#[0-9a-fA-F]{6}")

    fun encode(t: HyprTokens): String {
        val p = t.palette
        val base = HyprPresets.byId(t.id)?.id ?: HyprPresets.LEGACY_DEFAULT.id
        return JSONObject()
            .put("version", VERSION).put("base", base).put("id", t.id)
            .put("palette", JSONObject().put("background", hex(p.background)).put("surface", hex(p.surface))
                .put("surfaceAlt", hex(p.surfaceAlt)).put("outline", hex(p.outline)).put("text", hex(p.text))
                .put("textMuted", hex(p.textMuted)).put("accent", hex(p.accent)).put("accent2", hex(p.accent2))
                .put("onAccent", hex(p.onAccent)).put("success", hex(p.success)).put("warning", hex(p.warning)).put("error", hex(p.error)))
            .put("alpha", JSONObject().put("surface", t.alpha.surface.toDouble()).put("panelOutline", t.alpha.panelOutline.toDouble())
                .put("tileOutline", t.alpha.tileOutline.toDouble()).put("dock", t.alpha.dock.toDouble()).put("tile", t.alpha.tile.toDouble()))
            .put("border", JSONObject().put("activeDp", t.border.activeDp).put("inactiveDp", t.border.inactiveDp)
                .put("activeStyle", t.border.activeStyle.name).put("gradientAngle", t.border.gradientAngle))
            .put("shape", JSONObject().put("tileDp", t.shape.tileDp).put("panelDp", t.shape.panelDp).put("sheetDp", t.shape.sheetDp).put("itemDp", t.shape.itemDp)
                .put("controlDp", t.shape.controlDp).put("chipDp", t.shape.chipDp))
            .put("space", JSONObject().put("gapInnerDp", t.space.gapInnerDp).put("gapOuterDp", t.space.gapOuterDp).put("tilePaddingDp", t.space.tilePaddingDp))
            .put("type", JSONObject().put("ui", t.type.ui.name).put("mono", t.type.mono.name).put("scale", t.type.scale.toDouble()).put("clockWeight", t.type.clockWeight))
            .put("motion", JSONObject().put("scale", t.motion.scale.toDouble()).put("workspaceTransition", t.motion.workspaceTransition.name))
            .put("terminal", JSONObject().put("prompt", hex(t.terminal.prompt)).put("input", hex(t.terminal.input)).put("output", hex(t.terminal.output))
                .put("system", hex(t.terminal.system)).put("error", hex(t.terminal.error)).put("cursor", hex(t.terminal.cursor))
                .put("cursorStyle", t.terminal.cursorStyle.name))
            .put("icons", JSONObject().put("shape", t.icons.shape.name).put("style", t.icons.style.name).put("tint", t.icons.tint.name))
            .put("wallpaper", JSONObject().put("style", t.wallpaper.style.name).put("animated", t.wallpaper.animated).put("fps", t.wallpaper.fps))
            .toString()
    }

    fun decode(raw: String): HyprTokens {
        if (raw.length > MAX_CHARS) throw IOException("Theme document is too large")
        return try {
            val json = JSONObject(raw)
            if (json.optInt("version", -1) != VERSION) throw IOException("Unsupported theme schema")
            val base = HyprPresets.byId(json.optString("base", HyprPresets.LEGACY_DEFAULT.id)) ?: throw IOException("Unknown base theme")
            val palette = json.optJSONObject("palette").let { o ->
                val b = base.palette
                HyprPalette(o.color("background", b.background), o.color("surface", b.surface), o.color("surfaceAlt", b.surfaceAlt),
                    o.color("outline", b.outline), o.color("text", b.text), o.color("textMuted", b.textMuted), o.color("accent", b.accent),
                    o.color("accent2", b.accent2), o.color("onAccent", b.onAccent), o.color("success", b.success),
                    o.color("warning", b.warning), o.color("error", b.error))
            }
            // A palette override without explicit terminal colours re-derives them from the new palette.
            val terminalBase = if (json.has("palette") && !json.has("terminal")) HyprTerminal.from(palette) else base.terminal
            HyprTokens(
                id = json.optString("id", base.id),
                palette = palette,
                alpha = json.optJSONObject("alpha").let { o -> val b = base.alpha
                    HyprAlphas(o.float("surface", b.surface), o.float("panelOutline", b.panelOutline), o.float("tileOutline", b.tileOutline), o.float("dock", b.dock), o.float("tile", b.tile)) },
                border = json.optJSONObject("border").let { o -> val b = base.border
                    HyprBorders(o.int("activeDp", b.activeDp), o.int("inactiveDp", b.inactiveDp), o.enum("activeStyle", b.activeStyle), o.int("gradientAngle", b.gradientAngle)) },
                shape = json.optJSONObject("shape").let { o -> val b = base.shape
                    HyprShapes(o.int("tileDp", b.tileDp), o.int("panelDp", b.panelDp), o.int("sheetDp", b.sheetDp), o.int("itemDp", b.itemDp), o.int("controlDp", b.controlDp), o.int("chipDp", b.chipDp)) },
                space = json.optJSONObject("space").let { o -> val b = base.space
                    HyprSpacing(o.int("gapInnerDp", b.gapInnerDp), o.int("gapOuterDp", b.gapOuterDp), o.int("tilePaddingDp", b.tilePaddingDp)) },
                type = json.optJSONObject("type").let { o -> val b = base.type
                    HyprType(o.enum("ui", b.ui), o.enum("mono", b.mono), o.float("scale", b.scale), o.int("clockWeight", b.clockWeight)) },
                motion = json.optJSONObject("motion").let { o -> val b = base.motion
                    HyprMotion(o.float("scale", b.scale), o.enum("workspaceTransition", b.workspaceTransition)) },
                terminal = json.optJSONObject("terminal").let { o -> val b = terminalBase
                    HyprTerminal(o.color("prompt", b.prompt), o.color("input", b.input), o.color("output", b.output), o.color("system", b.system),
                        o.color("error", b.error), o.color("cursor", b.cursor), o.enum("cursorStyle", b.cursorStyle)) },
                icons = json.optJSONObject("icons").let { o -> val b = base.icons
                    HyprIcons(o.enum("shape", b.shape), o.enum("style", b.style), o.enum("tint", b.tint)) },
                wallpaper = json.optJSONObject("wallpaper").let { o -> HyprWallpaper(o.enum("style", base.wallpaper.style),
                    if (o != null && o.has("animated")) o.getBoolean("animated") else base.wallpaper.animated, o.int("fps", base.wallpaper.fps)) },
            ).validated()
        } catch (error: JSONException) { throw IOException("Invalid theme document", error) }
          catch (error: IllegalArgumentException) { throw IOException("Invalid theme document", error) }
    }

    private fun hex(color: Int) = "#%06X".format(color and 0xFFFFFF)

    private fun JSONObject?.color(key: String, fallback: Int): Int {
        if (this == null || !has(key)) return fallback
        val value = getString(key)
        if (!HEX.matches(value)) throw IOException("Invalid colour for $key")
        return value.substring(1).toInt(16)
    }
    private fun JSONObject?.int(key: String, fallback: Int): Int = if (this == null || !has(key)) fallback else getInt(key)
    private fun JSONObject?.float(key: String, fallback: Float): Float = if (this == null || !has(key)) fallback else getDouble(key).toFloat()
    private inline fun <reified E : Enum<E>> JSONObject?.enum(key: String, fallback: E): E =
        if (this == null || !has(key)) fallback else enumValueOf<E>(getString(key))
}

