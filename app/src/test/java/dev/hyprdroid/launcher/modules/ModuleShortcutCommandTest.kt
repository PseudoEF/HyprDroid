package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.workspaceengine.WindowId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Typing an installed module's id or short name is `hypr tile add <id>`; anything else stays unknown. */
class ModuleShortcutCommandTest {
    private val tiles = TileCommands(TileCommandPort(add = { WindowId("t") }, list = { emptyList() }, remove = { false }), authorize = {})
    private val processor = CommandProcessor(tileCommands = tiles, installedTiles = { setOf("todo-tile", "pomodoro-tile") }, allowDemo = false)
    private fun text(result: CommandResult) = (result as CommandResult.Output).text

    @Test
    fun idAndShortNameRouteToTileAddOnlyForInstalledModules() {
        val expected = text(tiles.execute(listOf("add", "todo-tile")))
        assertEquals(expected, text(processor.execute("todo-tile")))
        assertEquals(expected, text(processor.execute("Todo")))
        val unknown = processor.execute("counter") as CommandResult.Output
        assertTrue(unknown.failed)
        assertNotEquals(expected, unknown.text)
        assertNotEquals(expected, text(processor.execute("todo tile")))
    }

    @Test
    fun helpMentionsTheShortcutOnlyInsideATiledWorkspace() {
        val withTiles = text(processor.execute("help"))
        val without = text(CommandProcessor(allowDemo = false).execute("help"))
        assertTrue(withTiles.lines().size == without.lines().size + 1)
        assertFalse(without.contains("todo, pomodoro"))
    }
}
