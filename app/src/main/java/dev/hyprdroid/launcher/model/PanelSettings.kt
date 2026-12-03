package dev.hyprdroid.launcher.model

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import androidx.annotation.StringRes

enum class PanelSide { LEFT, RIGHT }
enum class PanelScope(@StringRes private val titleRes: Int, val home: Boolean, val apps: Boolean) {
    HOME(R.string.model_scope_home, true, false), APPS(R.string.model_scope_apps, false, true), EVERYWHERE(R.string.model_scope_everywhere, true, true);
    val title: String get() = tr(titleRes)
}
enum class MarkerVisibility(@StringRes private val titleRes: Int, val alpha: Int) {
    NORMAL(R.string.model_marker_normal, 255), TRANSLUCENT(R.string.model_marker_translucent, 160), HIDDEN(R.string.model_marker_hidden, 0);
    val title: String get() = tr(titleRes)
}
enum class PanelActivation(@StringRes private val titleRes: Int) { SWIPE_ONLY(R.string.model_swipe_only), TAP_SWIPE(R.string.model_tap_swipe);
    val title: String get() = tr(titleRes)
}
/** Known, locally rendered modules. Unknown IDs remain data and are never executed. */
enum class PanelModule(@StringRes private val titleRes: Int) {
    QUICK_LAUNCH(R.string.model_quick_launch), SYSTEM_STATUS(R.string.model_system_status), CLOCK(R.string.mod_clock), DATE(R.string.model_module_date), BATTERY(R.string.model_module_battery),
    QS_WIFI(R.string.model_wifi), QS_BLUETOOTH(R.string.model_bluetooth), QS_TORCH(R.string.model_tile_torch), QS_DND(R.string.model_tile_dnd),
    QS_BRIGHTNESS(R.string.model_tile_brightness), QS_VOLUME(R.string.model_tile_volume), QS_ROTATION(R.string.model_tile_rotation), QS_SETTINGS(R.string.model_tile_settings);
    val title: String get() = tr(titleRes)
    fun supports(side: PanelSide) = this != QUICK_LAUNCH || side == PanelSide.RIGHT
}
data class PanelSettings(
    val scope: PanelScope = PanelScope.HOME,
    val markerWidthDp: Int = 3, val touchWidthDp: Int = 24,
    val heightDp: Int = 160, val positionPercent: Int = 50, val insetDp: Int = 0,
    val visibility: MarkerVisibility = MarkerVisibility.TRANSLUCENT,
    val modules: List<String> = listOf("SYSTEM_STATUS", "QUICK_LAUNCH"),
    val widgets: List<PanelWidget> = emptyList(),
    val widthPercent: Int = 80,
    val activation: PanelActivation = PanelActivation.SWIPE_ONLY,
    val swipeThresholdDp: Int = 48,
) {
    fun validated(): PanelSettings {
        require(modules.size <= 64 && modules.distinct().size == modules.size && modules.all { it.isNotBlank() && it.length <= 100 })
        require(widgets.size <= 32 && widgets.map { it.appWidgetId }.distinct().size == widgets.size)
        require(widgets.all { it.moduleId in modules })
        return copy(swipeThresholdDp = swipeThresholdDp.coerceIn(24, 96), widthPercent = widthPercent.coerceIn(50, 100), markerWidthDp = markerWidthDp.coerceIn(1, 12), touchWidthDp = touchWidthDp.coerceIn(12, 64),
            heightDp = heightDp.coerceIn(80, 200), positionPercent = positionPercent.coerceIn(10, 90), insetDp = insetDp.coerceIn(0, 64), widgets = widgets.map { it.validated() })
    }
}
data class PanelsSettings(val left: PanelSettings = PanelSettings(modules = listOf("CLOCK", "DATE", "BATTERY")),
    val right: PanelSettings = PanelSettings()) {
    operator fun get(side: PanelSide) = if (side == PanelSide.LEFT) left else right
    fun with(side: PanelSide, value: PanelSettings) = if (side == PanelSide.LEFT) copy(left = value) else copy(right = value)
}
