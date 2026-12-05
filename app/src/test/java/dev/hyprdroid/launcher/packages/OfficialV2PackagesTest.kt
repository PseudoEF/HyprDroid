package dev.hyprdroid.launcher.packages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialV2PackagesTest {
    private val knownPermissions = setOf("ui.tile", "state.local", "system.time", "system.battery", "system.device", "system.weather", "system.media")

    @Test
    fun everyOfficialPackageIsPinnedAndNarrow() {
        assertEquals(officialV2Packages.size, officialV2Ids.size)
        for (entry in officialV2Packages) {
            assertTrue(entry.id, Regex("[a-z][a-z0-9]*(-[a-z0-9]+)*").matches(entry.id))
            assertTrue(entry.id, entry.releases.isNotEmpty() && entry.releases.values.all { Regex("[0-9a-f]{64}").matches(it) })
            assertTrue(entry.id, "ui.tile" in entry.permissions && knownPermissions.containsAll(entry.permissions))
            assertTrue(entry.id, entry.title.isNotBlank())
        }
        val digests = officialV2Packages.flatMap { it.releases.values }
        assertEquals(digests.size, digests.toSet().size)
    }

    @Test
    fun testFixturesStayASubsetOfTheOfficialSet() {
        assertTrue(officialV2Ids.containsAll(v2FixtureIds))
    }
}
