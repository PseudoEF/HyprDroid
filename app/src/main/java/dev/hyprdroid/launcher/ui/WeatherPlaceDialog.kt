package dev.hyprdroid.launcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.R
import dev.hyprdroid.launcher.ui.theme.Hypr
import dev.hyprdroid.launcher.weather.OpenMeteo
import dev.hyprdroid.launcher.weather.WeatherPlace
import dev.hyprdroid.launcher.weather.WeatherStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → Weather: find a place on Open-Meteo, save it for weather modules, or remove it. */
@Composable
internal fun WeatherPlaceDialog(onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val saved by remember(context) { WeatherStore.place(context) }.collectAsState()
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<WeatherPlace?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun search() {
        if (query.isBlank() || busy) return
        busy = true
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { OpenMeteo.search(query, HyprStrings.language()) } }
            busy = false
            found = result.getOrNull()
            status = when {
                result.isFailure -> tr(R.string.ui_weather_no_connection)
                found == null -> tr(R.string.ui_weather_not_found)
                else -> null
            }
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.testTag("weather-place"),
        title = { Text(tr(R.string.ui_weather)) },
        text = {
            Column {
                Text(saved?.let { tr(R.string.ui_fmt_weather_current, it.name) } ?: tr(R.string.ui_weather_not_set),
                    style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(query, { query = it.take(64) }, singleLine = true,
                    label = { Text(tr(R.string.ui_weather_city)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("weather-query"))
                TextButton(onClick = ::search, enabled = !busy && query.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("weather-search")) { Text(tr(R.string.ui_weather_search)) }
                found?.let { Text(it.name, style = MaterialTheme.typography.titleMedium, color = Hypr.colors.accent) }
                status?.let { Text(it, color = Hypr.colors.error) }
                Text(tr(R.string.ui_weather_privacy), style = MaterialTheme.typography.bodySmall, color = Hypr.colors.textMuted,
                    modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { WeatherStore.setPlace(context, found); onClose() }, enabled = found != null,
                modifier = Modifier.testTag("weather-save")) { Text(tr(R.string.ui_save)) }
        },
        dismissButton = {
            if (saved != null) TextButton(onClick = { WeatherStore.setPlace(context, null); onClose() }) { Text(tr(R.string.ui_weather_remove)) }
            else TextButton(onClick = onClose) { Text(tr(R.string.ui_cancel)) }
        },
    )
}
