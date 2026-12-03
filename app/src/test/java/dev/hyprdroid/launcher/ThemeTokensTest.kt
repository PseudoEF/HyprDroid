package dev.hyprdroid.launcher

import dev.hyprdroid.launcher.data.ThemeCodec
import androidx.compose.ui.graphics.Color
import dev.hyprdroid.launcher.ui.theme.BorderStyle
import dev.hyprdroid.launcher.ui.theme.FontChoice
import dev.hyprdroid.launcher.ui.theme.HyprLimits
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprShapes
import dev.hyprdroid.launcher.ui.theme.HyprTerminal
import dev.hyprdroid.launcher.ui.theme.contrastRatio
import dev.hyprdroid.launcher.ui.theme.rgb
import dev.hyprdroid.launcher.ui.theme.toColorScheme
import dev.hyprdroid.launcher.ui.theme.toTypography
import androidx.compose.material3.Typography
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Colours hard-coded in the shell before design tokens (commit 7a98cc3). */
private object Mocha {
    val Base = Color(0xFF1E1E2E); val Mantle = Color(0xFF181825); val Surface = Color(0xFF313244); val Outline = Color(0xFF585B70)
    val Text = Color(0xFFCDD6F4); val Subtext = Color(0xFFBAC2DE); val Lavender = Color(0xFFB4BEFE); val Mauve = Color(0xFFCBA6F7)
    val Green = Color(0xFFA6E3A1); val Red = Color(0xFFF38BA8)
}

class ThemeTokensTest {
    @Test fun legacyPresetReproducesPreviousHardCodedScheme() {
        val p = HyprPresets.MOCHA.palette
        assertEquals(Mocha.Base, rgb(p.background)); assertEquals(Mocha.Mantle, rgb(p.surface))
        assertEquals(Mocha.Surface, rgb(p.surfaceAlt)); assertEquals(Mocha.Outline, rgb(p.outline))
        assertEquals(Mocha.Text, rgb(p.text)); assertEquals(Mocha.Subtext, rgb(p.textMuted))
        assertEquals(Mocha.Mauve, rgb(p.accent)); assertEquals(Mocha.Lavender, rgb(p.accent2))
        assertEquals(Mocha.Green, rgb(p.success)); assertEquals(Mocha.Red, rgb(p.error))
        val scheme = HyprPresets.MOCHA.toColorScheme()
        assertEquals(Mocha.Mauve, scheme.primary); assertEquals(Mocha.Lavender, scheme.secondary)
        assertEquals(Mocha.Base, scheme.onPrimary); assertEquals(Mocha.Surface, scheme.primaryContainer)
        assertEquals(Mocha.Mantle, scheme.surface); assertEquals(Mocha.Subtext, scheme.onSurfaceVariant)
        assertEquals(Mocha.Outline, scheme.outline); assertEquals(Mocha.Red, scheme.error)
        assertEquals(Typography(), HyprPresets.MOCHA.toTypography())
        assertEquals(.92f, HyprPresets.MOCHA.alpha.surface)
        assertEquals(12, HyprPresets.MOCHA.shape.tileDp)
        assertEquals(22, HyprPresets.MOCHA.shape.panelDp); assertEquals(24, HyprPresets.MOCHA.shape.sheetDp)
        assertEquals(18, HyprPresets.MOCHA.shape.itemDp); assertEquals(10, HyprPresets.MOCHA.shape.controlDp)
        assertEquals(6, HyprPresets.MOCHA.shape.chipDp)
        assertEquals(.7f, HyprPresets.MOCHA.alpha.panelOutline); assertEquals(.5f, HyprPresets.MOCHA.alpha.tileOutline)
        assertEquals(1, HyprPresets.MOCHA.border.inactiveDp)
    }

    @Test fun freshInstallsUseMonolithWhileLegacyKeepsMocha() {
        assertEquals("monolith", HyprPresets.FRESH_INSTALL_DEFAULT.id)
        assertEquals("mocha", HyprPresets.LEGACY_DEFAULT.id)
    }

    @Test fun everyPresetIsValidReadableAndRoundTrips() {
        for (preset in HyprPresets.ALL) {
            assertEquals(preset, preset.validated())
            assertTrue("${preset.id} text contrast", preset.textContrast >= HyprLimits.MIN_TEXT_CONTRAST)
            assertEquals(preset, ThemeCodec.decode(ThemeCodec.encode(preset)))
        }
        assertEquals(FontChoice.JETBRAINS_MONO, HyprPresets.FORGE.type.mono)
        assertEquals(BorderStyle.GRADIENT, HyprPresets.VELVET.border.activeStyle)
    }

    @Test fun partialDocumentOverlaysItsBasePreset() {
        val tokens = ThemeCodec.decode("""{"version":1,"base":"velvet","id":"my-rice","shape":{"tileDp":4},"unknownFutureKey":true}""")
        assertEquals("my-rice", tokens.id)
        assertEquals(4, tokens.shape.tileDp)
        assertEquals(HyprPresets.VELVET.palette, tokens.palette)
        assertEquals(HyprPresets.VELVET.space, tokens.space)
        assertEquals(HyprPresets.VELVET.terminal, tokens.terminal)
    }

    @Test fun paletteOverrideRederivesTerminalUnlessTerminalIsGiven() {
        val tokens = ThemeCodec.decode("""{"version":1,"base":"monolith","palette":{"accent":"#FF0080"}}""")
        assertEquals(0xFF0080, tokens.palette.accent)
        assertEquals(HyprTerminal.from(tokens.palette), tokens.terminal)
        val explicit = ThemeCodec.decode("""{"version":1,"base":"monolith","palette":{"accent":"#FF0080"},"terminal":{"cursor":"#00FF00"}}""")
        assertEquals(0x00FF00, explicit.terminal.cursor)
        assertEquals(HyprPresets.MONOLITH.terminal.prompt, explicit.terminal.prompt)
    }

    @Test fun outOfRangeValuesAreClamped() {
        val tokens = ThemeCodec.decode("""{"version":1,"base":"mocha","shape":{"tileDp":99,"controlDp":40},"alpha":{"surface":0.1},
            "border":{"activeDp":9,"gradientAngle":-45},"space":{"gapInnerDp":-3},"type":{"scale":5,"clockWeight":451},"motion":{"scale":-1}}""")
        assertEquals(28, tokens.shape.tileDp)
        assertEquals(28, tokens.shape.controlDp)
        assertEquals(.5f, tokens.alpha.surface)
        assertEquals(4, tokens.border.activeDp)
        assertEquals(315, tokens.border.gradientAngle)
        assertEquals(0, tokens.space.gapInnerDp)
        assertEquals(1.3f, tokens.type.scale)
        assertEquals(400, tokens.type.clockWeight)
        assertEquals(0f, tokens.motion.scale)
        assertEquals(6, HyprShapes(tileDp = 6, controlDp = 20).validated().controlDp)
    }

    @Test fun unreadableDocumentsAreRejectedSoTheyAreNeverOverwritten() {
        val bad = listOf(
            """{"version":2}""", """{"base":"mocha"}""", """{"version":1,"base":"nope"}""",
            """{"version":1,"palette":{"text":"red"}}""", """{"version":1,"palette":{"text":"#12345"}}""",
            """{"version":1,"border":{"activeStyle":"NEON"}}""", """{"version":1,"id":"Bad Id!"}""",
            "not json", "{" + " ".repeat(ThemeCodec.MAX_CHARS) + "}",
        )
        for (raw in bad) try { ThemeCodec.decode(raw); fail("Must reject: ${raw.take(40)}") } catch (_: IOException) { }
    }

    @Test fun contrastMatchesWcagReferenceValues() {
        assertEquals(21.0, contrastRatio(0x000000, 0xFFFFFF), 0.01)
        assertEquals(1.0, contrastRatio(0x777777, 0x777777), 0.001)
    }
}
