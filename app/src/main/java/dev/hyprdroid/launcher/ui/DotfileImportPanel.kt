package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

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
import dev.hyprdroid.launcher.dotfiles.RicePlan
import dev.hyprdroid.launcher.dotfiles.windows
import dev.hyprdroid.launcher.ui.theme.Hypr

/**
 * Preview of an imported rice. The home behind already renders its theme as a draft; nothing is
 * written until Apply, and Apply first saves a snapshot for "Undo import".
 */
@Composable
internal fun DotfileImportPanel(plan: RicePlan, busy: Boolean, onApply: () -> Unit, onCancel: () -> Unit) {
    val colors = Hypr.colors
    val rice = plan.rice
    val report = plan.report
    Box(Modifier.fillMaxSize().testTag("dotfile-import")) {
        Box(Modifier.fillMaxSize().clickable(onClickLabel = tr(R.string.ui_cancel_import), onClick = { if (!busy) onCancel() }))
        Surface(color = colors.surface, contentColor = colors.text, shape = Hypr.shapes.sheet,
            border = BorderStroke(Hypr.tokens.border.inactiveDp.dp, colors.outline),
            modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp).widthIn(max = 600.dp).fillMaxWidth().heightIn(max = 480.dp)) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Text(rice.meta.name, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).sidebarClosingGesture(enabled = !busy, onClose = onCancel))
                if (rice.meta.author.isNotBlank()) Text(tr(R.string.ui_fmt_author, rice.meta.author), color = colors.textMuted, style = MaterialTheme.typography.bodySmall)
                if (rice.meta.description.isNotBlank()) Text(rice.meta.description, style = MaterialTheme.typography.bodyMedium)
                Text(tr(R.string.ui_the_theme_is_already_shown_on_your_deskt),
                    color = colors.textMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))

                Heading(tr(R.string.ui_what_will_change))
                Line(tr(R.string.ui_fmt_theme, rice.theme.id) + if (rice.themeWallpaper) tr(R.string.ui_theme_wallpaper) else "")
                Line(tr(R.string.ui_fmt_dot_desktop, if (rice.desktop.mode.name == "CLEAN") "Clean" else "Classic", rice.dock.size))
                rice.workspaces.forEachIndexed { index, workspace ->
                    val tiles = workspace.tiling?.layout?.windows()?.size ?: 0
                    Line(tr(R.string.ui_fmt_dot_workspace, index + 1, workspace.apps.size) + if (tiles > 0) tr(R.string.ui_fmt_dot_tiles, tiles) else "")
                }
                Line(tr(R.string.ui_fmt_dot_panels, rice.quickTiles.size))

                if (report.missingApps.isNotEmpty() || report.substitutedApps > 0) {
                    Heading(tr(R.string.ui_apps))
                    if (report.substitutedApps > 0) Line(tr(R.string.ui_fmt_dot_substituted, report.substitutedApps))
                    if (report.missingApps.isNotEmpty()) Line(tr(R.string.ui_not_on_this_device_will_be_skipped) + report.missingApps.joinToString(", "), colors.warning)
                }
                if (report.missingModules.isNotEmpty()) {
                    Heading(tr(R.string.ui_modules))
                    Line(tr(R.string.ui_not_installed_the_tile_will_show_a_modul), colors.warning)
                    report.missingModules.forEach { Line("hypr install $it", colors.textMuted, mono = true) }
                }
                if (report.warnings.isNotEmpty()) {
                    Heading(tr(R.string.ui_fmt_dot_warnings, report.warnings.size))
                    report.warnings.take(30).forEach { Line(it, colors.textMuted) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel, enabled = !busy) { Text(tr(R.string.ui_cancel)) }
                    Button(onClick = onApply, enabled = !busy, modifier = Modifier.testTag("dotfile-apply")) { Text(if (busy) tr(R.string.ui_applying) else tr(R.string.ui_apply)) }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))

@Composable
private fun Line(text: String, color: androidx.compose.ui.graphics.Color = Hypr.colors.text, mono: Boolean = false) =
    Text(text, color = color, style = MaterialTheme.typography.bodyMedium, fontFamily = if (mono) Hypr.monoFamily else null,
        modifier = Modifier.padding(vertical = 2.dp))
