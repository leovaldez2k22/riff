package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner, 20 November: a video's song showed black bars on its cover and "259M plays" as its artist. */
class VideoThumbnailTest {
    private fun image(width: Int, height: Int, top: Int, bottom: Int, colour: Int = 0xFF8090A0.toInt()) =
        IntArray(width * height) { i -> val y = i / width; if (y < top || y >= height - bottom) 0xFF050505.toInt() else colour }

    @Test fun aVideoThumbnailLosesItsBlackBars() {
        // hqdefault: 480 by 360, a 16:9 frame with 45 px bars above and below.
        assertEquals(PictureBounds(0, 45, 480, 315), letterboxBounds(image(480, 360, 45, 45), 480, 360))
    }

    @Test fun squareCoversAndPicturesWithoutBarsAreLeftAlone() {
        assertNull(letterboxBounds(image(400, 400, 60, 60), 400, 400), "a square cover keeps its dark border")
        assertNull(letterboxBounds(image(480, 360, 0, 0), 480, 360))
        assertNull(letterboxBounds(image(480, 360, 1, 1), 480, 360), "a hairline is not a bar")
        assertNull(letterboxBounds(IntArray(480 * 360) { 0xFF000000.toInt() }, 480, 360), "an all-black picture stays whole")
    }

    @Test fun countsAndAgesAreNeverAnArtist() {
        assertEquals("", playerArtistLabel("259M plays"))
        assertEquals("", playerArtistLabel("1.2B views • 3 years ago"))
        assertEquals("Lana Del Rey", playerArtistLabel("Lana Del Rey • 259M plays"))
        assertEquals("MGMT", playerArtistLabel("MGMT"))
    }
}
