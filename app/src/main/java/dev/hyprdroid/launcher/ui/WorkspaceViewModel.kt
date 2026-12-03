package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.modules.ExternalV2TileModule

import dev.hyprdroid.launcher.packages.AndroidPackages

import dev.hyprdroid.launcher.R

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.hyprdroid.launcher.data.CatalogRefreshGate
import dev.hyprdroid.launcher.data.IconRender
import dev.hyprdroid.launcher.dotfiles.DotfileService
import dev.hyprdroid.launcher.dotfiles.RiceLimits
import dev.hyprdroid.launcher.dotfiles.RiceMeta
import dev.hyprdroid.launcher.dotfiles.RicePlan
import dev.hyprdroid.launcher.dotfiles.RiceToml
import dev.hyprdroid.launcher.dotfiles.planRice
import dev.hyprdroid.launcher.modules.BuiltInModules
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.data.CatalogRefresher
import dev.hyprdroid.launcher.data.DockFullException
import dev.hyprdroid.launcher.data.LauncherApp
import dev.hyprdroid.launcher.data.LauncherCatalog
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.data.SidebarEntry
import dev.hyprdroid.launcher.modules.CommandPanelModule
import dev.hyprdroid.launcher.modules.ModuleRegistry
import dev.hyprdroid.launcher.model.WorkspaceItem
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.model.ShellSettings
import dev.hyprdroid.launcher.model.WorkspaceSettings
import dev.hyprdroid.launcher.model.WorkspaceAppearance
import dev.hyprdroid.launcher.model.WorkspaceMoveConflictException
import dev.hyprdroid.launcher.workspaceengine.LayoutArea
import dev.hyprdroid.launcher.workspaceengine.Orientation
import dev.hyprdroid.launcher.workspaceengine.SplitId
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import dev.hyprdroid.launcher.workspaceengine.WorkspaceWindow
import dev.hyprdroid.launcher.workspaceengine.WindowId
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import dev.hyprdroid.launcher.data.AnimatedWallpaperFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TILING_UNASSIGNED_MODULE_ID = ModuleRegistry.UNASSIGNED
/** Smallest half a manual split may create, in dp. */
private const val MIN_SPLIT_DP = 96

internal data class WorkspaceUiState(
    val settings: WorkspaceSettings? = null,
    val shell: ShellSettings? = null,
    val apps: List<LauncherApp> = emptyList(),
    val sidebarEntries: List<SidebarEntry> = emptyList(),
    val loadingApps: Boolean = true,
    val catalogError: Boolean = false,
    val storageError: Boolean = false,
    val shellError: Boolean = false,
    val message: String? = null,
    internal val tiling: TilingSessions = emptyMap(),
    internal val workspacesWithWindows: Set<Int> = emptySet(),
    /** A read dotfile waiting for the user's decision; nothing is written until Apply. */
    internal val dotfileImport: RicePlan? = null,
    internal val dotfileBusy: Boolean = false,
    internal val dotfileBackup: Boolean = false,
)

internal class WorkspaceViewModel(application: Application) : AndroidViewModel(application) {
    private val wallpaperOperations = AnimatedWallpaperFiles.operations
    private val repository = WorkspaceRepository(application)
    private val shellRepository = ShellRepository(application)
    private val catalog = LauncherCatalog(application)
    private val engineStore = WorkspaceEngineStore(application)
    private val engines = mutableMapOf<Int, WorkspaceEngine>()
    private val dotfiles by lazy { DotfileService(application, shellRepository, repository, engineStore) }
    private val mutableState = MutableStateFlow(WorkspaceUiState())
    val state = mutableState.asStateFlow()
    private val catalogGate = CatalogRefreshGate()
    private val catalogRefresher = CatalogRefresher(catalogGate, SystemClock::elapsedRealtime, ::loadCatalog)
    private var storageJob: Job? = null
    private var shellJob: Job? = null
    private var engineJob: Job? = null
    private var stopObserving: (() -> Unit)? = null

    init {
        HyprStrings.init(application)
        viewModelScope.launch {
            try { wallpaperOperations.withLock {
                val keep = shellRepository.settings.first().wallpaperUri
                withContext(Dispatchers.IO) { AnimatedWallpaperFiles.cleanup(getApplication(), keep) }
            } } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) { /* Unknown/unreadable stores must not trigger cleanup. */ }
        }
        retryStorage()
        retryShellStorage()
        engineJob = viewModelScope.launch {
            try {
                // Restore every workspace independently: an open flag only opens its own workspace.
                val restored = restoreTiling(engineStore.load(), engineStore.openWorkspaces())
                engines.putAll(restored.engines)
                mutableState.update {
                    it.copy(tiling = restored.sessions, workspacesWithWindows = occupiedTilingWorkspaces())
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* An unreadable engine store must not block the launcher. */ }
        }
        try {
            stopObserving = catalog.observe({ packages ->
                catalogGate.changed(packages)
                requestCatalog(force = false)
            }) { packageName ->
                removePackages(setOf(packageName))
                catalogGate.changed(setOf(packageName))
                requestCatalog(force = false)
            }
        } catch (_: RuntimeException) {
            showMessage(tr(R.string.ui_could_not_enable_app_updates_the_list_wi))
        }
    }

    fun retryStorage() {
        storageJob?.cancel()
        storageJob = viewModelScope.launch {
            try {
                repository.settings.collect { settings ->
                    val firstLoad = mutableState.value.settings == null
                    mutableState.update { it.copy(settings = settings, storageError = false) }
                    if (firstLoad) requestCatalog(force = false)
                }
            } catch (_: IOException) {
                mutableState.update { it.copy(storageError = true) }
                showMessage(tr(R.string.ui_could_not_read_workspaces_retry_from_the))
            }
        }
    }

    fun retryShellStorage() {
        shellJob?.cancel()
        shellJob = viewModelScope.launch {
            try {
                shellRepository.settings.collect { shell ->
                    val firstLoad = mutableState.value.shell == null
                    mutableState.update { it.copy(shell = shell, shellError = false) }
                    if (firstLoad) {
                        // The first catalogue waits for the theme, so icons are rendered once in their final variant.
                        iconRender = IconRender.of(shell.theme.tokens)
                        requestCatalog(force = false)
                    } else previewIcons(shell.theme.tokens)
                }
            } catch (_: IOException) {
                mutableState.update { it.copy(shellError = true) }
                requestCatalog(force = false)
                showMessage(tr(R.string.ui_could_not_read_panel_and_wallpaper_setti))
            }
        }
    }

    @Volatile private var iconRender = IconRender.SYSTEM

    // ---------------------------------------------------------------- dotfiles (ADR 0004)

    /** Built-in modules plus Lua packages that are actually installed; others are reported as missing. */
    private fun availableModules(): Set<String> {
        val installed = runCatching { AndroidPackages.manager(getApplication()).installed().map { it.id }.toSet() }.getOrDefault(emptySet())
        return BuiltInModules.registry.modules.filter { it !is ExternalV2TileModule || it.id in installed }.map { it.id }.toSet() +
            ModuleRegistry.UNASSIGNED
    }

    fun refreshDotfileBackup() {
        viewModelScope.launch { mutableState.update { it.copy(dotfileBackup = withContext(Dispatchers.IO) { dotfiles.hasBackup() }) } }
    }

    fun exportDotfile(uri: Uri, name: String) = dotfileTask(tr(R.string.ui_export_failed)) {
        val export = dotfiles.current(RiceMeta(name.trim().ifEmpty { tr(R.string.ui_my_hyprdroid) }.take(RiceLimits.MAX_TEXT)))
        dotfiles.write(uri, RiceToml.write(export.rice))
        showMessage(if (export.omitted.isEmpty()) tr(R.string.ui_setup_exported) else tr(R.string.ui_exported_not_included) + export.omitted.joinToString("; "))
    }

    fun readDotfile(uri: Uri) = dotfileTask(tr(R.string.ui_could_not_read_the_file)) {
        val read = RiceToml.read(dotfiles.read(uri))
        val rice = read.rice
        if (rice == null) showMessage(tr(R.string.ui_file_not_imported) + read.errors.take(3).joinToString("; "))
        else mutableState.update { it.copy(dotfileImport = planRice(rice, read.warnings, mutableState.value.apps.map { app -> app.componentId }, availableModules())) }
    }

    fun cancelDotfile() = mutableState.update { it.copy(dotfileImport = null) }

    fun applyDotfile() {
        val plan = mutableState.value.dotfileImport ?: return
        dotfileTask(tr(R.string.ui_import_not_applied_previous_setup_restor)) {
            dotfiles.apply(plan)
            reloadTiling()
            mutableState.update { it.copy(dotfileImport = null, dotfileBackup = true) }
            showMessage(tr(R.string.ui_fmt_import_applied, plan.rice.meta.name))
        }
    }

    fun restoreDotfileBackup() = dotfileTask(tr(R.string.ui_undo_failed)) {
        dotfiles.restoreLatest(mutableState.value.apps.map { it.componentId }, availableModules())
        reloadTiling()
        mutableState.update { it.copy(dotfileBackup = withContext(Dispatchers.IO) { dotfiles.hasBackup() }) }
        showMessage(tr(R.string.ui_previous_setup_restored))
    }

    private fun dotfileTask(failure: String, block: suspend () -> Unit) {
        if (mutableState.value.dotfileBusy) return
        mutableState.update { it.copy(dotfileBusy = true) }
        viewModelScope.launch {
            try { block() }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { showMessage("$failure: ${error.message ?: error.javaClass.simpleName}") }
            finally { mutableState.update { it.copy(dotfileBusy = false) } }
        }
    }

    /** Layouts changed in storage: replace in-memory engines and sessions from the store. */
    private suspend fun reloadTiling() {
        val restored = restoreTiling(engineStore.load(), engineStore.openWorkspaces())
        engines.clear()
        engines.putAll(restored.engines)
        mutableState.update { it.copy(tiling = restored.sessions, workspacesWithWindows = occupiedTilingWorkspaces()) }
    }

    /**
     * Re-renders app icons when the stored theme or the appearance draft asks for another icon
     * variant. Unchanged variants cost nothing; a change re-renders each icon once.
     */
    fun previewIcons(tokens: HyprTokens) {
        val next = IconRender.of(tokens)
        if (next == iconRender) return
        iconRender = next
        requestCatalog(force = true)
    }

    /** Explicit request from the menu or a failed launch: bypasses the safety interval and re-decodes icons. */
    fun refreshApps() = requestCatalog(force = true)

    /** Returning to Home re-reads the catalogue only for a package event or the safety interval. */
    fun refreshAppsIfNeeded() = requestCatalog(force = false)

    private fun requestCatalog(force: Boolean) {
        // Until shell settings resolve, the icon variant is unknown; the first emission (or its error) requests the catalogue.
        if (mutableState.value.shell == null && !mutableState.value.shellError) return
        viewModelScope.launch {
            catalogRefresher.refresh(hasApps = { mutableState.value.apps.isNotEmpty() }, force = force)
        }
    }

    /**
     * The only visible change on a background pass is that [WorkspaceUiState.loadingApps] stays
     * false: the already loaded catalogue remains on screen. A cold start keeps the old behaviour.
     */
    private suspend fun loadCatalog(invalidate: Set<String>, refreshIcons: Boolean): Boolean {
        if (mutableState.value.apps.isEmpty()) mutableState.update { it.copy(loadingApps = true) }
        return try {
            val pins = mutableState.value.settings?.workspaces?.flatMap { it.pinnedApps }?.toSet().orEmpty() +
                mutableState.value.shell?.favorites.orEmpty() + mutableState.value.shell?.sidebar.orEmpty()
                    .filterIsInstance<WorkspaceItem.AppShortcut>().map { it.componentId }
            val (apps, entries, missing) = withContext(Dispatchers.IO) {
                val snapshot = catalog.reload(invalidate, refreshIcons, iconRender)
                val visiblePackages = snapshot.apps.map { it.componentId.substringBefore('/') }.toSet()
                Triple(snapshot.apps, snapshot.entries,
                    catalog.missingPackages(pins.filterNot { it.substringBefore('/') in visiblePackages }.toSet()))
            }
            mutableState.update { it.copy(apps = apps, sidebarEntries = entries, loadingApps = false, catalogError = false) }
            if (missing.isNotEmpty()) removePackages(missing)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (_: RuntimeException) {
            mutableState.update { it.copy(loadingApps = false, catalogError = true) }
            showMessage(tr(R.string.ui_could_not_load_apps_retry_from_the_panel))
            false
        }
    }

    private fun removePackages(packages: Set<String>) {
        save { repository.removePackages(packages) }
        save { shellRepository.removePackages(packages) }
    }

    fun setPinned(workspace: Int, component: String, pinned: Boolean) = save {
        repository.setPinned(workspace, component, pinned)
    }
    fun selectWorkspace(id: Int) = save { repository.selectWorkspace(id) }
    fun addWorkspace(name: String = "", onCreated: (Int) -> Unit = {}) = save {
        val id = repository.addWorkspace(name)
        if (id >= 0) withContext(Dispatchers.Main) { onCreated(id) }
    }
    fun renameWorkspace(id: Int, name: String) = save { repository.renameWorkspace(id, name) }
    fun moveWorkspace(id: Int, delta: Int) = save { repository.moveWorkspace(id, delta) }

    /** Removes the workspace, then its own layout and tile state; other workspaces are untouched. */
    fun deleteWorkspace(id: Int) = save {
        repository.deleteWorkspace(id)
        engineStore.removeWorkspace(id.toString())
        engines.remove(id)
        mutableState.update { it.copy(tiling = it.tiling.withoutSession(id), workspacesWithWindows = occupiedTilingWorkspaces()) }
    }
    fun setGridLayout(workspace: Int, enabled: Boolean) = save { repository.setGridLayout(workspace, enabled) }
    fun setAppearance(workspace: Int, appearance: WorkspaceAppearance) = save { repository.setAppearance(workspace, appearance) }
    fun reorder(workspace: Int, id: String, delta: Int) = save { repository.reorder(workspace, id, delta) }
    fun placeBefore(workspace: Int, id: String, before: String?, onComplete: () -> Unit) = save(onComplete) { repository.placeBefore(workspace, id, before) }
    fun setSidebarItem(item: WorkspaceItem.AppShortcut, pinned: Boolean) = save { shellRepository.setSidebarItem(item, pinned) }
    fun removeSidebarItem(id: String) = save { shellRepository.removeSidebarItem(id) }
    fun reorderSidebar(id: String, delta: Int) = save { shellRepository.reorderSidebar(id, delta) }
    fun placeSidebarBefore(id: String, before: String?, onComplete: () -> Unit) = save(onComplete) { shellRepository.placeSidebarBefore(id, before) }
    fun launchSidebar(item: WorkspaceItem.AppShortcut) {
        try { catalog.launch(item) }
        catch (_: RuntimeException) { showMessage(tr(R.string.ui_shortcut_unavailable_refresh_the_list_or)); refreshApps() }
    }
    fun moveItem(from: Int, to: Int, id: String) = save { repository.moveItem(from, to, id) }
    fun removeItem(workspace: Int, id: String) = save { repository.removeItem(workspace, id) }
    fun setFavorite(component: String, enabled: Boolean) = save { shellRepository.setFavorite(component, enabled) }
    fun placeFavoriteBefore(component: String, before: String?) = save { shellRepository.placeFavoriteBefore(component, before) }
    fun setPresentation(value: ShellPresentation, onComplete: () -> Unit) = save(onComplete) { shellRepository.setPresentation(value) }
    fun setTheme(value: dev.hyprdroid.launcher.ui.theme.HyprTokens, useThemeWallpaper: Boolean, onComplete: () -> Unit) =
        save(onComplete) { shellRepository.setTheme(value, useThemeWallpaper) }
    fun restorePreviousTheme(onComplete: () -> Unit) = save(onComplete) { shellRepository.restorePreviousTheme() }

    fun chooseWallpaper(uri: Uri) {
        viewModelScope.launch {
            wallpaperOperations.withLock {
            var previous: String? = null
            var saved = false
            var imported: Uri? = null
            var staticGranted = false
            try {
                previous = shellRepository.settings.first().wallpaperUri
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) {
                        if (AnimatedWallpaperFiles.isGif(getApplication(), uri)) {
                            imported = AnimatedWallpaperFiles.importGif(getApplication(), uri)
                        } else {
                            getApplication<Application>().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            staticGranted = true
                            decodeWallpaper(getApplication(), uri, maxDimension = 64).recycle()
                        }
                    }
                    changeWallpaper((imported ?: uri).toString())
                    saved = true
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: IOException) {
                showMessage(tr(R.string.ui_could_not_open_the_background_gif_up_to))
            } catch (_: OutOfMemoryError) {
                showMessage(tr(R.string.ui_not_enough_memory_for_this_image_choose))
            } catch (_: RuntimeException) {
                showMessage(tr(R.string.ui_image_unavailable_choose_another_file))
            } finally {
                if (!saved) imported?.let { AnimatedWallpaperFiles.remove(getApplication(), it) }
                if (!saved && staticGranted && uri.toString() != previous) releaseImagePermission(uri)
            }
            }
        }
    }

    fun useSystemWallpaper() = save { wallpaperOperations.withLock { changeWallpaper(null) } }

    private suspend fun changeWallpaper(uri: String?) {
        val previous = shellRepository.settings.first().wallpaperUri
        shellRepository.setWallpaper(uri)
        if (previous != null && previous != uri) {
            withContext(Dispatchers.IO) { AnimatedWallpaperFiles.remove(getApplication(), Uri.parse(previous)) }
            releaseImagePermission(Uri.parse(previous))
        }
    }

    private fun releaseImagePermission(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: RuntimeException) { /* The provider may have already revoked access. */ }
    }

    private fun save(onComplete: () -> Unit = {}, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (_: DockFullException) {
                showMessage(tr(R.string.ui_the_dock_holds_four_favorite_apps_remove))
            } catch (_: WorkspaceMoveConflictException) {
                showMessage(tr(R.string.ui_the_target_workspace_has_another_item_wi))
            } catch (_: IOException) {
                showMessage(tr(R.string.ui_changes_not_saved_check_free_space_and_t))
            } finally { onComplete() }
        }
    }

    private fun occupiedTilingWorkspaces() = engines.filterValues { it.root != null }.keys

    private fun openTilingSession(workspaceId: Int, engine: WorkspaceEngine) {
        val snapshot = engine.snapshot()
        mutableState.update {
            it.copy(tiling = it.tiling.withOpenSession(workspaceId, snapshot),
                workspacesWithWindows = occupiedTilingWorkspaces())
        }
        save { engineStore.save(workspaceId.toString(), snapshot, open = true) }
    }

    private fun publishTiling(workspaceId: Int, engine: WorkspaceEngine) {
        mutableState.update { it.copy(tiling = it.tiling.withPublishedSession(workspaceId, engine)) }
    }

    /** Removes only one workspace surface; the persisted trees of the other workspaces stay open. */
    private fun hideTilingSession(workspaceId: Int) {
        mutableState.update {
            it.copy(tiling = it.tiling.withoutSession(workspaceId),
                workspacesWithWindows = occupiedTilingWorkspaces())
        }
    }

    /** Opens the internal tiling surface for one workspace; an empty tree receives a neutral tile. */
    fun openTilingSurface(workspaceId: Int) = openFirstTile(workspaceId, TILING_UNASSIGNED_MODULE_ID)

    fun openTerminal(workspaceId: Int) = openFirstTile(workspaceId, CommandPanelModule.id)

    private fun openFirstTile(workspaceId: Int, firstModule: String) = viewModelScope.launch {
        // Restoration may be waiting for DataStore when the shell menu first appears.
        engineJob?.join()
        val engine = engines.getOrPut(workspaceId) { WorkspaceEngine() }
        if (engine.root == null) {
            engine.addFirstWindow(WorkspaceWindow(WindowId("tile-1"), firstModule, 0, 0))
        }
        openTilingSession(workspaceId, engine)
    }

    /** Closes the tiling surface of [workspaceId] only; its placement tree is kept. */
    fun closeTilingSurface(workspaceId: Int) {
        hideTilingSession(workspaceId)
        save { engineStore.setOpen(workspaceId.toString(), false) }
    }

    /** Splits the focused internal window with a fresh neutral window using the adaptive layout. */
    internal fun addTilingWindow(
        workspaceId: Int,
        area: LayoutArea,
        densityScale: Float,
        targetWindowId: WindowId? = null,
    ) = viewModelScope.launch {
        tryAddTilingWindow(workspaceId, area, densityScale, targetWindowId, TILING_UNASSIGNED_MODULE_ID)
    }

    internal fun tryAddTilingWindow(
        workspaceId: Int,
        area: LayoutArea,
        densityScale: Float,
        targetWindowId: WindowId?,
        moduleId: String,
    ): WindowId? {
        try {
            val engine = engines[workspaceId] ?: return null
            val target = targetWindowId
                ?: engine.focusedWindowId
                ?: engine.leaves().firstOrNull()
                ?: return null
            if (target !in engine.leaves()) return null
            val newWindowId = WindowId(UUID.randomUUID().toString())
            val splitId = SplitId(UUID.randomUUID().toString())
            val mins = engine.windowsById().mapValues { (_, window) -> tilingWindowMin(window, densityScale) }
            val window = WorkspaceWindow(newWindowId, moduleId, 0, 0)
            if (!engine.addWindowAdaptive(target, splitId, window, area, mins)) return null
            engine.focusWindow(newWindowId)
            save { engineStore.save(workspaceId.toString(), engine) }
            publishTiling(workspaceId, engine)
            return newWindowId
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IOException) { showMessage(tr(R.string.ui_could_not_add_a_window_check_free_memory)) }
        return null
    }

    /** Rebuilds the adaptive split topology when the workspace area or its orientation changes. */
    internal fun reflowTiling(workspaceId: Int, area: LayoutArea) {
        val engine = engines[workspaceId] ?: return
        if (!engine.reflow(area)) return
        save { engineStore.save(workspaceId.toString(), engine) }
        publishTiling(workspaceId, engine)
    }

    /** Removes one internal window; the surface closes itself when the tree becomes empty. */
    internal fun closeTilingWindow(workspaceId: Int, windowId: WindowId) = viewModelScope.launch {
        tryCloseTilingWindow(workspaceId, windowId)
    }

    internal fun tryCloseExternalTilingWindow(workspaceId: Int, windowId: WindowId): Boolean {
        val id = engines[workspaceId]?.windowsById()?.get(windowId)?.moduleId ?: return false
        return dev.hyprdroid.launcher.packages.allowsExternalTile(id) && tryCloseTilingWindow(workspaceId, windowId, id)
    }

    internal fun tryCloseTilingWindow(workspaceId: Int, windowId: WindowId, expectedModule: String? = null): Boolean {
        val engine = engines[workspaceId] ?: return false
        if (expectedModule != null && engine.windowsById()[windowId]?.moduleId != expectedModule) return false
        if (!engine.removeWindow(windowId)) return false
        val snapshot = engine.snapshot()
        val empty = snapshot.root == null
        save { engineStore.save(workspaceId.toString(), snapshot, removedTile = windowId, open = if (empty) false else null) }
        if (empty) hideTilingSession(workspaceId)
        else publishTiling(workspaceId, engine)
        return true
    }

    /** Moves content between two tiles; geometry and each window's state stay as they are. */
    internal fun swapTilingWindows(workspaceId: Int, first: WindowId, second: WindowId) {
        val engine = engines[workspaceId] ?: return
        if (!engine.swapWindows(first, second)) return
        engine.focusWindow(first)
        save { engineStore.save(workspaceId.toString(), engine) }
        publishTiling(workspaceId, engine)
    }

    /**
     * Splits [target] in the chosen direction with an empty tile. Refused (with a message) when the
     * tile cannot hold two halves of at least [MIN_SPLIT_DP] or the surface is full.
     */
    internal fun splitTilingWindow(workspaceId: Int, target: WindowId, orientation: Orientation, area: LayoutArea, densityScale: Float) {
        val engine = engines[workspaceId] ?: return
        val mins = engine.windowsById().mapValues { (_, window) -> tilingWindowMin(window, densityScale) }
        val rect = engine.calculateLayout(area, mins).firstOrNull { it.windowId == target }?.rect ?: return
        val extent = if (orientation == Orientation.HORIZONTAL) rect.width else rect.height
        if (!engine.canAddWindow(area) || extent < 2 * MIN_SPLIT_DP * densityScale) {
            showMessage(tr(R.string.ui_the_tile_is_too_small_to_split_make_it_b))
            return
        }
        val window = WorkspaceWindow(WindowId(UUID.randomUUID().toString()), TILING_UNASSIGNED_MODULE_ID, 0, 0)
        if (!engine.splitWindow(target, orientation, SplitId(UUID.randomUUID().toString()), window)) return
        engine.focusWindow(window.windowId)
        save { engineStore.save(workspaceId.toString(), engine) }
        publishTiling(workspaceId, engine)
    }

    internal fun focusTilingWindow(workspaceId: Int, windowId: WindowId) {
        val engine = engines[workspaceId] ?: return
        if (!engine.focusWindow(windowId)) return
        save { engineStore.save(workspaceId.toString(), engine) }
        publishTiling(workspaceId, engine)
    }

    /** Rebinds one window to another built-in module; the split tree and tile geometry stay intact. */
    internal fun setTilingModule(workspaceId: Int, windowId: WindowId, moduleId: String) = viewModelScope.launch {
        try {
            val engine = engines[workspaceId] ?: return@launch
            if (!engine.setWindowModule(windowId, moduleId)) return@launch
            save { engineStore.save(workspaceId.toString(), engine) }
            publishTiling(workspaceId, engine)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IOException) { showMessage(tr(R.string.ui_could_not_save_the_window_module_check_f)) }
    }

    internal fun resizeTilingSplit(workspaceId: Int, splitId: SplitId, ratio: Float) {
        val engine = engines[workspaceId] ?: return
        if (!engine.resizeSplit(splitId, ratio)) return
        save { engineStore.save(workspaceId.toString(), engine) }
        publishTiling(workspaceId, engine)
    }

    fun launch(component: String) {
        try {
            catalog.launch(component)
        } catch (_: RuntimeException) {
            showMessage(tr(R.string.ui_the_app_is_unavailable_or_not_allowed_to))
            refreshApps()
        }
    }

    fun showMessage(message: String) { mutableState.update { it.copy(message = message) } }
    fun clearMessage() { mutableState.update { it.copy(message = null) } }

    override fun onCleared() {
        stopObserving?.invoke()
        engineJob?.cancel()
        super.onCleared()
    }
}
