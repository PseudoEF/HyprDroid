package dev.hyprdroid.launcher.model

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import androidx.annotation.StringRes

enum class QuickTile(@StringRes private val titleRes: Int, val glyph: String) {
    WIFI(R.string.model_wifi, "◉"), BLUETOOTH(R.string.model_bluetooth, "ᛒ"), TORCH(R.string.model_tile_torch, "☀"), DND(R.string.model_tile_dnd, "◒"),
    BRIGHTNESS(R.string.model_tile_brightness, "☼"), VOLUME(R.string.model_tile_volume, "♫"), ROTATION(R.string.model_tile_rotation, "↻"), SETTINGS(R.string.model_tile_settings, "⚙");
    val title: String get() = tr(titleRes)
    val moduleId: String get() = "QS_$name"
    companion object { fun fromModule(id: String) = entries.find { it.moduleId == id } }
}
/** Same module IDs as side panels; absent configuration enables the topbar collection only. */
data class QuickSettingsConfig(val topbar: List<String> = QuickTile.entries.map { it.moduleId }) {
    fun validated(): QuickSettingsConfig {
        require(topbar.size <= 64 && topbar.distinct().size == topbar.size && topbar.all { it.length in 1..100 })
        return this
    }
}
data class QuickTileState(val detail: String = "", val active: Boolean? = null, val value: Float? = null, val adjustable: Boolean = false)
