package com.musicglass.desktop

import java.io.ByteArrayOutputStream
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner's bug round, 10 December 2026 (FP3): MP4 pictures are read as plain MP4 segments placed on the video's timeline. */
class SegmentedPictureTest {
    private fun u32(v: Long) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val body = parts.fold(ByteArray(0)) { a, b -> a + b }
        return u32(8L + body.size) + type.toByteArray(Charsets.ISO_8859_1) + body
    }
    private fun zeros(n: Int) = ByteArray(n)

    private val init = box("ftyp", "isom".toByteArray(), u32(0)) + box("moov",
        box("mvhd", zeros(12) + u32(1000) + u32(0) + zeros(80)),
        box("trak",
            box("tkhd", zeros(20) + u32(0) + zeros(60)),
            box("mdia",
                box("mdhd", zeros(12) + u32(90000) + u32(0) + zeros(4)),
                box("hdlr", zeros(8) + "vide".toByteArray() + zeros(13)),
                box("minf", box("stbl", box("stsd", byteArrayOf(9, 9, 9, 9)))))),
        box("mvex", box("trex", zeros(4) + u32(1) + u32(1) + u32(3000) + u32(0) + u32(0x10000))))

    /** Two samples: a sync one of 3 bytes and a later one of 2, each 3000 ticks long. */
    private fun fragment(): ByteArray {
        fun moof(offset: Long) = box("moof", box("mfhd", zeros(8)),
            box("traf", box("tfhd", u32(0x020000) + u32(1)),
                box("tfdt", u32(0) + u32(123_456)),
                box("trun", u32(0x000601) + u32(2) + u32(offset) + u32(3) + u32(0) + u32(2) + u32(0x10000))))
        val size = moof(0).size.toLong()
        return moof(size + 8) + box("mdat", byteArrayOf(1, 2, 3, 4, 5))
    }

    private fun find(bytes: ByteArray, type: String): Int {
        val t = type.toByteArray(Charsets.ISO_8859_1)
        for (i in 4..bytes.size - 4) if (bytes.copyOfRange(i, i + 4).contentEquals(t)) return i - 4
        error("no $type")
    }
    private fun u32At(b: ByteArray, at: Int) = ((b[at].toLong() and 0xff) shl 24) or ((b[at + 1].toLong() and 0xff) shl 16) or
        ((b[at + 2].toLong() and 0xff) shl 8) or (b[at + 3].toLong() and 0xff)

    @Test fun aFragmentBecomesAPlainMp4WithItsSamples() {
        val plain = assertNotNull(plainMp4(init, fragment()))
        assertTrue(runCatching { find(plain, "mvex") }.isFailure, "no fragment boxes left")
        val stsz = find(plain, "stsz")
        assertEquals(2, u32At(plain, stsz + 16)); assertEquals(3, u32At(plain, stsz + 20)); assertEquals(2, u32At(plain, stsz + 24))
        val stts = find(plain, "stts")
        assertEquals(1, u32At(plain, stts + 12)); assertEquals(2, u32At(plain, stts + 16)); assertEquals(3000, u32At(plain, stts + 20))
        val stss = find(plain, "stss")
        assertEquals(1, u32At(plain, stss + 12)); assertEquals(1, u32At(plain, stss + 16), "only the first sample is a key frame")
        val stco = find(plain, "stco")
        val mdat = find(plain, "mdat")
        assertEquals(mdat + 8L, u32At(plain, stco + 16), "the chunk points into the mdat")
        assertContentEquals(byteArrayOf(1, 2, 3, 4, 5), plain.copyOfRange(mdat + 8, plain.size))
        val mdhd = find(plain, "mdhd")
        assertEquals(6000, u32At(plain, mdhd + 24), "the track lasts its samples")
        assertContentEquals(byteArrayOf(9, 9, 9, 9), plain.copyOfRange(find(plain, "stsd") + 8, find(plain, "stsd") + 12))
    }

    @Test fun somethingElseIsPassedOver() {
        assertNull(plainMp4(init, byteArrayOf(0, 0, 0, 3, 1)))
        assertNull(plainMp4(byteArrayOf(1, 2, 3), fragment()))
    }

    private class FakeFeed : SegmentFeed {
        val queue = ArrayDeque<TimedSegment>()
        val restarts = mutableListOf<Long>()
        override fun next(waitMs: Long) = queue.removeFirstOrNull()
        override fun restart(positionMs: Long) { restarts += positionMs; queue.clear() }
        override fun close() {}
    }

    private class FakeStream(private val pts: MutableList<Long>) : NativeVideoStream {
        override val width = 16; override val height = 9; override val durationMs = 0L
        override fun readFrame(): NativeVideoRead = pts.removeFirstOrNull()?.let { NativeVideoRead.Frame(ByteArray(0), 16, 9, it) } ?: NativeVideoRead.Ended
        override fun seek(positionMs: Long) = false
        override fun close() {}
    }

    private class FakeBridge : NativeVideoBridge {
        val opened = mutableListOf<Int>()
        override val available = true
        override fun open(source: String, maxSize: Int): NativeVideoStream? = null
        override fun openSegment(bytes: ByteArray, fragmented: Boolean, maxSize: Int): NativeVideoStream {
            opened += bytes[0].toInt()
            return FakeStream(mutableListOf(40L, 80L))
        }
    }

    private fun segment(tag: Int, start: Long) = TimedSegment(start, 5_000L, byteArrayOf(tag.toByte()))

    @Test fun framesSitOnTheTimelineAndJumpsSkipOrRefetch() {
        val feed = FakeFeed().apply { queue += segment(1, 60_000L); queue += segment(2, 65_000L); queue += segment(3, 70_000L); queue += segment(4, 75_000L) }
        val bridge = FakeBridge()
        val stream = assertNotNull(SegmentedVodStream.open(bridge, feed, 640))
        assertEquals(60_000L, (stream.readFrame() as NativeVideoRead.Frame).ptsMs)
        assertEquals(60_040L, (stream.readFrame() as NativeVideoRead.Frame).ptsMs)
        assertEquals(NativeVideoRead.Pending, stream.readFrame())
        assertEquals(65_000L, (stream.readFrame() as NativeVideoRead.Frame).ptsMs)
        // A little ahead: segment 3 ends before the sound and is passed over unopened; nothing is fetched again.
        assertTrue(stream.seek(76_000L))
        repeat(3) { stream.readFrame() }
        assertEquals(listOf(1, 2, 4), bridge.opened)
        assertTrue(feed.restarts.isEmpty())
        // Far away: fetched again from there, once.
        assertTrue(stream.seek(3_600_000L)); assertTrue(stream.seek(3_601_000L))
        assertEquals(listOf(3_600_000L), feed.restarts)
        stream.close()
    }
}
