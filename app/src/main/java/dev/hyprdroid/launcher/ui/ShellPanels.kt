package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.combinedClickable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.hyprdroid.launcher.data.LauncherApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Waybar(current: Int, onSelect: (Int) -> Unit, menuItems: List<AppMenuAction>, modifier: Modifier = Modifier,
    labels: List<String> = listOf("1", "2", "3"), onWorkspaceLongPress: ((Int) -> Unit)? = null, onAddWorkspace: (() -> Unit)? = null,
    onDrawer: (() -> Unit)? = null, onSidebar: (() -> Unit)? = null, onLeftPanel: (() -> Unit)? = null,
    onMenuVisibilityChanged: (Boolean) -> Unit = {}, onSettings: (() -> Unit)? = null, onOpenMenu: (() -> Unit)? = null) {
    var menuOpen by remember { mutableStateOf(false) }
    val popupOpen = menuOpen
    SideEffect { onMenuVisibilityChanged(popupOpen) }
    DisposableEffect(Unit) { onDispose { onMenuVisibilityChanged(false) } }
    ShellSurface(modifier) {
        BoxWithConstraints {
            val density = LocalDensity.current
            val badgeSize = maxOf(26.dp, with(density) { MaterialTheme.typography.labelLarge.lineHeight.toDp() } + 4.dp)
            val targetSize = maxOf(48.dp, badgeSize + 8.dp)
            // Keep one row: panel actions also remain available in the existing overflow menu.
            val showRight = maxWidth >= 340.dp && density.fontScale <= 1.35f
            val showLeft = maxWidth >= 480.dp && density.fontScale <= 1.35f
                Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Many named workspaces scroll; the active one is always scrolled into view.
                    val badgeScroll = rememberScrollState()
                    val badgeBounds = remember { mutableStateMapOf<Int, IntRange>() }
                    LaunchedEffect(current, labels) {
                        val range = badgeBounds[current] ?: return@LaunchedEffect
                        val viewport = badgeScroll.viewportSize
                        val start = badgeScroll.value
                        when {
                            range.first < start -> badgeScroll.animateScrollTo(range.first)
                            range.last > start + viewport -> badgeScroll.animateScrollTo(range.last - viewport)
                        }
                    }
                    Row(Modifier.weight(1f).clipToBounds().horizontalScroll(badgeScroll)) {
                        labels.forEachIndexed { index, label ->
                            Box(
                                Modifier.heightIn(min = targetSize).widthIn(min = targetSize)
                                    .combinedClickable(role = Role.Tab, onClick = { onSelect(index) },
                                        onLongClickLabel = tr(R.string.ui_workspace_actions),
                                        onLongClick = onWorkspaceLongPress?.let { { it(index) } })
                                    .semantics { contentDescription = tr(R.string.ui_fmt_workspace_number, index + 1); selected = current == index }
                                    .onGloballyPositioned { coordinates ->
                                        val x = coordinates.positionInParent().x.toInt()
                                        badgeBounds[index] = x..(x + coordinates.size.width)
                                    }
                                    .testTag("workspace-badge-$index"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(Modifier.heightIn(min = badgeSize).widthIn(min = badgeSize).background(if (current == index) Hypr.colors.accent else Hypr.colors.surfaceAlt, Hypr.shapes.control)
                                    .padding(horizontal = if (label.length > 1) 8.dp else 0.dp), contentAlignment = Alignment.Center) {
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 88.dp),
                                        color = if (current == index) Hypr.colors.onAccent else Hypr.colors.textMuted, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        onAddWorkspace?.let { add ->
                            IconButton(onClick = add, modifier = Modifier.testTag("workspace-add-bar")) {
                                Icon(Icons.Default.Add, tr(R.string.ui_add_workspace), tint = Hypr.colors.textMuted)
                            }
                        }
                    }
                    ShellClock()
                    onSettings?.let { IconButton(onClick = it, modifier = Modifier.testTag("topbar-settings")) { Icon(Icons.Default.Settings, tr(R.string.ui_hyprdroid_settings)) } }
                    onDrawer?.let { IconButton(onClick = it) { DrawerGlyph(tr(R.string.ui_open_app_drawer)) } }
                    if (showRight) onSidebar?.let { IconButton(onClick = it, modifier = Modifier.testTag("sidebar-open")) { Icon(Icons.Default.Menu, tr(R.string.ui_open_sidebar)) } }
                    if (showLeft) onLeftPanel?.let { IconButton(onClick = it, modifier = Modifier.testTag("left-panel-open")) { Text("◧", color = Hypr.colors.accent2, modifier = Modifier.semantics { contentDescription = tr(R.string.ui_open_left_panel) }) } }
                    Box {
                        // The full settings screen replaces the dropdown; the dropdown remains for the storage-failure fallback.
                        IconButton(onClick = { if (onOpenMenu != null) onOpenMenu() else menuOpen = true }) { Icon(Icons.Default.MoreVert, tr(R.string.ui_shell_menu)) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false },
                            modifier = Modifier.sidebarClosingGesture(onClose = { menuOpen = false }).testTag("shell-menu")) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).sidebarClosingGesture(onClose = { menuOpen = false })
                                .testTag("shell-menu-gesture"), verticalAlignment = Alignment.CenterVertically) {
                                Text(tr(R.string.ui_menu), modifier = Modifier.weight(1f).padding(start = 12.dp))
                                IconButton(onClick = { menuOpen = false }) { Icon(Icons.Default.Close, tr(R.string.ui_close_menu)) }
                            }
                            menuItems.forEach { item ->
                                DropdownMenuItem(text = { Text(item.label) }, enabled = item.enabled, onClick = { menuOpen = false; item.onClick() })
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun ShellClock() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                value = System.currentTimeMillis()
                delay(60_000L - value % 60_000L)
            }
        }
    }
    // Like the Android status bar: no AM/PM in the bar. "8:15 AM" squeezed the workspace row and cut "+".
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    Text(DateFormat.format(pattern, now).toString(), maxLines = 1, softWrap = false,
        fontFamily = Hypr.monoFamily, style = MaterialTheme.typography.labelLarge, color = Hypr.colors.text)
}

@Composable
fun DrawerGlyph(description: String = tr(R.string.ui_all_apps)) {
    val glyphColor = Hypr.colors.accent2
    Canvas(Modifier.size(22.dp).semantics { contentDescription = description }) {
        val side = size.width * .38f
        for (x in 0..1) for (y in 0..1) {
            drawRoundRect(glyphColor, topLeft = Offset(x * (size.width - side), y * (size.height - side)), size = Size(side, side), cornerRadius = CornerRadius(3.dp.toPx()))
        }
    }
}

@Composable
fun EditToolbar(workspace: Int, grid: Boolean, onAdd: () -> Unit, onLayout: () -> Unit, onDone: () -> Unit, onOrder: () -> Unit, onAppearance: () -> Unit, modifier: Modifier = Modifier) {
    ShellSurface(modifier, highlighted = true) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            Text(tr(R.string.ui_fmt_workspace_header, "0${workspace + 1}"), style = MaterialTheme.typography.labelSmall, color = Hypr.colors.accent2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onAdd) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Text(tr(R.string.ui_apps)) }
                    TextButton(onClick = onLayout) { Text(if (grid) tr(R.string.ui_layout_grid) else tr(R.string.ui_layout_list)) }
                    TextButton(onClick = onOrder) { Text(tr(R.string.ui_order)) }
                    TextButton(onClick = onAppearance) { Text(tr(R.string.ui_view)) }
                }
                IconButton(onClick = onDone) { Icon(Icons.Default.Check, tr(R.string.ui_done_finish_editing), tint = Hypr.colors.success) }
            }
        }
    }
}
