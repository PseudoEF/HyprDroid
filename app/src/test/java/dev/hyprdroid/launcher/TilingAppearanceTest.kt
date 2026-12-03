package dev.hyprdroid.launcher

import androidx.compose.ui.graphics.SolidColor
import dev.hyprdroid.launcher.ui.insetForGap
import dev.hyprdroid.launcher.ui.theme.AngleGradient
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.activeBorderBrush
import dev.hyprdroid.launcher.ui.theme.toColors
import dev.hyprdroid.launcher.workspaceengine.LayoutArea
import dev.hyprdroid.launcher.workspaceengine.LayoutRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TilingAppearanceTest {
    private val area = LayoutArea(1000, 2000)

    @Test fun zeroGapKeepsEngineGeometry() {
        val rect = LayoutRect(0, 0, 500, 2000)
        assertEquals(rect, insetForGap(rect, area, 0))
        assertEquals(0, HyprPresets.MOCHA.space.gapInnerDp)
        assertEquals(12, HyprPresets.MOCHA.space.gapOuterDp)
    }

    @Test fun neighboursAreExactlyOneGapApartAndOuterEdgesStayAligned() {
        val left = insetForGap(LayoutRect(0, 0, 500, 2000), area, 9)
        val topRight = insetForGap(LayoutRect(500, 0, 500, 1000), area, 9)
        val bottomRight = insetForGap(LayoutRect(500, 1000, 500, 1000), area, 9)
        assertEquals(0, left.x); assertEquals(0, left.y); assertEquals(2000, left.height)
        assertEquals(9, topRight.x - (left.x + left.width))
        assertEquals(9, bottomRight.y - (topRight.y + topRight.height))
        assertEquals(1000, topRight.x + topRight.width)
        assertEquals(2000, bottomRight.y + bottomRight.height)
    }

    @Test fun tinyTilesNeverGetNegativeSize() {
        val rect = insetForGap(LayoutRect(10, 10, 4, 4), area, 24)
        assertTrue(rect.width >= 0 && rect.height >= 0)
    }

    @Test fun activeBorderFollowsStyleToken() {
        val mocha = HyprPresets.MOCHA
        assertEquals(SolidColor(mocha.palette.toColors().accent), mocha.activeBorderBrush(mocha.palette.toColors()))
        val velvet = HyprPresets.VELVET
        val colors = velvet.palette.toColors()
        assertEquals(AngleGradient(listOf(colors.accent, colors.accent2), 135), velvet.activeBorderBrush(colors))
        assertEquals(1f, mocha.alpha.tile)
    }
}

class ClockSizingTest {
    @Test fun timeFillsWideTilesAndRespectsShortOnes() {
        val wide = dev.hyprdroid.launcher.modules.clockTimeSizeDp(380f, 300f)
        assertTrue("fills width", wide in 110f..125f)
        assertEquals(30f, dev.hyprdroid.launcher.modules.clockTimeSizeDp(380f, 50f), 0.01f)
        assertEquals(160f, dev.hyprdroid.launcher.modules.clockTimeSizeDp(2000f, 2000f), 0.01f)
        assertEquals(14f, dev.hyprdroid.launcher.modules.clockTimeSizeDp(10f, 10f), 0.01f)
    }
}

class ThemeIconsAndWallpaperTest {
    @Test fun iconVariantFollowsTokensAndLegacyKeepsSystemIcons() {
        assertEquals(dev.hyprdroid.launcher.data.IconRender.SYSTEM, dev.hyprdroid.launcher.data.IconRender.of(HyprPresets.MOCHA))
        val monolith = dev.hyprdroid.launcher.data.IconRender.of(HyprPresets.MONOLITH)
        assertEquals(dev.hyprdroid.launcher.ui.theme.IconStyle.MONOCHROME, monolith.style)
        assertEquals(HyprPresets.MONOLITH.palette.text, monolith.tint)
        val forge = dev.hyprdroid.launcher.data.IconRender.of(HyprPresets.FORGE)
        assertEquals(HyprPresets.FORGE.palette.accent, forge.tint)
        assertTrue(monolith.variant != forge.variant && monolith.variant != "system")
    }

    @Test fun wallpaperParticlesAreDeterministicAndInRange() {
        val a = dev.hyprdroid.launcher.ui.particles(50, 7L)
        assertEquals(a, dev.hyprdroid.launcher.ui.particles(50, 7L))
        assertTrue(a.all { it.x in 0f..1f && it.y in 0f..1f && it.size in 0f..1f && it.speed in .4f..1f })
        assertEquals(dev.hyprdroid.launcher.ui.theme.WallpaperStyle.RAIN, HyprPresets.MONOLITH.wallpaper.style)
    }

    @Test fun themeWallpapersAreStaticByDefaultAndFpsIsBounded() {
        assertTrue(HyprPresets.ALL.none { it.wallpaper.animated })
        val tokens = dev.hyprdroid.launcher.data.ThemeCodec.decode("""{"version":1,"base":"velvet","wallpaper":{"animated":true,"fps":99}}""")
        assertTrue(tokens.wallpaper.animated)
        assertEquals(30, tokens.wallpaper.fps)
        assertEquals(1, dev.hyprdroid.launcher.ui.theme.HyprWallpaper(fps = 0).validated().fps)
        val rice = dev.hyprdroid.launcher.dotfiles.RiceToml.read("schema = 1\n[meta]\nname = \"A\"\n[theme.wallpaper]\nanimated = true\nfps = 8\n").rice!!
        assertEquals(8, rice.theme.wallpaper.fps)
        assertEquals(rice, dev.hyprdroid.launcher.dotfiles.RiceToml.read(dev.hyprdroid.launcher.dotfiles.RiceToml.write(rice)).rice)
    }
}
