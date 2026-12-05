package dev.hyprdroid.launcher

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.workspaceengine.WindowId
import dev.hyprdroid.launcher.modules.TileCommands
import dev.hyprdroid.launcher.modules.TileCommandPort
import dev.hyprdroid.launcher.modules.TerminalExec
import dev.hyprdroid.launcher.modules.ModuleSummary
import dev.hyprdroid.launcher.modules.CommandProcessor
import dev.hyprdroid.launcher.modules.CommandPanelState
import dev.hyprdroid.launcher.modules.BuiltInModules
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Flips the app language to English, so it runs in its own instrumentation invocation (showcase suite). */
@RunWith(AndroidJUnit4::class)
class ReadmeScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** README pictures (readme-<preset>.png, readme-settings.png): English UI, terminals with output. */
    @Test fun readmeScreenshots() {
        ThemeShowcaseTest().seedLayout()
        val shell = ShellRepository(context)
        RussianLocaleListener.useAppLocale("en-US")
        val tiles = TileCommands(TileCommandPort(add = { null }, list = { emptyList() }, remove = { false }), authorize = {})
        val processor = CommandProcessor(
            modules = { BuiltInModules.registry.modules.map { ModuleSummary(it.id, it.title) } },
            tileCommands = tiles, allowDemo = false,
        )
        try {
            for (preset in listOf(HyprPresets.MONOLITH, HyprPresets.VELVET, HyprPresets.FORGE, HyprPresets.MOCHA)) {
                runBlocking { shell.setTheme(preset, useThemeWallpaper = true) }
                // Typing keeps the focused field animating, so the terminals start with real command output
                // instead: the same processor runs help and modules, and the log is handed over like `todo`.
                for ((window, command) in listOf("showcase-system" to "help", "showcase-terminal" to "modules")) {
                    val terminal = CommandPanelState(WindowId(window))
                    terminal.updateInput(command)
                    terminal.submit(processor)
                    TerminalExec.savedLogs[WindowId(window)] = terminal.lines
                }
                val scenario = ActivityScenario.launch(MainActivity::class.java)
                try {
                    compose.waitUntil(15_000) { compose.onAllNodesWithTag("tiling-window-showcase-terminal").fetchSemanticsNodes().isNotEmpty() }
                    compose.waitForIdle()
                    Thread.sleep(1_500)
                    captureShellScreen("readme-${preset.id}")
                    if (preset == HyprPresets.VELVET) {
                        compose.onNodeWithContentDescription("Shell menu").performClick()
                        compose.waitUntil(10_000) { compose.onAllNodesWithTag("settings-rice").fetchSemanticsNodes().isNotEmpty() }
                        compose.waitForIdle()
                        Thread.sleep(800)
                        captureShellScreen("readme-settings")
                    }
                } finally { scenario.close() }
            }
        } finally {
            RussianLocaleListener.useAppLocale("ru-RU")
            runBlocking {
                shell.setTheme(HyprPresets.MOCHA, useThemeWallpaper = false)
                WorkspaceEngineStore(context).apply { save("0", WorkspaceEngine()); setOpen("0", false) }
            }
        }
    }
}
