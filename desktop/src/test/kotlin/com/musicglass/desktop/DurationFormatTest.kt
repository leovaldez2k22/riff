package com.musicglass.desktop

import kotlin.test.assertEquals
import org.junit.Test

/** Owner, 27 November 2026: a ten-hour song read "615:51"; the phone writes hours from an hour up. */
class DurationFormatTest {
    @Test fun underAnHourIsMinutesAndSeconds() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("2:13", formatDuration(133_000))
        assertEquals("59:59", formatDuration(3_599_999))
    }

    @Test fun fromAnHourUpHoursLead() {
        assertEquals("1:00:00", formatDuration(3_600_000))
        assertEquals("1:54:22", formatDuration(6_862_000))
        assertEquals("10:15:51", formatDuration(36_951_000))
    }
}
