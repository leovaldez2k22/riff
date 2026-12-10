package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner's bug round, 10 December 2026 (RA1): a station's address is reused for half an hour, then looked up again. */
class LiveManifestMemoryTest {
    @Test fun anAddressIsKeptForHalfAnHourThenDropped() {
        var clock = 0L
        val memory = LiveManifestMemory(keepMs = 30 * 60_000L) { clock }
        val address = "https://manifest.googlevideo.com/a" to mapOf("User-Agent" to "x")
        memory.put("abcdefghijk", address)
        clock = 29 * 60_000L
        assertEquals(address, memory.get("abcdefghijk"))
        clock = 31 * 60_000L
        assertNull(memory.get("abcdefghijk"))
    }

    @Test fun aRefusedAddressIsForgotten() {
        val memory = LiveManifestMemory()
        memory.put("abcdefghijk", "https://manifest.googlevideo.com/a" to emptyMap())
        memory.forget("abcdefghijk")
        assertNull(memory.get("abcdefghijk"))
    }
}
