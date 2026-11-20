package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner, 21 November 2026: the full player's controls take only the bottom of the right column, scaled as one block from
 * the phone's 328 dp column.
 */
class PhoneZoomTest {
    private val base = 328f
    private val natural = 440f

    @Test fun aTallColumnKeepsTheControlsToTheBottomShare() {
        val zoom = phoneZoom(width = 900f, height = 860f, base = base, natural = natural, heightShare = RiffImmersive.controlsHeightShare)
        assertTrue(natural * zoom <= 860f * RiffImmersive.controlsHeightShare + .5f, "the block fits its share: $zoom")
    }

    @Test fun aHugeWindowStopsAtTheLargestZoom() {
        assertEquals(RiffImmersive.maxPhoneZoom, phoneZoom(2000f, 3000f, base, natural, RiffImmersive.controlsHeightShare))
    }

    @Test fun aShortWindowStopsAtTheSmallestZoomButANarrowColumnAlwaysFits() {
        assertEquals(RiffImmersive.minPhoneZoom, phoneZoom(900f, 300f, base, natural, RiffImmersive.controlsHeightShare))
        assertEquals(200f / base, phoneZoom(200f, 300f, base, natural, RiffImmersive.controlsHeightShare))
    }
}
