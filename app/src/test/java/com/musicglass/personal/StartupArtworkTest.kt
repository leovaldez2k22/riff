package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupArtworkTest {
    @Test fun horizontalAndCrossedWavesTravelPastTheirOwnViewportEdges() {
        assertEquals(243f, startupWaveTravel(390f, 844f, 48f, crossed = false), .01f)
        assertEquals(470f, startupWaveTravel(390f, 844f, 48f, crossed = true), .01f)
        assertEquals(470f, startupWaveTravel(844f, 390f, 48f, crossed = false), .01f)
        assertEquals(243f, startupWaveTravel(844f, 390f, 48f, crossed = true), .01f)
    }
}
