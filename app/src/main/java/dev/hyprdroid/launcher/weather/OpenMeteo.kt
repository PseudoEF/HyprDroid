package dev.hyprdroid.launcher.weather

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

internal data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double)

/**
 * The only network endpoints weather uses (owner decision 2026-12-05): Open-Meteo, no account or key.
 * HTTPS to two fixed hosts, no redirects, no cookies, bounded bodies. Forecast requests carry only the
 * place's coordinates rounded to two decimals (about a kilometre). Modules never reach the network.
 */
internal object OpenMeteo {
    private const val FORECAST_HOST = "api.open-meteo.com"
    private const val GEOCODING_HOST = "geocoding-api.open-meteo.com"
    private const val BODY_LIMIT = 64 * 1024

    /** First match for [name], with the name and country in [language] when Open-Meteo has them. */
    fun search(name: String, language: String): WeatherPlace? {
        val query = "name=" + URLEncoder.encode(name.trim().take(64), "UTF-8") + "&count=1&format=json&language=" + language
        val results = get(GEOCODING_HOST, "/v1/search", query).optJSONArray("results") ?: return null
        val first = results.optJSONObject(0) ?: return null
        val label = listOfNotNull(first.optString("name").takeIf { it.isNotBlank() }, first.optString("country").takeIf { it.isNotBlank() })
            .joinToString(", ").take(64)
        val latitude = first.getDouble("latitude")
        val longitude = first.getDouble("longitude")
        require(label.isNotBlank() && latitude in -90.0..90.0 && longitude in -180.0..180.0)
        return WeatherPlace(label, latitude, longitude)
    }

    /** Current temperature (°C) and WMO weather code. */
    fun current(place: WeatherPlace): Pair<Double, Int> {
        val query = "latitude=" + coordinate(place.latitude) + "&longitude=" + coordinate(place.longitude) +
            "&current=temperature_2m,weather_code&timezone=auto"
        val current = get(FORECAST_HOST, "/v1/forecast", query).getJSONObject("current")
        val temperature = current.getDouble("temperature_2m")
        val code = current.getInt("weather_code")
        require(temperature in -100.0..100.0 && code in 0..99)
        return temperature to code
    }

    private fun coordinate(value: Double) = String.format(Locale.ROOT, "%.2f", value)

    private fun get(host: String, path: String, query: String): JSONObject {
        // Fixed hosts and paths; the query is built here from encoded or numeric values only.
        val connection = URI("https://$host$path?$query").toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) throw IOException("Weather service answered ${connection.responseCode}")
            val bytes = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > BODY_LIMIT) throw IOException("Weather response is too large")
                }
                out.toByteArray()
            }
            return JSONObject(bytes.decodeToString())
        } finally {
            connection.disconnect()
        }
    }
}
