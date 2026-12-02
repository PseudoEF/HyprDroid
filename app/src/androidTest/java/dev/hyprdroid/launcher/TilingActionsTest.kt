package dev.hyprdroid.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.workspaceengine.Orientation
import dev.hyprdroid.launcher.workspaceengine.SplitId
import dev.hyprdroid.launcher.workspaceengine.WindowId
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import dev.hyprdroid.launcher.workspaceengine.WorkspaceWindow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** W-1: directed split from the tile menu, swap by tapping and swap by long-press drag on a header. */
@RunWith(AndroidJUnit4::class)
class TilingActionsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val store get() = WorkspaceEngineStore(context)
    private fun leaves() = runBlocking { store.load().getValue("0").leaves().map { it.value } }
    private fun tiles() = compose.onAllNodes(SemanticsMatcher("tile") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("tiling-window-") == true })

    @Test fun splitSwapByTapAndSwapByDrag() {
        dismissBackgroundPixelLauncherAnr()
        runBlocking {
            val workspace = WorkspaceRepository(context)
            workspace.settings.first().workspaces.forEach { w -> w.items.forEach { workspace.removeItem(w.id, it.id) } }
            workspace.selectWorkspace(0)
            ShellRepository(context).setPresentation(ShellPresentation(desktopMode = DesktopMode.CLEAN))
            val engine = WorkspaceEngine()
            engine.addFirstWindow(WorkspaceWindow(WindowId("top"), "hyprdroid.clock"))
            engine.splitWindow(WindowId("top"), Orientation.VERTICAL, SplitId("s"), WorkspaceWindow(WindowId("bottom"), "hyprdroid.system"))
            store.save("0", engine, open = true)
        }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            compose.waitUntil(15_000) { tiles().fetchSemanticsNodes().size == 2 }

            compose.onNodeWithTag("tiling-tile-menu-top").performClick()
            compose.onNodeWithTag("tiling-split-right-top").performClick()
            compose.waitUntil(5_000) { tiles().fetchSemanticsNodes().size == 3 }
            compose.waitUntil(5_000) { leaves().size == 3 }
            assertEquals("top", leaves().first())

            compose.onNodeWithTag("tiling-tile-menu-top").performClick()
            compose.onNodeWithTag("tiling-swap-top").performClick()
            compose.onNodeWithTag("tiling-swap-banner").assertExists()
            compose.onNodeWithTag("tiling-window-bottom").performClick()
            compose.waitUntil(5_000) { leaves().let { it.first() == "bottom" && it.last() == "top" } }
            compose.onNodeWithTag("tiling-swap-banner").assertDoesNotExist()

            // Long-press the header of the tile now at the end and drop it on the first tile.
            val firstTile = compose.onNodeWithTag("tiling-window-bottom").fetchSemanticsNode().boundsInRoot
            val header = compose.onNodeWithTag("tiling-module-menu-top").fetchSemanticsNode().boundsInRoot
            val dropLocal = firstTile.center - header.topLeft
            compose.onNodeWithTag("tiling-module-menu-top").performTouchInput {
                down(center)
                advanceEventTime(900)
                val steps = 12
                for (i in 1..steps) moveTo(center + (dropLocal - center) * (i / steps.toFloat()))
                up()
            }
            compose.waitUntil(5_000) { leaves().first() == "top" }
            captureShellScreen("w1-tiling-actions")
        } finally {
            scenario.close()
            runBlocking { store.save("0", WorkspaceEngine(), open = false) }
        }
    }
}
