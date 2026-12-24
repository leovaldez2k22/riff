package com.musicglass.personal.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The light around the picture, the filters of the search, and the short words of the cards. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchGlowTest {
    private fun picture(colour: (x: Int, y: Int) -> Long) = lightOf(IntArray(COPY_WIDE * COPY_HIGH) { colour(it % COPY_WIDE, it / COPY_WIDE).toInt() })
    private fun red(c: Int) = c shr 16 and 255; private fun blue(c: Int) = c and 255; private fun lit(c: Int) = luminance(red(c) / 255f, (c shr 8 and 255) / 255f, blue(c) / 255f)

    @Test fun aWhitePictureNeverShinesOverTheWords() {
        val page = pageLight(picture { _, _ -> 0xFFFFFFFF }); val wide = 36; val high = page.size / wide
        assertTrue("Right under the picture", page.all { lit(it) <= EDGE_MOST + .004f }); val words = page.drop(wide * (high / 12)); assertTrue("${words.maxOf(::lit)}", words.all { lit(it) <= PAGE_MOST + .006f })
        val grey = luminance(170 / 255f, 170 / 255f, 170 / 255f); assertTrue("Grey words can be read", (grey + .05f) / (PAGE_MOST + .05f) >= 4.5f)
    }
    @Test fun aBlackPictureLeavesThePageBlack() = assertTrue(pageLight(picture { _, _ -> 0xFF000000 }).all { it == -0x1000000 })
    @Test fun theLightLiesUnderWhatItComesFrom() {
        val page = pageLight(picture { x, _ -> if (x < COPY_WIDE / 2) 0xFFFF0000 else 0xFF0000FF }); assertTrue(red(page[2]) > blue(page[2]) * 3); assertTrue(blue(page[33]) > red(page[33]) * 3)
        // Red above, blue below: the lower edge lies next to the page.
        val edge = pageLight(picture { _, y -> if (y < COPY_HIGH / 2) 0xFFFF0000 else 0xFF0000FF }); assertTrue(blue(edge[18]) > red(edge[18]) * 3)
    }
    @Test fun fullScreenShinesAtTheSidesItsPictureLeavesFree() {
        val (side, over) = freeBeside(2400f, 1080f, 16f / 9); assertEquals(.1f, side, .001f); assertEquals(0f, over, 0f); val tall = freeBeside(1080f, 2400f, 1f); assertEquals(0f, tall.first, 0f); assertEquals(.275f, tall.second, .001f)
        assertEquals(0f to 0f, freeBeside(0f, 0f, 1f)); val sides = sideLight(picture { x, _ -> if (x < COPY_WIDE / 2) 0xFFFF0000 else 0xFF0000FF }, side, over); assertTrue(red(sides[0]) > blue(sides[0]) * 3); assertTrue(blue(sides[63]) > red(sides[63]) * 3)
    }
    @Test fun theSearchAsksAsYouTubesOwnAddressDoes() {
        assertNull(SearchSift().params); fun one(part: SiftPart, answer: Int) = SearchSift().with(part, answer).params
        assertEquals("EgIQAQ%3D%3D", one(SiftPart.Type, 1)); assertEquals("EgIIAw%3D%3D", one(SiftPart.Date, 3)); assertEquals("EgJAAQ%3D%3D", SearchSift(has = setOf(SiftFeature.Live)).params); assertEquals("CAMSAhAB", SearchSift().with(SiftPart.Order, 3).with(SiftPart.Type, 1).params)
        assertNull("Taken back", SearchSift().with(SiftPart.Type, 1).with(SiftPart.Type, 0).params)
    }
    @Test fun cardsSayItShortly() {
        assertEquals("697K", cardViews("697K views")); assertEquals("368 watching", cardViews("368 watching", live = true)); assertEquals("No views", cardViews("No views"))
        assertEquals("4mo ago", shortAge("4 months ago")); assertEquals("1d ago", shortAge("1 day ago")); assertEquals("Streamed 2w ago", shortAge("Streamed 2 weeks ago")); assertEquals("vor 3 Tagen", shortAge("vor 3 Tagen"))
    }
}
