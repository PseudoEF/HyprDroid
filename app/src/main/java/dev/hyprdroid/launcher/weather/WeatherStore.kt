package dev.hyprdroid.launcher.weather

import android.content.Context
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class WeatherNow(val place: String, val temperature: Double, val code: Int, val updated: String)

/**
 * The weather place chosen in Settings and the last observation. Stays on the device (no backup, not in
 * dotfiles). The network is used only while a weather tile asks and the cache is older than 30 minutes.
 */
internal object WeatherStore {
    private const val MAX_AGE_MS = 30 * 60 * 1000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshing = Mutex()
    private val placeState = MutableStateFlow<WeatherPlace?>(null)
    @Volatile private var loaded = false

    fun place(context: Context): StateFlow<WeatherPlace?> {
        load(context)
        return placeState.asStateFlow()
    }

    fun setPlace(context: Context, place: WeatherPlace?) {
        load(context)
        prefs(context).edit().apply {
            clear()
            if (place != null) {
                putString("name", place.name)
                putString("lat", place.latitude.toString())
                putString("lon", place.longitude.toString())
            }
        }.apply()
        placeState.value = place
    }

    /** Cached weather for the chosen place; starts a background refresh when stale. */
    fun snapshot(context: Context): WeatherNow? {
        load(context)
        val place = placeState.value ?: return null
        val prefs = prefs(context)
        // First observation for a newly chosen place: fetch now (the caller is off the main thread, and
        // OpenMeteo times out after 5 s) instead of showing "choose a place" until the next timer tick.
        if (!prefs.contains("temp")) fetch(context.applicationContext, place)
        val age = System.currentTimeMillis() - prefs.getLong("fetched", 0)
        if (age !in 0..MAX_AGE_MS) refresh(context.applicationContext, place)
        if (!prefs.contains("temp")) return null
        return WeatherNow(place.name, prefs.getFloat("temp", 0f).toDouble(), prefs.getInt("code", 0), prefs.getString("updated", "").orEmpty())
    }

    private fun refresh(app: Context, place: WeatherPlace) {
        if (refreshing.isLocked) return
        scope.launch { refreshing.withLock { store(app, place) } }
    }

    private fun fetch(app: Context, place: WeatherPlace) {
        if (!refreshing.tryLock()) return
        try { store(app, place) } finally { refreshing.unlock() }
    }

    private fun store(app: Context, place: WeatherPlace) {
        val (temperature, code) = runCatching { OpenMeteo.current(place) }.getOrNull() ?: return
        if (placeState.value != place) return
        prefs(app).edit()
            .putFloat("temp", temperature.toFloat()).putInt("code", code)
            .putString("updated", LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
            .putLong("fetched", System.currentTimeMillis()).commit()
    }

    private fun load(context: Context) {
        if (loaded) return
        val prefs = prefs(context)
        val name = prefs.getString("name", null)
        val lat = prefs.getString("lat", null)?.toDoubleOrNull()
        val lon = prefs.getString("lon", null)?.toDoubleOrNull()
        placeState.value = if (name != null && lat != null && lon != null) WeatherPlace(name, lat, lon) else null
        loaded = true
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("weather", Context.MODE_PRIVATE)
}
