package com.musicglass.personal

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Roadmap 5.4: words already sung are drawn through one merged clip. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SungMergeTest {
    // Three words, then a backing part that started early but ends last, then a fifth word.
    private val ends = listOf(1_000L, 2_000L, 3_000L, 9_000L, 4_000L)
    private val paths = ends.indices.map { i -> Path().apply { addRect(Rect(i * 10f, 0f, i * 10f + 8f, 10f)) } }
    private val merge = SungMerge(Path())
    private fun at(now: Long) = merge.merge(ends.size, now, ends::get, paths::get)

    @Test fun onlyWordsThatHaveEndedAreMergedInOrder() {
        assertEquals(0, at(500))
        assertEquals(1, at(1_000))
        assertEquals(3, at(3_500))
        // The fifth word has ended, but the backing part before it has not: it keeps its own sweep.
        assertEquals(3, at(5_000))
        assertEquals(5, at(9_000))
        assertEquals(48f, merge.sung.getBounds().right, 0f)
    }

    @Test fun aSeekBackStartsAgain() {
        assertEquals(3, at(3_500))
        assertEquals(1, at(1_500))
        assertEquals(8f, merge.sung.getBounds().right, 0f)
        assertEquals(0, at(0))
        assertEquals(true, merge.sung.isEmpty)
    }
}
