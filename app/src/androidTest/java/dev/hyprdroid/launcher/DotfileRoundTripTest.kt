package dev.hyprdroid.launcher

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hyprdroid.launcher.data.LauncherCatalog
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.dotfiles.DotfileService
import dev.hyprdroid.launcher.dotfiles.RiceMeta
import dev.hyprdroid.launcher.dotfiles.RiceToml
import dev.hyprdroid.launcher.dotfiles.planRice
import dev.hyprdroid.launcher.dotfiles.windows
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.modules.BuiltInModules
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** D-4: a shipped rice applies, renders, exports back to the same configuration and can be undone. */
@RunWith(AndroidJUnit4::class)
class DotfileRoundTripTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun velvetAppliesRendersExportsAndUndoes() {
        dismissBackgroundPixelLauncherAnr()
        val shell = ShellRepository(context)
        val service = DotfileService(context, shell, WorkspaceRepository(context), WorkspaceEngineStore(context))
        val text = instrumentation.context.assets.open("velvet.toml").bufferedReader().use { it.readText() }
        val read = RiceToml.read(text)
        assertTrue(read.errors.toString(), read.errors.isEmpty())
        runBlocking {
            shell.setTheme(HyprPresets.MOCHA, useThemeWallpaper = false)
            // A still wallpaper keeps Compose idle for the screenshot.
            shell.setPresentation(ShellPresentation(wallpaperMotion = false))
        }
        val apps = LauncherCatalog(context).load().map { it.componentId }
        val plan = planRice(read.rice!!.copy(desktop = read.rice!!.desktop.copy(wallpaperMotion = false)), read.warnings, apps,
            BuiltInModules.registry.modules.map { it.id }.toSet())
        // Clean base: the rice's clock and battery tiles are GitHub packages, not installed here.
        // They stay in the layout and the preview lists them with an install hint.
        assertEquals(listOf("battery-tile", "clock-tile"), plan.report.missingModules)
        runBlocking { service.apply(plan) }

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("theme-wallpaper-GLOW").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithTag("tiling-surface").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            Thread.sleep(1_000)
            captureShellScreen("dotfile-velvet-applied")
        } finally { scenario.close() }

        val exported = runBlocking { service.current(RiceMeta("Velvet")) }.rice
        assertEquals(plan.rice.theme, exported.theme)
        assertEquals(plan.rice.themeWallpaper, exported.themeWallpaper)
        assertEquals(plan.rice.dock, exported.dock)
        assertEquals(plan.rice.workspaces.map { it.tiling?.layout?.windows() }, exported.workspaces.map { it.tiling?.layout?.windows() })
        assertEquals(plan.rice.panels.right.modules, exported.panels.right.modules.filterNot { it.startsWith("ANDROID_WIDGET:") })

        runBlocking { service.restoreLatest(apps, BuiltInModules.registry.modules.map { it.id }.toSet()) }
        val restored = runBlocking { shell.settings.first() }
        assertEquals(HyprPresets.MOCHA, restored.theme.tokens)
        assertEquals(false, restored.themeWallpaper)
    }
}
