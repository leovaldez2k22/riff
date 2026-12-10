package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner, 10 December 2026 (AO2): after a pick moves Windows' default, the pickers mark the device in use. */
class HeardOutputTest {
    private val speakers = AudioEndpoint("spk", "Speakers", isDefault = false)
    private val buds = AudioEndpoint("bt", "Headphones (Buds)", isDefault = true)

    @Test fun aPickIsShown() = assertEquals("spk", heardOutputId("spk", "bt", listOf(speakers, buds)))
    @Test fun followingWindowsShowsTheRouteTheWorkerPlaysOn() = assertEquals("spk", heardOutputId(null, "spk", listOf(speakers, buds)))
    @Test fun withoutARouteTheWindowsDefaultIsShown() = assertEquals("bt", heardOutputId(null, null, listOf(speakers, buds)))
    @Test fun anUnknownRouteFallsBackToTheDefault() = assertEquals("bt", heardOutputId(null, "gone", listOf(speakers, buds)))
    @Test fun nothingKnownIsNull() = assertNull(heardOutputId(null, null, emptyList()))
}
