package com.musicglass.personal.watch

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertNull
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchFloatTest {
    @Test fun androidTakesTheShapeOfAnyVideo() {
        assertEquals(1.777f, floatShape(16f / 9).toFloat(), .01f); assertEquals(.5625f, floatShape(9f / 16).toFloat(), .01f)
        listOf(0f, .1f, 5f).forEach { assertTrue(floatShape(it).toFloat() in 1 / 2.39f..2.39f) }
    }
    @Test fun onlyAPictureThatPlaysFloats() {
        assertTrue(mayFloat(wanted = true, picture = true, playing = true, mine = true))
        assertFalse(mayFloat(wanted = false, picture = true, playing = true, mine = true)); assertFalse(mayFloat(wanted = true, picture = false, playing = true, mine = true)); assertFalse(mayFloat(wanted = true, picture = true, playing = false, mine = true)); assertFalse(mayFloat(wanted = true, picture = true, playing = true, mine = false))
    }
    @Test fun theWindowGrowsOutOfThePictureInItsOwnShape() {
        val screen = Size(1080f, 2400f); listOf(16f / 9, 9f / 16, 4f / 3, 2.35f, 1f).forEach { ratio ->
            listOf(Rect(0f, 0f, 1080f, 607.5f), Rect(530f, 1700f, 1058f, 1997f), Rect(22f, 150f, 550f, 447f)).forEach { picture ->
                val from = floatFrom(picture, screen, ratio)!!; assertEquals("Android refuses another shape", floatShape(ratio).toFloat(), from.width / from.height.toFloat(), .008f)
                assertTrue(from.left >= 0 && from.top >= 0 && from.right <= 1080 && from.bottom <= 2400); assertTrue("Or one smaller than the window", from.width >= 680) } }
        assertTrue("All of the picture on its page", floatFrom(Rect(0f, 0f, 1080f, 607.5f), screen, 16f / 9)!!.width >= 1074); assertNull(floatFrom(Rect.Zero, screen, 1f))
    }
    /** The place was read once, before any video was open, and Android laid a white sheet over the way for want of it. */
    @Test fun aPlaceThatComesLaterIsHeardOf() = runBlocking {
        val stage = WatchStage(); val heard = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5_000) { snapshotFlow { stage.stands() }.first { it != null } } }
        yield(); stage.stands = { Rect(0f, 0f, 16f, 9f) to Size(16f, 32f) }; Snapshot.sendApplyNotifications(); assertEquals(16f, heard.await()!!.first.width, 0f)
    }
}
