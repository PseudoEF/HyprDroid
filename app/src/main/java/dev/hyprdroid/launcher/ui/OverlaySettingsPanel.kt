package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.model.*
import dev.hyprdroid.launcher.overlay.OverlaySession
import dev.hyprdroid.launcher.widgets.LocalWidgetBinding
import dev.hyprdroid.launcher.widgets.PanelWidgetHost
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class PanelCategory(val title: String) { CONTENT(tr(R.string.ui_content)), APPEARANCE(tr(R.string.ui_appearance)), GESTURES(tr(R.string.ui_gestures)), OVERLAY("Overlay") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverlaySettingsPanel(onClose: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val repository = remember(context) { ShellRepository(context) }
    var error by remember { mutableStateOf<String?>(null) }
    val saved by produceState<ShellSettings?>(null, repository) {
        try { repository.settings.collect { value = it } }
        catch (_: java.io.IOException) { error = tr(R.string.ui_could_not_read_panel_settings) }
    }
    var side by rememberSaveable { mutableStateOf(PanelSide.LEFT) }
    var category by rememberSaveable { mutableStateOf(PanelCategory.CONTENT) }
    val current = saved?.panels?.get(side)
    var draft by remember(side, current) { mutableStateOf(current ?: PanelsSettings()[side]) }
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val running by OverlaySession.running.collectAsState()
    val serviceError by OverlaySession.error.collectAsState()
    var saving by remember { mutableStateOf(false) }
    var widgetPicker by rememberSaveable { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    val binding = LocalWidgetBinding.current
    val widgetBusy = binding?.busy?.collectAsState()?.value ?: false
    val widgetError = binding?.error?.collectAsState()?.value
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) allowed = Settings.canDrawOverlays(context) }
        lifecycle.addObserver(observer); onDispose { lifecycle.removeObserver(observer) }
    }
    fun persistPanel() {
        val destination = side; val value = draft; val base = current
        scope.launch {
            saving = true
            try {
                repository.setPanel(destination, value, base)
                PanelWidgetHost.get(context).cleanup(repository)
                error = null
                val latest = repository.settings.first()
                if (activity != null && latest.overlay.enabled && (latest.panels.left.scope.apps || latest.panels.right.scope.apps)
                    && allowed && !running) OverlaySession.start(activity)
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { error = tr(R.string.ui_could_not_save_the_panel_the_draft_is_ke) }
            finally { saving = false }
        }
    }
    fun toggleOverlay() { scope.launch {
        saving = true
        try {
            val latest = repository.settings.first().overlay
            repository.setOverlay(latest.copy(enabled = !latest.enabled))
            if (activity != null) { if (latest.enabled) OverlaySession.stop(activity) else OverlaySession.start(activity) }
            error = null
        } catch (_: java.io.IOException) { error = tr(R.string.ui_could_not_save_the_overlay_switch) }
        finally { saving = false }
    } }
    BackHandler { if (preview) preview = false else if (!saving) onClose() }
    Surface(color = Hypr.colors.background, contentColor = Hypr.colors.text, modifier = Modifier.fillMaxSize().testTag("overlay-settings")
        .then(if (preview || widgetPicker) Modifier.clearAndSetSemantics { } else Modifier)) {
        Column(Modifier.safeDrawingPadding().padding(12.dp)) {
            Text(tr(R.string.ui_panel_settings), style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .sidebarClosingGesture(enabled = !saving && !preview && !widgetPicker, onClose = onClose).testTag("panel-settings-dismiss-gesture"))
            FlowRow {
                PanelSide.entries.forEach { value -> FilterChip(side == value, { side = value }, enabled = !saving && !widgetBusy,
                    label = { Text(if (value == PanelSide.LEFT) tr(R.string.ui_left) else tr(R.string.ui_right)) }, modifier = Modifier.testTag("panel-tab-${value.name}")) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                PanelCategory.entries.forEach { value -> FilterChip(category == value, { category = value },
                    label = { Text(value.title) }, modifier = Modifier.testTag("panel-category-${value.name}")) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag("panel-settings-content")) {
                when (category) {
                    PanelCategory.CONTENT -> {
                        key(side) { PanelModuleEditor(draft, { draft = it }, !saving && !widgetBusy) }
                        FlowRow {
                            PanelModule.entries.filter { it.supports(side) && it.name !in draft.modules }.forEach { module ->
                                AssistChip(onClick = { draft = draft.copy(modules = draft.modules + module.name) }, enabled = !saving && draft.modules.size < 64,
                                    label = { Text("+ ${module.title}") }, modifier = Modifier.testTag("module-add-${module.name}"))
                            }
                        }
                        if (binding != null) {
                            val pending = saved?.pendingWidget
                            if (pending != null) {
                                Text(tr(R.string.ui_fmt_pending_widget, pending.widget.title))
                                TextButton(onClick = binding::resume, enabled = !widgetBusy, modifier = Modifier.testTag("resume-widget")) { Text(tr(R.string.ui_continue_adding)) }
                                TextButton(onClick = binding::cancel, enabled = !widgetBusy, modifier = Modifier.testTag("cancel-widget")) { Text(tr(R.string.ui_cancel_adding)) }
                            } else {
                                OutlinedButton(onClick = { widgetPicker = true }, enabled = current != null && draft == current && !saving && !widgetBusy && draft.widgets.size < 32 && draft.modules.size < 64,
                                    modifier = Modifier.testTag("add-android-widget")) { Text(tr(R.string.ui_add_android_widget)) }
                                if (draft != current) Text(tr(R.string.ui_save_the_panel_draft_before_adding_a_wid), style = MaterialTheme.typography.bodySmall)
                            }
                            widgetError?.let { Text(it, color = Hypr.colors.error) }
                        }
                    }
                    PanelCategory.APPEARANCE -> {
                        PanelWidthControl(draft, !saving) { draft = it }
                        Text(tr(R.string.ui_marker_visibility), style = MaterialTheme.typography.titleMedium)
                        FlowRow { MarkerVisibility.entries.forEach { value -> FilterChip(draft.visibility == value, { draft = draft.copy(visibility = value) }, enabled = !saving,
                            label = { Text(value.title) }, modifier = Modifier.testTag("panel-visibility-${value.name}")) } }
                        PanelSlider(tr(R.string.ui_marker_width), draft.markerWidthDp, 1f..12f, !saving) { draft = draft.copy(markerWidthDp = it) }
                    }
                    PanelCategory.GESTURES -> {
                        Text(tr(R.string.ui_opening_the_panel), style = MaterialTheme.typography.titleMedium)
                        FlowRow { PanelActivation.entries.forEach { mode ->
                            FilterChip(draft.activation == mode, { draft = draft.copy(activation = mode) }, enabled = !saving,
                                label = { Text(mode.title) }, modifier = Modifier.testTag("panel-activation-${mode.name}"))
                        } }
                        PanelSlider(tr(R.string.ui_swipe_length), draft.swipeThresholdDp, 24f..96f, !saving) { draft = draft.copy(swipeThresholdDp = it) }
                        PanelSlider(tr(R.string.ui_touch_zone_width), draft.touchWidthDp, 12f..64f, !saving) { draft = draft.copy(touchWidthDp = it) }
                        PanelSlider(tr(R.string.ui_zone_height), draft.heightDp, 80f..200f, !saving) { draft = draft.copy(heightDp = it) }
                        PanelSlider(tr(R.string.ui_vertical_position), draft.positionPercent, 10f..90f, !saving, "%") { draft = draft.copy(positionPercent = it) }
                        PanelSlider(tr(R.string.ui_edge_inset), draft.insetDp, 0f..64f, !saving) { draft = draft.copy(insetDp = it) }
                        SettingsDetails(tr(R.string.ui_about_gestures_and_android_back)) {
                            Text(tr(R.string.ui_a_hidden_marker_keeps_its_touch_zone_inc), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    PanelCategory.OVERLAY -> {
                        Text(tr(R.string.ui_where_the_panel_is_available), style = MaterialTheme.typography.titleMedium)
                        FlowRow { PanelScope.entries.forEach { value -> FilterChip(draft.scope == value, { draft = draft.copy(scope = value) }, enabled = !saving,
                            label = { Text(value.title) }, modifier = Modifier.testTag("panel-scope-${value.name}")) } }
                        Text(tr(R.string.ui_home_works_without_the_overlay_permissio))
                        Text(if (allowed) tr(R.string.ui_permission_granted) else tr(R.string.ui_permission_not_granted), Modifier.testTag("overlay-permission"))
                        OutlinedButton(onClick = { try { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) }
                            catch (_: RuntimeException) { error = tr(R.string.ui_open_the_permission_manually_in_android) } }, modifier = Modifier.testTag("overlay-permission-button")) { Text(tr(R.string.ui_android_permission)) }
                        val optedIn = saved?.overlay?.enabled == true
                        val hasApps = saved?.panels?.let { it.left.scope.apps || it.right.scope.apps } == true
                        Button(onClick = ::toggleOverlay, enabled = !saving && saved != null && activity != null && (optedIn || allowed && hasApps), modifier = Modifier.testTag("overlay-toggle")) { Text(if (optedIn) tr(R.string.ui_turn_off_overlay) else tr(R.string.ui_turn_on_overlay)) }
                        if (!hasApps) Text(tr(R.string.ui_save_over_apps_or_everywhere_for_at_leas))
                        Text(if (running) tr(R.string.ui_service_running) else tr(R.string.ui_service_stopped), Modifier.testTag("overlay-service-status"))
                        if (optedIn && !running && allowed && hasApps) TextButton(onClick = { activity?.let { OverlaySession.start(it) } }) { Text(tr(R.string.ui_start_again)) }
                        Text(tr(R.string.ui_android_may_hide_the_overlay_and_restric), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            (error ?: serviceError)?.let { Text(it, color = Hypr.colors.error) }
            Text(if (draft == current) tr(R.string.ui_saved) else tr(R.string.ui_unsaved_changes_back_discards_them), style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("panel-save-status"))
            FlowRow {
                Button(onClick = ::persistPanel, enabled = current != null && !saving && !widgetBusy, modifier = Modifier.testTag("save-panel")) { Text(tr(R.string.ui_save_panel)) }
                TextButton(onClick = { preview = true }, enabled = current != null, modifier = Modifier.testTag("preview-panel")) { Text(tr(R.string.ui_preview)) }
                TextButton(onClick = onClose, enabled = !saving, modifier = Modifier.testTag("overlay-settings-close")) { Text(tr(R.string.ui_back)) }
            }
        }
    }
    if (preview && saved != null) {
        ModularSidebar(WorkspaceUiState(shell = saved!!.copy(panelConfiguration = saved!!.panels.with(side, draft))), { preview = false }, {}, { _, _ -> }, {}, { _, _ -> }, { _, _, done -> done() },
            side = side, allowPanelEditing = false)
    }
    if (widgetPicker && binding != null) WidgetPicker(onClose = { widgetPicker = false }, onChoose = { info -> widgetPicker = false; binding.add(side, info) })
}

@Composable
internal fun PanelWidthControl(draft: PanelSettings, enabled: Boolean, onChange: (PanelSettings) -> Unit) {
    Text(tr(R.string.ui_fmt_panel_width, draft.widthPercent), style = MaterialTheme.typography.titleSmall)
    ShellSlider(draft.widthPercent.toFloat(), { onChange(draft.copy(widthPercent = it.toInt())) }, valueRange = 50f..100f,
        enabled = enabled, modifier = Modifier.testTag("panel-width"))
}
@Composable
private fun PanelSlider(label: String, value: Int, range: ClosedFloatingPointRange<Float>, enabled: Boolean, unit: String = "dp", change: (Int) -> Unit) {
    Text("$label: $value $unit")
    ShellSlider(value.toFloat(), { change(it.toInt()) }, valueRange = range, enabled = enabled, modifier = Modifier.testTag("panel-slider-$label"))
}
