package dev.hyprdroid.launcher.plugins

import android.content.Context
import dev.hyprdroid.launcher.R
import dev.hyprdroid.launcher.ui.tr

/**
 * Public builds carry no LuaJ and no trusted Lua sample runtime; the commands and tiles that use it
 * exist only in developer and experimental builds (BUILTIN_EXTRAS), so this is never reached there.
 */
internal object AndroidLuaPlugins {
    suspend fun run(context: Context, plugin: BuiltInLuaPlugin, tile: TileRequest? = null): PluginResult =
        PluginResult.Failure(tr(R.string.msg_the_isolated_lua_process_did_not_respond))
}
