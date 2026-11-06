package com.musicglass.desktop

import kotlin.test.*

/** PLAN.md Task 2.5: the engine's queue window, without audio. */
class QueueWindowTest {
    private fun window(vararg ids: String, current: String = ids.first(), revision: Long = 1) = QueueWindow().applied(ids.toList(), current, revision)

    @Test fun emptyWindowHasNoNext() {
        val empty = QueueWindow()
        assertEquals(0, empty.revision); assertNull(empty.current)
        for (mode in RepeatMode.entries) assertNull(empty.next(mode))
    }

    @Test fun nextFollowsRepeat() {
        val middle = window("a", "b", "c", current = "b")
        assertEquals("c", middle.next(RepeatMode.Off)); assertEquals("c", middle.next(RepeatMode.All)); assertEquals("b", middle.next(RepeatMode.One))
        val last = window("a", "b", "c", current = "c")
        assertNull(last.next(RepeatMode.Off)); assertEquals("a", last.next(RepeatMode.All)); assertEquals("c", last.next(RepeatMode.One))
        val single = window("a")
        assertNull(single.next(RepeatMode.Off)); assertEquals("a", single.next(RepeatMode.All)); assertEquals("a", single.next(RepeatMode.One))
    }

    @Test fun applyingAPatchMovesTheIndexToTheCurrentEntry() {
        val before = window("a", "b", "c", current = "b", revision = 3)
        val after = before.applied(listOf("x", "c", "b", "a"), "b", 4)
        assertEquals(listOf("x", "c", "b", "a"), after.entries); assertEquals(2, after.index); assertEquals(4, after.revision)
        assertEquals("a", after.next(RepeatMode.Off))
        // The original is unchanged: windows are values.
        assertEquals(listOf("a", "b", "c"), before.entries); assertEquals(1, before.index); assertEquals(3, before.revision)
    }

    @Test fun aPatchCopiesItsList() {
        val ids = mutableListOf("a", "b")
        val applied = QueueWindow().applied(ids, "a", 1)
        ids += "c"
        assertEquals(listOf("a", "b"), applied.entries)
    }

    @Test fun invalidPatchesAreRefused() {
        val base = window("a", "b", revision = 5)
        assertFailsWith<IllegalArgumentException> { base.applied(listOf("a", "b"), "a", 5) }
        assertFailsWith<IllegalArgumentException> { base.applied(listOf("a", "b"), "a", 4) }
        assertFailsWith<IllegalArgumentException> { base.applied(listOf("a", "b"), "z", 6) }
        assertFailsWith<IllegalArgumentException> { base.applied(listOf("a", "a"), "a", 6) }
    }

    @Test fun aReloadKeepsTheRevision() {
        val reloaded = window("a", "b", revision = 9).loaded(listOf("p", "q", "r"), 2)
        assertEquals(9, reloaded.revision); assertEquals("r", reloaded.current)
        assertFailsWith<IllegalArgumentException> { reloaded.applied(listOf("p"), "p", 9) }
        assertEquals(0, QueueWindow().loaded(emptyList(), 3).index)
    }

    @Test fun handoffPrefersTheExpectedPositionForRepeatedIds() {
        // LoadQueue never required unique ids; a reload that repeats one still moves forward.
        val loaded = QueueWindow().loaded(listOf("t", "u", "t", "v"), 1)
        assertEquals(2, loaded.at("t", loaded.nextIndex(RepeatMode.Off))?.index)
        assertEquals(0, loaded.at("t")?.index)
        assertEquals(3, loaded.at("v", 0)?.index)
        assertNull(loaded.at("missing", 1))
    }
}
