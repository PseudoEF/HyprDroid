package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.model.ThemeSetting
import dev.hyprdroid.launcher.ui.theme.BorderStyle
import dev.hyprdroid.launcher.ui.theme.FontChoice
import dev.hyprdroid.launcher.ui.theme.Hypr
import dev.hyprdroid.launcher.ui.theme.HyprLimits
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.ui.theme.IconShape
import dev.hyprdroid.launcher.ui.theme.IconStyle
import dev.hyprdroid.launcher.ui.theme.IconTint
import dev.hyprdroid.launcher.ui.theme.WallpaperStyle
import dev.hyprdroid.launcher.ui.theme.HyprWallpaper
import dev.hyprdroid.launcher.ui.theme.WorkspaceTransition
import dev.hyprdroid.launcher.ui.theme.contrastRatio
import dev.hyprdroid.launcher.ui.theme.rgb
import kotlin.math.roundToInt

/** Accent swatches offered in addition to the current preset accent. */
private val ACCENTS = listOf(0xF2F2F2, 0xC7A4FF, 0xCBA6F7, 0x7FB6FF, 0x89DCEB, 0x3DDC97, 0xF9E2AF, 0xFF6A1A, 0xFF5C8A)

private fun presetTitle(id: String) = when (id) {
    "monolith" -> "Monolith"; "velvet" -> "Velvet"; "forge" -> "Forge"; "mocha" -> "Mocha"; else -> id
}

/** Accent change keeps terminal prompt/cursor on the accent and picks readable text on it. */
internal fun HyprTokens.withAccent(accent: Int): HyprTokens {
    val p = palette
    val onAccent = if (contrastRatio(accent, p.background) >= contrastRatio(accent, p.text)) p.background else p.text
    val terminal = if (terminal.prompt == p.accent) terminal.copy(prompt = accent, cursor = accent) else terminal
    return copy(palette = p.copy(accent = accent, onAccent = onAccent), terminal = terminal)
}

/** One slider controls all non-tile corners, keeping their relative order. */
internal fun HyprTokens.withElementRadius(dp: Int): HyprTokens =
    copy(shape = shape.copy(panelDp = dp, sheetDp = (dp + 2).coerceAtMost(28), itemDp = dp, controlDp = (dp * 0.6f).roundToInt(), chipDp = (dp * 0.4f).roundToInt().coerceAtMost(12)).validated())

/** The home behind the sheet renders [draft]; only Save persists it, Back/Cancel restores the stored theme. */
@Composable
internal fun ThemeEditorPanel(draft: HyprTokens, setting: ThemeSetting, saving: Boolean,
    dotfileBusy: Boolean = false, canUndoImport: Boolean = false,
    onExport: () -> Unit = {}, onImport: () -> Unit = {}, onUndoImport: () -> Unit = {},
    useThemeWallpaper: Boolean, onUseThemeWallpaper: (Boolean) -> Unit, onChange: (HyprTokens) -> Unit,
    onApply: () -> Unit, onCancel: () -> Unit, onRestorePrevious: () -> Unit) {
    val colors = Hypr.colors
    val editable = setting.readable && !saving
    Box(Modifier.fillMaxSize().testTag("theme-editor")) {
        Box(Modifier.fillMaxSize().clickable(onClickLabel = tr(R.string.ui_cancel_preview), onClick = { if (!saving) onCancel() }))
        Surface(color = colors.surface, contentColor = colors.text, shape = Hypr.shapes.sheet,
            border = BorderStroke(Hypr.tokens.border.inactiveDp.dp, colors.outline),
            modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp).widthIn(max = 600.dp).fillMaxWidth().heightIn(max = 480.dp)) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Text(tr(R.string.ui_appearance_2), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).sidebarClosingGesture(enabled = !saving, onClose = onCancel).testTag("theme-dismiss-gesture"))
                Text(tr(R.string.ui_preview_on_the_desktop_back_discards_cha), style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                if (!setting.readable) Text(tr(R.string.ui_the_saved_theme_was_created_by_a_newer_h),
                    color = colors.error, modifier = Modifier.padding(top = 8.dp))

                Section(tr(R.string.ui_style))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    HyprPresets.ALL.forEach { preset ->
                        val modified = draft.id == preset.id && draft != preset
                        FilterChip(selected = draft.id == preset.id, enabled = editable, onClick = { onChange(preset) },
                            label = { Text(presetTitle(preset.id) + if (modified) tr(R.string.ui_modified) else "") },
                            modifier = Modifier.padding(end = 8.dp).testTag("theme-preset-${preset.id}"))
                    }
                }

                Section(tr(R.string.ui_accent))
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    (listOfNotNull(HyprPresets.byId(draft.id)?.palette?.accent) + ACCENTS).distinct().forEach { accent ->
                        val chosen = draft.palette.accent == accent
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled = editable) { onChange(draft.withAccent(accent)) }
                            .semantics { contentDescription = tr(R.string.ui_accent_06x).format(accent); selected = chosen }
                            .testTag("theme-accent-%06X".format(accent)), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(32.dp).background(rgb(accent), CircleShape)
                                .then(if (chosen) Modifier.border(2.dp, colors.text, CircleShape) else Modifier))
                        }
                    }
                }

                Section(tr(R.string.ui_tiles))
                IntSlider(tr(R.string.ui_tile_corner_radius), draft.shape.tileDp, 0..28, editable, "theme-tile-radius") {
                    onChange(draft.copy(shape = draft.shape.copy(tileDp = it).validated()))
                }
                IntSlider(tr(R.string.ui_gap_between_tiles), draft.space.gapInnerDp, 0..24, editable, "theme-gap-inner") {
                    onChange(draft.copy(space = draft.space.copy(gapInnerDp = it)))
                }
                IntSlider(tr(R.string.ui_screen_margin), draft.space.gapOuterDp, 0..24, editable, "theme-gap-outer") {
                    onChange(draft.copy(space = draft.space.copy(gapOuterDp = it)))
                }
                IntSlider(tr(R.string.ui_tile_opacity), (draft.alpha.tile * 100).roundToInt(), 50..100, editable, "theme-tile-alpha") {
                    onChange(draft.copy(alpha = draft.alpha.copy(tile = it / 100f)))
                }

                Section(tr(R.string.ui_borders))
                IntSlider(tr(R.string.ui_active_tile), draft.border.activeDp, 0..4, editable, "theme-border-active") {
                    onChange(draft.copy(border = draft.border.copy(activeDp = it)))
                }
                IntSlider(tr(R.string.ui_inactive_tiles_and_panels), draft.border.inactiveDp, 0..4, editable, "theme-border-inactive") {
                    onChange(draft.copy(border = draft.border.copy(inactiveDp = it)))
                }
                Row {
                    BorderStyle.entries.forEach { style ->
                        FilterChip(selected = draft.border.activeStyle == style, enabled = editable,
                            onClick = { onChange(draft.copy(border = draft.border.copy(activeStyle = style))) },
                            label = { Text(if (style == BorderStyle.SOLID) tr(R.string.ui_solid) else tr(R.string.ui_gradient)) },
                            modifier = Modifier.padding(end = 8.dp).testTag("theme-border-${style.name}"))
                    }
                }
                IntSlider(tr(R.string.ui_panel_and_card_corner_radius), draft.shape.panelDp, 0..28, editable, "theme-element-radius") {
                    onChange(draft.withElementRadius(it))
                }

                Section(tr(R.string.ui_icons))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    IconShape.entries.forEach { shape ->
                        FilterChip(selected = draft.icons.shape == shape, enabled = editable,
                            onClick = { onChange(draft.copy(icons = draft.icons.copy(shape = shape))) },
                            label = { Text(when (shape) { IconShape.SYSTEM -> tr(R.string.ui_as_in_android); IconShape.CIRCLE -> tr(R.string.ui_circle); IconShape.SQUIRCLE -> "Squircle"
                                IconShape.ROUNDED -> tr(R.string.ui_rounded); IconShape.SQUARE -> tr(R.string.ui_square) }) },
                            modifier = Modifier.padding(end = 8.dp).testTag("theme-icon-shape-${shape.name}"))
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(Triple(IconStyle.ORIGINAL, IconTint.TEXT, tr(R.string.ui_colored)), Triple(IconStyle.MONOCHROME, IconTint.TEXT, tr(R.string.ui_monochrome)),
                        Triple(IconStyle.MONOCHROME, IconTint.ACCENT, tr(R.string.ui_accent_color))).forEach { (style, tint, label) ->
                        val chosen = draft.icons.style == style && (style == IconStyle.ORIGINAL || draft.icons.tint == tint)
                        FilterChip(selected = chosen, enabled = editable,
                            onClick = { onChange(draft.copy(icons = draft.icons.copy(style = style, tint = tint))) },
                            label = { Text(label) }, modifier = Modifier.padding(end = 8.dp).testTag("theme-icon-style-${style.name}-${tint.name}"))
                    }
                }
                Text(tr(R.string.ui_monochrome_uses_the_android_13_icon_laye),
                    style = MaterialTheme.typography.bodySmall, color = colors.textMuted)

                Section(tr(R.string.ui_theme_wallpaper_2))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(useThemeWallpaper, onUseThemeWallpaper, enabled = editable, modifier = Modifier.testTag("theme-wallpaper-enabled"))
                    Text(tr(R.string.ui_show_instead_of_my_wallpaper), modifier = Modifier.padding(start = 12.dp))
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    WallpaperStyle.entries.filter { it != WallpaperStyle.NONE }.forEach { style ->
                        FilterChip(selected = draft.wallpaper.style == style, enabled = editable,
                            onClick = { onChange(draft.copy(wallpaper = draft.wallpaper.copy(style = style))) },
                            label = { Text(when (style) { WallpaperStyle.SOLID -> tr(R.string.ui_solid_2); WallpaperStyle.GLOW -> tr(R.string.ui_glow); WallpaperStyle.GRID -> tr(R.string.ui_grid)
                                WallpaperStyle.RAIN -> tr(R.string.ui_rain); WallpaperStyle.STARS -> tr(R.string.ui_stars); WallpaperStyle.NONE -> "" }) },
                            modifier = Modifier.padding(end = 8.dp).testTag("theme-wallpaper-${style.name}"))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(draft.wallpaper.animated, { onChange(draft.copy(wallpaper = draft.wallpaper.copy(animated = it))) }, enabled = editable,
                        modifier = Modifier.testTag("theme-wallpaper-animated"))
                    Text(tr(R.string.ui_animate_theme_wallpaper), modifier = Modifier.padding(start = 12.dp))
                }
                if (draft.wallpaper.animated) IntSlider(tr(R.string.ui_frames_per_second), draft.wallpaper.fps, HyprWallpaper.MIN_FPS..HyprWallpaper.MAX_FPS, editable, "theme-wallpaper-fps") {
                    onChange(draft.copy(wallpaper = draft.wallpaper.copy(fps = it)))
                }
                Text(tr(R.string.ui_animation_redraws_the_whole_screen_and_u),
                    style = MaterialTheme.typography.bodySmall, color = colors.textMuted)

                Section(tr(R.string.ui_workspace_transition))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    WorkspaceTransition.entries.forEach { transition ->
                        FilterChip(selected = draft.motion.workspaceTransition == transition, enabled = editable,
                            onClick = { onChange(draft.copy(motion = draft.motion.copy(workspaceTransition = transition))) },
                            label = { Text(when (transition) { WorkspaceTransition.SLIDE -> tr(R.string.ui_slide); WorkspaceTransition.FADE -> tr(R.string.ui_fade); WorkspaceTransition.NONE -> tr(R.string.ui_no_animation) }) },
                            modifier = Modifier.padding(end = 8.dp).testTag("theme-transition-${transition.name}"))
                    }
                }

                Section(tr(R.string.ui_fonts))
                FontRow(tr(R.string.ui_interface), draft.type.ui, listOf(FontChoice.SYSTEM_SANS, FontChoice.JETBRAINS_MONO), editable, "theme-font-ui") {
                    onChange(draft.copy(type = draft.type.copy(ui = it)))
                }
                FontRow(tr(R.string.ui_terminal), draft.type.mono, listOf(FontChoice.SYSTEM_MONO, FontChoice.JETBRAINS_MONO), editable, "theme-font-mono") {
                    onChange(draft.copy(type = draft.type.copy(mono = it)))
                }

                if (draft.textContrast < HyprLimits.MIN_TEXT_CONTRAST) Text(tr(R.string.ui_low_text_contrast_1f_1_4_5_1_or_higher_r).format(draft.textContrast),
                    color = colors.warning, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))

                Section("Dotfiles")
                Text(tr(R.string.ui_hyprdroid_toml_theme_desktop_dock_worksp),
                    style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    OutlinedButton(onClick = onExport, enabled = !dotfileBusy && !saving, modifier = Modifier.padding(end = 8.dp).testTag("dotfile-export")) { Text(tr(R.string.ui_export)) }
                    OutlinedButton(onClick = onImport, enabled = !dotfileBusy && !saving, modifier = Modifier.padding(end = 8.dp).testTag("dotfile-import-open")) { Text(tr(R.string.ui_import)) }
                    if (canUndoImport) OutlinedButton(onClick = onUndoImport, enabled = !dotfileBusy && !saving, modifier = Modifier.testTag("dotfile-undo")) { Text(tr(R.string.ui_undo_import)) }
                }

                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (setting.hasPrevious) TextButton(onClick = onRestorePrevious, enabled = editable, modifier = Modifier.testTag("theme-restore-previous")) { Text(tr(R.string.ui_restore_previous)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = !saving) { Text(tr(R.string.ui_cancel)) }
                    Button(onClick = onApply, enabled = editable, modifier = Modifier.testTag("theme-apply")) { Text(if (saving) tr(R.string.ui_saving) else tr(R.string.ui_save)) }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun IntSlider(label: String, value: Int, range: IntRange, enabled: Boolean, tag: String, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text("$value", style = MaterialTheme.typography.labelLarge, color = Hypr.colors.textMuted)
    }
    ShellSlider(value.toFloat(), { onChange(it.roundToInt().coerceIn(range)) }, Modifier.fillMaxWidth().testTag(tag), enabled = enabled,
        valueRange = range.first.toFloat()..range.last.toFloat(), steps = (range.last - range.first - 1).coerceAtLeast(0))
}

@Composable
private fun FontRow(label: String, value: FontChoice, options: List<FontChoice>, enabled: Boolean, tag: String, onChange: (FontChoice) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Row {
        options.forEach { choice ->
            FilterChip(selected = value == choice, enabled = enabled, onClick = { onChange(choice) },
                label = { Text(when (choice) { FontChoice.SYSTEM_SANS -> tr(R.string.ui_system_2); FontChoice.SYSTEM_MONO -> tr(R.string.ui_system_mono); FontChoice.JETBRAINS_MONO -> "JetBrains Mono" }) },
                modifier = Modifier.padding(end = 8.dp).testTag("$tag-${choice.name}"))
        }
    }
}
