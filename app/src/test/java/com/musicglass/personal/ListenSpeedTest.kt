package com.musicglass.personal

import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What keeps Listen from doing the same work over and over. */
@RunWith(RobolectricTestRunner::class)
class ListenSpeedTest {
    @Test fun requestsInOneLineKeepTheirDistance() = runBlocking {
        val clock = FakeClock(); val waits = mutableListOf<Long>()
        val base = RuntimeDependencies(networkConditions = { NetworkConditions(true, true, true) }, storageCapacity = { StorageCapacity(0, 1) }, batteryPercent = { 80 },
            httpCalls = okhttp3.OkHttpClient(), clocks = clock, wait = { waits += it })
        val typed = RequestLine(base); val other = RequestLine(base)
        typed.wait(); assertTrue("The first goes at once", waits.isEmpty())
        typed.wait(); assertEquals(listOf(800L), waits)
        other.wait(); assertEquals("Another line does not wait for this one", 1, waits.size)
    }

    @Test fun columnsThatTouchOnOneLineAreOne() {
        assertEquals(Rect(0f, 0f, 20f, 30f), joinedColumns(Rect(0f, 0f, 10f, 30f), Rect(10f, 0f, 20f, 30f)))
        assertEquals("Right to left too", Rect(0f, 0f, 20f, 30f), joinedColumns(Rect(10f, 0f, 20f, 30f), Rect(0f, 0f, 10f, 30f)))
        assertNull("A space between two words", joinedColumns(Rect(0f, 0f, 10f, 30f), Rect(14f, 0f, 20f, 30f)))
        assertNull("The next line", joinedColumns(Rect(0f, 0f, 10f, 30f), Rect(10f, 30f, 20f, 60f)))
    }

    @Test fun aLineStandsStillBetweenItsWords() {
        val starts = longArrayOf(1_000, 3_000); val ends = longArrayOf(2_000, 4_000)
        fun at(now: Long) = standingSince(now, starts, ends)
        assertEquals("Not begun", -1, at(500)); assertEquals(1_500, at(1_500))
        assertEquals("Between two words", 2_000, at(2_000)); assertEquals(2_000, at(2_900))
        assertEquals(3_000, at(3_000)); assertEquals("Sung", 4_000, at(9_000))
        assertEquals("One word inside another", 1_800, standingSince(1_800, longArrayOf(1_000, 1_100), longArrayOf(3_000, 1_200)))
    }

    @Test fun aSwingGoesThereAndBack() {
        assertEquals(.3f, toAndFro(0, 700, .3f, 1f), .001f); assertEquals(1f, toAndFro(700, 700, .3f, 1f), .001f)
        assertEquals(.3f, toAndFro(1_400, 700, .3f, 1f), .001f); assertEquals(toAndFro(200, 700, .3f, 1f), toAndFro(1_200, 700, .3f, 1f), .001f)
    }

    @Test fun onlyPhonesWithRoomKeepMoreCovers() {
        assertEquals(ARTWORK_MEMORY_PERCENT, artworkMemoryPercent(modest = true), 0.0); assertTrue(artworkMemoryPercent(modest = false) > ARTWORK_MEMORY_PERCENT)
    }

    @Test fun theScreenIsAtRestAMomentAfterTheLastTouch() {
        assertEquals("Never touched", 0, ScreenRest.leftMs(5_000, 0)); assertEquals(1_500, ScreenRest.leftMs(5_000, 5_000))
        assertEquals(500, ScreenRest.leftMs(6_000, 5_000)); assertEquals(0, ScreenRest.leftMs(9_000, 5_000))
    }
}
