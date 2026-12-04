package dev.hyprdroid.launcher

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings concept C: the rice carousel applies a preset with its wallpaper, and Undo restores both. */
@RunWith(AndroidJUnit4::class)
class SettingsRiceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val repo = ShellRepository(InstrumentationRegistry.getInstrumentation().targetContext)
    private fun await(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test fun carouselAppliesAndUndoRestoresThemeAndWallpaperChoice() {
        dismissBackgroundPixelLauncherAnr()
        runBlocking {
            repo.setPresentation(ShellPresentation(desktopMode = DesktopMode.CLEAN))
            repo.setTheme(HyprPresets.MONOLITH, useThemeWallpaper = false)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            await("home-pager")
            compose.onNodeWithContentDescription("Меню оболочки").performClick()
            await("settings-rice")
            HyprPresets.ALL.forEach { compose.onNodeWithTag("settings-rice-${it.id}").assertExists() }
            compose.onNodeWithTag("settings-rice-monolith").assertIsSelected()
            compose.waitForIdle()
            captureShellScreen("settings-rice")
            compose.onNodeWithTag("settings-rice-velvet").performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { repo.settings.first().theme.tokens.id == "velvet" } }
            assertEquals(true, runBlocking { repo.settings.first().themeWallpaper })
            await("settings-rice-applied")
            compose.onNodeWithTag("settings-rice-velvet").assertIsSelected()
            compose.waitForIdle()
            captureShellScreen("settings-rice-velvet")
            compose.onNodeWithTag("settings-rice-undo").performClick()
            compose.waitUntil(5_000) { runBlocking { repo.settings.first().theme.tokens.id == "monolith" } }
            assertEquals(false, runBlocking { repo.settings.first().themeWallpaper })
            compose.onNodeWithTag("settings-rice-monolith").assertIsSelected()
        }
    }
}
