package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hyprdroid.launcher.data.LauncherApp

/** A menu action; [section] and [hint] place and explain it on the settings screen. */
data class AppMenuAction(val label: String, val enabled: Boolean = true, val section: String? = null, val hint: String? = null,
    /** Settings row picture; the section glyph is used when null. */
    val glyph: String? = null, val onClick: () -> Unit)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppTile(
    app: LauncherApp?, component: String, onClick: () -> Unit, menu: List<AppMenuAction>,
    modifier: Modifier = Modifier, list: Boolean = false, compact: Boolean = false,
    selected: Boolean = false, onRemove: (() -> Unit)? = null,
    iconSizeDp: Int = 48,
    dragEditing: Boolean = false,
    editorMenuOnTap: Boolean = false, tileMinHeightDp: Int = 108,
    longPressMenu: Boolean = true,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val label = app?.label ?: component.substringBefore('/')
    Box(modifier) {
        val clickModifier = Modifier.fillMaxWidth().clip(Hypr.shapes.item)
            .then(if (!longPressMenu) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            else if (dragEditing) Modifier.clickable(role = Role.Button, onClickLabel = if (editorMenuOnTap) tr(R.string.ui_fmt_actions, label) else label, onClick = { if (editorMenuOnTap) menuOpen = true }) else Modifier.combinedClickable(
                role = Role.Button, onClick = onClick, onClickLabel = label,
                onLongClick = { menuOpen = true }, onLongClickLabel = tr(R.string.ui_fmt_actions, label),
            ))
        if (list) {
            Surface(color = Hypr.colors.surface.copy(alpha = .86f), shape = Hypr.shapes.item, border = BorderStroke(1.dp, Hypr.colors.outline.copy(alpha = .5f))) {
                Row(clickModifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppImage(app, Modifier.size(iconSizeDp.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(label, modifier = Modifier.weight(1f).padding(end = if (onRemove != null) 28.dp else 0.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Column(
                clickModifier.heightIn(min = if (compact) 52.dp else tileMinHeightDp.dp).padding(4.dp)
                    .then(if (compact) Modifier.semantics { contentDescription = label } else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = if (compact) Hypr.shapes.item else Hypr.shapes.item,
                    color = Hypr.colors.surface.copy(alpha = if (compact) .1f else .8f),
                    border = if (compact) null else BorderStroke(1.dp, if (selected) Hypr.colors.accent else Hypr.colors.outline.copy(alpha = .45f)),
                ) {
                    Box(Modifier.size(if (compact) 44.dp else (iconSizeDp + 16).dp), contentAlignment = Alignment.Center) {
                        AppImage(app, Modifier.size(if (compact) 38.dp else iconSizeDp.dp))
                    }
                }
                if (!compact) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (app == null) tr(R.string.ui_fmt_app_unavailable, label) else label,
                        modifier = Modifier.background(Hypr.colors.surface.copy(alpha = .86f), Hypr.shapes.chip).padding(horizontal = 4.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (selected && onRemove == null) {
            Surface(color = Hypr.colors.accent, shape = Hypr.shapes.control, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Icon(Icons.Default.Check, tr(R.string.ui_pinned), tint = Hypr.colors.onAccent, modifier = Modifier.padding(3.dp).size(16.dp))
            }
        }
        onRemove?.let { remove ->
            IconButton(onClick = remove, modifier = Modifier.align(Alignment.TopEnd).size(48.dp)) {
                Surface(shape = Hypr.shapes.control, color = Hypr.colors.surfaceAlt) {
                    Icon(Icons.Default.Close, tr(R.string.ui_fmt_remove_from_workspace, label), tint = Hypr.colors.error, modifier = Modifier.padding(4.dp).size(16.dp))
                }
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            menu.forEach { action ->
                DropdownMenuItem(text = { Text(action.label) }, enabled = action.enabled, onClick = { menuOpen = false; action.onClick() })
            }
        }
    }
}

@Composable
fun AppImage(app: LauncherApp?, modifier: Modifier = Modifier) {
    if (app != null) Image(app.icon.asImageBitmap(), contentDescription = null, modifier = modifier)
    else Icon(Icons.Default.Home, contentDescription = null, tint = Hypr.colors.textMuted, modifier = modifier)
}
