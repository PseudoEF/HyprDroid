package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.ui.text.input.ImeAction
import dev.hyprdroid.launcher.plugins.TileInteraction
import dev.hyprdroid.launcher.plugins.validTileInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.packages.AndroidPackages
import dev.hyprdroid.launcher.packages.DROIDFETCH_SAMPLE_ID
import dev.hyprdroid.launcher.packages.PackageException
import dev.hyprdroid.launcher.plugins.AndroidLuaPlugins
import dev.hyprdroid.launcher.plugins.BuiltInLuaPlugin
import dev.hyprdroid.launcher.plugins.PluginResult
import dev.hyprdroid.launcher.plugins.TileElement
import dev.hyprdroid.launcher.plugins.TileNode
import dev.hyprdroid.launcher.plugins.TilePluginSession
import dev.hyprdroid.launcher.plugins.TileScreen
import dev.hyprdroid.launcher.workspaceengine.WindowId
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object DroidFetchTileModule : TileModule {
    override val id = DROIDFETCH_SAMPLE_ID
    override val title = "DroidFetch · Lua"
    override val summary: String get() = tr(R.string.mod_device_and_battery_requires_the_installe)
    override val glyph = ModuleGlyph.SYSTEM

    private class State(id: WindowId) : ModuleState(id) {
        val session = TilePluginSession()
        override fun dispose() = session.stop()
    }

    override fun createState(windowId: WindowId): ModuleState = State(windowId)

    @Composable
    override fun Content(state: ModuleState, modifier: Modifier) {
        val session = (state as State).session
        val context = LocalContext.current.applicationContext
        val scope = rememberCoroutineScope()
        suspend fun update(event: String? = null) = session.update(event) { request ->
            try {
                withContext(Dispatchers.IO) { AndroidPackages.manager(context).requireDroidFetchTileSample() }
                AndroidLuaPlugins.run(context, BuiltInLuaPlugin.DROIDFETCH_TILE, request)
            } catch (error: PackageException) {
                PluginResult.Failure(error.message ?: tr(R.string.mod_droidfetch_access_denied))
            } catch (_: IOException) {
                PluginResult.Failure(tr(R.string.mod_could_not_verify_the_installed_droidfetc))
            }
        }
        LaunchedEffect(state) { update() }
        when (val screen = session.screen) {
            is TileScreen.Ready -> RenderTile(
                screen.root, modifier.clipToBounds().padding(6.dp), !session.busy,
            ) { event -> scope.launch { update(event) } }
            else -> Column(
                modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(6.dp),
            ) {
                when (screen) {
                    TileScreen.Loading -> Text(tr(R.string.mod_loading_droidfetch), color = Hypr.colors.textMuted)
                    TileScreen.Empty -> Text(tr(R.string.mod_the_module_has_no_output_yet), color = Hypr.colors.textMuted)
                    is TileScreen.Error -> Text(screen.reason, color = Hypr.colors.error)
                    is TileScreen.Ready -> Unit
                }
                if (screen != TileScreen.Loading) {
                    TextButton(enabled = !session.busy, onClick = { scope.launch { update() } }) {
                        Text(tr(R.string.mod_retry))
                    }
                }
            }
        }
    }
}

@Composable
internal fun RenderTile(node: TileNode, modifier: Modifier, enabled: Boolean, onEvent: (String) -> Unit) {
    RenderTileTree(node, modifier, enabled) { if (it is TileInteraction.Click) onEvent(it.id) }
}

@Composable
internal fun RenderTileTree(node: TileNode, modifier: Modifier, enabled: Boolean, onEvent: (TileInteraction) -> Unit) {
    when (node) {
        is TileNode.Text -> Text(
            node.text, modifier, color = Hypr.colors.text,
            style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis,
        )
        is TileNode.Button -> Button(onClick = { onEvent(TileInteraction.Click(node.id)) }, enabled = enabled, modifier = modifier) {
            Text(node.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        is TileNode.Progress -> LinearProgressIndicator(progress = { node.fraction }, modifier = modifier.fillMaxWidth())
        is TileNode.Spacer -> Spacer(modifier.height(node.size.dp))
        TileNode.Divider -> HorizontalDivider(modifier)
        is TileNode.Switch -> Switch(node.value, { onEvent(TileInteraction.Toggle(node.id, it)) }, modifier = modifier, enabled = enabled)
        is TileNode.TextInput -> TileTextInput(node, modifier, enabled, onEvent)
        TileNode.MediaArt -> dev.hyprdroid.launcher.media.MediaArtView(modifier)
        TileNode.MediaBars -> dev.hyprdroid.launcher.media.MediaBarsView(modifier)
        is TileNode.Icon -> Text(when (node.glyph.name) {
            "CLOCK" -> "◷"
            "BATTERY" -> "▰"
            "REFRESH" -> "↻"
            else -> "ⓘ"
        }, modifier, color = Hypr.colors.text)
        is TileNode.Group -> {
            val children: @Composable () -> Unit = {
                node.children.forEach { RenderTileTree(it, Modifier.fillMaxWidth(), enabled, onEvent) }
            }
            when (node.element) {
                TileElement.ROW -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    node.children.forEach { RenderTileTree(it, Modifier.weight(1f), enabled, onEvent) }
                }
                TileElement.CARD -> Card(modifier) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { children() }
                }
                TileElement.SCROLLABLE_COLUMN -> Column(
                    modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp),
                ) { children() }
                else -> Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) { children() }
            }
        }
    }
}

/** Pause in typing after which the module receives onChange. */
internal const val TILE_INPUT_SETTLE_MS = 350L

/**
 * Text input whose text lives in the field while the user types. Every module event runs a cold
 * worker and the tile refuses input while one runs, so sending each keystroke lost characters.
 * onChange is sent once typing pauses; Done sends onSubmit with the full current text and shows the
 * module's value again, so whatever the module renders next (for example a cleared field) wins.
 * A rendered value is adopted unless the user has typed past what was last sent.
 */
@Composable
private fun TileTextInput(node: TileNode.TextInput, modifier: Modifier, enabled: Boolean, onEvent: (TileInteraction) -> Unit) {
    var field by remember(node.id) { mutableStateOf(TextFieldValue(node.value, TextRange(node.value.length))) }
    var sent by remember(node.id) { mutableStateOf(node.value) }
    LaunchedEffect(node.value) {
        if (field.text == sent && node.value != field.text) field = TextFieldValue(node.value, TextRange(node.value.length))
        sent = node.value.takeIf { field.text == it } ?: sent
    }
    LaunchedEffect(field.text) {
        if (field.text == sent || field.text == node.value) return@LaunchedEffect
        delay(TILE_INPUT_SETTLE_MS)
        sent = field.text
        onEvent(TileInteraction.Change(node.id, field.text))
    }
    OutlinedTextField(
        value = field,
        onValueChange = { if (validTileInput(it.text)) field = it },
        modifier = modifier,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            onEvent(TileInteraction.Submit(node.id, field.text))
            sent = node.value
            field = TextFieldValue(node.value, TextRange(node.value.length))
        }),
    )
}
