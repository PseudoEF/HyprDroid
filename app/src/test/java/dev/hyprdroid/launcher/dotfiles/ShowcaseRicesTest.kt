package dev.hyprdroid.launcher.dotfiles

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shipped showcase rices (repository `rices/`) must stay valid as the schema evolves. */
class ShowcaseRicesTest {
    @Test fun everyShowcaseRiceReadsCleanlyAndUsesItsPreset() {
        val files = File("../rices").listFiles { file -> file.extension == "toml" }.orEmpty().sortedBy { it.name }
        assertEquals(listOf("forge.toml", "monolith.toml", "velvet.toml"), files.map { it.name })
        for (file in files) {
            val read = RiceToml.read(file.readText())
            assertTrue("${file.name}: ${read.errors}", read.errors.isEmpty())
            assertTrue("${file.name}: ${read.warnings}", read.warnings.isEmpty())
            val rice = read.rice!!
            assertEquals(file.nameWithoutExtension, rice.theme.id)
            assertTrue(rice.themeWallpaper)
            assertTrue("${file.name} shows tiling", rice.workspaces.first().tiling?.open == true)
            // A rice round-trips through the writer without losing anything.
            assertEquals(rice, RiceToml.read(RiceToml.write(rice)).rice)
        }
    }
}
