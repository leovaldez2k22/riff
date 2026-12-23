package com.musicglass.personal.watch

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
}
