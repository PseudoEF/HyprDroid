package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import androidx.compose.runtime.staticCompositionLocalOf
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ModuleSummary(val id: String, val title: String)

internal sealed interface CommandResult {
    data class Output(val text: String, val failed: Boolean = false) : CommandResult
    object Clear : CommandResult
    data class Stream(val events: List<CommandEvent>) : CommandResult
    /** Run an installed module inside this terminal tile, like a full-screen program in a Linux shell. */
    data class RunModule(val id: String) : CommandResult
}

internal sealed interface CommandEvent {
    data class Line(val text: String) : CommandEvent
    data class Progress(val text: String, val cursorOffset: Int = text.length) : CommandEvent
    data class Pause(val millis: Long) : CommandEvent
    data class Operation(val run: suspend () -> CommandOperationResult) : CommandEvent
}

internal data class CommandOperationResult(val lines: List<String>, val failed: Boolean = false)

internal val LocalTerminalExtension = staticCompositionLocalOf<((List<String>) -> CommandResult?)?> { null }

/** Routes built-in commands. Streaming operations run separately from command parsing. */
internal class CommandProcessor(
    private val modules: () -> List<ModuleSummary> = { emptyList() },
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
    /** Developer extra; null in public builds, where `droidfetch` is an unknown command. */
    private val droidfetch: (() -> String)? = null,
    private val packageCommands: PackageCommands? = null,
    private val luaPluginCommands: LuaPluginCommands? = null,
    private val history: TerminalHistory? = null,
    private val tileCommands: TileCommands? = null,
    private val extension: ((List<String>) -> CommandResult?)? = null,
    /** The simulated `demo install` stream exists for tests and local builds, never in distributed APKs. */
    private val allowDemo: Boolean = !dev.hyprdroid.launcher.BuildConfig.DISTRIBUTION,
    /** Installed package tiles; typing one's id (`todo-tile`) or short name (`todo`) opens it in a new tile. */
    private val installedTiles: () -> Set<String> = { emptySet() },
    /** Prints an installed package tile as text (public builds: `droidfetch` from droidfetch-tile). */
    private val printTile: (suspend (String) -> List<String>)? = null,
    /** `crashlog` shows the last crash kept on this device; `crashlog clear` deletes it. */
    private val crashLog: (Boolean) -> String? = { null },
) {
    private val whitespace = Regex("\\s+")
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", Locale.getDefault())

    fun execute(raw: String): CommandResult {
        val command = raw.trim().lowercase(Locale.ROOT)
        if (command.isEmpty()) return CommandResult.Output("")
        val first = command.takeWhile { !it.isWhitespace() }
        if (first == "hypr" && (packageCommands != null || extension != null)) {
            val args = command.split(whitespace).drop(1)
            extension?.invoke(args)?.let { return it }
            if (args.firstOrNull() == "tile") {
                return tileCommands?.execute(args.drop(1))
                    ?: CommandResult.Output(tr(R.string.msg_tile_commands_are_available_inside_a_wor), failed = true)
            }
            if (packageCommands != null) return packageCommands.execute(args)
        }
        if (first == "lua" && luaPluginCommands != null) {
            return luaPluginCommands.execute(command.split(whitespace).drop(1))
        }
        if (first == "history" && history != null) {
            val args = command.split(whitespace)
            if (args != listOf("history") && args != listOf("history", "clear")) {
                return CommandResult.Output(tr(R.string.msg_usage_history_clear), failed = true)
            }
            return CommandResult.Stream(listOf(CommandEvent.Operation {
                try {
                    if (args.size == 2) {
                        history.clear()
                        CommandOperationResult(listOf(tr(R.string.msg_history_cleared)))
                    } else {
                        val entries = history.entries()
                        CommandOperationResult(entries.ifEmpty { listOf(tr(R.string.msg_history_is_empty)) })
                    }
                } catch (_: java.io.IOException) {
                    CommandOperationResult(listOf(tr(R.string.msg_command_history_access_error)), failed = true)
                }
            }))
        }
        return when (command) {
            "help" -> CommandResult.Output(
                listOf(
                    tr(R.string.msg_available_commands),
                    tr(R.string.msg_help_this_help),
                    tr(R.string.msg_clear_clear_the_log),
                    tr(R.string.msg_history_clear_show_or_clear_command_hist),
                    tr(R.string.msg_modules_list_modules),
                    tr(R.string.msg_date_current_date_and_time),
                ).let { if (droidfetch != null || printTile != null) it + tr(R.string.msg_droidfetch_ascii_device_info) else it }
                    .let { if (allowDemo) it + tr(R.string.msg_demo_install_simulated_streaming_install) else it }
                    .plus(tr(R.string.msg_hypr_help_package_manager))
                    .let { if (tileCommands != null) it + tr(R.string.msg_help_open_module_tile) else it }
                    .let { if (luaPluginCommands != null) it + tr(R.string.msg_lua_help_built_in_lua_modules) else it }
                    .joinToString("\n"),
            )
            "droidfetch" -> droidfetch?.let { CommandResult.Output(it()) } ?: packageDroidFetch() ?: unknown(raw)
            "clear" -> CommandResult.Clear
            "modules" -> {
                val items = modules()
                CommandResult.Output(
                    if (items.isEmpty()) tr(R.string.msg_no_registered_modules)
                    else items.joinToString("\n") { "${it.id} — ${it.title}" },
                )
            }
            "date" -> CommandResult.Output(now().format(dateFormat))
            "crashlog" -> CommandResult.Output(crashLog(false) ?: tr(R.string.msg_no_crash_recorded))
            "crashlog clear" -> { crashLog(true); CommandResult.Output(tr(R.string.msg_crash_log_cleared)) }
            "demo install" -> if (allowDemo) CommandResult.Stream(demoInstallEvents()) else unknown(raw)
            "demo" -> if (!allowDemo) unknown(raw) else CommandResult.Output(
                tr(R.string.msg_usage_demo_install_simulated_streaming_i),
            )
            else -> openInstalledTile(command) ?: unknown(raw)
        }
    }

    /** Public builds: `droidfetch` prints the installed droidfetch-tile package into this terminal. */
    private fun packageDroidFetch(): CommandResult? {
        val print = printTile ?: return null
        if (DROIDFETCH_TILE !in installedTiles()) {
            return CommandResult.Output(tr(R.string.msg_droidfetch_install_hint), failed = true)
        }
        return CommandResult.Stream(listOf(CommandEvent.Operation {
            try {
                CommandOperationResult(print(DROIDFETCH_TILE))
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                CommandOperationResult(listOf(error.message ?: tr(R.string.msg_could_not_verify_the_installed_package)), failed = true)
            }
        }))
    }

    /**
     * Linux-style launch of installed modules: `todo` (or `todo-tile`) runs the module in this terminal
     * tile until the user returns; `todo &` opens it in a new tile, like `hypr tile add todo-tile`.
     */
    private fun openInstalledTile(command: String): CommandResult? {
        val tiles = tileCommands ?: return null
        val background = command.endsWith("&")
        val name = command.removeSuffix("&").trim()
        if (name.isEmpty() || name.any { it.isWhitespace() }) return null
        val installed = installedTiles()
        val id = name.takeIf { it in installed } ?: "$name-tile".takeIf { it in installed } ?: return null
        return if (background) tiles.execute(listOf("add", id)) else CommandResult.RunModule(id)
    }

    private fun unknown(raw: String) = CommandResult.Output(
        tr(R.string.msg_unknown_command_nthis_is_not_a_shell_typ, raw.trim()),
        failed = true,
    )

    /**
     * Deterministic demo install script. Every pause stays between 60 and 220 ms and the whole
     * script runs for roughly 2.7 s; progress is always emitted on a single line via [CommandEvent.Progress].
     */
    private fun demoInstallEvents(): List<CommandEvent> = listOf(
        CommandEvent.Line(tr(R.string.msg_demo_simulated_install_of_the_weather_mo)),
        CommandEvent.Pause(160),
        CommandEvent.Line(tr(R.string.msg_preparing_the_environment)),
        CommandEvent.Pause(140),
        CommandEvent.Line(tr(R.string.msg_resolving_dependencies)),
        CommandEvent.Pause(120),
        CommandEvent.Line(tr(R.string.msg_core_1_4_0_already_installed)),
        CommandEvent.Pause(90),
        CommandEvent.Line(tr(R.string.msg_ui_kit_2_1_0_will_be_added)),
        CommandEvent.Pause(90),
        CommandEvent.Line(tr(R.string.msg_downloading_weather_1_2_0_2_4_mb)),
        CommandEvent.Pause(100),
        demoProgress(tr(R.string.msg_download), 0),
        CommandEvent.Pause(160),
        demoProgress(tr(R.string.msg_download), 20),
        CommandEvent.Pause(160),
        demoProgress(tr(R.string.msg_download), 40),
        CommandEvent.Pause(160),
        demoProgress(tr(R.string.msg_download), 60),
        CommandEvent.Pause(160),
        demoProgress(tr(R.string.msg_download), 80),
        CommandEvent.Pause(160),
        demoProgress(tr(R.string.msg_download), 100),
        CommandEvent.Pause(140),
        CommandEvent.Line(tr(R.string.msg_sha_256_checksum_matches)),
        CommandEvent.Pause(180),
        CommandEvent.Line(tr(R.string.msg_unpacking_and_checking_files)),
        CommandEvent.Pause(90),
        demoProgress(tr(R.string.msg_files), 30),
        CommandEvent.Pause(120),
        demoProgress(tr(R.string.msg_files), 60),
        CommandEvent.Pause(120),
        demoProgress(tr(R.string.msg_files), 90),
        CommandEvent.Pause(120),
        demoProgress(tr(R.string.msg_files), 100),
        CommandEvent.Pause(100),
        CommandEvent.Line(tr(R.string.msg_registering_the_weather_module)),
        CommandEvent.Pause(140),
        CommandEvent.Line(tr(R.string.msg_installed_weather_1_2_0_2_4_mb)),
        CommandEvent.Pause(80),
        CommandEvent.Line(tr(R.string.msg_done_the_module_is_available_in_the_modu)),
        CommandEvent.Pause(120),
    )

    private fun demoProgress(label: String, percent: Int): CommandEvent.Progress {
        val filled = percent / 10
        val bar = "#".repeat(filled) + "-".repeat(10 - filled)
        val text = "$label [$bar] ${percent.toString().padStart(3)}%"
        return CommandEvent.Progress(text, cursorOffset = label.length + 2 + filled)
    }
}

private const val DROIDFETCH_TILE = "droidfetch-tile"
