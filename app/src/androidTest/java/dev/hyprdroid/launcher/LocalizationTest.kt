package dev.hyprdroid.launcher

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.ShellPresentation
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** English is the default UI language; the run listener switches other tests to Russian. */
@RunWith(AndroidJUnit4::class)
class LocalizationTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun await(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test fun englishSettingsAndHome() {
        dismissBackgroundPixelLauncherAnr()
        runBlocking { ShellRepository(InstrumentationRegistry.getInstrumentation().targetContext).setPresentation(ShellPresentation(desktopMode = DesktopMode.CLEAN)) }
        RussianLocaleListener.useAppLocale("en-US")
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                await("home-pager")
                compose.onNodeWithContentDescription("Shell menu").performClick()
                await("shell-settings")
                compose.onNodeWithText("HyprDroid settings").assertExists()
                compose.onNodeWithText("Appearance").assertExists()
                compose.onNodeWithText("Workspaces").performScrollTo().assertExists()
                compose.waitForIdle()
                captureShellScreen("l10n-en-settings")
                compose.onNodeWithText("Appearance").performScrollTo().performClick()
                await("theme-editor")
                compose.onNodeWithText("Style").assertExists()
                captureShellScreen("l10n-en-appearance")
            }
        } finally { RussianLocaleListener.useAppLocale("ru-RU") }
    }
}
