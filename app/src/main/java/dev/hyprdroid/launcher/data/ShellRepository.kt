package dev.hyprdroid.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.hyprdroid.launcher.model.MAX_DOCK_APPS
import dev.hyprdroid.launcher.model.ShellSettings
import dev.hyprdroid.launcher.model.WorkspaceItem
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.model.OverlaySettings
import dev.hyprdroid.launcher.model.PanelSide
import dev.hyprdroid.launcher.model.PanelSettings
import dev.hyprdroid.launcher.model.SidebarModule
import dev.hyprdroid.launcher.model.PendingPanelWidget
import dev.hyprdroid.launcher.model.WidgetBindingStage
import androidx.datastore.preferences.core.booleanPreferencesKey
import dev.hyprdroid.launcher.model.placeItemBefore
import dev.hyprdroid.launcher.model.ThemeSetting
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import kotlinx.coroutines.flow.map

private val Context.shellStore by preferencesDataStore(
    name = "shell",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    produceMigrations = { listOf(ShellV3Migration(InstallationHistory.capture(it))) },
)

private fun shellStoreFor(context: Context): DataStore<Preferences> {
    InstallationHistory.capture(context)
    return context.applicationContext.shellStore
}

class DockFullException : IOException("Dock is full")

class ShellRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(shellStoreFor(context))
    private val version = intPreferencesKey("schema_version")
    private val favorites = stringSetPreferencesKey("favorites")
    private val favoriteOrder = stringPreferencesKey("favorites_order")
    private val wallpaper = stringPreferencesKey("wallpaper_uri")
    private val sidebar = stringPreferencesKey("sidebar_items")
    private val overlayEnabled = booleanPreferencesKey("overlay_enabled")
    private val overlayPosition = intPreferencesKey("overlay_position")
    private val overlayHeight = intPreferencesKey("overlay_height")
    private val overlayInset = intPreferencesKey("overlay_inset")
    private val panels = stringPreferencesKey("panels_configuration")
    private val pendingWidget = stringPreferencesKey("pending_panel_widget")
    private val theme = stringPreferencesKey(ThemeCodec.KEY)
    private val previousTheme = stringPreferencesKey(ThemeCodec.PREVIOUS_KEY)
    private val themeWallpaper = booleanPreferencesKey("wallpaper_theme")
    val settings = store.data.map(::decode).flowOn(Dispatchers.Default)
    // Compatibility only. No UI/service consumes this retired configuration.
    // Keep it independent so updates never rewrite other shell preferences.
    private val topbarKey = stringPreferencesKey("topbar_overlay_configuration")
    val topbar = store.data.map { TopbarCodec.read(it[topbarKey]) }.flowOn(Dispatchers.Default)
    suspend fun setTopbar(transform: (dev.hyprdroid.launcher.model.TopbarSettings) -> dev.hyprdroid.launcher.model.TopbarSettings) {
        write { data -> decode(data); data[topbarKey] = TopbarCodec.write(transform(TopbarCodec.read(data[topbarKey]))) }
    }
    private val quickSettingsKey = stringPreferencesKey("quick_settings_configuration")
    val quickSettings = store.data.map { QuickSettingsCodec.read(it[quickSettingsKey]) }.flowOn(Dispatchers.Default)
    suspend fun setQuickSettings(value: dev.hyprdroid.launcher.model.QuickSettingsConfig) {
        write { data -> decode(data); QuickSettingsCodec.read(data[quickSettingsKey]); data[quickSettingsKey] = QuickSettingsCodec.write(value) }
    }

    suspend fun setOverlay(value: OverlaySettings) {
        val safe = value.validated()
        write { data ->
            val current = decode(data) // Refuse unknown schemas; leave all existing records intact.
            ShellPresentationCodec.write(data, current.presentation)
            data[overlayEnabled] = safe.enabled
            data[overlayPosition] = safe.positionPercent
            data[overlayHeight] = safe.heightDp
            data[overlayInset] = safe.insetDp
            current.panelConfiguration?.let { configuration ->
                if (safe.positionPercent != current.overlay.positionPercent || safe.heightDp != current.overlay.heightDp || safe.insetDp != current.overlay.insetDp) {
                    data[panels] = PanelsCodec.encode(configuration.copy(right = configuration.right.copy(
                        positionPercent = safe.positionPercent, heightDp = safe.heightDp, insetDp = safe.insetDp)))
                }
            }
        }
    }

    /** Saves a theme and keeps the replaced one for a single-step rollback. Unreadable documents are never overwritten. */
    suspend fun setTheme(value: HyprTokens, useThemeWallpaper: Boolean? = null) {
        val encoded = ThemeCodec.encode(value.validated())
        write { data ->
            useThemeWallpaper?.let { data[themeWallpaper] = it }
            decode(data)
            val current = data[theme]
            if (current != null) ThemeCodec.decode(current)
            data[previousTheme] = current ?: ThemeCodec.encode(HyprPresets.LEGACY_DEFAULT)
            data[theme] = encoded
        }
    }

    /**
     * Applies the shell part of an imported rice in one transaction: theme (previous kept for
     * rollback), theme wallpaper switch, desktop presentation, dock, side panels and quick tiles.
     * Widgets bound on this device stay in their panels so their IDs are never orphaned.
     */
    suspend fun applyRice(tokens: HyprTokens, useThemeWallpaper: Boolean, presentation: ShellPresentation, dock: List<String>,
        panelValues: dev.hyprdroid.launcher.model.PanelsSettings, quick: dev.hyprdroid.launcher.model.QuickSettingsConfig) {
        require(dock.size <= MAX_DOCK_APPS && dock.all { dev.hyprdroid.launcher.model.validComponent(it) })
        val encodedTheme = ThemeCodec.encode(tokens.validated())
        write { data ->
            val current = decode(data)
            val stored = data[theme]
            if (stored != null) ThemeCodec.decode(stored)
            QuickSettingsCodec.read(data[quickSettingsKey])
            fun keepWidgets(next: PanelSettings, old: PanelSettings) = next.copy(widgets = old.widgets,
                modules = next.modules + old.widgets.map { it.moduleId }.filter { it !in next.modules }).validated()
            val nextPanels = dev.hyprdroid.launcher.model.PanelsSettings(keepWidgets(panelValues.left, current.panels.left), keepWidgets(panelValues.right, current.panels.right))
            data[previousTheme] = stored ?: ThemeCodec.encode(HyprPresets.LEGACY_DEFAULT)
            data[theme] = encodedTheme
            data[themeWallpaper] = useThemeWallpaper
            ShellPresentationCodec.write(data, presentation.copy(sidebarModules = SidebarModule.entries.filter { it.name in nextPanels.right.modules }.toSet()))
            data[favorites] = dock.toSet()
            data[favoriteOrder] = DockOrderCodec.write(dock)
            data[panels] = PanelsCodec.encode(nextPanels)
            data[quickSettingsKey] = QuickSettingsCodec.write(quick.validated())
        }
    }

    /** Swaps the current and previous theme documents. */
    suspend fun restorePreviousTheme() {
        write { data ->
            decode(data)
            val previous = data[previousTheme] ?: throw IOException("No previous theme")
            ThemeCodec.decode(previous)
            val current = data[theme]
            if (current != null) ThemeCodec.decode(current)
            data[theme] = previous
            data[previousTheme] = current ?: ThemeCodec.encode(HyprPresets.LEGACY_DEFAULT)
        }
    }

    suspend fun setPresentation(value: ShellPresentation) {
        write { data ->
            val current = decode(data)
            current.panelConfiguration?.let { configuration ->
                val old = configuration.right.modules
                val legacy = SidebarModule.entries.map { it.name }.toSet()
                val selected = value.sidebarModules.map { it.name }
                val ordered = old.filter { it !in legacy || it in selected } + selected.filter { it !in old }
                data[panels] = PanelsCodec.encode(configuration.copy(right = configuration.right.copy(modules = ordered)))
            }
            ShellPresentationCodec.write(data, value)
        }
    }

    suspend fun setPanel(side: PanelSide, value: PanelSettings, previous: PanelSettings? = null) {
        write { data ->
            val current = decode(data)
            // Retain widgets added after this UI draft was opened, including late configuration results.
            val added = if (previous == null) emptyList() else current.panels[side].widgets.filter { widget -> previous.widgets.none { it.appWidgetId == widget.appWidgetId } && value.widgets.none { it.appWidgetId == widget.appWidgetId } }
            val merged = value.copy(widgets = value.widgets + added, modules = value.modules + added.map { it.moduleId })
            val next = current.panels.with(side, merged.validated())
            data[panels] = PanelsCodec.encode(next)
            ShellPresentationCodec.write(data, current.presentation.copy(sidebarModules = SidebarModule.entries.filter { it.name in next.right.modules }.toSet()))
        }
    }
    suspend fun savePendingWidget(value: PendingPanelWidget) {
        write { data ->
            val current = decode(data)
            if (current.pendingWidget?.widget?.appWidgetId?.let { it != value.widget.appWidgetId } == true) throw IOException("Another widget is pending")
            data[pendingWidget] = PanelsCodec.encodePending(value)
            ShellPresentationCodec.write(data, current.presentation)
        }
    }
    suspend fun cancelPendingWidget(id: Int) {
        write { data -> if (decode(data).pendingWidget?.widget?.appWidgetId == id) data.remove(pendingWidget) }
    }
    suspend fun commitPendingWidget(id: Int) {
        write { data ->
            val current = decode(data)
            val pending = current.pendingWidget?.takeIf { it.widget.appWidgetId == id && it.stage == WidgetBindingStage.COMMIT } ?: return@write
            val panel = current.panels[pending.side]
            val existing = panel.widgets.find { it.appWidgetId == id }
            if (existing != null && existing != pending.widget) throw IOException("Conflicting widget identity")
            if (existing == null) {
                if (pending.widget.moduleId in panel.modules) throw IOException("Conflicting module identity")
                val next = panel.copy(modules = panel.modules + pending.widget.moduleId, widgets = panel.widgets + pending.widget).validated()
                data[panels] = PanelsCodec.encode(current.panels.with(pending.side, next))
            }
            data.remove(pendingWidget)
            ShellPresentationCodec.write(data, current.presentation)
        }
    }
    suspend fun reorderPanelModule(side: PanelSide, id: String, delta: Int) {
        write { data ->
            val current = decode(data)
            val panel = current.panels[side]
            val index = panel.modules.indexOf(id)
            if (index >= 0) {
                val order = panel.modules.toMutableList().apply { add((index + delta).coerceIn(0, lastIndex), removeAt(index)) }
                data[panels] = PanelsCodec.encode(current.panels.with(side, panel.copy(modules = order)))
                ShellPresentationCodec.write(data, current.presentation)
            }
        }
    }

    suspend fun setSidebarItem(item: WorkspaceItem.AppShortcut, pinned: Boolean) {
        require(dev.hyprdroid.launcher.model.validComponent(item.componentId))
        require(item.shortcutId == null || item.shortcutId.isNotBlank())
        updateSidebar { items -> when {
            !pinned -> items.filterNot { it.id == item.id }
            items.any { it.id == item.id } -> items
            else -> items + item
        } }
    }

    suspend fun removeSidebarItem(id: String) = updateSidebar { it.filterNot { item -> item.id == id } }
    suspend fun placeSidebarBefore(id: String, before: String?) = updateSidebar { placeItemBefore(it, id, before) }
    suspend fun reorderSidebar(id: String, delta: Int) = updateSidebar { items ->
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) items else items.toMutableList().apply {
            add((index.toLong() + delta).coerceIn(0, lastIndex.toLong()).toInt(), removeAt(index))
        }
    }
    private suspend fun updateSidebar(transform: (List<WorkspaceItem>) -> List<WorkspaceItem>) {
        write { data ->
            val current = decode(data)
            data[sidebar] = WorkspaceCodec.encodeItems(transform(current.sidebar))
            ShellPresentationCodec.write(data, current.presentation)
        }
    }

    suspend fun setFavorite(component: String, enabled: Boolean) {
        require(dev.hyprdroid.launcher.model.validComponent(component))
        write { preferences ->
            val current = decode(preferences)
            val apps = current.favorites
            if (enabled && component !in apps && apps.size >= MAX_DOCK_APPS) throw DockFullException()
            preferences[favorites] = if (enabled) apps + component else apps - component
            preferences[favoriteOrder] = DockOrderCodec.write(if (enabled && component !in apps) current.dockComponents + component else current.dockComponents.filter { enabled || it != component })
            ShellPresentationCodec.write(preferences, current.presentation)
        }
    }

    suspend fun placeFavoriteBefore(component: String, before: String?) {
        write { data ->
            val current = decode(data)
            if (component !in current.favorites || component == before) return@write
            // A relative move applies to current data: concurrent removals are never resurrected.
            val order = current.dockComponents.toMutableList().apply { remove(component) }
            val index = before?.let(order::indexOf)?.takeIf { it >= 0 } ?: order.size
            order.add(index, component)
            data[favoriteOrder] = DockOrderCodec.write(order)
        }
    }

    suspend fun setWallpaper(uri: String?) {
        write { preferences ->
            val current = decode(preferences) // Never overwrite a newer schema.
            if (uri == null) preferences.remove(wallpaper) else preferences[wallpaper] = uri
            preferences[themeWallpaper] = false
            ShellPresentationCodec.write(preferences, current.presentation)
        }
    }

    /** Shows the theme's own wallpaper; the stored image or GIF is kept for switching back. */
    suspend fun setThemeWallpaper(enabled: Boolean) {
        write { data -> decode(data); data[themeWallpaper] = enabled }
    }

    suspend fun removePackages(packages: Set<String>) {
        write { preferences ->
            val current = decode(preferences)
            preferences[favorites] = current.favorites.filterNot { it.substringBefore('/') in packages }.toSet()
            preferences[favoriteOrder] = DockOrderCodec.write(current.dockComponents.filterNot { it.substringBefore('/') in packages })
            preferences[sidebar] = WorkspaceCodec.encodeItems(current.sidebar.filterNot {
                it is WorkspaceItem.AppShortcut && it.componentId.substringBefore('/') in packages
            })
            ShellPresentationCodec.write(preferences, current.presentation)
        }
    }

    /**
     * DataStore runs the transform in the caller's coroutine context, so JSON decoding and encoding
     * must not inherit the main thread. Ordering is unchanged: DataStore serializes updateData.
     */
    private suspend fun write(transform: suspend (MutablePreferences) -> Unit): Preferences =
        withContext(Dispatchers.Default) { store.edit(transform) }

    private fun decode(preferences: Preferences): ShellSettings {
        if ((preferences[version] ?: 1) !in 1..3) throw IOException("Unsupported shell schema")
        return ShellSettings(
            favorites = preferences[favorites].orEmpty().toSet(),
            wallpaperUri = preferences[wallpaper],
            sidebar = try { WorkspaceCodec.decodeItems(preferences[sidebar] ?: "[]") }
                catch (error: JSONException) { throw IOException("Invalid sidebar records", error) },
            presentation = ShellPresentationCodec.read(preferences),
            overlay = OverlaySettings(preferences[overlayEnabled] ?: false, preferences[overlayPosition] ?: 50,
                preferences[overlayHeight] ?: 160, preferences[overlayInset] ?: 0).validated(),
            panelConfiguration = preferences[panels]?.let(PanelsCodec::decode),
            pendingWidget = preferences[pendingWidget]?.let(PanelsCodec::decodePending),
            favoriteOrder = DockOrderCodec.read(preferences[favoriteOrder]),
            theme = readTheme(preferences),
            themeWallpaper = preferences[themeWallpaper] ?: false,
        )
    }

    private fun readTheme(preferences: Preferences): ThemeSetting {
        val hasPrevious = preferences[previousTheme] != null
        val raw = preferences[theme] ?: return ThemeSetting(hasPrevious = hasPrevious)
        return try { ThemeSetting(ThemeCodec.decode(raw), readable = true, hasPrevious = hasPrevious) }
        catch (_: IOException) { ThemeSetting(HyprPresets.LEGACY_DEFAULT, readable = false, hasPrevious = false) }
    }
}
