package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.plugins.BuiltInLuaPlugin
import dev.hyprdroid.launcher.plugins.PluginResult
import dev.hyprdroid.launcher.plugins.PluginWindow

internal class LuaPluginCommands(
    private val runPlugin: suspend (BuiltInLuaPlugin) -> PluginResult,
    private val showWindow: (PluginWindow?) -> Unit,
) {
    fun execute(args: List<String>): CommandResult {
        if (args.isEmpty() || args == listOf("help")) {
            return CommandResult.Output(tr(R.string.msg_lua_run_droidfetch_run_the_built_in_lua))
        }
        if (args.size != 2 || args[0] != "run") {
            return CommandResult.Output(tr(R.string.msg_usage_lua_help), failed = true)
        }
        val plugin = BuiltInLuaPlugin.find(args[1])
            ?: return CommandResult.Output(tr(R.string.msg_the_module_is_not_in_the_list_of_built_i), failed = true)
        return CommandResult.Stream(
            listOf(
                CommandEvent.Line(tr(R.string.msg_starting_the_built_in_lua_module)),
                CommandEvent.Operation {
                    when (val result = runPlugin(plugin)) {
                        is PluginResult.Failure -> CommandOperationResult(listOf(tr(R.string.msg_lua_error, result.message)), failed = true)
                        is PluginResult.Success -> {
                            showWindow(result.window)
                            CommandOperationResult(result.output)
                        }
                    }
                },
            ),
        )
    }
}
