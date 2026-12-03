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
internal fun ShellSettingsScreen(actions: List<AppMenuAction>, onClose: () -> Unit) {
    val colors = Hypr.colors
    Surface(color = colors.background, contentColor = colors.text, modifier = Modifier.fillMaxSize().testTag("shell-settings")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp).sidebarClosingGesture(onClose = onClose)
                .testTag("shell-menu-gesture"), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.ui_hyprdroid_settings), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, tr(R.string.ui_close_menu)) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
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
                                if (index > 0) HorizontalDivider(color = colors.outline.copy(alpha = .35f), modifier = Modifier.padding(horizontal = 16.dp))
                                SettingsRow(item) { onClose(); item.onClick() }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(item: AppMenuAction, onClick: () -> Unit) {
    val colors = Hypr.colors
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = item.enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.Center) {
        Text(item.label, style = MaterialTheme.typography.bodyLarge, color = if (item.enabled) colors.text else colors.textMuted)
        item.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textMuted) }
    }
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
