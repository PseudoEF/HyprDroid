package dev.hyprdroid.launcher.plugins

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R


internal enum class TileElement(val wire: String, val minimumApi: Int = 1) {
    TEXT("text"), BUTTON("button"), COLUMN("column"), ROW("row"), PROGRESS("progress"),
    SPACER("spacer"), CARD("card"), SCROLLABLE_COLUMN("scrollableColumn"),
    DIVIDER("divider", 2), SWITCH("switch", 2), TEXT_INPUT("textInput", 2), LIST("list", 2), ICON("icon", 2),
    /** Drawn by Core from the active media session; allowed only with system.media. No payload. */
    MEDIA_ART("mediaArt", 2), MEDIA_BARS("mediaBars", 2),
}

internal sealed interface TileNode {
    data class Text(val text: String) : TileNode
    data class Button(val id: String, val text: String) : TileNode
    data class Progress(val fraction: Float) : TileNode
    data class Spacer(val size: Int) : TileNode
    data object Divider : TileNode
    data class Switch(val id: String, val value: Boolean) : TileNode
    data class TextInput(val id: String, val value: String) : TileNode
    data class Icon(val glyph: TileIcon) : TileNode
    /** Album art of the active media session; the module never receives the image. */
    data object MediaArt : TileNode
    /** Spectrum bars of the playing audio (cava-like), drawn by Core. */
    data object MediaBars : TileNode
    data class Group(val element: TileElement, val children: List<TileNode>) : TileNode
}

internal enum class TileIcon { CLOCK, BATTERY, REFRESH, INFO }

internal sealed interface TileInteraction {
    val id: String
    data class Click(override val id: String) : TileInteraction
    data class Toggle(override val id: String, val value: Boolean) : TileInteraction
    data class Change(override val id: String, val value: String) : TileInteraction
    data class Submit(override val id: String, val value: String) : TileInteraction
}

internal data class TileRequest(val event: String? = null, val state: String = "")
internal data class TileResult(val root: TileNode?, val state: String)
internal val tileEventId = Regex("[a-zA-Z][a-zA-Z0-9_-]{0,31}")
internal const val TILE_STATE_LIMIT = 512

/** A bounded preorder stream of scalar strings. The receiver independently decodes it. */
internal object TileUiCodec {
    internal const val MAX_NODES = 48
    internal const val MAX_DEPTH = 6
    internal const val MAX_TEXT = 256
    internal const val MAX_TOTAL_TEXT = 4096

    fun encode(root: TileNode, apiVersion: Int = 1): ArrayList<String> = arrayListOf<String>().also { fields ->
        fun walk(node: TileNode) {
            when (node) {
                is TileNode.Text -> fields.addAll(listOf("text", node.text))
                is TileNode.Button -> fields.addAll(listOf("button", node.id, node.text))
                is TileNode.Progress -> fields.addAll(listOf("progress", node.fraction.toString()))
                is TileNode.Spacer -> fields.addAll(listOf("spacer", node.size.toString()))
                TileNode.Divider -> fields += "divider"
                is TileNode.Switch -> fields.addAll(listOf("switch", node.id, node.value.toString()))
                is TileNode.TextInput -> fields.addAll(listOf("textInput", node.id, node.value))
                is TileNode.Icon -> fields.addAll(listOf("icon", node.glyph.name))
                TileNode.MediaArt -> fields += "mediaArt"
                TileNode.MediaBars -> fields += "mediaBars"
                is TileNode.Group -> {
                    fields.addAll(listOf(node.element.wire, node.children.size.toString()))
                    node.children.forEach(::walk)
                }
            }
        }
        walk(root)
        if (apiVersion == 2) decode(fields, apiVersion)
    }

    fun decode(fields: List<String>, apiVersion: Int = 1): TileNode {
        require(fields.size in 1..MAX_NODES * 3)
        var index = 0
        var nodes = 0
        var totalText = 0
        require(apiVersion in 1..2)
        val interactiveIds = hashSetOf<String>()
        fun take() = requireNotNull(fields.getOrNull(index++))
        fun text(): String = take().also {
            require(it.isPluginText(MAX_TEXT))
            totalText += it.length
            require(totalText <= MAX_TOTAL_TEXT)
        }
        fun id(): String = take().also { require(tileEventId.matches(it) && interactiveIds.add(it)) }
        fun read(depth: Int): TileNode {
            require(depth <= MAX_DEPTH && ++nodes <= MAX_NODES)
            return when (val type = element(take()).also { require(it.minimumApi <= apiVersion) }) {
                TileElement.TEXT -> TileNode.Text(text())
                TileElement.BUTTON -> {
                    TileNode.Button(id(), text().also { require(it.isNotBlank()) })
                }
                TileElement.PROGRESS -> TileNode.Progress(take().boundedNumber().also { require(it in 0f..1f) })
                TileElement.SPACER -> TileNode.Spacer(
                    take().boundedNumber().also { require(it in 0f..32f && it == it.toInt().toFloat()) }.toInt(),
                )
                TileElement.DIVIDER -> TileNode.Divider
                TileElement.SWITCH -> TileNode.Switch(id(), requireNotNull(take().toBooleanStrictOrNull()))
                TileElement.TEXT_INPUT -> TileNode.TextInput(id(), text().also { require(validTileInput(it)) })
                TileElement.ICON -> TileNode.Icon(TileIcon.valueOf(take()))
                TileElement.MEDIA_ART -> TileNode.MediaArt
                TileElement.MEDIA_BARS -> TileNode.MediaBars
                else -> {
                    val count = take()
                    require(count.length <= 2)
                    val size = requireNotNull(count.toIntOrNull())
                    require(size in 0..MAX_NODES - nodes)
                    require(type != TileElement.LIST || size <= 12)
                    // Compose scroll containers cannot be nested in this protocol.
                    require(type != TileElement.SCROLLABLE_COLUMN || depth == 1)
                    TileNode.Group(type, List(size) { read(depth + 1) })
                }
            }
        }
        return read(1).also { require(index == fields.size) }
    }

    private fun String.boundedNumber(): Float {
        require(length <= 24)
        return requireNotNull(toFloatOrNull()).also { require(it.isFinite()) }
    }

    internal fun element(name: String) = requireNotNull(TileElement.entries.firstOrNull { it.wire == name })

}

internal fun TileNode.usesMedia(): Boolean = when (this) {
    TileNode.MediaArt, TileNode.MediaBars -> true
    is TileNode.Group -> children.any { it.usesMedia() }
    else -> false
}

internal fun TileNode.containsButton(id: String): Boolean = when (this) {
    is TileNode.Button -> this.id == id
    is TileNode.Group -> children.any { it.containsButton(id) }
    else -> false
}

internal fun validTileInput(value: String): Boolean =
    value.encodeToByteArray().size <= 128 && value.none(Char::isISOControl)

internal fun TileNode.accepts(interaction: TileInteraction): Boolean = when (this) {
    is TileNode.Button -> interaction is TileInteraction.Click && interaction.id == id
    is TileNode.Switch -> interaction is TileInteraction.Toggle && interaction.id == id && interaction.value != value
    is TileNode.TextInput -> when (interaction) {
        is TileInteraction.Change -> interaction.id == id && validTileInput(interaction.value)
        is TileInteraction.Submit -> interaction.id == id && validTileInput(interaction.value)
        else -> false
    }
    is TileNode.Group -> children.any { it.accepts(interaction) }
    else -> false
}
