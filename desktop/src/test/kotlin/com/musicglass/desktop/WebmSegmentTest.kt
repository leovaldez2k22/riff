package com.musicglass.desktop

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull

/** Owner, 11 December 2026: an episode's WebM picture is read segment by segment, its header rebuilt for each. */
class WebmSegmentTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private val ebml = b(0x1A, 0x45, 0xDF, 0xA3, 0x81, 0x00)
    private val seekHead = b(0x11, 0x4D, 0x9B, 0x74, 0x82, 0xAA, 0xBB)
    private val info = b(0x15, 0x49, 0xA9, 0x66, 0x81, 0x01)
    private val tracks = b(0x16, 0x54, 0xAE, 0x6B, 0x81, 0x02)
    private val cues = b(0x1C, 0x53, 0xBB, 0x6B, 0x81, 0x03)
    private val media = b(0x1F, 0x43, 0xB6, 0x75, 0x81, 0x09)

    @Test fun theHeaderKeepsInfoAndTracksUnderAnOpenSegment() {
        val body = seekHead + info + tracks + cues
        val init = ebml + b(0x18, 0x53, 0x80, 0x67, 0x80 or body.size) + body
        val open = b(0x18, 0x53, 0x80, 0x67, 0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF)
        assertContentEquals(ebml + open + info + tracks + media, webmSegment(init, media))
    }

    @Test fun anythingElseIsPassedOver() {
        assertNull(webmSegment(b(1, 2, 3), media))
        assertNull(webmSegment(ebml + b(0x18, 0x53, 0x80, 0x67, 0x86) + info, media), "no Tracks")
    }
}
