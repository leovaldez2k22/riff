package com.musicglass.personal.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchSlidesTest {
    @Test fun oneSlidePastTheBottomGivesBrightnessBackToThePhone() {
        assertEquals(.8f, slidBrightness(.5f, .225f)!!, .001f)
        assertEquals(1f, slidBrightness(.9f, .5f)!!, 0f)
        assertEquals("The bottom itself is still a chosen brightness", .01f, slidBrightness(.3f, -.24f)!!, 0f)
        assertNull(slidBrightness(.3f, -.4f)); assertNull("One slide from the very top is enough", slidBrightness(1f, -.85f))
    }

    @Test fun volumePassesTheTopOnlyWithASecondSlide() {
        val volume = SlidVolume()
        volume.begin(.6f); assertEquals(1f, volume.move(.9f), 0f); assertTrue("The first time it says how to go on", volume.end())
        volume.begin(1f); assertEquals(1f, volume.move(.03f), 0f); assertEquals(1.25f, volume.move(.09f), 0f); assertEquals(1.5f, volume.move(.18f), 0f)
        assertEquals("Never past 200 %", 2f, volume.move(.9f), 0f); assertFalse(volume.end())
        volume.begin(2f); assertEquals(1.75f, volume.move(-.09f), 0f); assertEquals("Down past the steps it goes on as before", .8f, volume.move(-.51f), .001f); volume.end()
        volume.begin(.8f); assertEquals("Lower than 100 % it takes two again", 1f, volume.move(.9f), 0f)
    }

    @Test fun theFirstSlideStopsAtTheTopEvenWhenItBeganThere() {
        val volume = SlidVolume(); volume.begin(1f); assertEquals(1f, volume.move(.9f), 0f); volume.end()
        volume.reset(); volume.begin(1f); assertEquals("A closed video starts over", 1f, volume.move(.9f), 0f)
    }

    @Test fun oneSlideAcrossIsThreeMinutesOrAllOfAShorterVideo() {
        assertEquals(240_000L, slidPlace(60_000, 1f, 600_000)); assertEquals(30_000L, slidPlace(60_000, -.5f, 60_000)); assertEquals(0L, slidPlace(60_000, -1f, 600_000))
        assertEquals(599_500L, slidPlace(590_000, 1f, 600_000))
    }

    @Test fun whereASlideBeginsSaysWhatItIsFor() {
        assertEquals(Slide.Brightness, slideOf(100f, 2f, -30f, 900f, false)); assertEquals(Slide.Volume, slideOf(800f, 2f, 30f, 900f, false))
        assertEquals(Slide.More, slideOf(450f, 0f, -30f, 900f, false)); assertEquals(Slide.Leave, slideOf(450f, 0f, 30f, 900f, false))
        assertEquals(Slide.Place, slideOf(100f, 30f, 5f, 900f, false)); assertNull("A live video has no place to go to", slideOf(100f, 30f, 5f, 900f, true))
    }
    @Test fun eachSideDoesWhatWasChosenForIt() {
        assertEquals(Slide.Speed, slideOf(100f, 2f, -30f, 900f, false, Slide.Speed, null)); assertNull(slideOf(800f, 2f, 30f, 900f, false, Slide.Speed, null)); assertEquals(listOf(Slide.Brightness, Slide.Volume, Slide.Speed, null), SIDES)
        assertEquals(1.5f, slidSpeed(1f, .25f), .001f); assertEquals(.25f, slidSpeed(1f, -1f), 0f); assertEquals(3f, slidSpeed(1f, 2f), 0f)
    }
}
