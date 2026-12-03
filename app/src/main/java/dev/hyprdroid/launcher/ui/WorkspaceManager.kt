package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.model.MAX_WORKSPACES
import dev.hyprdroid.launcher.model.MAX_WORKSPACE_NAME
import dev.hyprdroid.launcher.model.Workspace
import dev.hyprdroid.launcher.model.validWorkspaceName
import dev.hyprdroid.launcher.ui.theme.Hypr

/** Bar and list label: the name, or the position number when the name is blank. */
internal fun workspaceLabel(workspace: Workspace, index: Int) = workspace.name.ifBlank { "${index + 1}" }

/** Callbacks shared by the bar's long-press menu and the workspace manager screen. */
internal data class WorkspaceEditing(
    val rename: (Int, String) -> Unit,
    val move: (Int, Int) -> Unit,
    val delete: (Int) -> Unit,
    val add: () -> Unit,
    /** Items and tiles, to ask for confirmation before deleting a non-empty workspace. */
    val hasContent: (Int) -> Boolean,
)

@Composable
internal fun RenameWorkspaceDialog(current: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    val valid = validWorkspaceName(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.ui_workspace_name)) },
        text = {
            OutlinedTextField(text, { text = it.take(MAX_WORKSPACE_NAME) }, singleLine = true,
                label = { Text(tr(R.string.ui_fmt_name_limit, MAX_WORKSPACE_NAME)) }, isError = !valid,
                modifier = Modifier.fillMaxWidth().testTag("workspace-name-field"))
        },
        confirmButton = { TextButton(onClick = { onRename(text.trim()) }, enabled = valid, modifier = Modifier.testTag("workspace-name-save")) { Text(tr(R.string.ui_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.ui_cancel)) } },
    )
}

@Composable
internal fun DeleteWorkspaceDialog(label: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.ui_fmt_delete_question, label)) },
        text = { Text(tr(R.string.ui_pins_and_tiles_of_this_workspace_will_be)) },
        confirmButton = { TextButton(onClick = onDelete, modifier = Modifier.testTag("workspace-delete-confirm")) { Text(tr(R.string.ui_delete), color = Hypr.colors.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.ui_cancel)) } },
    )
}

/**
 * Rename / move / delete dialogs for one workspace. Deleting a workspace with apps or tiles asks
 * first; an empty one goes immediately. The last workspace cannot be deleted.
 */
@Composable
internal fun WorkspaceDialogs(workspaces: List<Workspace>, editing: WorkspaceEditing, renameId: Int?, deleteId: Int?,
    onDone: () -> Unit) {
    renameId?.let { id ->
        val workspace = workspaces.firstOrNull { it.id == id } ?: return@let
        RenameWorkspaceDialog(workspace.name, onRename = { editing.rename(id, it); onDone() }, onDismiss = onDone)
    }
    deleteId?.let { id ->
        val index = workspaces.indexOfFirst { it.id == id }
        if (index < 0) return@let
        DeleteWorkspaceDialog(workspaceLabel(workspaces[index], index), onDelete = { editing.delete(id); onDone() }, onDismiss = onDone)
    }
}

/** Full-screen list of workspaces: add, rename, reorder and delete with explicit buttons. */
@Composable
internal fun WorkspaceManagerScreen(workspaces: List<Workspace>, editing: WorkspaceEditing, onClose: () -> Unit) {
    val colors = Hypr.colors
    var renameId by remember { mutableStateOf<Int?>(null) }
    var deleteId by remember { mutableStateOf<Int?>(null) }
    Surface(color = colors.background, contentColor = colors.text, modifier = Modifier.fillMaxSize().testTag("workspace-manager")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp).sidebarClosingGesture(onClose = onClose),
                verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.ui_workspaces), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, tr(R.string.ui_close)) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Text(tr(R.string.ui_long_press_a_workspace_number_in_the_top),
                    style = MaterialTheme.typography.bodySmall, color = colors.textMuted, modifier = Modifier.padding(bottom = 12.dp))
                workspaces.forEachIndexed { index, workspace ->
                    Surface(color = colors.surface, shape = Hypr.shapes.panel, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        .testTag("workspace-row-${workspace.id}")) {
                        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(workspaceLabel(workspace, index), style = MaterialTheme.typography.bodyLarge)
                                Text(tr(R.string.ui_fmt_apps_count, workspace.items.size) + if (editing.hasContent(workspace.id) && workspace.items.isEmpty()) tr(R.string.ui_has_tiles) else "",
                                    style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                            }
                            IconButton(onClick = { renameId = workspace.id }, modifier = Modifier.testTag("workspace-rename-${workspace.id}")) { Icon(Icons.Default.Edit, tr(R.string.ui_rename)) }
                            IconButton(onClick = { editing.move(workspace.id, -1) }, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, tr(R.string.ui_move_left)) }
                            IconButton(onClick = { editing.move(workspace.id, 1) }, enabled = index < workspaces.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, tr(R.string.ui_move_right)) }
                            IconButton(onClick = { if (editing.hasContent(workspace.id)) deleteId = workspace.id else editing.delete(workspace.id) },
                                enabled = workspaces.size > 1, modifier = Modifier.testTag("workspace-delete-${workspace.id}")) {
                                Icon(Icons.Default.Delete, tr(R.string.ui_delete), tint = if (workspaces.size > 1) colors.error else colors.textMuted)
                            }
                        }
                    }
                }
                Button(onClick = editing.add, enabled = workspaces.size < MAX_WORKSPACES,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 48.dp).testTag("workspace-add")) {
                    Text(if (workspaces.size < MAX_WORKSPACES) tr(R.string.ui_add_workspace) else tr(R.string.ui_fmt_max_workspaces, MAX_WORKSPACES))
                }
            }
        }
    }
    WorkspaceDialogs(workspaces, editing, renameId, deleteId) { renameId = null; deleteId = null }
}

/** Long-press menu of one workspace badge in the top bar. */
@Composable
internal fun WorkspaceQuickActions(workspaces: List<Workspace>, id: Int, editing: WorkspaceEditing, onRename: () -> Unit,
    onDelete: () -> Unit, onManage: () -> Unit, onDismiss: () -> Unit) {
    val index = workspaces.indexOfFirst { it.id == id }
    if (index < 0) { onDismiss(); return }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.ui_fmt_workspace_named, workspaceLabel(workspaces[index], index))) },
        text = {
            Column(Modifier.testTag("workspace-quick-actions")) {
                TextButton(onClick = onRename, modifier = Modifier.fillMaxWidth().testTag("workspace-quick-rename")) { Text(tr(R.string.ui_rename)) }
                TextButton(onClick = { editing.move(id, -1); onDismiss() }, enabled = index > 0, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.ui_move_left)) }
                TextButton(onClick = { editing.move(id, 1); onDismiss() }, enabled = index < workspaces.lastIndex, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.ui_move_right)) }
                TextButton(onClick = { if (editing.hasContent(id)) onDelete() else { editing.delete(id); onDismiss() } },
                    enabled = workspaces.size > 1, modifier = Modifier.fillMaxWidth().testTag("workspace-quick-delete")) { Text(tr(R.string.ui_delete)) }
                TextButton(onClick = onManage, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.ui_all_workspaces)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.ui_close)) } },
    )
}
