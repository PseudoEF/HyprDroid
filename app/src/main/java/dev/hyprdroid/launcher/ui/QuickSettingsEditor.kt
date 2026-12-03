package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.model.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/** Editing one placement uses the same ordered module editor as Android widgets. */
@Composable
internal fun QuickSettingsEditor(onClose: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { ShellRepository(context) }
    val controller = remember(context) { dev.hyprdroid.launcher.quicksettings.QuickSettingsController.get(context) }
    val scope = rememberCoroutineScope()
    var placement by rememberSaveable { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf<PanelSettings?>(null) }
    var previous by remember { mutableStateOf<PanelSettings?>(null) }
    var topbar by remember { mutableStateOf<QuickSettingsConfig?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var dirty by remember { mutableStateOf(false) }
    var pendingPlacement by remember { mutableStateOf<Int?>(null) }
    var closing by remember { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var access by rememberSaveable { mutableStateOf(false) }
    fun requestClose() { if (!saving) { if (dirty) closing = true else onClose() } }
    fun requestPlacement(next: Int) { if (!saving && next != placement) { if (dirty) pendingPlacement = next else placement = next } }
    BackHandler { requestClose() }
    LaunchedEffect(placement) {
        draft = null; previous = null; error = null
        try {
            val qs = repository.quickSettings.first()
            val shell = repository.settings.first()
            topbar = qs
            val initial = when(placement) { 0 -> PanelSettings(modules = qs.topbar); 1 -> shell.panels.left; else -> shell.panels.right }
            draft = initial; previous = initial; dirty = false
        } catch (_: Exception) { error = tr(R.string.ui_could_not_read_settings_the_original_dat) }
    }
    if (closing || pendingPlacement != null) AlertDialog(onDismissRequest = { closing = false; pendingPlacement = null },
        title = { Text(tr(R.string.ui_discard_unsaved_changes)) },
        confirmButton = { TextButton(onClick = {
            val next = pendingPlacement; closing = false; pendingPlacement = null; dirty = false
            if (next != null) placement = next else onClose()
        }) { Text(tr(R.string.ui_discard_changes)) } }, dismissButton = { TextButton(onClick = { closing = false; pendingPlacement = null }) { Text(tr(R.string.ui_keep_editing)) } })
    Surface(Modifier.fillMaxSize().blockHomeBehind().testTag("quick-settings-editor"), color = Hypr.colors.background, contentColor = Hypr.colors.text) {
        Column(Modifier.safeDrawingPadding().padding(16.dp)) {
            Row(Modifier.fillMaxWidth().sidebarClosingGesture(onClose = { requestClose() })) {
                Text(tr(R.string.ui_quick_settings_editor), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { requestClose() }, enabled = !saving) { Text(tr(R.string.ui_close)) }
            }
            Row { listOf(tr(R.string.ui_top), tr(R.string.ui_left_2), tr(R.string.ui_right_2)).forEachIndexed { index, name ->
                TextButton(onClick = { requestPlacement(index) }, enabled = !saving) { Text(if (placement == index) "[$name]" else name) }
            } }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(R.string.ui_choose_a_placement_order_and_visibility))
                val value = draft
                if (value != null) {
                    val selected = value.modules.filter { QuickTile.fromModule(it) != null }
                    val rows = selected.mapNotNull(QuickTile::fromModule) + QuickTile.entries.filter { it.moduleId !in selected }
                    rows.forEach { tile ->
                        val index = selected.indexOf(tile.moduleId)
                        Row(Modifier.fillMaxWidth().testTag("quick-editor-row-${tile.moduleId}"), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(index >= 0, { checked ->
                                draft = value.withQuickModules(if (checked) selected + tile.moduleId else selected - tile.moduleId); dirty = true
                            }, enabled = !saving, modifier = Modifier.testTag("quick-enable-${tile.moduleId}"))
                            Column(Modifier.weight(1f)) {
                                Text(tile.title, style = MaterialTheme.typography.bodyMedium)
                                if (tile == QuickTile.BRIGHTNESS || tile == QuickTile.VOLUME) Text(tr(R.string.ui_separate_slider), style = MaterialTheme.typography.labelSmall, color = Hypr.colors.textMuted)
                            }
                            fun move(delta: Int) {
                                val order = selected.toMutableList().apply { add(index + delta, removeAt(index)) }
                                draft = value.withQuickModules(order); dirty = true
                            }
                            IconButton(onClick = { move(-1) }, enabled = !saving && index > 0, modifier = Modifier.testTag("module-up-${tile.moduleId}")) { Icon(Icons.Default.KeyboardArrowUp, tr(R.string.ui_fmt_move_up, tile.title)) }
                            IconButton(onClick = { move(1) }, enabled = !saving && index >= 0 && index < selected.lastIndex, modifier = Modifier.testTag("module-down-${tile.moduleId}")) { Icon(Icons.Default.KeyboardArrowDown, tr(R.string.ui_fmt_move_down, tile.title)) }
                        }
                    }
                    TextButton(onClick = { preview = !preview }) { Text(if (preview) tr(R.string.ui_hide_preview) else tr(R.string.ui_preview)) }
                    if (preview) QuickSettingsContent(selected, interactive = false)
                }
                TextButton(onClick = { access = !access }) { Text(tr(R.string.ui_android_permissions_and_limits)) }
                if (access) {
                    TextButton(onClick = { controller.writeAccess() }) { Text(tr(R.string.ui_allow_brightness_and_auto_rotate)) }
                    if (Build.VERSION.SDK_INT >= 31) TextButton(onClick = { controller.permission(true) }) { Text(tr(R.string.ui_allow_reading_the_bluetooth_state)) }
                    Text(tr(R.string.ui_wi_fi_and_dnd_use_the_system_interface_b))
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            Button(onClick = { val value = draft ?: return@Button; saving = true; scope.launch {
                try {
                    if (placement == 0) repository.setQuickSettings(requireNotNull(topbar).copy(topbar = value.modules))
                    else repository.setPanel(if (placement == 1) PanelSide.LEFT else PanelSide.RIGHT, value, previous)
                    previous = value; dirty = false
                } catch (_: Exception) { error = tr(R.string.ui_saving_failed_the_draft_is_kept_for_anot) }
                finally { saving = false }
            } }, enabled = draft != null && dirty && !saving, modifier = Modifier.fillMaxWidth().testTag("quick-settings-save")) { Text(if (saving) tr(R.string.ui_saving) else tr(R.string.ui_save_placement)) }
        }
    }
}
