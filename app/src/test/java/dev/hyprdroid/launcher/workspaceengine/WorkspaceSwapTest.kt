package dev.hyprdroid.launcher.workspaceengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceSwapTest {
    private fun engine(): WorkspaceEngine = WorkspaceEngine().apply {
        addFirstWindow(WorkspaceWindow(WindowId("a"), "hyprdroid.clock"))
        splitWindow(WindowId("a"), Orientation.VERTICAL, SplitId("rows"), WorkspaceWindow(WindowId("b"), "hyprdroid.system"))
        splitWindow(WindowId("b"), Orientation.HORIZONTAL, SplitId("cols"), WorkspaceWindow(WindowId("c"), "hyprdroid.command"))
        resizeSplit(SplitId("rows"), .3f)
    }

    @Test fun siblingsAndDistantTilesSwapWithoutChangingGeometry() {
        val e = engine()
        val area = LayoutArea(1000, 2000)
        val before = e.calculateLayout(area, emptyMap()).map { it.rect }
        assertTrue(e.swapWindows(WindowId("b"), WindowId("c")))
        assertEquals(listOf("a", "c", "b"), e.leaves().map { it.value })
        assertTrue(e.swapWindows(WindowId("a"), WindowId("b")))
        assertEquals(listOf("b", "c", "a"), e.leaves().map { it.value })
        assertEquals("rects stay where they were", before, e.calculateLayout(area, emptyMap()).map { it.rect })
        assertEquals("modules travel with their windows", "hyprdroid.clock", e.windowsById()[WindowId("a")]!!.moduleId)
    }

    @Test fun swapSurvivesSerialization() {
        val e = engine()
        e.swapWindows(WindowId("a"), WindowId("c"))
        assertEquals(e.leaves(), WorkspaceEngine().deserialize(e.serialize()).leaves())
    }

    @Test fun invalidSwapsAreRejected() {
        val e = engine()
        assertFalse(e.swapWindows(WindowId("a"), WindowId("a")))
        assertFalse(e.swapWindows(WindowId("a"), WindowId("missing")))
        assertEquals(listOf("a", "b", "c"), e.leaves().map { it.value })
    }
}
