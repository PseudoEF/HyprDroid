package dev.hyprdroid.launcher.plugins

import dev.hyprdroid.launcher.R
import dev.hyprdroid.launcher.ui.tr
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

/** LuaJ side of the v1 tile tree: developer and experimental builds only (trusted Lua sample runtime). */
internal object TileUiLua {
    fun fromLua(value: LuaValue): TileNode {
        val fields = mutableListOf<String>()
        fun walk(node: LuaValue, depth: Int) {
            require(depth <= TileUiCodec.MAX_DEPTH && fields.size < TileUiCodec.MAX_NODES * 3)
            val table = node.checktable()
            val type = TileUiCodec.element(luaString(table.rawget("type"), 24))
            require(type.minimumApi == 1)
            val allowed = when (type) {
                TileElement.TEXT, TileElement.PROGRESS -> setOf("type", "value")
                TileElement.BUTTON -> setOf("type", "id", "text")
                TileElement.SPACER -> setOf("type", "size")
                else -> setOf("type", "children")
            }
            require(table.keys().size <= allowed.size && table.keys().all {
                it.type() == LuaValue.TSTRING && it.tojstring() in allowed
            })
            fields += type.wire
            when (type) {
                TileElement.TEXT -> fields += luaString(table.rawget("value"), TileUiCodec.MAX_TEXT)
                TileElement.BUTTON -> {
                    fields += luaString(table.rawget("id"), 32)
                    fields += luaString(table.rawget("text"), TileUiCodec.MAX_TEXT)
                }
                TileElement.PROGRESS, TileElement.SPACER -> {
                    val value = table.rawget(if (type == TileElement.SPACER) "size" else "value")
                    require(value.type() == LuaValue.TNUMBER)
                    fields += value.tojstring()
                }
                else -> {
                    val children = table.rawget("children").checktable()
                    val count = children.rawlen()
                    require(count in 0..TileUiCodec.MAX_NODES && children.keys().size == count)
                    fields += count.toString()
                    for (index in 1..count) walk(children.rawget(index), depth + 1)
                }
            }
        }
        return try {
            walk(value, 1)
            TileUiCodec.decode(fields)
        } catch (_: IllegalArgumentException) {
            throw LuaError(tr(R.string.msg_invalid_tile_interface_description))
        }
    }

    fun luaString(value: LuaValue, limit: Int): String {
        require(value.type() == LuaValue.TSTRING && value.checkstring().m_length <= limit * 3)
        return value.tojstring().also { require(it.isPluginText(limit)) }
    }
}
