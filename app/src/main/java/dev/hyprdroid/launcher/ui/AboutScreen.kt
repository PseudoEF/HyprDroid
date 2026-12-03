package dev.hyprdroid.launcher.ui

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.data.readBuildIdentity

@Composable
fun AboutScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val info = remember(context) { readBuildIdentity(context) }
    Surface(color = Hypr.colors.background, contentColor = Hypr.colors.text, modifier = Modifier.fillMaxSize().blockHomeBehind().testTag("about-screen")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().sidebarClosingGesture(onClose = onClose), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.ui_about), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, tr(R.string.ui_close_app_info)) }
            }
            Text("HyprDroid", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 20.dp))
            SelectionContainer {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    BuildValue(tr(R.string.ui_version_versionname), info.versionName, "about-version-name")
                    BuildValue(tr(R.string.ui_build_code_versioncode), info.versionCode.toString(), "about-version-code")
                    BuildValue(tr(R.string.ui_application_id), info.applicationId, "about-application-id")
                    BuildValue(tr(R.string.ui_commit), info.commit, "about-commit")
                    BuildValue(tr(R.string.ui_build), if (info.distribution) "CI · ${info.runId}" else tr(R.string.ui_fmt_local_build, info.runId), "about-channel")
                    BuildValue(tr(R.string.ui_signing_certificate_sha_256), info.certificateSha256, "about-certificate")
                }
            }
        }
    }
}

@Composable
private fun BuildValue(title: String, value: String, tag: String) {
    ShellSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = Hypr.colors.textMuted)
            Text(value, modifier = Modifier.padding(top = 6.dp).testTag(tag), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
