package dev.hyprdroid.launcher.modules

internal enum class CompletionPackages { NONE, CATALOG, INSTALLED, BOTH }

internal class TerminalCompletion(input: String) {
    private val prefix = input.trimStart()
    private val parts = prefix.trimEnd().split(Regex("\\s+"))
    private val argument = parts.firstOrNull().equals("hypr", true) &&
        (parts.size >= 3 || parts.size == 2 && prefix.lastOrNull()?.isWhitespace() == true)

    val packageSource = if (argument && parts.size <= 3) {
        when (parts[1].lowercase()) {
            "install", "search" -> CompletionPackages.CATALOG
            "info" -> CompletionPackages.BOTH
            "remove" -> CompletionPackages.INSTALLED
            else -> CompletionPackages.NONE
        }
    } else CompletionPackages.NONE

    /** [modules]: launch names of installed module tiles (`todo`, `todo-tile`, `droidfetch`). */
    fun suggestions(catalog: List<String>, installed: List<String>, modules: List<String> = emptyList()): List<String> {
        if (prefix.isBlank() || '\n' in prefix || '\r' in prefix) return emptyList()
        val candidates = when {
            !argument -> (commands + modules.sorted()).distinct()
            parts.size > 3 -> emptyList()
            parts[1].equals("repo", true) -> listOf("hypr repo list", "hypr repo update")
            parts[1].equals("list", true) -> listOf("hypr list --installed")
            else -> {
                val ids = when (packageSource) {
                    CompletionPackages.CATALOG -> catalog
                    CompletionPackages.INSTALLED -> installed
                    CompletionPackages.BOTH -> catalog + installed
                    CompletionPackages.NONE -> emptyList()
                }
                ids.distinct().sorted().map { "hypr ${parts[1].lowercase()} $it" }
            }
        }
        val normalized = parts.joinToString(" ") +
            if (prefix.lastOrNull()?.isWhitespace() == true) " " else ""
        return candidates.filter { it.startsWith(normalized, ignoreCase = true) && !it.equals(normalized, true) }
            .take(8)
    }

    private companion object {
        val commands = listOf(
            "help", "clear", "history", "history clear", "modules", "date", "hypr help", "hypr search",
            "hypr list", "hypr repo list", "hypr repo update", "hypr info", "hypr install", "hypr remove", "hypr update",
        ) + (if (dev.hyprdroid.launcher.BuildConfig.BUILTIN_EXTRAS) listOf("droidfetch", "lua help", "lua run droidfetch") else emptyList()) +
            if (dev.hyprdroid.launcher.BuildConfig.DISTRIBUTION) emptyList() else listOf("demo install")
    }
}

/** Terminal launch names for installed package tiles: the id, its short name, and `droidfetch`. */
internal fun moduleLaunchNames(installedTiles: Set<String>): List<String> =
    installedTiles.flatMap { id -> listOf(id.removeSuffix("-tile"), id) }.distinct().sorted()
