package dev.hyprdroid.launcher.dotfiles

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.ShellV3Migration
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.GridDensity
import dev.hyprdroid.launcher.model.PanelSettings
import dev.hyprdroid.launcher.model.PanelSide
import dev.hyprdroid.launcher.model.PanelWidget
import dev.hyprdroid.launcher.model.PanelsSettings
import dev.hyprdroid.launcher.model.QuickSettingsConfig
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.model.WorkspaceAppearance
import dev.hyprdroid.launcher.model.WorkspaceItem
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.workspaceengine.Orientation
import dev.hyprdroid.launcher.workspaceengine.WindowId
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import dev.hyprdroid.launcher.workspaceengine.WorkspaceWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RiceApplyTest {
    @get:Rule val folder = TemporaryFolder()

    private fun <T> withScope(block: suspend (CoroutineScope) -> T): T = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try { block(scope) } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    @Test fun planSubstitutesActivitiesAndReportsMissingAppsAndModules() {
        val rice = RiceToml.read("""
            schema = 1
            [meta]
            name = "Plan"
            [dock]
            apps = ["org.example/.Old", "gone.app/.Main"]
            [[workspace]]
            apps = ["com.termux/.app.TermuxActivity"]
            [workspace.tiling.layout]
            split = "horizontal"
            first = { module = "hyprdroid.clock" }
            second = { module = "weather-tile" }
            [modules]
            required = ["weather-tile"]
        """.trimIndent()).rice!!
        val plan = planRice(rice, emptyList(), listOf("org.example/.New", "com.termux/.app.TermuxActivity"), setOf("hyprdroid.clock"))
        assertEquals(listOf("org.example/.New"), plan.rice.dock)
        assertEquals(listOf("com.termux/.app.TermuxActivity"), plan.rice.workspaces.single().apps)
        assertEquals(1, plan.report.substitutedApps)
        assertEquals(listOf("gone.app"), plan.report.missingApps)
        assertEquals(listOf("weather-tile"), plan.report.missingModules)
        assertFalse(plan.report.clean)
    }

    @Test fun shellApplyIsOneTransactionAndKeepsBoundWidgets() = withScope { scope ->
        val store = PreferenceDataStoreFactory.create(scope = scope, migrations = listOf(ShellV3Migration(true)),
            produceFile = { folder.newFolder().resolve("shell.preferences_pb") })
        val shell = ShellRepository(store)
        shell.setFavorite("old.app/.Main", true)
        val widget = PanelWidget(7, "com.example/.Widget", "Weather")
        shell.setPanel(PanelSide.RIGHT, PanelSettings(modules = listOf("SYSTEM_STATUS", widget.moduleId), widgets = listOf(widget)))
        shell.applyRice(HyprPresets.FORGE, true, ShellPresentation(DesktopMode.CLASSIC), listOf("new.app/.Main"),
            PanelsSettings(right = PanelSettings(modules = listOf("QUICK_LAUNCH"))), QuickSettingsConfig(listOf("QS_WIFI")))
        val after = shell.settings.first()
        assertEquals(HyprPresets.FORGE, after.theme.tokens)
        assertTrue(after.theme.hasPrevious)
        assertTrue(after.themeWallpaper)
        assertEquals(DesktopMode.CLASSIC, after.presentation.desktopMode)
        assertEquals(listOf("new.app/.Main"), after.dockComponents)
        assertEquals(listOf(widget), after.panels.right.widgets)
        assertEquals(listOf("QUICK_LAUNCH", widget.moduleId), after.panels.right.modules)
        assertEquals(listOf("QS_WIFI"), shell.quickSettings.first().topbar)
    }

    @Test fun workspacesAndLayoutsAreReplacedWholesale() = withScope { scope ->
        val workspaces = WorkspaceRepository(PreferenceDataStoreFactory.create(scope = scope, produceFile = { folder.newFolder().resolve("workspaces.preferences_pb") }))
        workspaces.setPinned(2, "stale.app/.Main", true)
        workspaces.replaceAll(listOf(listOf("a.app/.A", "b.app/.B") to WorkspaceAppearance(false, 40, GridDensity.RELAXED, 12)))
        val ws = workspaces.settings.first().workspaces
        assertEquals(listOf("a.app/.A", "b.app/.B"), ws[0].items.map { (it as WorkspaceItem.AppShortcut).componentId })
        assertEquals(WorkspaceAppearance(false, 40, GridDensity.RELAXED, 12), ws[0].appearance)
        assertEquals("the imported file defines the workspaces (ADR 0005)", 1, ws.size)
        assertFalse(ws.any { workspace -> workspace.items.any { (it as? WorkspaceItem.AppShortcut)?.componentId == "stale.app/.Main" } })

        val engineData = PreferenceDataStoreFactory.create(scope = scope, produceFile = { folder.newFolder().resolve("workspace_engine.preferences_pb") })
        val engines = WorkspaceEngineStore(engineData)
        val old = WorkspaceEngine().apply { addFirstWindow(WorkspaceWindow(WindowId("old"), "hyprdroid.clock")) }
        engines.save("1", old, open = true)
        engineData.edit { it[stringPreferencesKey("module-state/v1/pkg/1/old")] = "x" }
        val tiling = RiceTiling(true, RiceNode.Split(Orientation.VERTICAL, .4f, RiceNode.Window("hyprdroid.clock"), RiceNode.Window("hyprdroid.command")))
        engines.replaceLayouts(mapOf("0" to tiling.toEngine()), setOf("0"))
        assertEquals(setOf("0"), engines.load().keys)
        assertEquals(setOf("0"), engines.openWorkspaces())
        assertFalse(engineData.data.first().asMap().keys.any { it.name.startsWith("module-state/") })
        assertEquals(2, engines.load().getValue("0").leaves().size)
    }
}
