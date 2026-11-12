package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Test

/** Roadmap 5.6.3: two columns when a label would not fit in three. */
class SpeedDialColumnsTest {
    @Test fun threeColumnsUnlessNarrowOrLargeText() {
        assertEquals(3, speedDialColumns(392f, 1f))
        assertEquals(3, speedDialColumns(392f, 1.3f))
        assertEquals(2, speedDialColumns(392f, 1.5f))
        assertEquals(2, speedDialColumns(320f, 1f))
    }
}
