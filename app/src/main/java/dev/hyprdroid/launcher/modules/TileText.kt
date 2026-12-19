package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.plugins.TileElement
import dev.hyprdroid.launcher.plugins.TileNode

/**
 * Plain-text rendering of a package tile for the terminal. A row of two texts is a "key: value" field;
 * keys are padded to one column so the output reads like neofetch. Buttons and inputs are omitted.
 */
internal fun tileAsText(root: TileNode): List<String> {
    val lines = mutableListOf<Any>() // String or a key/value Pair
    fun walk(node: TileNode) {
        when (node) {
            is TileNode.Text -> lines += node.text
            is TileNode.Progress -> {
                val filled = (node.fraction.coerceIn(0f, 1f) * 20).toInt()
                lines += "[" + "#".repeat(filled) + "-".repeat(20 - filled) + "]"
            }
            TileNode.Divider -> lines += DIVIDER
            is TileNode.Switch -> lines += if (node.value) "[on]" else "[off]"
            is TileNode.Spacer, is TileNode.Button, is TileNode.TextInput, is TileNode.Icon, TileNode.MediaArt, TileNode.MediaBars -> Unit
            is TileNode.Group -> {
                val texts = node.children.filterIsInstance<TileNode.Text>()
                if (node.element == TileElement.ROW && texts.size == 2 && node.children.size == 2) {
                    lines += texts[0].text to texts[1].text
                } else if (node.element == TileElement.ROW && node.children.all { it is TileNode.Text || it is TileNode.Icon }) {
                    lines += texts.joinToString(" ") { it.text }
                } else node.children.forEach(::walk)
            }
        }
    }
    walk(root)
    val keyWidth = lines.filterIsInstance<Pair<String, String>>().maxOfOrNull { it.first.length } ?: 0
    val width = lines.maxOfOrNull { if (it is Pair<*, *>) keyWidth + 2 + it.second.toString().length else it.toString().length } ?: 0
    return lines.map { line ->
        when {
            line is Pair<*, *> -> "${line.first.toString().padEnd(keyWidth)}  ${line.second}"
            line == DIVIDER -> "-".repeat(width.coerceIn(8, 40))
            else -> line.toString()
        }
    }
}

private const val DIVIDER = "\u0000divider"
