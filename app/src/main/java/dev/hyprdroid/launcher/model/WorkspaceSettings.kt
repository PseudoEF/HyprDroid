package dev.hyprdroid.launcher.model

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import androidx.annotation.StringRes

import java.io.IOException

/** Workspaces of a fresh installation; the user can add up to [MAX_WORKSPACES] (ADR 0005). */
const val DEFAULT_WORKSPACE_COUNT = 3
const val MAX_WORKSPACES = 9
const val MAX_WORKSPACE_NAME = 24

fun validWorkspaceName(name: String) = name.length <= MAX_WORKSPACE_NAME && name.none { it.isISOControl() }

/** Stable identity and ordered placement are separate from the installed-app catalogue. */
sealed interface WorkspaceItem {
    val id: String
    data class AppShortcut(val componentId: String, val shortcutId: String? = null) : WorkspaceItem {
        override val id = if (shortcutId == null) "app:$componentId" else "shortcut:${componentId.substringBefore('/')}:$shortcutId"
    }
    data class WidgetPlaceholder(override val id: String, val title: String) : WorkspaceItem
    /** Round-trip future item types without rendering or executing their payload. */
    data class Unsupported(override val id: String, val record: String) : WorkspaceItem
}

enum class GridDensity(val cellDp: Int, @StringRes private val titleRes: Int) {
    RELAXED(112, R.string.model_density_relaxed), BALANCED(92, R.string.model_density_balanced), COMPACT(76, R.string.model_density_compact);
    val title: String get() = tr(titleRes)
}

data class WorkspaceAppearance(
    val gridLayout: Boolean = true,
    val iconSizeDp: Int = 48,
    val density: GridDensity = GridDensity.COMPACT,
    val spacingDp: Int = 8,
) {
    fun validated() = copy(iconSizeDp = iconSizeDp.coerceIn(36, 64), spacingDp = spacingDp.coerceIn(4, 24))
}

data class Workspace(
    val id: Int,
    val items: List<WorkspaceItem> = emptyList(),
    val appearance: WorkspaceAppearance = WorkspaceAppearance(),
    /** Optional label; the bar shows the position number when it is blank. */
    val name: String = "",
) {
    val pinnedApps: Set<String> get() = items.filterIsInstance<WorkspaceItem.AppShortcut>().map { it.componentId }.toSet()
}

class WorkspaceMoveConflictException : IOException("Target has a different item with the same identity")

/**
 * Ordered workspaces with stable IDs. [selectedWorkspace] is an ID, not a position; [nextId] only
 * grows, so a deleted workspace's ID (and any state keyed by it) is never reused.
 */
data class WorkspaceSettings(
    val workspaces: List<Workspace> = List(DEFAULT_WORKSPACE_COUNT) { Workspace(it) },
    val selectedWorkspace: Int = 0,
    val nextId: Int = DEFAULT_WORKSPACE_COUNT,
) {
    val selectedIndex: Int get() = workspaces.indexOfFirst { it.id == selectedWorkspace }.coerceAtLeast(0)
    val gridLayout: Boolean get() = workspaces[selectedIndex].appearance.gridLayout
    fun has(id: Int) = workspaces.any { it.id == id }
    fun byId(id: Int): Workspace? = workspaces.firstOrNull { it.id == id }

    fun addWorkspace(name: String = ""): WorkspaceSettings {
        require(workspaces.size < MAX_WORKSPACES && validWorkspaceName(name))
        return copy(workspaces = workspaces + Workspace(nextId, name = name.trim()), nextId = nextId + 1)
    }

    fun renameWorkspace(id: Int, name: String): WorkspaceSettings {
        require(validWorkspaceName(name))
        return updateWorkspace(id) { it.copy(name = name.trim()) }
    }

    fun moveWorkspace(id: Int, delta: Int): WorkspaceSettings {
        val index = workspaces.indexOfFirst { it.id == id }
        require(index >= 0)
        val target = (index + delta).coerceIn(0, workspaces.lastIndex)
        if (target == index) return this
        return copy(workspaces = workspaces.toMutableList().apply { add(target, removeAt(index)) })
    }

    /** Removes one workspace (never the last); selection moves to its neighbour. */
    fun deleteWorkspace(id: Int): WorkspaceSettings {
        val index = workspaces.indexOfFirst { it.id == id }
        require(index >= 0 && workspaces.size > 1)
        val remaining = workspaces.filterNot { it.id == id }
        val selected = if (selectedWorkspace == id) remaining[(index - 1).coerceAtLeast(0)].id else selectedWorkspace
        return copy(workspaces = remaining, selectedWorkspace = selected)
    }

    fun withPinned(workspaceId: Int, componentId: String, pinned: Boolean): WorkspaceSettings {
        require(has(workspaceId))
        require(validComponent(componentId))
        return updateWorkspace(workspaceId) { workspace ->
            val app = WorkspaceItem.AppShortcut(componentId)
            workspace.copy(items = when {
                !pinned -> workspace.items.filterNot { it.id == app.id }
                workspace.items.any { it.id == app.id } -> workspace.items
                else -> workspace.items + app
            })
        }
    }

    fun reorder(workspaceId: Int, itemId: String, delta: Int) = updateWorkspace(workspaceId) { workspace ->
        val index = workspace.items.indexOfFirst { it.id == itemId }
        if (index < 0) workspace else {
            val target = (index.toLong() + delta).coerceIn(0, workspace.items.lastIndex.toLong()).toInt()
            val result = workspace.items.toMutableList()
            result.add(target, result.removeAt(index))
            workspace.copy(items = result)
        }
    }

    /** Apply one drag to the latest transaction; concurrent inserts/removals are retained. */
    fun placeBefore(workspaceId: Int, itemId: String, beforeId: String?) = updateWorkspace(workspaceId) {
        it.copy(items = placeItemBefore(it.items, itemId, beforeId))
    }

    fun moveItem(from: Int, to: Int, itemId: String): WorkspaceSettings {
        require(has(from) && has(to))
        if (from == to) return this
        val item = byId(from)!!.items.find { it.id == itemId } ?: return this
        val existing = byId(to)!!.items.find { it.id == itemId }
        if (existing != null && existing != item) throw WorkspaceMoveConflictException()
        return copy(workspaces = workspaces.map { workspace -> when (workspace.id) {
            from -> workspace.copy(items = workspace.items.filterNot { it.id == itemId })
            to -> if (existing == null) workspace.copy(items = workspace.items + item) else workspace
            else -> workspace
        } })
    }

    fun removeItem(workspaceId: Int, itemId: String) = updateWorkspace(workspaceId) {
        it.copy(items = it.items.filterNot { item -> item.id == itemId })
    }

    fun withAppearance(workspaceId: Int, appearance: WorkspaceAppearance) = updateWorkspace(workspaceId) {
        it.copy(appearance = appearance.validated())
    }

    fun withoutPackages(packages: Set<String>) = copy(workspaces = workspaces.map { workspace ->
        workspace.copy(items = workspace.items.filterNot { it is WorkspaceItem.AppShortcut && it.componentId.substringBefore('/') in packages })
    })

    private fun updateWorkspace(id: Int, transform: (Workspace) -> Workspace): WorkspaceSettings {
        require(has(id))
        return copy(workspaces = workspaces.map { if (it.id == id) transform(it) else it })
    }
}

fun validComponent(component: String): Boolean = component.count { it == '/' } == 1 &&
    component.substringBefore('/').isNotBlank() && component.substringAfter('/').isNotBlank() &&
    component.none { it.isISOControl() }

fun placeItemBefore(items: List<WorkspaceItem>, id: String, before: String?): List<WorkspaceItem> {
    if (id == before) return items
    val item = items.find { it.id == id } ?: return items
    if (before != null && items.none { it.id == before }) return items
    return items.filterNot { it.id == id }.toMutableList().apply {
        add(if (before == null) size else indexOfFirst { it.id == before }, item)
    }
}
