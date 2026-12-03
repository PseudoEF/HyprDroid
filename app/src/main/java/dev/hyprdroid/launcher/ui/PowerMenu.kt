package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.hyprdroid.launcher.power.PowerDialogService

@Composable
fun PowerMenu(onClose: () -> Unit) {
    val context = LocalContext.current
    val available by PowerDialogService.available.collectAsStateWithLifecycle()
    var failed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().testTag("power-menu")) {
        Box(Modifier.fillMaxSize().background(Hypr.colors.background.copy(alpha = .6f)).clickable(onClick = onClose))
        ShellSurface(Modifier.align(Alignment.Center).safeDrawingPadding().padding(20.dp).widthIn(max = 440.dp).fillMaxWidth()) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr(R.string.ui_power), style = MaterialTheme.typography.headlineSmall)
                Text(tr(R.string.ui_power_off_and_restart_are_only_available))
                if (!available) Text(tr(R.string.ui_to_open_it_from_here_turn_on_the_optiona))
                if (failed) Text(tr(R.string.ui_android_did_not_open_the_menu_use_the_ph))
                Button(onClick = { if (PowerDialogService.showPowerDialog()) onClose() else failed = true }, enabled = available,
                    modifier = Modifier.fillMaxWidth().testTag("power-system-action")) { Text(tr(R.string.ui_system_power_menu)) }
                if (!available) TextButton(onClick = { if (openSystemSettings(context, Settings.ACTION_ACCESSIBILITY_SETTINGS)) onClose() }) { Text(tr(R.string.ui_set_up_access)) }
                else TextButton(onClick = { PowerDialogService.disable() }) { Text(tr(R.string.ui_turn_off_access)) }
                TextButton(onClick = onClose) { Text(tr(R.string.ui_close)) }
            }
        }
    }
}
