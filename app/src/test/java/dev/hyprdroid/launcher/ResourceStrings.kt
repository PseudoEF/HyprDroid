package dev.hyprdroid.launcher

import dev.hyprdroid.launcher.ui.StringResolver
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Unit-test string resolver: reads the Russian resources (falling back to the defaults) from
 * src/main/res so tests keep checking the exact Russian messages without an Android runtime.
 */
class ResourceStrings : StringResolver {
    private val texts: Map<String, String> by lazy {
        val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        read(File(res, "values")) + read(File(res, "values-ru"))
    }
    private val names: Map<Int, String> by lazy {
        R.string::class.java.fields.associate { it.getInt(null) to it.name }
    }

    override fun get(id: Int, args: Array<out Any?>): String {
        val name = checkNotNull(names[id]) { "Unknown string id $id" }
        val text = checkNotNull(texts[name]) { "No text for $name" }
        return if (args.isEmpty()) text else String.format(Locale.forLanguageTag("ru"), text, *args)
    }

    private fun read(dir: File): Map<String, String> = dir.listFiles { f -> f.name.endsWith(".xml") }.orEmpty().flatMap { file ->
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        (0 until nodes.length).map { i -> nodes.item(i).let { it.attributes.getNamedItem("name").nodeValue to unescape(it.textContent) } }
    }.toMap()

    private fun unescape(raw: String): String {
        val quoted = raw.length >= 2 && raw.startsWith('"') && raw.endsWith('"')
        val body = if (quoted) raw.substring(1, raw.length - 1) else raw
        val out = StringBuilder()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '\\' && i + 1 < body.length) {
                when (val next = body[i + 1]) { 'n' -> out.append('\n'); 't' -> out.append('\t'); else -> out.append(next) }
                i += 2
            } else { out.append(c); i++ }
        }
        return out.toString()
    }
}
