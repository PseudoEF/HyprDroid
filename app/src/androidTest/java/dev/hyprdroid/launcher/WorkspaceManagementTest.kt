package dev.hyprdroid.launcher

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.ShellPresentation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** W-2 (ADR 0005): add, rename and delete workspaces from the UI; the result survives a restart. */
@RunWith(AndroidJUnit4::class)
class WorkspaceManagementTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get() = WorkspaceRepository(context)
    private fun await(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun names() = runBlocking { repo.settings.first().workspaces.map { it.name } }

    @Test fun addRenameDeleteAndRestart() {
        dismissBackgroundPixelLauncherAnr()
        runBlocking {
            ShellRepository(context).setPresentation(ShellPresentation(desktopMode = DesktopMode.CLEAN))
            // Start from the default three workspaces.
            var settings = repo.settings.first()
            while (settings.workspaces.size > 3) { repo.deleteWorkspace(settings.workspaces.last().id); settings = repo.settings.first() }
            while (settings.workspaces.size < 3) { repo.addWorkspace(); settings = repo.settings.first() }
            settings.workspaces.forEach { repo.renameWorkspace(it.id, "") }
        }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            await("workspace-badge-2")
            compose.onNodeWithTag("workspace-add-bar").performClick()
            await("workspace-badge-3")
            compose.waitUntil(5_000) { runBlocking { repo.settings.first().workspaces.size } == 4 }

            compose.onNodeWithTag("workspace-badge-3").performTouchInput { longClick() }
            await("workspace-quick-actions")
            compose.onNodeWithTag("workspace-quick-rename").performClick()
            compose.onNodeWithTag("workspace-name-field").performTextReplacement("chat")
            compose.onNodeWithTag("workspace-name-save").performClick()
            compose.waitUntil(5_000) { names().last() == "chat" }
            // The stored name lands before the badge recomposes; wait for the label as well.
            compose.waitUntil(5_000) { compose.onAllNodesWithText("chat").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("chat").assertExists()
            captureShellScreen("w2-named-workspaces")

            compose.onNodeWithContentDescription("Меню оболочки").performClick()
            compose.onNodeWithText("Пространства").performScrollTo().performClick()
            await("workspace-manager")
            val chatId = runBlocking { repo.settings.first().workspaces.last().id }
            compose.onNodeWithTag("workspace-delete-$chatId").performClick() // empty: deleted without a prompt
            compose.waitUntil(5_000) { runBlocking { repo.settings.first().workspaces.size } == 3 }
            captureShellScreen("w2-workspace-manager")
        } finally { scenario.close() }

        ActivityScenario.launch(MainActivity::class.java).use {
            await("workspace-badge-2")
            compose.onNodeWithTag("workspace-badge-3").assertDoesNotExist()
            assertEquals(listOf("", "", ""), names())
        }
    }
}
