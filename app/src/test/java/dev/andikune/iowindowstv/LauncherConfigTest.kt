package dev.andikune.iowindowstv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherConfigTest {
    @Test
    fun pinningAnAppAddsItWithoutChangingTheOriginalSet() {
        val original = linkedSetOf("tv.netflix")
        val updated = LauncherState.togglePinned(original, "tv.youtube")
        assertEquals(listOf("tv.netflix", "tv.youtube"), updated.toList())
        assertEquals(listOf("tv.netflix"), original.toList())
    }

    @Test
    fun togglingAnExistingPinRemovesIt() {
        val updated = LauncherState.togglePinned(setOf("tv.netflix"), "tv.netflix")
        assertTrue(updated.isEmpty())
    }

    @Test
    fun searchIsCaseInsensitiveAndIgnoresBlankQuery() {
        val labels = listOf("Netflix", "YouTube", "Prime Video")
        assertEquals(listOf("Netflix"), LauncherState.filterLabels(labels, "NET"))
        assertEquals(labels, LauncherState.filterLabels(labels, "  "))
    }

    @Test
    fun recentAppsMoveToTheEndAndRespectTheLimit() {
        val updated = LauncherState.appendRecent(linkedSetOf("a", "b", "c"), "a", 3)
        assertEquals(listOf("b", "c", "a"), updated.toList())
        val limited = LauncherState.appendRecent(updated, "d", 3)
        assertEquals(listOf("c", "a", "d"), limited.toList())
        assertFalse(limited.contains("b"))
    }
}
