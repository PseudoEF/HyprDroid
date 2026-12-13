package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.plugins.TileElement
import dev.hyprdroid.launcher.plugins.TileNode
import dev.hyprdroid.launcher.workspaceengine.WindowId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Linux-style module launch: `todo` runs here, `todo &` opens a new tile, `droidfetch` prints. */
class ModuleShortcutCommandTest {
    private val tiles = TileCommands(TileCommandPort(add = { WindowId("t") }, list = { emptyList() }, remove = { false }), authorize = {})
    private var installed = setOf("todo-tile", "pomodoro-tile", "droidfetch-tile")
    private val printed = mutableListOf<String>()
    private val processor = CommandProcessor(tileCommands = tiles, installedTiles = { installed }, allowDemo = false,
        printTile = { id -> printed += id; listOf("user@hyprdroid", "OS  Android 17") })

    @Test
    fun installedModulesRunInPlaceOrInANewTile() {
        assertEquals(CommandResult.RunModule("todo-tile"), processor.execute("todo"))
        assertEquals(CommandResult.RunModule("todo-tile"), processor.execute("Todo-Tile"))
        assertEquals(tiles.execute(listOf("add", "pomodoro-tile")), processor.execute("pomodoro &"))
        val unknown = processor.execute("counter") as CommandResult.Output
        assertTrue(unknown.failed)
        assertTrue(processor.execute("todo tile") is CommandResult.Output)
    }

    @Test
    fun droidfetchPrintsTheInstalledPackageOrExplainsHowToGetIt() = runBlocking {
        val stream = processor.execute("droidfetch") as CommandResult.Stream
        val result = (stream.events.single() as CommandEvent.Operation).run()
        assertFalse(result.failed)
        assertEquals(listOf("user@hyprdroid", "OS  Android 17"), result.lines)
        assertEquals(listOf("droidfetch-tile"), printed)
        installed = emptySet()
        val hint = processor.execute("droidfetch") as CommandResult.Output
        assertTrue(hint.failed && "hypr install droidfetch-tile" in hint.text)
    }

    @Test
    fun tileTextAlignsFieldsLikeNeofetch() {
        fun row(key: String, value: String) = TileNode.Group(TileElement.ROW, listOf(TileNode.Text(key), TileNode.Text(value)))
        val tree = TileNode.Group(TileElement.COLUMN, listOf(
            TileNode.Text("user@hyprdroid"), TileNode.Divider,
            row("OS", "Android 17 (API 37)"), row("Uptime", "1d 1h 1m"),
            TileNode.Progress(.5f), TileNode.Button("refresh", "Refresh"),
        ))
        assertEquals(listOf(
            "user@hyprdroid",
            "-".repeat(27),
            "OS      Android 17 (API 37)",
            "Uptime  1d 1h 1m",
            "[##########----------]",
        ), tileAsText(tree))
    }

    @Test
    fun completionOffersInstalledModuleNames() {
        val names = moduleLaunchNames(setOf("todo-tile", "droidfetch-tile"))
        assertEquals(listOf("droidfetch", "droidfetch-tile", "todo", "todo-tile"), names)
        assertEquals(listOf("todo", "todo-tile"), TerminalCompletion("to").suggestions(emptyList(), emptyList(), names))
        assertEquals(listOf("droidfetch", "droidfetch-tile"), TerminalCompletion("dr").suggestions(emptyList(), emptyList(), names))
    }

    @Test
    fun crashlogShowsAndClearsTheLastCrash() {
        var stored: String? = "java.lang.IllegalStateException: boom"
        val withLog = CommandProcessor(allowDemo = false, crashLog = { clear -> if (clear) { stored = null; null } else stored })
        assertTrue((withLog.execute("crashlog") as CommandResult.Output).text.contains("boom"))
        withLog.execute("crashlog clear")
        assertEquals(null, stored)
        assertFalse((withLog.execute("crashlog") as CommandResult.Output).text.contains("boom"))
    }

    @Test
    fun lastOutputIsTheTextAfterTheLastCommand() {
        val panel = CommandPanelState(WindowId("copy"))
        val withLog = CommandProcessor(allowDemo = false, crashLog = { "line one\nline two" })
        panel.updateInput("date"); panel.submit(CommandProcessor(allowDemo = false))
        panel.updateInput("crashlog"); panel.submit(withLog)
        assertEquals("line one\nline two", panel.lastOutput())
    }

    @Test
    fun aTerminalRestoredFromAModuleKeepsLineIdsUnique() {
        val window = WindowId("exec")
        val before = CommandPanelState(window)
        before.updateInput("date"); before.submit(CommandProcessor(allowDemo = false))
        before.updateInput("pomodoro"); before.submit(processor)
        TerminalExec.savedLogs[window] = before.lines
        val after = CommandPanelState(window)
        after.updateInput("date"); after.submit(CommandProcessor(allowDemo = false))
        val ids = after.lines.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
