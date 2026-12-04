package dev.hyprdroid.launcher

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** VF-5: live preview, Back cancels the draft, Save persists, rollback restores the replaced theme. */
@RunWith(AndroidJUnit4::class)
class ThemeEditorTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val shell get() = ShellRepository(instrumentation.targetContext)
    private fun stored() = runBlocking { shell.settings.first().theme.tokens }
    private fun await(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
    private fun openEditor(capture: Boolean = false) {
        compose.onNodeWithContentDescription("Меню оболочки").performClick()
        await("shell-settings")
        if (capture) { compose.waitForIdle(); captureShellScreen("shell-settings") }
        compose.onNodeWithText("Оформление").performScrollTo().performClick()
        await("theme-editor")
    }

    @Test fun previewCancelSaveAndRestorePrevious() {
        dismissBackgroundPixelLauncherAnr()
        runBlocking { shell.setTheme(HyprPresets.MOCHA) }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            await("home-pager")
            openEditor(capture = true)
            compose.onNodeWithTag("theme-preset-forge").performScrollTo().performClick()
            compose.waitForIdle()
            assertEquals("A draft is only a preview", HyprPresets.MOCHA, stored())
            UiDevice.getInstance(instrumentation).pressBack()
            gone("theme-editor")
            assertEquals(HyprPresets.MOCHA, stored())

            openEditor()
            compose.onNodeWithTag("theme-preset-forge").performScrollTo().performClick()
            compose.onNodeWithTag("theme-apply").performScrollTo().performClick()
            gone("theme-editor")
            compose.waitUntil(5_000) { stored() == HyprPresets.FORGE }
            captureShellScreen("vf5-forge-home")
            assertTrue(runBlocking { shell.settings.first().theme.hasPrevious })

            openEditor()
            compose.onNodeWithTag("theme-restore-previous").performScrollTo().performClick()
            gone("theme-editor")
            compose.waitUntil(5_000) { stored() == HyprPresets.MOCHA }
        } finally {
            scenario.close()
            runBlocking { shell.setTheme(HyprPresets.MOCHA) }
        }
    }
}
