package dev.hyprdroid.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import dev.hyprdroid.launcher.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

private val Context.workspaceStore by preferencesDataStore(
    name = "workspaces",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    produceMigrations = { listOf(WorkspaceV2Migration(), WorkspaceV3Migration()) },
)

private fun workspaceStoreFor(context: Context): DataStore<Preferences> {
    InstallationHistory.capture(context)
    return context.applicationContext.workspaceStore
}

class WorkspaceRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(workspaceStoreFor(context))
    val settings = store.data.map(WorkspaceCodec::decode).flowOn(Dispatchers.Default)

    suspend fun setPinned(workspaceId: Int, componentId: String, pinned: Boolean) = update { it.withPinned(workspaceId, componentId, pinned) }
    suspend fun removePackages(packages: Set<String>) = update { it.withoutPackages(packages) }
    suspend fun removeItem(workspace: Int, id: String) = update { it.removeItem(workspace, id) }
    suspend fun reorder(workspace: Int, id: String, delta: Int) = update { it.reorder(workspace, id, delta) }
    suspend fun placeBefore(workspace: Int, id: String, before: String?) = update { it.placeBefore(workspace, id, before) }
    suspend fun moveItem(from: Int, to: Int, id: String) = update { it.moveItem(from, to, id) }
    suspend fun setAppearance(workspace: Int, appearance: WorkspaceAppearance) = update { it.withAppearance(workspace, appearance) }
    /** Replaces app order and appearance of every workspace in one transaction (dotfile import). */
    suspend fun replaceAll(values: List<Pair<List<String>, WorkspaceAppearance>>, names: List<String> = emptyList()) {
        require(values.isNotEmpty() && values.size <= MAX_WORKSPACES && values.all { (apps, _) -> apps.all(::validComponent) })
        require(names.all(::validWorkspaceName))
        update { settings ->
            // Imported layouts are keyed by position (engine/0…), so imported workspaces take IDs 0..n-1.
            val imported = values.mapIndexed { index, (apps, appearance) ->
                Workspace(index, apps.distinct().map { WorkspaceItem.AppShortcut(it) }, appearance.validated(), names.getOrElse(index) { "" }.trim())
            }
            settings.copy(workspaces = imported, selectedWorkspace = 0, nextId = maxOf(settings.nextId, imported.size))
        }
    }

    suspend fun selectWorkspace(id: Int) = update { if (it.has(id)) it.copy(selectedWorkspace = id) else it }
    suspend fun addWorkspace(name: String = ""): Int {
        var created = -1
        update { settings -> settings.addWorkspace(name).also { created = settings.nextId } }
        return created
    }
    suspend fun renameWorkspace(id: Int, name: String) = update { it.renameWorkspace(id, name) }
    suspend fun moveWorkspace(id: Int, delta: Int) = update { it.moveWorkspace(id, delta) }
    suspend fun deleteWorkspace(id: Int) = update { it.deleteWorkspace(id) }
    suspend fun setGridLayout(enabled: Boolean) = update {
        it.withAppearance(it.selectedWorkspace, it.workspaces[it.selectedIndex].appearance.copy(gridLayout = enabled))
    }
    suspend fun setGridLayout(workspace: Int, enabled: Boolean) = update {
        it.withAppearance(workspace, it.byId(workspace)!!.appearance.copy(gridLayout = enabled))
    }

    /** The transform runs in the caller's context, so keep JSON work off the main thread. */
    private suspend fun update(transform: (WorkspaceSettings) -> WorkspaceSettings) {
        withContext(Dispatchers.Default) {
            store.edit { data -> WorkspaceCodec.encode(transform(WorkspaceCodec.decode(data)), data) }
        }
    }
}
