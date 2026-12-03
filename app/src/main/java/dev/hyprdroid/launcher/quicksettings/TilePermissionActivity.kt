package dev.hyprdroid.launcher.quicksettings

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.ui.ShellTheme
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Explicit user entry works from both Home and overlay without an ActivityResult owner in the service. */
class TilePermissionActivity : ComponentActivity() {
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dev.hyprdroid.launcher.ui.HyprStrings.init(this)
        val bluetooth = intent.getBooleanExtra("bluetooth", false)
        if (bluetooth && Build.VERSION.SDK_INT < 31) { finish(); return }
        val theme = ShellRepository(this).settings.map { it.theme.tokens }.catch { emit(HyprPresets.LEGACY_DEFAULT) }
        setContent {
            val tokens by theme.collectAsState(initial = null)
            ShellTheme(tokens ?: return@setContent) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
                    Text(if (bluetooth) tr(R.string.ui_bluetooth_state) else tr(R.string.ui_flashlight_access), style = MaterialTheme.typography.titleLarge)
                    Text(if (bluetooth) tr(R.string.ui_the_nearby_devices_permission_is_only_ne)
                        else tr(R.string.ui_android_requires_the_camera_permission_t))
                    Button(onClick = { request.launch(if (bluetooth) Manifest.permission.BLUETOOTH_CONNECT else Manifest.permission.CAMERA) }) { Text(tr(R.string.ui_continue)) }
                    TextButton(onClick = { finish() }) { Text(tr(R.string.ui_cancel)) }
                }
            }
            }
        }
    }
}
