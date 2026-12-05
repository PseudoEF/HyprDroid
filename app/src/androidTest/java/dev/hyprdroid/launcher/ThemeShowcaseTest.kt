package dev.hyprdroid.launcher

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hyprdroid.launcher.data.LauncherCatalog
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.workspaceengine.Orientation
import dev.hyprdroid.launcher.workspaceengine.SplitId
import dev.hyprdroid.launcher.workspaceengine.WindowId
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import dev.hyprdroid.launcher.workspaceengine.WorkspaceWindow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Renders the same tiled home with every preset, its icons and theme wallpaper, for design review (vf-showcase-<preset>.png). */
@RunWith(AndroidJUnit4::class)
class ThemeShowcaseTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    internal fun seedLayout() = runBlocking {
        dismissBackgroundPixelLauncherAnr()
        val workspace = WorkspaceRepository(context)
        workspace.settings.first().workspaces.forEach { w -> w.items.forEach { workspace.removeItem(w.id, it.id) } }
        workspace.selectWorkspace(0)
        val shell = ShellRepository(context)
        // A still frame: Compose idling must not wait on the ambient wallpaper loop.
        shell.setPresentation(ShellPresentation(desktopMode = DesktopMode.CLEAN, wallpaperMotion = false))
        val apps = LauncherCatalog(context).load().map { it.componentId }.filter { !it.startsWith(context.packageName) }.take(4)
        shell.settings.first().favorites.forEach { shell.setFavorite(it, false) }
        apps.forEach { shell.setFavorite(it, true) }
        val clock = WindowId("showcase-clock"); val system = WindowId("showcase-system"); val terminal = WindowId("showcase-terminal")
        val engine = WorkspaceEngine()
        engine.addFirstWindow(WorkspaceWindow(clock, "hyprdroid.apps"))
        engine.splitWindow(clock, Orientation.VERTICAL, SplitId("showcase-rows"), WorkspaceWindow(system, "hyprdroid.command"))
        engine.splitWindow(system, Orientation.HORIZONTAL, SplitId("showcase-cols"), WorkspaceWindow(terminal, "hyprdroid.command"))
        engine.focusWindow(terminal)
        val store = WorkspaceEngineStore(context)
        store.save("0", engine)
        store.setOpen("0", true)
    }

    @Test fun everyPresetRendersTheSameTiledHome() {
        seedLayout()
        val shell = ShellRepository(context)
        try {
            for (preset in HyprPresets.ALL) {
                runBlocking { shell.setTheme(preset, useThemeWallpaper = true) }
                val scenario = ActivityScenario.launch(MainActivity::class.java)
                try {
                    compose.waitUntil(15_000) { compose.onAllNodesWithTag("tiling-window-showcase-terminal").fetchSemanticsNodes().isNotEmpty() }
                    compose.waitForIdle()
                    Thread.sleep(1_500) // first app catalogue frame and themed icons
                    captureShellScreen("vf-showcase-${preset.id}")
                    assertTrue(runBlocking { shell.settings.first().theme.tokens == preset })
                } finally { scenario.close() }
            }
        } finally {
            runBlocking {
                shell.setTheme(HyprPresets.MOCHA, useThemeWallpaper = false)
                WorkspaceEngineStore(context).apply { save("0", WorkspaceEngine()); setOpen("0", false) }
            }
        }
    }
}
