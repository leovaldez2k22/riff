package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** R3.19: the dock's second line. */
class DockStatusTest {
    @Test fun aFailureIsShownAndRetries() {
        val status=assertNotNull(dockStatus("Audio could not be decoded",buffering=false,wantsPlayback=false))
        assertEquals("Audio could not be decoded",status.text)
        assertTrue(status.failed);assertTrue(status.retry)
    }

    @Test fun bufferingWhileWantedReadsLoading() {
        val status=assertNotNull(dockStatus(null,buffering=true,wantsPlayback=true))
        assertEquals("Loading…",status.text);assertFalse(status.failed);assertFalse(status.retry)
    }

    @Test fun bufferingWhilePausedShowsTheArtist() {
        assertNull(dockStatus(null,buffering=true,wantsPlayback=false))
    }

    @Test fun nothingToSayShowsTheArtist() {
        assertNull(dockStatus(null,buffering=false,wantsPlayback=true))
        assertNull(dockStatus(null,buffering=false,wantsPlayback=false))
    }
}
