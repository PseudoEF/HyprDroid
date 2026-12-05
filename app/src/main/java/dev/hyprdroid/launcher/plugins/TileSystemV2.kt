package dev.hyprdroid.launcher.plugins

internal data class TileClockV2(val date: String, val time24: String, val time12: String)

internal data class TileSystemSnapshotV2(
    val clock: TileClockV2?,
    val batteryLevel: Int?,
    val charging: Boolean?,
    val device: TileDeviceV2? = null,
    /** HyprDroid's interface language (`en`, `ru`), so modules can match it; part of `ui.tile`. */
    val language: String? = null,
)

/** Read-only device summary for `system.device` (owner approval 2026-12-04): no identifiers, no lists. */
internal data class TileDeviceV2(val model: String, val android: String, val sdk: Int, val uptimeSeconds: Long)

internal data class TileBatteryV2(val level: Int?, val charging: Boolean?)

/** A bounded snapshot builder. Unauthorized data providers are never called. */
internal fun tileSystemV2(
    permissions: Set<String>,
    readTime: () -> TileClockV2,
    readBattery: () -> TileBatteryV2,
    readDevice: () -> TileDeviceV2 = { error("system.device was not requested") },
    readLanguage: () -> String = { "en" },
): TileSystemSnapshotV2 {
    val clock = if ("system.time" in permissions) readTime().takeIf {
        listOf(it.date, it.time24, it.time12).all { text -> text.isPluginText(32) }
    } else null
    val battery = if ("system.battery" in permissions) readBattery() else null
    val device = if ("system.device" in permissions) readDevice().takeIf {
        it.model.isPluginText(64) && it.android.isPluginText(16) && it.sdk in 1..999 && it.uptimeSeconds in 0..3_153_600_000L
    } else null
    val language = if ("ui.tile" in permissions) readLanguage().takeIf { TILE_LANGUAGE.matches(it) } else null
    return TileSystemSnapshotV2(clock, battery?.level?.takeIf { it in 0..100 }, battery?.charging, device, language)
}

/** Primary language subtag only: no region or script, so it says little about the device. */
internal val TILE_LANGUAGE = Regex("[a-z]{2,3}")
