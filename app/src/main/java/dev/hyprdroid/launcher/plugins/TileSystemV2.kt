package dev.hyprdroid.launcher.plugins

/** [utcOffsetMinutes]: the device zone's current offset, so a module can show other zones (world clock). */
internal data class TileClockV2(val date: String, val time24: String, val time12: String, val utcOffsetMinutes: Int? = null)

internal data class TileSystemSnapshotV2(
    val clock: TileClockV2?,
    val batteryLevel: Int?,
    val charging: Boolean?,
    val device: TileDeviceV2? = null,
    /** HyprDroid's interface language (`en`, `ru`), so modules can match it; part of `ui.tile`. */
    val language: String? = null,
    /** `system.weather`: cached Open-Meteo observation for the place chosen in Settings. */
    val weather: TileWeatherV2? = null,
    /** `system.media`: the active media session, when the user granted notification access. */
    val media: TileMediaV2? = null,
)

internal data class TileMediaV2(val title: String, val artist: String, val playing: Boolean)

internal data class TileWeatherV2(val place: String, val temperature: Double, val code: Int, val updated: String)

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
    readWeather: () -> TileWeatherV2? = { null },
    readMedia: () -> TileMediaV2? = { null },
): TileSystemSnapshotV2 {
    val clock = if ("system.time" in permissions) readTime().takeIf {
        listOf(it.date, it.time24, it.time12).all { text -> text.isPluginText(32) }
    } else null
    val battery = if ("system.battery" in permissions) readBattery() else null
    val device = if ("system.device" in permissions) readDevice().takeIf {
        it.model.isPluginText(64) && it.android.isPluginText(16) && it.sdk in 1..999 && it.uptimeSeconds in 0..3_153_600_000L
    } else null
    val language = if ("ui.tile" in permissions) readLanguage().takeIf { TILE_LANGUAGE.matches(it) } else null
    val weather = if ("system.weather" in permissions) readWeather()?.takeIf {
        it.place.isPluginText(64) && it.temperature in -100.0..100.0 && it.code in 0..99 && it.updated.isPluginText(8)
    } else null
    val media = if ("system.media" in permissions) readMedia()?.takeIf {
        it.title.isNotBlank() && it.title.isPluginText(128) && it.artist.isPluginText(128)
    } else null
    return TileSystemSnapshotV2(clock, battery?.level?.takeIf { it in 0..100 }, battery?.charging, device, language, weather, media)
}

/** Primary language subtag only: no region or script, so it says little about the device. */
internal val TILE_LANGUAGE = Regex("[a-z]{2,3}")
