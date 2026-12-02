package dev.hyprdroid.launcher.data

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.*
import dev.hyprdroid.launcher.model.*
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException

/**
 * v3 (ADR 0005): ordered workspaces with stable IDs and optional names. v2 per-workspace keys are
 * kept and addressed by ID; v1 keys remain as the original migration snapshot.
 */
internal object WorkspaceCodec {
    const val VERSION = 3
    val schema = intPreferencesKey("schema_version")
    private val selected = intPreferencesKey("selected_workspace")
    private val legacyGrid = booleanPreferencesKey("grid_layout")
    private val order = stringPreferencesKey("workspace_order")
    private val nextId = intPreferencesKey("workspace_next_id")
    private val perWorkspace = listOf("items", "grid", "icon_size", "density", "spacing", "name")
    private fun key(id: Int, suffix: String) = "workspace_${id}_$suffix"

    fun decode(data: Preferences): WorkspaceSettings {
        val version = data[schema] ?: 1
        if (version !in 1..VERSION) throw IOException("Unsupported workspace schema: $version")
        return try {
            val ids = if (version < 3) List(DEFAULT_WORKSPACE_COUNT) { it } else decodeOrder(data[order] ?: throw IOException("Missing workspace order"))
            val workspaces = ids.map { id ->
                if (version == 1) Workspace(
                    id, data[stringSetPreferencesKey(key(id, "apps"))].orEmpty()
                        .filter(::validComponent).sorted().map { WorkspaceItem.AppShortcut(it) },
                    WorkspaceAppearance(gridLayout = data[legacyGrid] ?: true),
                ) else Workspace(
                    id, decodeItems(data[stringPreferencesKey(key(id, "items"))] ?: "[]"),
                    WorkspaceAppearance(
                        gridLayout = data[booleanPreferencesKey(key(id, "grid"))] ?: true,
                        iconSizeDp = data[intPreferencesKey(key(id, "icon_size"))] ?: 48,
                        density = GridDensity.entries.find { it.name == data[stringPreferencesKey(key(id, "density"))] } ?: GridDensity.COMPACT,
                        spacingDp = data[intPreferencesKey(key(id, "spacing"))] ?: 8,
                    ).validated(),
                    name = data[stringPreferencesKey(key(id, "name"))]?.takeIf(::validWorkspaceName).orEmpty(),
                )
            }
            val stored = data[selected] ?: 0
            WorkspaceSettings(
                workspaces = workspaces,
                // v1/v2 stored a position that equals the ID; v3 stores the ID.
                selectedWorkspace = if (ids.contains(stored)) stored else ids.first(),
                nextId = maxOf(data[nextId] ?: 0, ids.max() + 1),
            )
        } catch (error: JSONException) { throw IOException("Invalid workspace records", error) }
    }

    private fun decodeOrder(raw: String): List<Int> {
        val array = JSONArray(raw)
        val ids = List(array.length()) { array.getInt(it) }
        if (ids.isEmpty() || ids.size > MAX_WORKSPACES || ids.distinct().size != ids.size || ids.any { it !in 0..9_999 }) {
            throw IOException("Invalid workspace order")
        }
        return ids
    }

    fun encode(settings: WorkspaceSettings, data: MutablePreferences) {
        val ids = settings.workspaces.map { it.id }
        require(ids.isNotEmpty() && ids.size <= MAX_WORKSPACES && ids.distinct().size == ids.size)
        // Keys of removed workspaces go away; v1 snapshot keys ("_apps") stay untouched.
        data.asMap().keys.map { it.name }.forEach { name ->
            val match = Regex("workspace_(\\d+)_(\\w+)").matchEntire(name) ?: return@forEach
            val id = match.groupValues[1].toIntOrNull() ?: return@forEach
            if (id !in ids && match.groupValues[2] in perWorkspace) data.remove(match.groupValues[2].let { suffix ->
                when (suffix) {
                    "grid" -> booleanPreferencesKey(name)
                    "icon_size", "spacing" -> intPreferencesKey(name)
                    else -> stringPreferencesKey(name)
                }
            })
        }
        data[schema] = VERSION
        data[selected] = settings.selectedWorkspace
        data[order] = JSONArray(ids).toString()
        data[nextId] = maxOf(settings.nextId, ids.max() + 1)
        settings.workspaces.forEach { workspace ->
            val id = workspace.id
            data[stringPreferencesKey(key(id, "items"))] = encodeItems(workspace.items)
            data[booleanPreferencesKey(key(id, "grid"))] = workspace.appearance.gridLayout
            data[intPreferencesKey(key(id, "icon_size"))] = workspace.appearance.iconSizeDp
            data[stringPreferencesKey(key(id, "density"))] = workspace.appearance.density.name
            data[intPreferencesKey(key(id, "spacing"))] = workspace.appearance.spacingDp
            if (workspace.name.isBlank()) data.remove(stringPreferencesKey(key(id, "name"))) else data[stringPreferencesKey(key(id, "name"))] = workspace.name
        }
    }

    fun encodeItems(items: List<WorkspaceItem>): String = JSONArray().also { array ->
        items.forEach { item -> array.put(when (item) {
            is WorkspaceItem.AppShortcut -> JSONObject().put("type", if (item.shortcutId == null) "app" else "shortcut")
                .put("id", item.id).put("component", item.componentId).apply { item.shortcutId?.let { put("shortcut_id", it) } }
            is WorkspaceItem.WidgetPlaceholder -> JSONObject().put("type", "widget_placeholder").put("id", item.id).put("title", item.title)
            is WorkspaceItem.Unsupported -> JSONObject(item.record)
        }) }
    }.toString()

    fun decodeItems(raw: String): List<WorkspaceItem> {
        val array = JSONArray(raw)
        val items = List(array.length()) { index ->
            val record = array.getJSONObject(index)
            val id = record.getString("id")
            if (id.isBlank()) throw IOException("Blank workspace item ID")
            val type = record.getString("type")
            if (type == "app" || type == "shortcut") {
                val component = record.getString("component")
                val shortcut = if (type == "shortcut") record.getString("shortcut_id") else null
                val item = WorkspaceItem.AppShortcut(component, shortcut)
                if (!validComponent(component) || id != item.id || shortcut?.isBlank() == true) throw IOException("Invalid application identity")
                item
            } else if (type == "widget_placeholder") {
                WorkspaceItem.WidgetPlaceholder(id, record.getString("title"))
            } else WorkspaceItem.Unsupported(id, record.toString())
        }
        if (items.map { it.id }.distinct().size != items.size) throw IOException("Duplicate workspace item IDs")
        return items
    }
}

/** v2 → v3: three workspaces become IDs 0..2 with empty names; every record is carried over. */
class WorkspaceV3Migration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) = (currentData[WorkspaceCodec.schema] ?: 1) == 2
    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().also {
        WorkspaceCodec.encode(WorkspaceCodec.decode(currentData), it)
    }.toPreferences()
    override suspend fun cleanUp() = Unit
}

/** v1 → current: writes the latest schema directly (the v1 keys stay as a snapshot). */
class WorkspaceV2Migration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) = (currentData[WorkspaceCodec.schema] ?: 1) == 1
    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().also {
        WorkspaceCodec.encode(WorkspaceCodec.decode(currentData), it)
    }.toPreferences()
    override suspend fun cleanUp() = Unit
}
