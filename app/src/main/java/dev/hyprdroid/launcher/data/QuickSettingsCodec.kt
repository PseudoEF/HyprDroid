package dev.hyprdroid.launcher.data

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.model.QuickSettingsConfig
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException

internal object QuickSettingsCodec {
    fun read(raw: String?): QuickSettingsConfig {
        if (raw == null) return QuickSettingsConfig()
        try {
            require(raw.length <= 16384)
            val root = JSONObject(raw)
            require(root.getInt("version") == 1)
            val array = root.getJSONArray("topbar")
            return QuickSettingsConfig(List(array.length()) { array.getString(it) }).validated()
        } catch (error: Exception) { throw IOException(tr(R.string.msg_could_not_read_quick_settings_data_kept), error) }
    }
    fun write(value: QuickSettingsConfig): String = JSONObject().put("version", 1).put("topbar", JSONArray(value.validated().topbar)).toString()
}
