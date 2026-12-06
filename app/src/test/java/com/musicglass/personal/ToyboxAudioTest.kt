package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wrapped's soundtrack (0.50.0): the scene plan, the cue from Automix's analysis, and the fades between songs. */
class ToyboxAudioTest {
    private val songs = (1..8).map { "yt:song000000$it" }

    @Test fun scenesHoldOneSongForThreeOrFourAndTheSongScenePlaysTheTopSong() {
        val categories = listOf("open", "min", "quirk", "song", "true", "quirk", "art", "quirk", "who", "quirk", "true", "quirk", "card", "gift")
        val plan = planToyboxScenes(categories, songs)
        assertEquals(categories.size, plan.size)
        assertTrue("every scene has a song", plan.all { it != null })
        assertEquals("the song scene always plays the year's #1", "song0000001", plan[3])
        assertNotEquals("the story opens on another song so the #1 is a reveal", plan[3], plan[0])

        // A change that is not the #1 song's scene waits for a full run of three or four scenes.
        var lastChange = 0
        for (i in 1 until plan.size) {
            if (plan[i] != plan[i - 1]) {
                if (categories[i] != "song") {
                    assertTrue("change at scene $i came ${i - lastChange} scenes after the last", i - lastChange >= TOYBOX_RUN_MIN)
                }
                lastChange = i
            }
        }
    }

    @Test fun runsAreThreeOrFourScenesAndVaryWithTheSeed() {
        val lengths = (0..9).map { toyboxRunLength(0, it) }
        assertTrue(lengths.all { it in TOYBOX_RUN_MIN..TOYBOX_RUN_MAX })
        assertTrue("a run is not always the same length", lengths.toSet().size > 1)
        assertEquals(toyboxRunLength(7, 3), toyboxRunLength(7, 5))
    }

    @Test fun oneSongOrNoneIsStillAWholeStory() {
        val categories = listOf("open", "song", "art", "card")
        assertEquals(listOf("song0000001", "song0000001", "song0000001", "song0000001"), planToyboxScenes(categories, songs.take(1)))
        assertTrue(planToyboxScenes(categories, listOf("not a video id")).all { it == null })
        assertTrue(planToyboxScenes(emptyList(), songs).isEmpty())
    }

    @Test fun clipStartsAtTheAnalysedPeakOrAThirdIn() {
        assertEquals(210_000L * 33 / 100, toyboxClipWindow(210_000L).first)
        assertEquals(38_000L, toyboxClipWindow(210_000L).let { it.second - it.first })

        val (peakStart, peakEnd) = toyboxClipWindow(210_000L, peakMs = 120_000L)
        assertEquals("the clip starts where the song is loudest", 120_000L, peakStart)
        assertEquals(158_000L, peakEnd)

        val (lateStart, lateEnd) = toyboxClipWindow(210_000L, peakMs = 209_000L)
        assertEquals("a peak near the end still leaves a whole clip", 172_000L, lateStart)
        assertEquals(210_000L, lateEnd)

        val (shortStart, shortEnd) = toyboxClipWindow(20_000L, peakMs = 3_000L)
        assertEquals(0L, shortStart)
        assertEquals(20_000L, shortEnd)
    }

    @Test fun theLoudestFiveSecondsOfAnAnalysisAreFound() {
        val lane = FloatArray(100) { -40f }
        for (i in 40 until 100) lane[i] = -8f
        assertEquals(4_000L, toyboxLoudestCueMs(lane))
        assertEquals(5_000L, toyboxLoudestCueMs(lane, startMs = 1_000L))
        assertNull("silence has no peak to start at", toyboxLoudestCueMs(FloatArray(20) { -60f }))
        assertNull(toyboxLoudestCueMs(FloatArray(0)))
    }

    @Test fun theFadeCurveIsEqualPowerAndJoinsAtBothEnds() {
        assertEquals(0f, toyboxFadeGain(0f, rising = true), 1e-6f)
        assertEquals(1f, toyboxFadeGain(1f, rising = true), 1e-6f)
        assertEquals(1f, toyboxFadeGain(0f, rising = false), 1e-6f)
        assertEquals(0f, toyboxFadeGain(1f, rising = false), 1e-6f)
        assertEquals(0.7071f, toyboxFadeGain(0.5f, rising = true), 0.001f)

        var last = 0f
        for (step in 0..10) {
            val gain = toyboxFadeGain(step / 10f, rising = true)
            assertTrue("rising is monotonic", gain >= last)
            last = gain
        }
        assertEquals("clamped below", 0f, toyboxFadeGain(-1f, rising = true), 1e-6f)
        assertEquals("clamped above", 1f, toyboxFadeGain(2f, rising = true), 1e-6f)
    }

    @Test fun sceneMessagesCarryTheirPlaceAndCategory() {
        assertEquals(ToyboxScene(3, "song"), toyboxSceneMessage("3|song"))
        assertEquals(ToyboxScene(0, "open"), toyboxSceneMessage("0|open"))
        assertEquals("an older page's category-only word", ToyboxScene(-1, "open"), toyboxSceneMessage("open"))
        assertNull(toyboxSceneMessage("x|song"))
        assertNull(toyboxSceneMessage("1000|song"))
        assertNull(toyboxSceneMessage("  "))
    }

    @Test fun aStoryWithNoCategoriesHasNoScenes() {
        assertTrue(planToyboxScenes(emptyList(), songs).isEmpty())
    }
}
