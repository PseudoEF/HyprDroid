package dev.hyprdroid.launcher.dotfiles

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.DockVisibility
import dev.hyprdroid.launcher.model.PanelsSettings
import dev.hyprdroid.launcher.model.QuickSettingsConfig
import dev.hyprdroid.launcher.model.ShellButtonVisibility
import dev.hyprdroid.launcher.model.ShellSettings
import dev.hyprdroid.launcher.model.MAX_WORKSPACES
import dev.hyprdroid.launcher.model.WallpaperScale
import dev.hyprdroid.launcher.model.WorkspaceAppearance
import dev.hyprdroid.launcher.model.WorkspaceItem
import dev.hyprdroid.launcher.model.WorkspaceSettings
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.workspaceengine.LayoutNode
import dev.hyprdroid.launcher.workspaceengine.LeafNode
import dev.hyprdroid.launcher.workspaceengine.Orientation
import dev.hyprdroid.launcher.workspaceengine.SplitId
import dev.hyprdroid.launcher.workspaceengine.SplitNode
import dev.hyprdroid.launcher.workspaceengine.WindowId
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import dev.hyprdroid.launcher.workspaceengine.WorkspaceTree
import dev.hyprdroid.launcher.workspaceengine.WorkspaceWindow
import java.util.UUID

/**
 * Portable shell configuration (ADR 0004). Device-bound data — wallpaper URIs, widget IDs,
 * Android shortcut IDs, tile state, keys and trust — has no field here and can never be exported.
 */
internal data class Rice(
    val meta: RiceMeta,
    val theme: HyprTokens,
    val themeWallpaper: Boolean,
    val desktop: RiceDesktop,
    val dock: List<String>,
    val workspaces: List<RiceWorkspace>,
    val panels: PanelsSettings,
    val quickTiles: List<String>,
    val requiredModules: List<String>,
)

internal data class RiceMeta(val name: String, val author: String = "", val description: String = "")

internal data class RiceDesktop(
    val mode: DesktopMode, val dock: DockVisibility, val drawerTopbar: ShellButtonVisibility,
    val drawerDock: ShellButtonVisibility, val sidebarButton: Boolean, val wallpaperScale: WallpaperScale, val wallpaperMotion: Boolean,
)

internal data class RiceWorkspace(val appearance: WorkspaceAppearance, val apps: List<String>, val tiling: RiceTiling?, val name: String = "")

internal data class RiceTiling(val open: Boolean, val layout: RiceNode)

internal sealed interface RiceNode {
    data class Window(val module: String) : RiceNode
    data class Split(val direction: Orientation, val ratio: Float, val first: RiceNode, val second: RiceNode) : RiceNode
}

internal object RiceLimits {
    const val MAX_CHARS = 256 * 1024
    const val MAX_TEXT = 80
    const val MAX_DESCRIPTION = 400
    const val MAX_APPS = 200
    const val MAX_WINDOWS = 8
    const val MAX_DEPTH = 8
    const val MAX_MODULES = 64
    val MODULE_ID = Regex("[A-Za-z0-9._:-]{1,100}")
}

/** What an export left out, so the user knows why a shared rice may look different elsewhere. */
internal data class RiceExport(val rice: Rice, val omitted: List<String>)

internal fun RiceNode.windows(): List<RiceNode.Window> = when (this) {
    is RiceNode.Window -> listOf(this)
    is RiceNode.Split -> first.windows() + second.windows()
}

internal fun RiceNode.depth(): Int = when (this) {
    is RiceNode.Window -> 1
    is RiceNode.Split -> 1 + maxOf(first.depth(), second.depth())
}

/** Built-in tile modules are part of the APK; anything else is a package the rice depends on. */
internal fun isBuiltInModule(id: String) = id.isEmpty() || id.startsWith("hyprdroid.")

internal fun exportRice(
    meta: RiceMeta,
    shell: ShellSettings,
    workspaces: WorkspaceSettings,
    engines: Map<String, WorkspaceEngine>,
    openTiling: Set<String>,
    quickSettings: QuickSettingsConfig,
): RiceExport {
    val omitted = mutableListOf<String>()
    if (shell.wallpaperUri != null) omitted += tr(R.string.msg_custom_wallpaper_image_device_files_are)
    val panels = PanelsSettings(
        left = shell.panels.left.let { panel -> panel.copy(widgets = emptyList(), modules = panel.modules.filterNot { it.startsWith("ANDROID_WIDGET:") }) },
        right = shell.panels.right.let { panel -> panel.copy(widgets = emptyList(), modules = panel.modules.filterNot { it.startsWith("ANDROID_WIDGET:") }) },
    )
    val widgets = shell.panels.left.widgets.size + shell.panels.right.widgets.size
    if (widgets > 0) omitted += tr(R.string.msg_android_widgets_bound_again_on_each_devi, widgets)
    val shortcuts = shell.sidebar.count { it is WorkspaceItem.AppShortcut && it.shortcutId != null }
    if (shortcuts > 0) omitted += tr(R.string.msg_app_shortcuts_in_the_sidebar, shortcuts)
    val required = sortedSetOf<String>()
    val riceWorkspaces = workspaces.workspaces.take(MAX_WORKSPACES).mapIndexed { index, workspace ->
        val skipped = workspace.items.count { it !is WorkspaceItem.AppShortcut || it.shortcutId != null }
        if (skipped > 0) omitted += tr(R.string.msg_workspace_items_that_are_not_apps, index + 1, skipped)
        val engine = engines[workspace.id.toString()]
        val layout = engine?.root?.let { root -> toRiceNode(root, engine) }
        layout?.windows()?.map { it.module }?.filterNot(::isBuiltInModule)?.let(required::addAll)
        RiceWorkspace(
            appearance = workspace.appearance,
            apps = workspace.items.filterIsInstance<WorkspaceItem.AppShortcut>().filter { it.shortcutId == null }.map { it.componentId },
            tiling = layout?.let { RiceTiling(workspace.id.toString() in openTiling, it) },
            name = workspace.name,
        )
    }
    val p = shell.presentation
    val rice = Rice(
        meta = meta,
        theme = shell.theme.tokens,
        themeWallpaper = shell.themeWallpaper,
        desktop = RiceDesktop(p.desktopMode, p.dockVisibility, p.drawerTopbar, p.drawerDock, p.sidebarTopbar, p.wallpaperScale, p.wallpaperMotion),
        dock = shell.dockComponents,
        workspaces = riceWorkspaces,
        panels = panels,
        quickTiles = quickSettings.topbar,
        requiredModules = required.toList(),
    )
    return RiceExport(rice, omitted)
}

private fun toRiceNode(node: LayoutNode, engine: WorkspaceEngine): RiceNode = when (node) {
    is LeafNode -> RiceNode.Window(engine.windowsById()[node.windowId]?.moduleId.orEmpty())
    is SplitNode -> RiceNode.Split(node.orientation, node.ratio, toRiceNode(node.first, engine), toRiceNode(node.second, engine))
}

/** Builds a fresh engine with new window and split IDs; nothing from another device is reused. */
internal fun RiceTiling.toEngine(): WorkspaceEngine {
    val windows = linkedMapOf<WindowId, WorkspaceWindow>()
    fun build(node: RiceNode): LayoutNode = when (node) {
        is RiceNode.Window -> {
            val id = WindowId("tile-" + UUID.randomUUID())
            windows[id] = WorkspaceWindow(id, node.module, 0, 0)
            LeafNode(id)
        }
        is RiceNode.Split -> SplitNode(SplitId("split-" + UUID.randomUUID()), node.direction,
            node.ratio.coerceIn(WorkspaceEngine.MIN_RATIO, WorkspaceEngine.MAX_RATIO), build(node.first), build(node.second))
    }
    val root = build(layout)
    return WorkspaceEngine(WorkspaceTree(root, windows, windows.keys.firstOrNull()))
}
