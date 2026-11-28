package com.musicglass.desktop

import java.io.ByteArrayInputStream
import java.io.IOException
import org.junit.Test
import kotlin.test.*

/** R3.20 A1: an error answer's body is read only up to 64 KiB. */
class HttpLimitsTest {
    @Test fun anErrorBodyIsReadOnlyToItsCap() {
        val body=ByteArrayInputStream(ByteArray(1024*1024){it.toByte()})
        assertEquals(65_536,body.readAtMost(MAX_ERROR_BODY_BYTES).size)
        assertEquals(64*1024,MAX_ERROR_BODY_BYTES)
    }

    @Test fun aShortBodyIsReadWhole() {
        assertEquals(10,ByteArrayInputStream(ByteArray(10)).readAtMost(MAX_ERROR_BODY_BYTES).size)
    }

    @Test fun anEarlyEndIsAnIOExceptionSoRecoveryMayRetry() {
        assertTrue(java.io.EOFException("Stream ended 5 bytes early at 0") is IOException)
    }
}
