package dev.hyprdroid.launcher.dotfiles

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.DockVisibility
import dev.hyprdroid.launcher.model.GridDensity
import dev.hyprdroid.launcher.model.MarkerVisibility
import dev.hyprdroid.launcher.model.PanelActivation
import dev.hyprdroid.launcher.model.PanelModule
import dev.hyprdroid.launcher.model.PanelScope
import dev.hyprdroid.launcher.model.PanelSettings
import dev.hyprdroid.launcher.model.PanelSide
import dev.hyprdroid.launcher.model.PanelsSettings
import dev.hyprdroid.launcher.model.QuickTile
import dev.hyprdroid.launcher.model.ShellButtonVisibility
import dev.hyprdroid.launcher.model.MAX_WORKSPACES
import dev.hyprdroid.launcher.model.MAX_WORKSPACE_NAME
import dev.hyprdroid.launcher.model.validWorkspaceName
import dev.hyprdroid.launcher.model.MAX_DOCK_APPS
import dev.hyprdroid.launcher.model.WallpaperScale
import dev.hyprdroid.launcher.model.WorkspaceAppearance
import dev.hyprdroid.launcher.model.validComponent
import dev.hyprdroid.launcher.ui.theme.BorderStyle
import dev.hyprdroid.launcher.ui.theme.CursorStyle
import dev.hyprdroid.launcher.ui.theme.FontChoice
import dev.hyprdroid.launcher.ui.theme.HyprAlphas
import dev.hyprdroid.launcher.ui.theme.HyprBorders
import dev.hyprdroid.launcher.ui.theme.HyprIcons
import dev.hyprdroid.launcher.ui.theme.HyprMotion
import dev.hyprdroid.launcher.ui.theme.HyprPalette
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprShapes
import dev.hyprdroid.launcher.ui.theme.HyprSpacing
import dev.hyprdroid.launcher.ui.theme.HyprTerminal
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.ui.theme.HyprType
import dev.hyprdroid.launcher.ui.theme.HyprWallpaper
import dev.hyprdroid.launcher.ui.theme.IconShape
import dev.hyprdroid.launcher.ui.theme.IconStyle
import dev.hyprdroid.launcher.ui.theme.IconTint
import dev.hyprdroid.launcher.ui.theme.WallpaperStyle
import dev.hyprdroid.launcher.ui.theme.WorkspaceTransition
import dev.hyprdroid.launcher.workspaceengine.Orientation
import org.tomlj.MutableTomlArray
import org.tomlj.MutableTomlTable
import org.tomlj.Toml
import org.tomlj.TomlArray
import org.tomlj.TomlTable

/** Result of reading a dotfile: errors block the import, warnings are shown in the preview report. */
internal data class RiceRead(val rice: Rice?, val errors: List<String>, val warnings: List<String>)

/** `hyprdroid.toml` schema 1 (ADR 0004). Data only: nothing read here is ever executed. */
internal object RiceToml {
    const val SCHEMA = 1L

    private fun Enum<*>.toml() = name.lowercase().replace('_', '-')
    private fun hex(color: Int) = "#%06X".format(color and 0xFFFFFF)

    fun write(rice: Rice): String {
        val doc = MutableTomlTable.create()
        doc.set(listOf("schema"), SCHEMA)
        doc.getOrCreateTable(listOf("meta")).apply {
            set(listOf("name"), rice.meta.name)
            if (rice.meta.author.isNotBlank()) set(listOf("author"), rice.meta.author)
            if (rice.meta.description.isNotBlank()) set(listOf("description"), rice.meta.description)
        }
        writeTheme(doc.getOrCreateTable(listOf("theme")), rice.theme, rice.themeWallpaper)
        doc.getOrCreateTable(listOf("desktop")).apply {
            val d = rice.desktop
            set(listOf("mode"), d.mode.toml()); set(listOf("dock"), d.dock.toml())
            set(listOf("drawer_topbar"), d.drawerTopbar.toml()); set(listOf("drawer_dock"), d.drawerDock.toml())
            set(listOf("sidebar_button"), d.sidebarButton)
            set(listOf("wallpaper_scale"), d.wallpaperScale.toml()); set(listOf("wallpaper_motion"), d.wallpaperMotion)
        }
        doc.getOrCreateTable(listOf("dock")).set(listOf("apps"), strings(rice.dock))
        val workspaces = doc.getOrCreateArray(listOf("workspace"))
        rice.workspaces.forEach { workspace ->
            val table = MutableTomlTable.create()
            val a = workspace.appearance
            if (workspace.name.isNotBlank()) table.set(listOf("name"), workspace.name)
            table.set(listOf("layout"), if (a.gridLayout) "grid" else "list")
            table.set(listOf("icon_size"), a.iconSizeDp.toLong())
            table.set(listOf("density"), a.density.toml())
            table.set(listOf("spacing"), a.spacingDp.toLong())
            table.set(listOf("apps"), strings(workspace.apps))
            workspace.tiling?.let { tiling ->
                table.getOrCreateTable(listOf("tiling")).apply {
                    set(listOf("open"), tiling.open)
                    val layout = getOrCreateTable(listOf("layout"))
                    writeNode(layout, tiling.layout)
                }
            }
            workspaces.add(table)
        }
        val panels = doc.getOrCreateTable(listOf("panels"))
        PanelSide.entries.forEach { side -> writePanel(panels.getOrCreateTable(listOf(side.toml())), rice.panels[side]) }
        doc.getOrCreateTable(listOf("quick_settings")).set(listOf("tiles"), strings(rice.quickTiles))
        doc.getOrCreateTable(listOf("modules")).set(listOf("required"), strings(rice.requiredModules))
        return "# HyprDroid rice — https://github.com/PseudoEF/HyprDroid\n" +
            "# Data only: import shows a preview and never runs commands or installs packages.\n\n" + doc.toToml()
    }

    private fun strings(values: List<String>): MutableTomlArray = MutableTomlArray.create().also { array -> values.forEach { array.add(it) } }

    private fun writeTheme(t: MutableTomlTable, tokens: HyprTokens, wallpaperEnabled: Boolean) {
        t.set(listOf("base"), HyprPresets.byId(tokens.id)?.id ?: HyprPresets.LEGACY_DEFAULT.id)
        t.set(listOf("wallpaper_enabled"), wallpaperEnabled)
        val p = tokens.palette
        t.getOrCreateTable(listOf("colors")).apply {
            listOf("background" to p.background, "surface" to p.surface, "surface_alt" to p.surfaceAlt, "outline" to p.outline,
                "text" to p.text, "text_muted" to p.textMuted, "accent" to p.accent, "accent2" to p.accent2, "on_accent" to p.onAccent,
                "success" to p.success, "warning" to p.warning, "error" to p.error).forEach { (k, v) -> set(listOf(k), hex(v)) }
        }
        t.getOrCreateTable(listOf("alpha")).apply {
            val a = tokens.alpha
            set(listOf("surface"), a.surface.d()); set(listOf("panel_outline"), a.panelOutline.d()); set(listOf("tile_outline"), a.tileOutline.d())
            set(listOf("dock"), a.dock.d()); set(listOf("tile"), a.tile.d())
        }
        t.getOrCreateTable(listOf("borders")).apply {
            val b = tokens.border
            set(listOf("active_width"), b.activeDp.toLong()); set(listOf("inactive_width"), b.inactiveDp.toLong())
            set(listOf("active_style"), b.activeStyle.toml()); set(listOf("gradient_angle"), b.gradientAngle.toLong())
        }
        t.getOrCreateTable(listOf("shapes")).apply {
            val s = tokens.shape
            set(listOf("tile"), s.tileDp.toLong()); set(listOf("panel"), s.panelDp.toLong()); set(listOf("sheet"), s.sheetDp.toLong())
            set(listOf("item"), s.itemDp.toLong()); set(listOf("control"), s.controlDp.toLong()); set(listOf("chip"), s.chipDp.toLong())
        }
        t.getOrCreateTable(listOf("gaps")).apply {
            val g = tokens.space
            set(listOf("inner"), g.gapInnerDp.toLong()); set(listOf("outer"), g.gapOuterDp.toLong()); set(listOf("tile_padding"), g.tilePaddingDp.toLong())
        }
        t.getOrCreateTable(listOf("fonts")).apply {
            val f = tokens.type
            set(listOf("ui"), f.ui.toml()); set(listOf("mono"), f.mono.toml()); set(listOf("scale"), f.scale.d()); set(listOf("clock_weight"), f.clockWeight.toLong())
        }
        t.getOrCreateTable(listOf("motion")).apply {
            set(listOf("scale"), tokens.motion.scale.d()); set(listOf("workspace_transition"), tokens.motion.workspaceTransition.toml())
        }
        t.getOrCreateTable(listOf("terminal")).apply {
            val term = tokens.terminal
            set(listOf("prompt"), hex(term.prompt)); set(listOf("input"), hex(term.input)); set(listOf("output"), hex(term.output))
            set(listOf("system"), hex(term.system)); set(listOf("error"), hex(term.error)); set(listOf("cursor"), hex(term.cursor))
            set(listOf("cursor_style"), term.cursorStyle.toml())
        }
        t.getOrCreateTable(listOf("icons")).apply {
            set(listOf("shape"), tokens.icons.shape.toml()); set(listOf("style"), tokens.icons.style.toml()); set(listOf("tint"), tokens.icons.tint.toml())
        }
        t.getOrCreateTable(listOf("wallpaper")).apply {
            set(listOf("style"), tokens.wallpaper.style.toml()); set(listOf("animated"), tokens.wallpaper.animated); set(listOf("fps"), tokens.wallpaper.fps.toLong())
        }
    }

    private fun Float.d(): Double = (this * 1000).toInt() / 1000.0

    private fun writeNode(table: MutableTomlTable, node: RiceNode) {
        when (node) {
            is RiceNode.Window -> table.set(listOf("module"), node.module)
            is RiceNode.Split -> {
                table.set(listOf("split"), node.direction.toml())
                table.set(listOf("ratio"), node.ratio.d())
                table.set(listOf("first"), MutableTomlTable.createInline().also { writeNode(it, node.first) })
                table.set(listOf("second"), MutableTomlTable.createInline().also { writeNode(it, node.second) })
            }
        }
    }

    private fun writePanel(t: MutableTomlTable, p: PanelSettings) {
        t.set(listOf("scope"), p.scope.toml()); t.set(listOf("width"), p.widthPercent.toLong())
        t.set(listOf("marker_width"), p.markerWidthDp.toLong()); t.set(listOf("touch_width"), p.touchWidthDp.toLong())
        t.set(listOf("height"), p.heightDp.toLong()); t.set(listOf("position"), p.positionPercent.toLong()); t.set(listOf("inset"), p.insetDp.toLong())
        t.set(listOf("marker"), p.visibility.toml()); t.set(listOf("activation"), p.activation.toml())
        t.set(listOf("swipe_threshold"), p.swipeThresholdDp.toLong())
        t.set(listOf("modules"), strings(p.modules))
    }

    // ---------------------------------------------------------------- reading

    fun read(text: String): RiceRead {
        if (text.length > RiceLimits.MAX_CHARS) return RiceRead(null, listOf(tr(R.string.msg_file_is_larger_than_256_kib_2)), emptyList())
        val parsed = try { Toml.parse(text) } catch (error: RuntimeException) {
            return RiceRead(null, listOf(tr(R.string.msg_could_not_parse_toml, error.message?.take(200))), emptyList())
        }
        if (parsed.hasErrors()) return RiceRead(null, parsed.errors().take(10).map { e ->
            tr(R.string.msg_line_column, e.position()?.line() ?: "?", e.position()?.column() ?: "?", e.message?.take(160))
        }, emptyList())
        val r = Reader()
        val schema = r.long(parsed, "schema", "")
        if (schema == null) return RiceRead(null, listOf(tr(R.string.msg_no_schema_field)), r.warnings)
        if (schema > SCHEMA) return RiceRead(null, listOf(tr(R.string.msg_the_file_was_created_by_a_newer_hyprdroi, schema)), r.warnings)
        if (schema < 1) return RiceRead(null, listOf(tr(R.string.msg_invalid_schema, schema)), r.warnings)
        r.known(parsed, "", setOf("schema", "meta", "theme", "desktop", "dock", "workspace", "panels", "quick_settings", "modules"))
        val metaTable = r.table(parsed, "meta", "")
        val name = metaTable?.let { r.string(it, "name", "meta", RiceLimits.MAX_TEXT) }?.takeIf { it.isNotBlank() }
            ?: return RiceRead(null, listOf(tr(R.string.msg_meta_has_no_name)), r.warnings)
        val meta = RiceMeta(name, metaTable.let { r.string(it, "author", "meta", RiceLimits.MAX_TEXT) }.orEmpty(),
            metaTable.let { r.string(it, "description", "meta", RiceLimits.MAX_DESCRIPTION) }.orEmpty())
        metaTable.let { r.known(it, "meta", setOf("name", "author", "description")) }

        val themeTable = r.table(parsed, "theme", "")
        val (theme, themeWallpaper) = readTheme(r, themeTable)
        val desktop = readDesktop(r, r.table(parsed, "desktop", ""))
        val dockApps = r.table(parsed, "dock", "")?.let { r.components(it, "apps", "dock") }.orEmpty()
        if (dockApps.size > MAX_DOCK_APPS) r.warn(tr(R.string.msg_dock_the_dock_holds_apps_extra_ones_were, MAX_DOCK_APPS))
        val workspaces = readWorkspaces(r, parsed)
        val panelsTable = r.table(parsed, "panels", "")
        panelsTable?.let { r.known(it, "panels", setOf("left", "right")) }
        val panels = PanelsSettings(
            left = readPanel(r, panelsTable?.let { r.table(it, "left", "panels") }, PanelSide.LEFT, PanelsSettings().left),
            right = readPanel(r, panelsTable?.let { r.table(it, "right", "panels") }, PanelSide.RIGHT, PanelsSettings().right),
        )
        val tiles = r.table(parsed, "quick_settings", "")?.let { table ->
            r.strings(table, "tiles", "quick_settings", 16).filter { id ->
                (QuickTile.fromModule(id) != null).also { ok -> if (!ok) r.warn(tr(R.string.msg_quick_settings_unknown_tile_skipped, id)) }
            }.distinct()
        }
        val required = r.table(parsed, "modules", "")?.let { table ->
            r.strings(table, "required", "modules", RiceLimits.MAX_MODULES).filter { id ->
                RiceLimits.MODULE_ID.matches(id).also { ok -> if (!ok) r.warn(tr(R.string.msg_modules_invalid_id_skipped, id.take(40))) }
            }.distinct()
        }.orEmpty()
        val rice = Rice(meta, theme, themeWallpaper, desktop, dockApps.take(MAX_DOCK_APPS), workspaces, panels,
            tiles ?: dev.hyprdroid.launcher.model.QuickSettingsConfig().topbar, required)
        return RiceRead(rice, emptyList(), r.warnings)
    }

    private fun readTheme(r: Reader, t: TomlTable?): Pair<HyprTokens, Boolean> {
        if (t == null) return HyprPresets.LEGACY_DEFAULT to false
        r.known(t, "theme", setOf("base", "wallpaper_enabled", "colors", "alpha", "borders", "shapes", "gaps", "fonts", "motion", "terminal", "icons", "wallpaper"))
        val baseId = r.string(t, "base", "theme", 40) ?: HyprPresets.LEGACY_DEFAULT.id
        val base = HyprPresets.byId(baseId) ?: HyprPresets.LEGACY_DEFAULT.also { r.warn(tr(R.string.msg_theme_base_unknown_preset_using_mocha, baseId)) }
        val wallpaper = r.bool(t, "wallpaper_enabled", "theme") ?: false
        val c = r.table(t, "colors", "theme")
        val bp = base.palette
        val palette = if (c == null) bp else {
            r.known(c, "theme.colors", setOf("background", "surface", "surface_alt", "outline", "text", "text_muted", "accent", "accent2", "on_accent", "success", "warning", "error"))
            fun col(k: String, d: Int) = r.color(c, k, "theme.colors") ?: d
            HyprPalette(col("background", bp.background), col("surface", bp.surface), col("surface_alt", bp.surfaceAlt), col("outline", bp.outline),
                col("text", bp.text), col("text_muted", bp.textMuted), col("accent", bp.accent), col("accent2", bp.accent2), col("on_accent", bp.onAccent),
                col("success", bp.success), col("warning", bp.warning), col("error", bp.error))
        }
        fun <T> section(name: String, keys: Set<String>, default: T, block: (TomlTable) -> T): T =
            r.table(t, name, "theme")?.let { r.known(it, "theme.$name", keys); block(it) } ?: default
        val alpha = section("alpha", setOf("surface", "panel_outline", "tile_outline", "dock", "tile"), base.alpha) { a ->
            val b = base.alpha; val p = "theme.alpha"
            HyprAlphas(r.float(a, "surface", p) ?: b.surface, r.float(a, "panel_outline", p) ?: b.panelOutline, r.float(a, "tile_outline", p) ?: b.tileOutline,
                r.float(a, "dock", p) ?: b.dock, r.float(a, "tile", p) ?: b.tile)
        }
        val border = section("borders", setOf("active_width", "inactive_width", "active_style", "gradient_angle"), base.border) { a ->
            val b = base.border; val p = "theme.borders"
            HyprBorders(r.int(a, "active_width", p) ?: b.activeDp, r.int(a, "inactive_width", p) ?: b.inactiveDp,
                r.enum(a, "active_style", p, b.activeStyle), r.int(a, "gradient_angle", p) ?: b.gradientAngle)
        }
        val shape = section("shapes", setOf("tile", "panel", "sheet", "item", "control", "chip"), base.shape) { a ->
            val b = base.shape; val p = "theme.shapes"
            HyprShapes(r.int(a, "tile", p) ?: b.tileDp, r.int(a, "panel", p) ?: b.panelDp, r.int(a, "sheet", p) ?: b.sheetDp,
                r.int(a, "item", p) ?: b.itemDp, r.int(a, "control", p) ?: b.controlDp, r.int(a, "chip", p) ?: b.chipDp)
        }
        val space = section("gaps", setOf("inner", "outer", "tile_padding"), base.space) { a ->
            val b = base.space; val p = "theme.gaps"
            HyprSpacing(r.int(a, "inner", p) ?: b.gapInnerDp, r.int(a, "outer", p) ?: b.gapOuterDp, r.int(a, "tile_padding", p) ?: b.tilePaddingDp)
        }
        val type = section("fonts", setOf("ui", "mono", "scale", "clock_weight"), base.type) { a ->
            val b = base.type; val p = "theme.fonts"
            HyprType(r.enum(a, "ui", p, b.ui), r.enum(a, "mono", p, b.mono), r.float(a, "scale", p) ?: b.scale, r.int(a, "clock_weight", p) ?: b.clockWeight)
        }
        val motion = section("motion", setOf("scale", "workspace_transition"), base.motion) { a ->
            HyprMotion(r.float(a, "scale", "theme.motion") ?: base.motion.scale, r.enum(a, "workspace_transition", "theme.motion", base.motion.workspaceTransition))
        }
        val terminalBase = if (c != null && r.table(t, "terminal", "theme") == null) HyprTerminal.from(palette) else base.terminal
        val terminal = section("terminal", setOf("prompt", "input", "output", "system", "error", "cursor", "cursor_style"), terminalBase) { a ->
            val b = terminalBase; val p = "theme.terminal"
            HyprTerminal(r.color(a, "prompt", p) ?: b.prompt, r.color(a, "input", p) ?: b.input, r.color(a, "output", p) ?: b.output,
                r.color(a, "system", p) ?: b.system, r.color(a, "error", p) ?: b.error, r.color(a, "cursor", p) ?: b.cursor, r.enum(a, "cursor_style", p, b.cursorStyle))
        }
        val icons = section("icons", setOf("shape", "style", "tint"), base.icons) { a ->
            HyprIcons(r.enum(a, "shape", "theme.icons", base.icons.shape), r.enum(a, "style", "theme.icons", base.icons.style), r.enum(a, "tint", "theme.icons", base.icons.tint))
        }
        val wallpaperStyle = section("wallpaper", setOf("style", "animated", "fps"), base.wallpaper) { a ->
            HyprWallpaper(r.enum(a, "style", "theme.wallpaper", base.wallpaper.style), r.bool(a, "animated", "theme.wallpaper") ?: base.wallpaper.animated,
                r.int(a, "fps", "theme.wallpaper") ?: base.wallpaper.fps)
        }
        val tokens = HyprTokens(base.id, palette, alpha, border, shape, space, type, motion, terminal, icons, wallpaperStyle).validated()
        if (tokens.textContrast < dev.hyprdroid.launcher.ui.theme.HyprLimits.MIN_TEXT_CONTRAST)
            r.warn(tr(R.string.msg_theme_low_text_contrast, tokens.textContrast))
        return tokens to wallpaper
    }

    private fun readDesktop(r: Reader, t: TomlTable?): RiceDesktop {
        val d = dev.hyprdroid.launcher.model.ShellPresentation()
        if (t == null) return RiceDesktop(d.desktopMode, d.dockVisibility, d.drawerTopbar, d.drawerDock, d.sidebarTopbar, d.wallpaperScale, d.wallpaperMotion)
        val p = "desktop"
        r.known(t, p, setOf("mode", "dock", "drawer_topbar", "drawer_dock", "sidebar_button", "wallpaper_scale", "wallpaper_motion"))
        return RiceDesktop(r.enum(t, "mode", p, d.desktopMode), r.enum(t, "dock", p, d.dockVisibility), r.enum(t, "drawer_topbar", p, d.drawerTopbar),
            r.enum(t, "drawer_dock", p, d.drawerDock), r.bool(t, "sidebar_button", p) ?: d.sidebarTopbar,
            r.enum(t, "wallpaper_scale", p, d.wallpaperScale), r.bool(t, "wallpaper_motion", p) ?: d.wallpaperMotion)
    }

    private fun readWorkspaces(r: Reader, doc: TomlTable): List<RiceWorkspace> {
        val array = r.array(doc, "workspace", "") ?: return emptyList()
        if (array.size() > MAX_WORKSPACES) r.warn(tr(R.string.msg_workspace_up_to_workspaces_are_supported, MAX_WORKSPACES))
        return (0 until minOf(array.size(), MAX_WORKSPACES)).mapNotNull { index ->
            val p = "workspace[${index + 1}]"
            if (!array.isTable(index)) { r.warn(tr(R.string.msg_table_expected, p)); return@mapNotNull null }
            val t = array.getTable(index)
            r.known(t, p, setOf("name", "layout", "icon_size", "density", "spacing", "apps", "tiling"))
            val name = r.string(t, "name", p, MAX_WORKSPACE_NAME)?.trim()?.takeIf(::validWorkspaceName).orEmpty()
            val layout = r.string(t, "layout", p, 10)
            if (layout != null && layout != "grid" && layout != "list") r.warn(tr(R.string.msg_layout_grid_or_list_expected, p, layout))
            val d = WorkspaceAppearance()
            val appearance = WorkspaceAppearance(layout?.let { it != "list" } ?: d.gridLayout, r.int(t, "icon_size", p) ?: d.iconSizeDp,
                r.enum(t, "density", p, d.density), r.int(t, "spacing", p) ?: d.spacingDp).validated()
            val tiling = r.table(t, "tiling", p)?.let { tilingTable ->
                r.known(tilingTable, "$p.tiling", setOf("open", "layout"))
                val node = r.table(tilingTable, "layout", "$p.tiling")?.let { readNode(r, it, "$p.tiling.layout", 1) }
                when {
                    node == null -> null
                    node.windows().size > RiceLimits.MAX_WINDOWS -> { r.warn(tr(R.string.msg_tiling_more_than_windows_layout_skipped, p, RiceLimits.MAX_WINDOWS)); null }
                    else -> RiceTiling(r.bool(tilingTable, "open", "$p.tiling") ?: true, node)
                }
            }
            RiceWorkspace(appearance, r.components(t, "apps", p).distinct(), tiling, name)
        }
    }

    private fun readNode(r: Reader, t: TomlTable, p: String, depth: Int): RiceNode? {
        if (depth > RiceLimits.MAX_DEPTH) { r.warn(tr(R.string.msg_tree_deeper_than_layout_skipped, p, RiceLimits.MAX_DEPTH)); return null }
        val module = r.string(t, "module", p, 100)
        if (module != null) {
            r.known(t, p, setOf("module"))
            if (!RiceLimits.MODULE_ID.matches(module)) { r.warn(tr(R.string.msg_module_invalid_id, p)); return null }
            return RiceNode.Window(module)
        }
        r.known(t, p, setOf("split", "ratio", "first", "second"))
        val direction = r.enumOrNull<Orientation>(t, "split", p) ?: run { r.warn(tr(R.string.msg_module_or_split_required, p)); return null }
        val first = r.table(t, "first", p)?.let { readNode(r, it, "$p.first", depth + 1) } ?: return null
        val second = r.table(t, "second", p)?.let { readNode(r, it, "$p.second", depth + 1) } ?: return null
        return RiceNode.Split(direction, (r.float(t, "ratio", p) ?: .5f).coerceIn(.05f, .95f), first, second)
    }

    private fun readPanel(r: Reader, t: TomlTable?, side: PanelSide, default: PanelSettings): PanelSettings {
        if (t == null) return default
        val p = "panels.${side.toml()}"
        r.known(t, p, setOf("scope", "width", "marker_width", "touch_width", "height", "position", "inset", "marker", "activation", "swipe_threshold", "modules"))
        val modules = r.strings(t, "modules", p, 64).filter { id ->
            val module = PanelModule.entries.find { it.name == id }
            (module != null && module.supports(side)).also { ok -> if (!ok) r.warn(tr(R.string.msg_modules_is_not_available_on_this_side_an, p, id.take(40))) }
        }.distinct()
        return try {
            PanelSettings(
                scope = r.enum(t, "scope", p, default.scope), markerWidthDp = r.int(t, "marker_width", p) ?: default.markerWidthDp,
                touchWidthDp = r.int(t, "touch_width", p) ?: default.touchWidthDp, heightDp = r.int(t, "height", p) ?: default.heightDp,
                positionPercent = r.int(t, "position", p) ?: default.positionPercent, insetDp = r.int(t, "inset", p) ?: default.insetDp,
                visibility = r.enum(t, "marker", p, default.visibility), modules = if (t.contains(listOf("modules"))) modules else default.modules,
                widthPercent = r.int(t, "width", p) ?: default.widthPercent, activation = r.enum(t, "activation", p, default.activation),
                swipeThresholdDp = r.int(t, "swipe_threshold", p) ?: default.swipeThresholdDp,
            ).validated()
        } catch (_: IllegalArgumentException) { r.warn(tr(R.string.msg_invalid_panel_settings_defaults_kept, p)); default }
    }

    /** Lenient typed reader: a wrong value becomes a warning and the default is kept. */
    private class Reader {
        val warnings = mutableListOf<String>()
        fun warn(message: String) { if (warnings.size < 100) warnings += message }
        private fun key(path: String, k: String) = if (path.isEmpty()) k else "$path.$k"

        fun known(t: TomlTable, path: String, keys: Set<String>) {
            t.keySet().filter { it !in keys }.forEach { warn(tr(R.string.msg_unknown_key_skipped, key(path, it))) }
        }
        private fun raw(t: TomlTable, k: String): Any? = if (t.contains(listOf(k))) t.get(listOf(k)) else null
        fun table(t: TomlTable, k: String, path: String): TomlTable? = when (val v = raw(t, k)) {
            null -> null; is TomlTable -> v; else -> { warn(tr(R.string.msg_table_expected, key(path, k))); null }
        }
        fun array(t: TomlTable, k: String, path: String): TomlArray? = when (val v = raw(t, k)) {
            null -> null; is TomlArray -> v; else -> { warn(tr(R.string.msg_array_expected, key(path, k))); null }
        }
        fun string(t: TomlTable, k: String, path: String, max: Int): String? = when (val v = raw(t, k)) {
            null -> null
            is String -> if (v.length > max || v.any { it.isISOControl() }) { warn(tr(R.string.msg_string_longer_than_characters_or_contain, key(path, k), max)); null } else v
            else -> { warn(tr(R.string.msg_string_expected_2, key(path, k))); null }
        }
        fun long(t: TomlTable, k: String, path: String): Long? = when (val v = raw(t, k)) {
            null -> null; is Long -> v; else -> { warn(tr(R.string.msg_integer_expected_2, key(path, k))); null }
        }
        fun int(t: TomlTable, k: String, path: String): Int? = long(t, k, path)?.let {
            if (it in -10_000..10_000) it.toInt() else { warn(tr(R.string.msg_value_out_of_range, key(path, k))); null }
        }
        fun float(t: TomlTable, k: String, path: String): Float? = when (val v = raw(t, k)) {
            null -> null
            is Double -> if (v.isFinite()) v.toFloat() else { warn(tr(R.string.msg_invalid_number, key(path, k))); null }
            is Long -> v.toFloat()
            else -> { warn(tr(R.string.msg_number_expected, key(path, k))); null }
        }
        fun bool(t: TomlTable, k: String, path: String): Boolean? = when (val v = raw(t, k)) {
            null -> null; is Boolean -> v; else -> { warn(tr(R.string.msg_true_or_false_expected, key(path, k))); null }
        }
        fun color(t: TomlTable, k: String, path: String): Int? = string(t, k, path, 7)?.let {
            if (Regex("#[0-9a-fA-F]{6}").matches(it)) it.substring(1).toInt(16) else { warn(tr(R.string.msg_color_must_be_rrggbb, key(path, k))); null }
        }
        inline fun <reified E : Enum<E>> enum(t: TomlTable, k: String, path: String, default: E): E = enumOrNull<E>(t, k, path) ?: default
        inline fun <reified E : Enum<E>> enumOrNull(t: TomlTable, k: String, path: String): E? {
            val text = string(t, k, path, 40) ?: return null
            return enumValues<E>().firstOrNull { it.name.lowercase().replace('_', '-') == text }
                ?: null.also { warn(tr(R.string.msg_unknown_value, key(path, k), text)) }
        }
        fun strings(t: TomlTable, k: String, path: String, max: Int): List<String> {
            val array = array(t, k, path) ?: return emptyList()
            if (array.size() > max) warn(tr(R.string.msg_more_than_items_extra_ones_were_skipped, key(path, k), max))
            return (0 until minOf(array.size(), max)).mapNotNull { i ->
                (array.get(i) as? String)?.takeIf { it.length <= 200 } ?: run { warn(tr(R.string.msg_string_expected_3, key(path, k), i)); null }
            }
        }
        fun components(t: TomlTable, k: String, path: String): List<String> = strings(t, k, path, RiceLimits.MAX_APPS).filter { c ->
            validComponent(c).also { ok -> if (!ok) warn(tr(R.string.msg_does_not_look_like_an_app_component_and, key(path, k), c.take(60))) }
        }
    }
}
