package dev.hyprdroid.launcher

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.hyprdroid.launcher.data.WorkspaceCodec
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.data.WorkspaceV2Migration
import dev.hyprdroid.launcher.data.WorkspaceV3Migration
import dev.hyprdroid.launcher.model.GridDensity
import dev.hyprdroid.launcher.model.MAX_WORKSPACES
import dev.hyprdroid.launcher.model.WorkspaceAppearance
import dev.hyprdroid.launcher.model.WorkspaceItem
import dev.hyprdroid.launcher.model.WorkspaceSettings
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** ADR 0005: v2 → v3 keeps every record; IDs are stable; deletes clean only their own data. */
class WorkspaceV3Test {
    @get:Rule val folder = TemporaryFolder()
    private val a = "example.a/.Main"; private val b = "example.b/.Main"

    private fun <T> withScope(block: suspend (CoroutineScope) -> T): T = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try { block(scope) } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    @Test fun v2MigratesWithAllRecordsSelectionAndUnknownItems() = withScope { scope ->
        val file = folder.newFolder().resolve("workspaces.preferences_pb")
        val seed = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        seed.edit {
            it[intPreferencesKey("schema_version")] = 2
            it[intPreferencesKey("selected_workspace")] = 2
            it[stringPreferencesKey("workspace_0_items")] = """[{"type":"app","id":"app:$a","component":"$a"}]"""
            it[stringPreferencesKey("workspace_1_items")] = """[{"type":"future","id":"future:x","payload":"keep"}]"""
            it[stringPreferencesKey("workspace_2_items")] = """[{"type":"app","id":"app:$b","component":"$b"}]"""
            it[booleanPreferencesKey("workspace_2_grid")] = false
            it[intPreferencesKey("workspace_2_icon_size")] = 40
            it[stringPreferencesKey("workspace_2_density")] = "RELAXED"
        }
        val migrated = WorkspaceV3Migration().migrate(seed.data.first())
        assertEquals(3, migrated[intPreferencesKey("schema_version")])
        val settings = WorkspaceCodec.decode(migrated)
        assertEquals(listOf(0, 1, 2), settings.workspaces.map { it.id })
        assertEquals(2, settings.selectedWorkspace)
        assertEquals(3, settings.nextId)
        assertEquals(setOf(a), settings.workspaces[0].pinnedApps)
        assertEquals("future:x", settings.workspaces[1].items.single().id)
        assertEquals(WorkspaceAppearance(false, 40, GridDensity.RELAXED, 8), settings.workspaces[2].appearance)
        assertTrue(settings.workspaces.all { it.name.isEmpty() })
        assertFalse("v3 shouldMigrate only for v2", WorkspaceV3Migration().shouldMigrate(migrated))
        assertFalse(WorkspaceV2Migration().shouldMigrate(migrated))
    }

    @Test fun addRenameMoveDeleteKeepStableIdsAndNeverReuseThem() {
        var s = WorkspaceSettings().addWorkspace("chat")
        assertEquals(listOf(0, 1, 2, 3), s.workspaces.map { it.id })
        s = s.renameWorkspace(1, "  work ").moveWorkspace(3, -3).copy(selectedWorkspace = 3)
        assertEquals(listOf(3, 0, 1, 2), s.workspaces.map { it.id })
        assertEquals("work", s.byId(1)!!.name)
        s = s.deleteWorkspace(3)
        assertEquals(0, s.selectedWorkspace)
        assertEquals(4, s.addWorkspace().workspaces.last().id)
        try { WorkspaceSettings(listOf(WorkspaceSettings().workspaces.first())).deleteWorkspace(0); fail("last workspace stays") } catch (_: IllegalArgumentException) { }
        var full = WorkspaceSettings()
        repeat(MAX_WORKSPACES - 3) { full = full.addWorkspace() }
        try { full.addWorkspace(); fail("limit") } catch (_: IllegalArgumentException) { }
        try { s.renameWorkspace(0, "x".repeat(25)); fail("name length") } catch (_: IllegalArgumentException) { }
    }

    @Test fun repositoryPersistsNamesOrderAndRemovesDeletedKeys() = withScope { scope ->
        val data = PreferenceDataStoreFactory.create(scope = scope, migrations = listOf(WorkspaceV2Migration(), WorkspaceV3Migration()),
            produceFile = { folder.newFolder().resolve("workspaces.preferences_pb") })
        val repo = WorkspaceRepository(data)
        val created = repo.addWorkspace("dev")
        assertEquals(3, created)
        repo.setPinned(created, a, true)
        repo.renameWorkspace(0, "main")
        repo.moveWorkspace(created, -1)
        repo.selectWorkspace(created)
        var s = repo.settings.first()
        assertEquals(listOf(0, 1, 3, 2), s.workspaces.map { it.id })
        assertEquals("main", s.byId(0)!!.name)
        assertEquals(setOf(a), s.byId(3)!!.pinnedApps)
        repo.setPinned(1, b, true)
        repo.deleteWorkspace(1)
        s = repo.settings.first()
        assertEquals(listOf(0, 3, 2), s.workspaces.map { it.id })
        assertNull(data.data.first()[stringPreferencesKey("workspace_1_items")])
        assertEquals(3, s.selectedWorkspace)
    }

    @Test fun deletingAWorkspaceRemovesOnlyItsLayoutAndTileState() = withScope { scope ->
        val data = PreferenceDataStoreFactory.create(scope = scope, produceFile = { folder.newFolder().resolve("workspace_engine.preferences_pb") })
        val engines = WorkspaceEngineStore(data)
        val one = WorkspaceEngine().apply { addFirstWindow(WorkspaceWindow(WindowId("w-one"), "hyprdroid.clock")) }
        val two = WorkspaceEngine().apply { addFirstWindow(WorkspaceWindow(WindowId("w-two"), "hyprdroid.clock")) }
        engines.save("1", one, open = true)
        engines.save("2", two, open = true)
        data.edit {
            it[stringPreferencesKey("module-state/v1/pkg/2/w-one")] = "x"
            it[stringPreferencesKey("module-state/v1/pkg/2/w-two")] = "y"
        }
        engines.removeWorkspace("1")
        assertEquals(setOf("2"), engines.load().keys)
        assertEquals(setOf("2"), engines.openWorkspaces())
        val keys = data.data.first().asMap().keys.map { it.name }
        assertFalse(keys.contains("module-state/v1/pkg/2/w-one"))
        assertTrue(keys.contains("module-state/v1/pkg/2/w-two"))
    }
}
