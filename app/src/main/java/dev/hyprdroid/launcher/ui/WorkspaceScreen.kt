package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import dev.hyprdroid.launcher.ui.theme.WorkspaceTransition
import dev.hyprdroid.launcher.power.PowerDialogService
import dev.hyprdroid.launcher.data.IconRender
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprTokens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.hyprdroid.launcher.BuildConfig
import dev.hyprdroid.launcher.packages.DROIDFETCH_SAMPLE_ID
import dev.hyprdroid.launcher.packages.allowsExternalTile
import dev.hyprdroid.launcher.modules.LocalExternalTileVisible
import androidx.compose.runtime.CompositionLocalProvider
import dev.hyprdroid.launcher.model.MAX_WORKSPACES
import dev.hyprdroid.launcher.model.WorkspaceAppearance
import dev.hyprdroid.launcher.model.WorkspaceItem
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.DockVisibility
import dev.hyprdroid.launcher.model.PanelSide
import dev.hyprdroid.launcher.model.PanelsSettings
import dev.hyprdroid.launcher.workspaceengine.LayoutArea
import dev.hyprdroid.launcher.workspaceengine.SplitId
import dev.hyprdroid.launcher.workspaceengine.WindowId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun WorkspaceScreen(model: WorkspaceViewModel, requestedScreen: String? = null, onRouteConsumed: () -> Unit = {}) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val snackbar = remember { SnackbarHostState() }
    var backdrop by remember { mutableStateOf(ShellPresentation()) }
    var desktopVisible by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.chooseWallpaper(uri)
    }
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) model.refreshAppsIfNeeded() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); model.clearMessage() }
    }
    var themeDraft by remember { mutableStateOf<HyprTokens?>(null) }
    var wallpaperDraft by remember { mutableStateOf<Boolean?>(null) }
    // Dotfiles: SAF pickers grant access to one chosen file only.
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/toml")) { uri ->
        if (uri != null) model.exportDotfile(uri, "HyprDroid · " + (state.shell?.theme?.tokens?.id ?: "rice"))
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.readDotfile(uri) }
    LaunchedEffect(Unit) { model.refreshDotfileBackup() }
    // An import preview shows the file's theme through the same draft as the appearance editor.
    var importPreview by remember { mutableStateOf(false) }
    LaunchedEffect(state.dotfileImport) {
        val plan = state.dotfileImport
        if (plan != null) { themeDraft = plan.rice.theme; wallpaperDraft = plan.rice.themeWallpaper; importPreview = true }
        else if (importPreview) { themeDraft = null; wallpaperDraft = null; importPreview = false }
    }
    val effectiveTheme = themeDraft ?: state.shell?.theme?.tokens
    // App icons follow the stored theme and the live draft; the delay coalesces slider and chip changes.
    LaunchedEffect(effectiveTheme?.let { IconRender.of(it) }) {
        if (effectiveTheme == null) return@LaunchedEffect
        delay(250)
        model.previewIcons(effectiveTheme)
    }
    // Wait for the stored theme so a Monolith home never flashes the legacy palette.
    if (state.shell == null && !state.shellError) return
    val themeWallpaper = wallpaperDraft ?: state.shell?.themeWallpaper ?: false
    ShellTheme(themeDraft ?: state.shell?.theme?.tokens ?: HyprPresets.LEGACY_DEFAULT) {
        Box(Modifier.fillMaxSize()) {
            WallpaperLayer(if (themeWallpaper) null else state.shell?.wallpaperUri, backdrop.wallpaperScale, backdrop.wallpaperMotion, desktopVisible,
                themeStyle = if (themeWallpaper) Hypr.tokens.wallpaper.style else null,
                themeAnimated = Hypr.tokens.wallpaper.animated, themeFps = Hypr.tokens.wallpaper.fps) { model.showMessage(tr(R.string.ui_image_unavailable_the_system_wallpaper_i)) }
            ShellHome(state, ShellActions(
                launch = model::launch, pin = model::setPinned, favorite = model::setFavorite, dockPlaceBefore = model::placeFavoriteBefore,
                selectWorkspace = model::selectWorkspace, gridLayout = model::setGridLayout,
                addWorkspace = { onCreated -> model.addWorkspace("", onCreated) }, renameWorkspace = model::renameWorkspace,
                moveWorkspace = model::moveWorkspace, deleteWorkspace = model::deleteWorkspace,
                chooseWallpaper = {
                    try { photoPicker.launch(arrayOf("image/*")) }
                    catch (_: RuntimeException) { model.showMessage(tr(R.string.ui_system_image_picker_unavailable)) }
                }, systemWallpaper = model::useSystemWallpaper,
                otherLauncher = { if (!openHomeSettings(context)) model.showMessage(tr(R.string.ui_open_android_settings_and_choose_another)) },
                retryApps = model::refreshApps, retryWorkspace = model::retryStorage, retryShell = model::retryShellStorage,
                reorder = model::reorder, moveItem = model::moveItem, removeItem = model::removeItem,
                appearance = model::setAppearance,
                placeBefore = model::placeBefore, sidebarPin = model::setSidebarItem,
                sidebarRemove = model::removeSidebarItem, sidebarReorder = model::reorderSidebar,
                sidebarLaunch = model::launchSidebar,
                sidebarPlaceBefore = model::placeSidebarBefore,
                presentation = model::setPresentation,
                exportDotfile = {
                    try { exportPicker.launch("hyprdroid.toml") }
                    catch (_: RuntimeException) { model.showMessage(tr(R.string.ui_system_file_picker_unavailable)) }
                },
                importDotfile = {
                    try { importPicker.launch(arrayOf("*/*")) }
                    catch (_: RuntimeException) { model.showMessage(tr(R.string.ui_system_file_picker_unavailable)) }
                },
                applyDotfile = model::applyDotfile, cancelDotfile = model::cancelDotfile, restoreDotfile = model::restoreDotfileBackup,
                theme = model::setTheme,
                restoreTheme = model::restorePreviousTheme,
                systemSettings = { action -> if (!openSystemSettings(context, action)) model.showMessage(tr(R.string.ui_system_settings_unavailable_2)) },
                openTiling = model::openTilingSurface,
                openTerminal = model::openTerminal,
                closeTilingSurface = model::closeTilingSurface,
                addTilingWindow = { workspaceId, area, density, target -> model.addTilingWindow(workspaceId, area, density, target) },
                addPluginTile = { workspaceId, area, density ->
                    model.tryAddTilingWindow(workspaceId, area, density, null, DROIDFETCH_SAMPLE_ID)
                },
                addExternalTile = { workspaceId, area, density, id ->
                    if (allowsExternalTile(id)) model.tryAddTilingWindow(workspaceId, area, density, null, id)
                    else null
                },
                removePluginTile = { workspaceId, id ->
                    model.tryCloseTilingWindow(workspaceId, id, DROIDFETCH_SAMPLE_ID) ||
                        model.tryCloseExternalTilingWindow(workspaceId, id)
                },
                reflowTiling = { workspaceId, area -> model.reflowTiling(workspaceId, area) },
                closeTilingWindow = { workspaceId, windowId -> model.closeTilingWindow(workspaceId, windowId) },
                focusTilingWindow = { workspaceId, windowId -> model.focusTilingWindow(workspaceId, windowId) },
                resizeTilingSplit = { workspaceId, splitId, ratio -> model.resizeTilingSplit(workspaceId, splitId, ratio) },
                swapTilingWindows = { workspaceId, first, second -> model.swapTilingWindows(workspaceId, first, second) },
                splitTilingWindow = { workspaceId, target, orientation, area, density -> model.splitTilingWindow(workspaceId, target, orientation, area, density) },
                selectTilingModule = { workspaceId, windowId, moduleId -> model.setTilingModule(workspaceId, windowId, moduleId) },
            ), onBackdropState = { value, visible -> backdrop = value; desktopVisible = visible }, requestedScreen = requestedScreen, onRouteConsumed = onRouteConsumed,
                themeDraft = themeDraft, onThemeDraft = { themeDraft = it },
                wallpaperDraft = wallpaperDraft, onWallpaperDraft = { wallpaperDraft = it })
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().imePadding().padding(12.dp))
        }
    }
}

internal data class ShellActions(
    val launch: (String) -> Unit,
    val pin: (Int, String, Boolean) -> Unit,
    val favorite: (String, Boolean) -> Unit,
    val dockPlaceBefore: (String, String?) -> Unit,
    val selectWorkspace: (Int) -> Unit,
    val addWorkspace: ((Int) -> Unit) -> Unit = {},
    val renameWorkspace: (Int, String) -> Unit = { _, _ -> },
    val moveWorkspace: (Int, Int) -> Unit = { _, _ -> },
    val deleteWorkspace: (Int) -> Unit = {},
    val gridLayout: (Int, Boolean) -> Unit,
    val chooseWallpaper: () -> Unit,
    val systemWallpaper: () -> Unit,
    val otherLauncher: () -> Unit,
    val retryApps: () -> Unit,
    val retryWorkspace: () -> Unit,
    val retryShell: () -> Unit,
    val reorder: (Int, String, Int) -> Unit,
    val moveItem: (Int, Int, String) -> Unit,
    val removeItem: (Int, String) -> Unit,
    val appearance: (Int, WorkspaceAppearance) -> Unit,
    val systemSettings: (String) -> Unit,
    val placeBefore: (Int, String, String?, () -> Unit) -> Unit,
    val sidebarPin: (WorkspaceItem.AppShortcut, Boolean) -> Unit,
    val sidebarRemove: (String) -> Unit,
    val sidebarReorder: (String, Int) -> Unit,
    val sidebarLaunch: (WorkspaceItem.AppShortcut) -> Unit,
    val sidebarPlaceBefore: (String, String?, () -> Unit) -> Unit,
    val presentation: (ShellPresentation, () -> Unit) -> Unit,
    val theme: (HyprTokens, Boolean, () -> Unit) -> Unit = { _, _, done -> done() },
    val exportDotfile: () -> Unit = {},
    val importDotfile: () -> Unit = {},
    val applyDotfile: () -> Unit = {},
    val cancelDotfile: () -> Unit = {},
    val restoreDotfile: () -> Unit = {},
    val restoreTheme: (() -> Unit) -> Unit = { done -> done() },
    val openTiling: (Int) -> Unit,
    val openTerminal: (Int) -> Unit,
    val closeTilingSurface: (Int) -> Unit,
    internal val addTilingWindow: (Int, LayoutArea, Float, WindowId?) -> Unit,
    internal val addPluginTile: (Int, LayoutArea, Float) -> WindowId?,
    internal val addExternalTile: (Int, LayoutArea, Float, String) -> WindowId?,
    internal val removePluginTile: (Int, WindowId) -> Boolean,
    internal val reflowTiling: (Int, LayoutArea) -> Unit,
    internal val closeTilingWindow: (Int, WindowId) -> Unit,
    internal val focusTilingWindow: (Int, WindowId) -> Unit,
    internal val resizeTilingSplit: (Int, SplitId, Float) -> Unit,
    internal val swapTilingWindows: (Int, WindowId, WindowId) -> Unit = { _, _, _ -> },
    internal val splitTilingWindow: (Int, WindowId, dev.hyprdroid.launcher.workspaceengine.Orientation, dev.hyprdroid.launcher.workspaceengine.LayoutArea, Float) -> Unit = { _, _, _, _, _ -> },
    internal val selectTilingModule: (Int, WindowId, String) -> Unit,
)

@Composable
internal fun ShellHome(state: WorkspaceUiState, actions: ShellActions, onBackdropState: (ShellPresentation, Boolean) -> Unit = { _, _ -> }, requestedScreen: String? = null, onRouteConsumed: () -> Unit = {},
    themeDraft: HyprTokens? = null, onThemeDraft: (HyprTokens?) -> Unit = {},
    wallpaperDraft: Boolean? = null, onWallpaperDraft: (Boolean?) -> Unit = {}) {
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    var quickEditorOpen by rememberSaveable { mutableStateOf(false) }
    var powerOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var weatherOpen by rememberSaveable { mutableStateOf(false) }
    val weatherContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val weatherPlace by remember(weatherContext) { dev.hyprdroid.launcher.weather.WeatherStore.place(weatherContext) }.collectAsState()
    var visualizerOn by remember { mutableStateOf(dev.hyprdroid.launcher.media.MediaVisualizerSetting.enabled(weatherContext)) }
    val audioPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        dev.hyprdroid.launcher.media.MediaVisualizerSetting.setEnabled(weatherContext, granted)
        visualizerOn = granted
    }
    var workspaceManagerOpen by rememberSaveable { mutableStateOf(false) }
    var workspaceMenuId by remember { mutableStateOf<Int?>(null) }
    var renameWorkspaceId by remember { mutableStateOf<Int?>(null) }
    var deleteWorkspaceId by remember { mutableStateOf<Int?>(null) }
    // With the optional power access granted, the button opens Android's power dialog directly;
    // the explanation screen appears only for first-time setup or when Android refuses.
    val openPower: () -> Unit = { if (!(PowerDialogService.available.value && PowerDialogService.showPowerDialog())) powerOpen = true }
    var dockEditorOpen by rememberSaveable { mutableStateOf(false) }
    // Construct the pager only after preferences load, so its initial page is the persisted one.
    if (state.settings == null) {
        BackHandler { aboutOpen = false }
        if (aboutOpen) { AboutScreen { aboutOpen = false }; return }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Waybar(0, {}, listOf(
                AppMenuAction(tr(R.string.ui_about)) { aboutOpen = true },
                AppMenuAction(tr(R.string.ui_reload_workspaces), onClick = actions.retryWorkspace),
                AppMenuAction(tr(R.string.ui_other_launcher), onClick = actions.otherLauncher),
            ), Modifier.fillMaxWidth())
            if (!state.storageError) CircularProgressIndicator(Modifier.padding(32.dp))
        }
        return
    }
    val settings = state.settings
    LaunchedEffect(requestedScreen) {
        when (requestedScreen) { "quickEditor" -> quickEditorOpen = true }
        if (requestedScreen != null) onRouteConsumed()
    }
    val workspaceCount by rememberUpdatedState(settings.workspaces.size)
    val pager = rememberPagerState(initialPage = settings.selectedIndex, pageCount = { workspaceCount })
    val scope = rememberCoroutineScope()
    // Pages are positions; storage, tiling and actions use stable workspace IDs (ADR 0005).
    val workspaceIds = settings.workspaces.map { it.id }
    fun wid(page: Int): Int = workspaceIds.getOrElse(page) { workspaceIds.last() }
    fun labelOf(id: Int): String = settings.workspaces.indexOfFirst { it.id == id }.let { index ->
        if (index < 0) "?" else workspaceLabel(settings.workspaces[index], index)
    }
    val currentId = wid(pager.currentPage)
    val tilingSession = state.tiling.sessionFor(currentId)
    val haptics = LocalHapticFeedback.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var controlOpen by rememberSaveable { mutableStateOf(false) }
    var sidebarOpen by rememberSaveable { mutableStateOf(false) }
    var shellMenuOpen by remember { mutableStateOf(false) }
    var leftPanelOpen by rememberSaveable { mutableStateOf(false) }
    val panels = state.shell?.panels ?: PanelsSettings()
    var overlaySettingsOpen by rememberSaveable { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragRevision by remember { mutableIntStateOf(0) }
    var appearanceWorkspace by rememberSaveable { mutableStateOf<Int?>(null) }
    var orderWorkspace by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectingWorkspace by rememberSaveable { mutableStateOf<Int?>(null) }
    var presentationPreview by remember { mutableStateOf<ShellPresentation?>(null) }
    var savingPresentation by remember { mutableStateOf(false) }
    var savingTheme by remember { mutableStateOf(false) }
    var autoDockShown by remember { mutableStateOf(true) }
    var dockDragging by remember { mutableStateOf(false) }
    var dockPulse by remember { mutableIntStateOf(0) }
    // Do not flash Classic pins while a saved Clean preference is still loading.
    val presentation = presentationPreview ?: state.shell?.presentation ?: ShellPresentation(if (state.shellError) DesktopMode.CLASSIC else DesktopMode.CLEAN)
    val classic = presentation.desktopMode == DesktopMode.CLASSIC
    val closePresentation = { presentationPreview = null; savingPresentation = false }
    val openPresentation = { if (state.shell != null && !state.shellError) { editing = false; presentationPreview = state.shell.presentation } }
    val closeTheme = { onThemeDraft(null); onWallpaperDraft(null); savingTheme = false }
    val openTheme = { if (state.shell != null && !state.shellError) {
        editing = false; onThemeDraft(state.shell.theme.tokens); onWallpaperDraft(state.shell.themeWallpaper) } }
    val revealDock: () -> Unit = { autoDockShown = true; dockPulse++ }
    val appsById = remember(state.apps) { state.apps.associateBy { it.componentId } }
    val favorites = state.shell?.favorites.orEmpty()
    val workspaceReady = !state.storageError
    val shellReady = state.shell != null && !state.shellError
    val idsNow by rememberUpdatedState(workspaceIds)
    val workspaceEditing = WorkspaceEditing(
        rename = { id, name -> if (workspaceReady) actions.renameWorkspace(id, name) },
        move = { id, delta -> if (workspaceReady) actions.moveWorkspace(id, delta) },
        delete = { id -> if (workspaceReady) actions.deleteWorkspace(id) },
        add = {
            if (workspaceReady && settings.workspaces.size < MAX_WORKSPACES) actions.addWorkspace { created ->
                scope.launch { snapshotFlow { idsNow.indexOf(created) }.first { it >= 0 }.let { pager.animateScrollToPage(it) } }
            }
        },
        hasContent = { id -> settings.byId(id)?.items?.isNotEmpty() == true || id in state.workspacesWithWindows },
    )
    val enterEdit = {
        if (!classic) openPresentation()
        else if (workspaceReady) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            editing = true
        }
    }
    val openDrawer = { controlOpen = false; selectingWorkspace = null; drawerOpen = true }
    val openControl = { selectingWorkspace = null; drawerOpen = false; controlOpen = true }
    val launchApp: (String) -> Unit = { component -> drawerOpen = false; actions.launch(component) }
    val closeDrawer = { drawerOpen = false; selectingWorkspace = null }
    val itemMenu: (Int, WorkspaceItem) -> List<AppMenuAction> = { workspace, item ->
        val items = settings.byId(workspace)?.items.orEmpty()
        val index = items.indexOfFirst { it.id == item.id }
        buildList {
            if (index >= 0) {
                add(AppMenuAction(tr(R.string.ui_earlier), workspaceReady && index > 0) { actions.reorder(workspace, item.id, -1) })
                add(AppMenuAction(tr(R.string.ui_later), workspaceReady && index < items.lastIndex) { actions.reorder(workspace, item.id, 1) })
                settings.workspaces.forEach { target ->
                    if (target.id != workspace) add(AppMenuAction(tr(R.string.ui_fmt_move_to, labelOf(target.id)), workspaceReady) { actions.moveItem(workspace, target.id, item.id) })
                }
            }
        }
    }
    val appMenuForWorkspace: (Int, String) -> List<AppMenuAction> = { workspace, component ->
        val pinned = component in settings.byId(workspace)?.pinnedApps.orEmpty()
        listOf(
            AppMenuAction(if (pinned) tr(R.string.ui_remove_from_workspace) else tr(R.string.ui_fmt_pin_to, labelOf(workspace)), workspaceReady) { actions.pin(workspace, component, !pinned) },
            AppMenuAction(if (component in favorites) tr(R.string.ui_remove_from_dock) else tr(R.string.ui_add_to_dock), shellReady) { actions.favorite(component, component !in favorites) },
        ) + itemMenu(workspace, WorkspaceItem.AppShortcut(component))
    }
    val appMenu: (String) -> List<AppMenuAction> = { component ->
        appMenuForWorkspace(selectingWorkspace ?: currentId, component)
    }
    LaunchedEffect(pager, workspaceReady) {
        if (workspaceReady) snapshotFlow { wid(pager.settledPage) }.distinctUntilChanged().collect(actions.selectWorkspace)
    }
    val overlayOpen = settingsOpen || workspaceManagerOpen || workspaceMenuId != null || dockEditorOpen || powerOpen || quickEditorOpen || shellMenuOpen || leftPanelOpen || overlaySettingsOpen || drawerOpen || controlOpen || sidebarOpen || aboutOpen || presentationPreview != null || themeDraft != null || state.dotfileImport != null || appearanceWorkspace != null || orderWorkspace != null
    SideEffect { onBackdropState(presentation, !overlayOpen && !editing) }
    DisposableEffect(Unit) { onDispose { onBackdropState(presentation, false) } }
    LaunchedEffect(panels) {
        if (!panels.left.scope.home) leftPanelOpen = false
        if (!panels.right.scope.home) sidebarOpen = false
    }
    LaunchedEffect(presentation.desktopMode) { if (!classic) editing = false }
    LaunchedEffect(pager.settledPage) { revealDock() }
    val homeLifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(homeLifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revealDock() }
        homeLifecycle.addObserver(observer)
        onDispose { homeLifecycle.removeObserver(observer) }
    }
    LaunchedEffect(presentation.dockVisibility, autoDockShown, dockPulse, editing, overlayOpen, dockDragging) {
        if (presentation.dockVisibility == DockVisibility.AUTO && autoDockShown && !editing && !overlayOpen && !dockDragging) {
            delay(3_500); autoDockShown = false
        }
    }
    // HOME is the navigation root. Back closes local UI but never finishes the launcher window.
    BackHandler {
        when {
            dockEditorOpen -> dockEditorOpen = false
            leftPanelOpen -> leftPanelOpen = false
            overlaySettingsOpen -> overlaySettingsOpen = false
            presentationPreview != null -> if (!savingPresentation) closePresentation()
            state.dotfileImport != null -> if (!state.dotfileBusy) actions.cancelDotfile()
            themeDraft != null -> if (!savingTheme) closeTheme()
            powerOpen -> powerOpen = false
            quickEditorOpen -> quickEditorOpen = false
            aboutOpen -> aboutOpen = false
            settingsOpen -> settingsOpen = false
            workspaceManagerOpen -> workspaceManagerOpen = false
            sidebarOpen -> sidebarOpen = false
            drawerOpen -> closeDrawer()
            controlOpen -> controlOpen = false
            appearanceWorkspace != null -> appearanceWorkspace = null
            orderWorkspace != null -> orderWorkspace = null
            tilingSession != null -> actions.closeTilingSurface(currentId)
            else -> editing = false
        }
    }
    val transition = Hypr.tokens.workspaceTransitionOrReduced()
    val panelMenu = buildList {
        val q = SettingsSection.QUICK
        add(AppMenuAction(tr(R.string.ui_all_apps), section = q, onClick = openDrawer))
        add(AppMenuAction("Quick Settings", section = q, onClick = openControl))
        add(AppMenuAction("Sidebar", panels.right.scope.home, section = q) { sidebarOpen = true })
        add(AppMenuAction(tr(R.string.ui_left_panel), panels.left.scope.home, section = q) { leftPanelOpen = true })
        if (presentation.dockVisibility == DockVisibility.AUTO) add(AppMenuAction(tr(R.string.ui_show_dock), section = q, onClick = revealDock))

        val r = SettingsSection.RECOVERY
        if (state.catalogError) add(AppMenuAction(tr(R.string.ui_refresh_apps), section = r, hint = tr(R.string.ui_reload_the_list_of_android_apps), onClick = actions.retryApps))
        if (state.storageError) add(AppMenuAction(tr(R.string.ui_reload_workspaces), section = r, hint = tr(R.string.ui_data_is_not_changed_only_read_again), onClick = actions.retryWorkspace))
        if (state.shellError) add(AppMenuAction(tr(R.string.ui_reload_panels_and_wallpaper), section = r, hint = tr(R.string.ui_data_is_not_changed_only_read_again), onClick = actions.retryShell))

        val d = SettingsSection.DESKTOP
        add(AppMenuAction(tr(R.string.ui_appearance_2), shellReady, d, tr(R.string.ui_theme_colors_icons_theme_wallpaper_fonts), SettingsGlyph.THEME, openTheme))
        add(AppMenuAction(tr(R.string.ui_desktop_and_panels), shellReady, d, tr(R.string.ui_clean_or_classic_dock_top_bar_buttons_si), SettingsGlyph.LAYOUT, openPresentation))
        add(AppMenuAction(tr(R.string.ui_workspaces), workspaceReady, d, tr(R.string.ui_fmt_workspaces_hint, MAX_WORKSPACES), SettingsGlyph.WORKSPACES) { workspaceManagerOpen = true })
        add(AppMenuAction(tr(R.string.ui_edit_workspace), workspaceReady, d, tr(R.string.ui_fmt_edit_hint, labelOf(currentId)), SettingsGlyph.EDIT, enterEdit))
        add(AppMenuAction(tr(R.string.ui_workspace_view), workspaceReady, d, tr(R.string.ui_grid_or_list_icon_size_density_and_spaci), SettingsGlyph.VIEW) { appearanceWorkspace = currentId })
        add(AppMenuAction(tr(R.string.ui_item_order), workspaceReady, d, tr(R.string.ui_reorder_with_buttons_easy_without_draggi), SettingsGlyph.ORDER) { orderWorkspace = currentId })

        val w = SettingsSection.WALLPAPER
        add(AppMenuAction(tr(R.string.ui_choose_image), shellReady, w, tr(R.string.ui_your_photo_or_gif_access_only_to_the_cho), SettingsGlyph.IMAGE, actions.chooseWallpaper))
        add(AppMenuAction(tr(R.string.ui_system_wallpaper), shellReady, w, tr(R.string.ui_android_wallpaper_including_live_ones), SettingsGlyph.PHONE, actions.systemWallpaper))

        val p = SettingsSection.PANELS
        add(AppMenuAction(tr(R.string.ui_customize_dock), shellReady, p, tr(R.string.ui_dock_apps_and_their_order), SettingsGlyph.DOCK) { dockEditorOpen = true })
        add(AppMenuAction(tr(R.string.ui_panel_settings), shellReady, p, tr(R.string.ui_left_and_right_panels_modules_widgets_ge), SettingsGlyph.PANELS) { overlaySettingsOpen = true })
        add(AppMenuAction(tr(R.string.ui_quick_settings_editor_2), section = p, hint = tr(R.string.ui_shade_tiles_and_their_order), glyph = SettingsGlyph.TOGGLES) { quickEditorOpen = true })

        val t = SettingsSection.TILES
        add(AppMenuAction(tr(R.string.ui_tiling_window), shellReady, t, tr(R.string.ui_fmt_tiling_hint, labelOf(currentId)), SettingsGlyph.TILES) { actions.openTiling(currentId) })
        if (currentId !in state.workspacesWithWindows) {
            add(AppMenuAction(tr(R.string.ui_terminal), shellReady, t, tr(R.string.ui_open_the_workspace_straight_into_the_hyp), SettingsGlyph.TERMINAL) { actions.openTerminal(currentId) })
        }

        val y = SettingsSection.SYSTEM
        add(AppMenuAction(tr(R.string.ui_weather), section = y,
            hint = weatherPlace?.let { tr(R.string.ui_weather_hint_set, it.name) } ?: tr(R.string.ui_weather_hint_unset),
            glyph = SettingsGlyph.WEATHER) { weatherOpen = true })
        add(AppMenuAction(tr(R.string.ui_media_for_modules), section = y,
            hint = if (dev.hyprdroid.launcher.media.MediaAccess.granted(weatherContext)) tr(R.string.ui_media_access_on) else tr(R.string.ui_media_access_off),
            glyph = SettingsGlyph.MEDIA) {
            runCatching { weatherContext.startActivity(dev.hyprdroid.launcher.media.MediaAccess.settingsIntent(weatherContext).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
        add(AppMenuAction(tr(R.string.ui_media_visualizer), section = y,
            hint = if (visualizerOn) tr(R.string.ui_media_visualizer_on) else tr(R.string.ui_media_visualizer_off),
            glyph = SettingsGlyph.MEDIA) {
            if (visualizerOn) {
                dev.hyprdroid.launcher.media.MediaVisualizerSetting.setEnabled(weatherContext, false); visualizerOn = false
            } else if (dev.hyprdroid.launcher.media.MediaVisualizerSetting.permitted(weatherContext)) {
                dev.hyprdroid.launcher.media.MediaVisualizerSetting.setEnabled(weatherContext, true); visualizerOn = true
            } else audioPermission.launch(android.Manifest.permission.RECORD_AUDIO)
        })
        add(AppMenuAction(tr(R.string.ui_power_menu), section = y, hint = tr(R.string.ui_power_off_and_restart_via_the_android_sy), glyph = SettingsGlyph.POWER, onClick = openPower))
        add(AppMenuAction(tr(R.string.ui_other_launcher), section = y, hint = tr(R.string.ui_choose_another_android_home_app), glyph = SettingsGlyph.HOME, onClick = actions.otherLauncher))
        add(AppMenuAction(tr(R.string.ui_about), section = y, hint = tr(R.string.ui_version_commit_signing_certificate), glyph = SettingsGlyph.INFO) { aboutOpen = true })
    }
    Box(Modifier.fillMaxSize().testTag("home-panel-root")
        .homePanelGesture(PanelSide.LEFT, panels.left, !overlayOpen && !editing && !dockDragging && panels.left.scope.home) { leftPanelOpen = true }
        .homePanelGesture(PanelSide.RIGHT, panels.right, !overlayOpen && !editing && !dockDragging && panels.right.scope.home) { sidebarOpen = true }) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Hypr.tokens.space.gapOuterDp.dp, vertical = 8.dp)
            .then(if (overlayOpen) Modifier.clearAndSetSemantics {} else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Waybar(pager.currentPage, labels = settings.workspaces.mapIndexed { index, workspace -> workspaceLabel(workspace, index) },
            onWorkspaceLongPress = { index -> if (workspaceReady) workspaceMenuId = wid(index) },
            onAddWorkspace = if (workspaceReady && settings.workspaces.size < MAX_WORKSPACES) workspaceEditing.add else null,
            onSelect = { index -> scope.launch {
                if (transition == WorkspaceTransition.NONE) pager.scrollToPage(index) else pager.animateScrollToPage(index)
            }; Unit }, menuItems = panelMenu, modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            onDrawer = if (presentation.drawerTopbar.visible(presentation.desktopMode)) openDrawer else null,
            onSidebar = if (presentation.sidebarTopbar) ({ if (panels.right.scope.home) sidebarOpen = true else overlaySettingsOpen = true }) else null,
            onLeftPanel = { if (panels.left.scope.home) leftPanelOpen = true else overlaySettingsOpen = true },
            onSettings = openPresentation, onMenuVisibilityChanged = { shellMenuOpen = it }, onOpenMenu = { settingsOpen = true })
        Spacer(Modifier.height(12.dp))
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).widthIn(max = 960.dp).fillMaxWidth().testTag("home-pager"),
            userScrollEnabled = !overlayOpen && !dragging && !dockDragging) { page ->
            val pageId = wid(page)
            val pageTiling = state.tiling.sessionFor(pageId)
            Box(Modifier.fillMaxSize().workspaceTransition(pager, page, transition)) {
            if (pageTiling != null || !classic) Box(Modifier.fillMaxSize().testTag("workspace-canvas-$page")) {
                if (!classic) Box(Modifier.fillMaxSize().testTag("clean-workspace-$page")
                    .homeBlankGestures(!overlayOpen, true, openPresentation, openDrawer, openControl, revealDock))
                if (pageTiling != null) CompositionLocalProvider(LocalExternalTileVisible provides (page == pager.settledPage)) {
                    TilingSurface(
                        engine = pageTiling.engine,
                        modifier = Modifier.fillMaxSize(),
                        apps = state.apps,
                        appsLoading = state.loadingApps,
                        catalogError = state.catalogError,
                        onLaunchApp = actions.launch,
                        onRetryApps = actions.retryApps,
                        onSelectModule = { windowId, moduleId -> actions.selectTilingModule(pageId, windowId, moduleId) },
                        onFocusWindow = { windowId -> actions.focusTilingWindow(pageId, windowId) },
                        onCloseWindow = { windowId -> actions.closeTilingWindow(pageId, windowId) },
                        onAddWindow = { area, density -> actions.addTilingWindow(pageId, area, density, null) },
                        onAddWindowAt = { id, area, density ->
                            actions.addTilingWindow(pageId, area, density, id)
                        },
                        onAddPluginTile = { area, density -> actions.addPluginTile(pageId, area, density) },
                        onAddExternalTile = { area, density, id -> actions.addExternalTile(pageId, area, density, id) },
                        onRemovePluginTile = { id -> actions.removePluginTile(pageId, id) },
                        onLayoutArea = { area -> actions.reflowTiling(pageId, area) },
                        onResizeSplit = { splitId, ratio -> actions.resizeTilingSplit(pageId, splitId, ratio) },
                        onSwapWindows = { first, second -> actions.swapTilingWindows(pageId, first, second) },
                        onSplitWindow = { target, orientation, area, density -> actions.splitTilingWindow(pageId, target, orientation, area, density) },
                    )
                }
            }
            else WorkspaceCanvas(
                settings.workspaces.getOrElse(page) { settings.workspaces.last() }, appsById, editing && workspaceReady,
                gesturesEnabled = !overlayOpen, onEdit = enterEdit, onSwipeUp = openDrawer, onSwipeDown = openControl,
                onLaunch = launchApp,
                onRemove = { if (workspaceReady) actions.removeItem(pageId, it) },
                menu = { item -> if (item is WorkspaceItem.AppShortcut) appMenuForWorkspace(pageId, item.componentId) else
                    listOf(AppMenuAction(tr(R.string.ui_remove_item), workspaceReady) { actions.removeItem(pageId, item.id) }) + itemMenu(pageId, item) },
                modifier = Modifier.fillMaxSize(),
                onDrop = { id, before -> if (workspaceReady) actions.placeBefore(pageId, id, before) { dragRevision++ } },
                onDragging = { dragging = it },
                resetToken = dragRevision,
                onBlankTap = revealDock,
            )
            }
        }
        if (editing && classic && workspaceReady) {
            Spacer(Modifier.height(8.dp))
            EditToolbar(pager.currentPage, settings.workspaces.getOrElse(pager.currentPage) { settings.workspaces.last() }.appearance.gridLayout,
                onAdd = { selectingWorkspace = currentId; drawerOpen = true },
                onLayout = { actions.gridLayout(currentId, !settings.workspaces.getOrElse(pager.currentPage) { settings.workspaces.last() }.appearance.gridLayout) }, onDone = { editing = false },
                onOrder = { orderWorkspace = currentId }, onAppearance = { appearanceWorkspace = currentId },
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth())
        }
        AnimatedVisibility((favorites.isNotEmpty() || presentation.drawerDock.visible(presentation.desktopMode)) && presentation.dockVisibility != DockVisibility.HIDDEN &&
            (presentation.dockVisibility == DockVisibility.ALWAYS || autoDockShown || editing)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.testTag("favorite-dock")) {
                Spacer(Modifier.height(12.dp))
                FavoriteDock(state.shell?.dockComponents.orEmpty(), appsById, launchApp, appMenu, openDrawer,
                    onPlaceBefore = actions.dockPlaceBefore, enabled = shellReady && !overlayOpen, onDragging = { dockDragging = it },
                    showDrawer = presentation.drawerDock.visible(presentation.desktopMode))
            }
        }
    }
    if (!overlayOpen && !editing) HomePanelMarkers(panels)
    AnimatedVisibility(visible = leftPanelOpen, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        ModularSidebar(state, onClose = { leftPanelOpen = false }, onLaunch = actions.sidebarLaunch,
            onPin = actions.sidebarPin, onRemove = actions.sidebarRemove, onReorder = actions.sidebarReorder,
            onPlaceBefore = actions.sidebarPlaceBefore, side = PanelSide.LEFT,
            panelModifier = Modifier.animateEnterExit(enter = slideInHorizontally(tween(240)) { -it }, exit = slideOutHorizontally(tween(200)) { -it }))
    }
    AnimatedVisibility(visible = sidebarOpen, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        ModularSidebar(state, onClose = { sidebarOpen = false },
            onLaunch = { sidebarOpen = false; actions.sidebarLaunch(it) }, onPin = actions.sidebarPin,
            onRemove = actions.sidebarRemove, onReorder = actions.sidebarReorder,
            onPlaceBefore = actions.sidebarPlaceBefore,
            panelModifier = Modifier.animateEnterExit(enter = slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it },
                exit = slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { it }))
    }
    AnimatedVisibility(visible = drawerOpen, enter = slideInVertically { it / 3 } + fadeIn(), exit = slideOutVertically { it / 3 } + fadeOut()) {
        AppDrawer(state, selectingWorkspace, closeDrawer, launchApp,
            onPin = { component, enabled -> selectingWorkspace?.let { actions.pin(it, component, enabled) } },
            menu = appMenu, onRetry = actions.retryApps)
    }
    AnimatedVisibility(visible = controlOpen, enter = slideInVertically { -it / 5 } + fadeIn(), exit = slideOutVertically { -it / 5 } + fadeOut()) {
        ControlCenter(onClose = { controlOpen = false }, onEdit = { controlOpen = false; quickEditorOpen = true }, onPower = { controlOpen = false; openPower() })
    }
    if (aboutOpen) AboutScreen { aboutOpen = false }
    if (weatherOpen) WeatherPlaceDialog { weatherOpen = false }
    if (quickEditorOpen) QuickSettingsEditor { quickEditorOpen = false }
    if (settingsOpen) {
        // Undo restores both the previous look and the wallpaper choice it replaced.
        val savedTheme = state.shell?.theme?.tokens
        val savedWallpaper = state.shell?.themeWallpaper ?: false
        var undoTo by remember { mutableStateOf<Pair<HyprTokens, Boolean>?>(null) }
        ShellSettingsScreen(panelMenu, RiceControl(savedTheme,
            apply = { preset, done ->
                val before = savedTheme?.let { it to savedWallpaper }
                actions.theme(preset, true) { undoTo = before; done() }
            },
            undo = { done -> undoTo?.let { (tokens, wallpaper) -> actions.theme(tokens, wallpaper) { undoTo = null; done() } } },
        )) { settingsOpen = false }
    }
    if (workspaceManagerOpen) WorkspaceManagerScreen(settings.workspaces, workspaceEditing) { workspaceManagerOpen = false }
    workspaceMenuId?.let { id ->
        WorkspaceQuickActions(settings.workspaces, id, workspaceEditing,
            onRename = { workspaceMenuId = null; renameWorkspaceId = id },
            onDelete = { workspaceMenuId = null; deleteWorkspaceId = id },
            onManage = { workspaceMenuId = null; workspaceManagerOpen = true },
            onDismiss = { workspaceMenuId = null })
    }
    WorkspaceDialogs(settings.workspaces, workspaceEditing, renameWorkspaceId, deleteWorkspaceId) { renameWorkspaceId = null; deleteWorkspaceId = null }
    if (powerOpen) PowerMenu { powerOpen = false }
    if (dockEditorOpen) DockEditor(state, actions.favorite, actions.dockPlaceBefore) { dockEditorOpen = false }
    if (overlaySettingsOpen) OverlaySettingsPanel { overlaySettingsOpen = false }
    presentationPreview?.let { draft -> ShellAppearancePanel(draft, savingPresentation,
        onChange = { presentationPreview = it }, onCancel = closePresentation,
        onApply = { savingPresentation = true; actions.presentation(draft, closePresentation) }) }
    val importPlan = state.dotfileImport
    if (importPlan != null) DotfileImportPanel(importPlan, state.dotfileBusy, onApply = actions.applyDotfile, onCancel = actions.cancelDotfile)
    else if (themeDraft != null && state.shell != null) ThemeEditorPanel(themeDraft, state.shell.theme, savingTheme,
        dotfileBusy = state.dotfileBusy, canUndoImport = state.dotfileBackup,
        onExport = actions.exportDotfile, onImport = { closeTheme(); actions.importDotfile() }, onUndoImport = { closeTheme(); actions.restoreDotfile() },
        useThemeWallpaper = wallpaperDraft ?: state.shell.themeWallpaper, onUseThemeWallpaper = onWallpaperDraft,
        onChange = onThemeDraft, onCancel = closeTheme,
        onApply = { savingTheme = true; actions.theme(themeDraft, wallpaperDraft ?: state.shell.themeWallpaper, closeTheme) },
        onRestorePrevious = { savingTheme = true; actions.restoreTheme(closeTheme) })
    appearanceWorkspace?.let { id -> settings.byId(id) }?.let { workspace ->
        val id = workspace.id
        WorkspaceAppearanceScreen(workspace, workspace.pinnedApps.firstOrNull()?.let { appsById[it] },
            onApply = { if (workspaceReady) actions.appearance(id, it); appearanceWorkspace = null },
            onClose = { appearanceWorkspace = null })
    }
    orderWorkspace?.let { id -> settings.byId(id) }?.let { workspace ->
        val id = workspace.id
        WorkspaceOrderScreen(workspace, appsById,
            onReorder = { item, delta -> if (workspaceReady) actions.reorder(id, item, delta) }, onClose = { orderWorkspace = null })
    }
    }
}
