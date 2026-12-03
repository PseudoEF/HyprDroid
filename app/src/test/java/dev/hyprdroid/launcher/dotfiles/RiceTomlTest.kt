package dev.hyprdroid.launcher.dotfiles

import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.DockVisibility
import dev.hyprdroid.launcher.model.PanelScope
import dev.hyprdroid.launcher.model.PanelSettings
import dev.hyprdroid.launcher.model.PanelWidget
import dev.hyprdroid.launcher.model.PanelsSettings
import dev.hyprdroid.launcher.model.QuickSettingsConfig
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.model.ShellSettings
import dev.hyprdroid.launcher.model.ThemeSetting
import dev.hyprdroid.launcher.model.Workspace
import dev.hyprdroid.launcher.model.WorkspaceItem
import dev.hyprdroid.launcher.model.WorkspaceSettings
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.workspaceengine.Orientation
import dev.hyprdroid.launcher.workspaceengine.SplitId
import dev.hyprdroid.launcher.workspaceengine.WindowId
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import dev.hyprdroid.launcher.workspaceengine.WorkspaceWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiceTomlTest {
    private val firefox = "org.mozilla.firefox/org.mozilla.fenix.HomeActivity"
    private val termux = "com.termux/com.termux.app.TermuxActivity"

    private fun sampleExport(): RiceExport {
        val shell = ShellSettings(
            favorites = setOf(firefox), favoriteOrder = listOf(firefox),
            wallpaperUri = "content://media/private/photo.jpg",
            sidebar = listOf(WorkspaceItem.AppShortcut(termux, "secret-shortcut")),
            presentation = ShellPresentation(DesktopMode.CLASSIC, DockVisibility.AUTO),
            panelConfiguration = PanelsSettings(right = PanelSettings(scope = PanelScope.EVERYWHERE,
                modules = listOf("QUICK_LAUNCH", "ANDROID_WIDGET:42"), widgets = listOf(PanelWidget(42, "com.example/.Widget", "Weather")))),
            theme = ThemeSetting(HyprPresets.VELVET), themeWallpaper = true,
        )
        val workspaces = WorkspaceSettings(listOf(
            Workspace(0, listOf(WorkspaceItem.AppShortcut(termux), WorkspaceItem.WidgetPlaceholder("w", "x"))),
            Workspace(1), Workspace(2),
        ))
        val engine = WorkspaceEngine()
        engine.addFirstWindow(WorkspaceWindow(WindowId("a"), "hyprdroid.clock"))
        engine.splitWindow(WindowId("a"), Orientation.VERTICAL, SplitId("s1"), WorkspaceWindow(WindowId("b"), "clock-tile"))
        return exportRice(RiceMeta("Velvet Night", "tester"), shell, workspaces, mapOf("0" to engine), setOf("0"), QuickSettingsConfig())
    }

    @Test fun exportRoundTripsThroughToml() {
        val export = sampleExport()
        val text = RiceToml.write(export.rice)
        val read = RiceToml.read(text)
        assertTrue(read.errors.toString(), read.errors.isEmpty())
        assertTrue(read.warnings.toString(), read.warnings.isEmpty())
        assertEquals(export.rice, read.rice)
        assertTrue(text.contains("[theme.colors]"))
        assertTrue(text.contains("[[workspace]]"))
        java.io.File("build/rice-sample.toml").writeText(text) // for manual review of the exported format
    }

    @Test fun deviceBoundDataNeverLeavesTheDevice() {
        val export = sampleExport()
        val text = RiceToml.write(export.rice)
        listOf("content://", "secret-shortcut", "ANDROID_WIDGET", "42", "com.example").forEach {
            assertFalse("exported text must not contain $it", text.contains(it))
        }
        assertTrue(export.omitted.any { it.contains("обоев") })
        assertTrue(export.omitted.any { it.contains("виджеты") })
        assertTrue(export.omitted.any { it.contains("Ярлыки") })
        assertEquals(listOf("clock-tile"), export.rice.requiredModules)
    }

    @Test fun minimalFileUsesDefaultsAndBasePreset() {
        val read = RiceToml.read("schema = 1\n[meta]\nname = \"Tiny\"\n[theme]\nbase = \"forge\"\n[theme.colors]\naccent = \"#00FF88\"\n")
        val rice = assertNotNull(read.rice).let { read.rice!! }
        assertEquals(0x00FF88, rice.theme.palette.accent)
        assertEquals(HyprPresets.FORGE.shape, rice.theme.shape)
        assertEquals("terminal follows the new accent", 0x00FF88, rice.theme.terminal.prompt)
        assertTrue(rice.workspaces.isEmpty())
    }

    @Test fun syntaxErrorsReportLineAndBlockImport() {
        val read = RiceToml.read("schema = 1\n[meta\nname = \"x\"\n")
        assertNull(read.rice)
        assertTrue(read.errors.first(), read.errors.first().contains("Строка 2"))
    }

    @Test fun newerSchemaAndMissingNameAreRejected() {
        assertNull(RiceToml.read("schema = 2\n[meta]\nname = \"x\"\n").rice)
        assertNull(RiceToml.read("[meta]\nname = \"x\"\n").rice)
        assertNull(RiceToml.read("schema = 1\n").rice)
        assertNull(RiceToml.read("schema = 1\n[meta]\nname = \"" + "x".repeat(RiceLimits.MAX_CHARS) + "\"\n").rice)
    }

    @Test fun badValuesBecomeWarningsAndKeepDefaults() {
        val read = RiceToml.read("""
            schema = 1
            run = "rm -rf /"
            [meta]
            name = "Odd"
            [theme]
            base = "nope"
            [theme.colors]
            accent = "red"
            [theme.shapes]
            tile = 999
            [desktop]
            mode = "space"
            [dock]
            apps = ["not a component", "$firefox", "a/.A", "b/.B", "c/.C", "d/.D"]
            [quick_settings]
            tiles = ["QS_WIFI", "QS_SELF_DESTRUCT"]
            [modules]
            required = ["ok-module", "../../evil"]
        """.trimIndent())
        val rice = read.rice!!
        assertEquals(HyprPresets.MOCHA.palette.accent, rice.theme.palette.accent)
        assertEquals(28, rice.theme.shape.tileDp)
        assertEquals(DesktopMode.CLEAN, rice.desktop.mode)
        assertEquals(listOf(firefox, "a/.A", "b/.B", "c/.C"), rice.dock)
        assertEquals(listOf("QS_WIFI"), rice.quickTiles)
        assertEquals(listOf("ok-module"), rice.requiredModules)
        listOf("run", "theme.base", "theme.colors.accent", "desktop.mode", "not a component", "QS_SELF_DESTRUCT", "evil").forEach { needle ->
            assertTrue("warning for $needle in ${read.warnings}", read.warnings.any { it.contains(needle) })
        }
    }

    @Test fun tilingTreeIsBoundedAndRebuildsWithFreshIds() {
        fun nest(depth: Int): String = if (depth == 0) "{ module = \"hyprdroid.clock\" }"
            else "{ split = \"horizontal\", ratio = 0.5, first = ${nest(depth - 1)}, second = { module = \"hyprdroid.system\" } }"
        val deep = RiceToml.read("schema = 1\n[meta]\nname = \"Deep\"\n[[workspace]]\n[workspace.tiling.layout]\nsplit = \"vertical\"\nratio = 0.5\nfirst = ${nest(9)}\nsecond = { module = \"hyprdroid.command\" }\n")
        assertNull(deep.rice!!.workspaces.single().tiling)
        assertTrue(deep.warnings.isNotEmpty())

        val tiling = sampleExport().rice.workspaces.first().tiling!!
        val engine = tiling.toEngine()
        assertEquals(listOf("hyprdroid.clock", "clock-tile"), engine.leaves().map { engine.windowsById()[it]!!.moduleId })
        assertFalse(engine.leaves().any { it.value == "a" || it.value == "b" })
    }
}
