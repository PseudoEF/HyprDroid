package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import androidx.compose.runtime.staticCompositionLocalOf
import dev.hyprdroid.launcher.packages.allowsExternalTile
import dev.hyprdroid.launcher.packages.DROIDFETCH_SAMPLE_ID
import dev.hyprdroid.launcher.packages.PackageException
import dev.hyprdroid.launcher.workspaceengine.WindowId
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class TileCommandPort(
    val add: () -> WindowId?,
    val list: () -> List<WindowId>,
    val remove: (WindowId) -> Boolean,
    val addExternal: (String) -> WindowId? = { null },
    val externalTiles: () -> List<Pair<WindowId, String>> = { emptyList() },
    /** Switches a tile to another module (terminal `todo`, like exec in a shell). */
    val replace: (WindowId, String) -> Unit = { _, _ -> },
)

/**
 * Terminal tiles that handed themselves to a module (`todo`): their log waits here until the tile
 * returns to the terminal. In memory only; a restart starts a fresh terminal.
 */
internal object TerminalExec {
    val savedLogs = androidx.compose.runtime.mutableStateMapOf<WindowId, List<CommandLine>>()
}

internal val LocalTileCommandPort = staticCompositionLocalOf<TileCommandPort?> { null }

internal class TileCommands(
    private val port: TileCommandPort,
    /** The bundled DroidFetch Lua v1 sample tile is a developer extra. */
    private val allowSample: Boolean = true,
    private val authorizeExternal: (String) -> Unit = {},
    private val authorize: () -> Unit,
) {
    fun execute(args: List<String>): CommandResult {
        if (args == listOf("list")) {
            val lines = port.list().map { "${it.value} · $DROIDFETCH_SAMPLE_ID" } +
                port.externalTiles().map { (window, id) -> "${window.value} · $id" }
            return CommandResult.Output(lines.joinToString("\n").ifEmpty { tr(R.string.msg_this_workspace_has_no_lua_tiles) })
        }
        if (args.size != 2) return invalid()
        val id = args[1]
        return when (args[0]) {
            "add" -> {
                val external = allowsExternalTile(id)
                if ((id != DROIDFETCH_SAMPLE_ID || !allowSample) && !external) {
                    return CommandResult.Output(tr(R.string.msg_the_package_is_not_allowed_to_run_in_a_t), failed = true)
                }
                CommandResult.Stream(listOf(CommandEvent.Operation {
                    try {
                        withContext(Dispatchers.IO) { if (external) authorizeExternal(id) else authorize() }
                        val window = if (external) port.addExternal(id) else port.add()
                        if (window == null) failure(tr(R.string.msg_this_workspace_has_no_room_for_a_new_til))
                        else CommandOperationResult(listOf(tr(R.string.msg_created_tile, window.value, id)))
                    } catch (error: PackageException) {
                        failure(error.message ?: tr(R.string.msg_tile_access_denied))
                    } catch (_: IOException) {
                        failure(tr(R.string.msg_could_not_verify_the_installed_package))
                    }
                }))
            }
            "remove" -> {
                if (id.length in 1..80 && port.remove(WindowId(id))) {
                    CommandResult.Output(tr(R.string.msg_tile_removed, id))
                } else CommandResult.Output(tr(R.string.msg_lua_tile_is_not_in_this_workspace, id), failed = true)
            }
            else -> invalid()
        }
    }

    private fun failure(reason: String) = CommandOperationResult(listOf(reason), failed = true)
    private fun invalid() = CommandResult.Output(tr(R.string.msg_usage_hypr_tile_add_list_remove), failed = true)
}
