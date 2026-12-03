package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.model.*

/** Local draft is rendered by the home behind this panel; only Apply persists it. */
@Composable
internal fun ShellAppearancePanel(value: ShellPresentation, saving: Boolean, onChange: (ShellPresentation) -> Unit,
    onApply: () -> Unit, onCancel: () -> Unit) {
    Box(Modifier.fillMaxSize().testTag("shell-appearance-panel")) {
        Box(Modifier.fillMaxSize().clickable(onClickLabel = tr(R.string.ui_cancel_preview), onClick = { if (!saving) onCancel() }))
        Surface(color = Hypr.colors.surface, contentColor = Hypr.colors.text, shape = Hypr.shapes.sheet, border = BorderStroke(1.dp, Hypr.colors.outline),
            modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp).widthIn(max = 600.dp).fillMaxWidth().heightIn(max = 460.dp)) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Text(tr(R.string.ui_desktop_and_panels), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).sidebarClosingGesture(enabled = !saving, onClose = onCancel).testTag("appearance-dismiss-gesture"))
                Text(tr(R.string.ui_preview_back_discards_changes), style = MaterialTheme.typography.bodySmall, color = Hypr.colors.textMuted)
                Row {
                    DesktopMode.entries.forEach { mode ->
                        FilterChip(selected = value.desktopMode == mode, enabled = !saving, onClick = { onChange(value.copy(desktopMode = mode)) },
                            label = { Text(if (mode == DesktopMode.CLEAN) "Clean" else "Classic") }, modifier = Modifier.padding(end = 8.dp).testTag("desktop-mode-${mode.name}"))
                    }
                }
                ButtonVisibilitySetting(tr(R.string.ui_drawer_in_the_top_bar), "drawer-topbar", value.drawerTopbar, !saving) { onChange(value.copy(drawerTopbar = it)) }
                ButtonVisibilitySetting(tr(R.string.ui_drawer_in_the_dock), "drawer-dock", value.drawerDock, !saving) { onChange(value.copy(drawerDock = it)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(value.sidebarTopbar, { onChange(value.copy(sidebarTopbar = it)) }, enabled = !saving, modifier = Modifier.testTag("sidebar-topbar"))
                    Text(tr(R.string.ui_sidebar_button_in_the_top_bar))
                }
                Text(tr(R.string.ui_gestures_and_menu_items_stay_available_w), style = MaterialTheme.typography.bodySmall)
                Text(tr(R.string.ui_wallpaper_scaling), style = MaterialTheme.typography.titleMedium)
                WallpaperScale.entries.forEach { scale ->
                    Row(Modifier.fillMaxWidth().clickable(enabled = !saving) { onChange(value.copy(wallpaperScale = scale)) }
                        .testTag("wallpaper-scale-${scale.name}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(value.wallpaperScale == scale, { onChange(value.copy(wallpaperScale = scale)) }, enabled = !saving)
                        Text(when (scale) { WallpaperScale.CROP -> tr(R.string.ui_fill_and_crop); WallpaperScale.FIT -> tr(R.string.ui_fit_entirely); WallpaperScale.STRETCH -> tr(R.string.ui_stretch) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(value.wallpaperMotion, { onChange(value.copy(wallpaperMotion = it)) }, enabled = !saving, modifier = Modifier.testTag("wallpaper-motion"))
                    Text(tr(R.string.ui_gif_animation_on_the_desktop))
                }
                Text(tr(R.string.ui_gif_up_to_24_mib_and_8_mp_decoded_up_to), style = MaterialTheme.typography.bodySmall)
                Text("Dock", style = MaterialTheme.typography.titleMedium)
                if (value.dockVisibility == DockVisibility.AUTO) Text(tr(R.string.ui_hides_after_3_5_seconds_tapping_the_back), style = MaterialTheme.typography.bodySmall)
                DockVisibility.entries.forEach { visibility ->
                    Row(Modifier.fillMaxWidth().clickable(enabled = !saving) { onChange(value.copy(dockVisibility = visibility)) }
                        .testTag("dock-visibility-${visibility.name}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = value.dockVisibility == visibility, enabled = !saving, onClick = { onChange(value.copy(dockVisibility = visibility)) })
                        Text(when (visibility) { DockVisibility.ALWAYS -> tr(R.string.ui_always); DockVisibility.AUTO -> tr(R.string.ui_hide_automatically); DockVisibility.HIDDEN -> tr(R.string.ui_hidden) })
                    }
                }
                Text(tr(R.string.ui_sidebar_modules), style = MaterialTheme.typography.titleMedium)
                SidebarModule.entries.forEach { module ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(module in value.sidebarModules, enabled = !saving, onCheckedChange = { checked ->
                            onChange(value.copy(sidebarModules = if (checked) value.sidebarModules + module else value.sidebarModules - module))
                        }, modifier = Modifier.testTag("sidebar-module-${module.name}"))
                        Text(if (module == SidebarModule.QUICK_LAUNCH) "Quick Launch" else "System Status")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel, enabled = !saving) { Text(tr(R.string.ui_cancel)) }
                    Button(onClick = onApply, enabled = !saving, modifier = Modifier.testTag("apply-shell-appearance")) { Text(if (saving) tr(R.string.ui_saving) else tr(R.string.ui_save)) }
                }
            }
        }
    }
}

@Composable
private fun ButtonVisibilitySetting(label: String, tag: String, value: ShellButtonVisibility, enabled: Boolean, onChange: (ShellButtonVisibility) -> Unit) {
    Text(label, style = MaterialTheme.typography.titleSmall)
    Row {
        ShellButtonVisibility.entries.forEach { choice -> FilterChip(choice == value, { onChange(choice) }, enabled = enabled,
            label = { Text(when (choice) { ShellButtonVisibility.AUTO -> tr(R.string.ui_auto); ShellButtonVisibility.SHOWN -> tr(R.string.ui_on_2); ShellButtonVisibility.HIDDEN -> tr(R.string.ui_off_2) }) },
            modifier = Modifier.testTag("$tag-${choice.name}")) }
    }
    if (value == ShellButtonVisibility.AUTO) Text(tr(R.string.ui_hidden_in_clean_shown_in_classic), style = MaterialTheme.typography.bodySmall)
}
