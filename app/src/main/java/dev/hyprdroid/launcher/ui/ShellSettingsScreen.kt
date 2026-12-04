package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.ui.theme.Hypr
import dev.hyprdroid.launcher.ui.theme.HyprTokens

/** Section order of the settings screen; actions without a section are not shown there. */
internal object SettingsSection {
    const val QUICK = "quick"
    const val DESKTOP = "desktop"
    const val WALLPAPER = "wallpaper"
    const val PANELS = "panels"
    const val TILES = "tiles"
    const val SYSTEM = "system"
    const val RECOVERY = "recovery"
    val order = listOf(QUICK, RECOVERY, DESKTOP, WALLPAPER, PANELS, TILES, SYSTEM)

    fun title(section: String): String = when (section) {
        QUICK -> tr(R.string.ui_quick_access)
        DESKTOP -> tr(R.string.ui_desktop)
        WALLPAPER -> tr(R.string.ui_wallpaper)
        PANELS -> tr(R.string.ui_dock_and_panels)
        TILES -> tr(R.string.ui_tiles)
        SYSTEM -> tr(R.string.ui_system)
        else -> tr(R.string.ui_recovery)
    }
}

/**
 * Full-screen shell settings opened from the top bar (the full-size Surface already keeps touches
 * from reaching the home; no tap blocker, so the header swipe can close it). Every entry explains what it changes;
 * the quick-access row keeps gesture alternatives (drawer, shade, panels) reachable for TalkBack.
 */
@Composable
internal fun ShellSettingsScreen(
    actions: List<AppMenuAction>,
    rice: RiceControl? = null,
    onClose: () -> Unit,
) {
    val colors = Hypr.colors
    Surface(color = colors.background, contentColor = colors.text, modifier = Modifier.fillMaxSize().testTag("shell-settings")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp).sidebarClosingGesture(onClose = onClose)
                .testTag("shell-menu-gesture"), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.ui_hyprdroid_settings), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, tr(R.string.ui_close_menu)) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                rice?.let { RiceSection(it) }
                val grouped = actions.filter { it.section != null }.groupBy { it.section!! }
                SettingsSection.order.forEach { section ->
                    val items = grouped[section].orEmpty()
                    if (items.isEmpty()) return@forEach
                    Text(SettingsSection.title(section), style = MaterialTheme.typography.labelLarge, color = colors.accent,
                        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
                    if (section == SettingsSection.QUICK) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items.forEach { item ->
                                AssistChip(onClick = { onClose(); item.onClick() }, enabled = item.enabled, label = { Text(item.label) },
                                    modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    } else Surface(color = colors.surface.copy(alpha = Hypr.tokens.alpha.surface), shape = Hypr.shapes.panel) {
                        Column {
                            items.forEachIndexed { index, item ->
                                if (index > 0) HorizontalDivider(color = colors.outline.copy(alpha = .35f), modifier = Modifier.padding(start = 68.dp, end = 16.dp))
                                SettingsRow(item, section) { onClose(); item.onClick() }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(item: AppMenuAction, section: String, onClick: () -> Unit) {
    val colors = Hypr.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(enabled = item.enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsGlyphIcon(item.glyph ?: SettingsGlyph.forSection(section))
        Column(Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyLarge, color = if (item.enabled) colors.text else colors.textMuted)
            item.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textMuted) }
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = colors.textMuted)
    }
}

/** What the rice carousel needs from the shell: the saved look and a way to save another or go back. */
internal class RiceControl(
    val current: HyprTokens?,
    val apply: (HyprTokens, () -> Unit) -> Unit,
    val undo: (() -> Unit) -> Unit,
)

@Composable
private fun RiceSection(control: RiceControl) {
    val colors = Hypr.colors
    var applied by remember { mutableStateOf<String?>(null) }
    Text(tr(R.string.ui_rice), style = MaterialTheme.typography.labelLarge, color = colors.accent, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    RiceCarousel(control.current?.id, onApply = { preset -> control.apply(preset) { applied = preset.id } })
    val done = applied
    if (done != null) Row(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("settings-rice-applied"), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.ui_fmt_rice_applied, riceTitle(done)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { control.undo { applied = null } }, modifier = Modifier.heightIn(min = 48.dp).testTag("settings-rice-undo")) { Text(tr(R.string.ui_undo)) }
    } else Text(tr(R.string.ui_rice_hint), style = MaterialTheme.typography.bodySmall, color = colors.textMuted, modifier = Modifier.padding(top = 6.dp))
}

/** Power symbol drawn as vectors: the font glyph U+23FB is missing on many devices and showed a box. */
@Composable
internal fun PowerGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = this.size.minDimension * .11f
        val inset = stroke / 2f + this.size.minDimension * .08f
        drawArc(color, startAngle = -60f, sweepAngle = 300f, useCenter = false,
            topLeft = Offset(inset, inset), size = Size(this.size.width - 2 * inset, this.size.height - 2 * inset),
            style = Stroke(stroke, cap = StrokeCap.Round))
        drawLine(color, Offset(center.x, this.size.height * .06f), Offset(center.x, center.y), stroke, StrokeCap.Round)
    }
}
