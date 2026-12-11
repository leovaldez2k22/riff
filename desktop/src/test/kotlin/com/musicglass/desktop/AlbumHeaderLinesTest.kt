package com.musicglass.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

/** Owner, 11 December 2026: an album page names its artist, with the type and year on the line below. */
class AlbumHeaderLinesTest {
    @Test fun typeAndYearOnlyTakesTheArtistFromTheSongs() {
        assertEquals("Daniel Pemberton" to "Album · 2026",
            albumHeaderLines("Album • 2026", listOf("Daniel Pemberton", "Daniel Pemberton", "Guest")))
    }

    @Test fun anArtistInTheSubtitleIsKept() {
        assertEquals("Nora Vale" to "Single · 2025", albumHeaderLines("Single • Nora Vale • 2025", emptyList()))
    }

    @Test fun noTypeOrYearLeavesTheLineToThePage() {
        assertEquals("Nora Vale" to null, albumHeaderLines("Nora Vale", emptyList()))
    }
}
