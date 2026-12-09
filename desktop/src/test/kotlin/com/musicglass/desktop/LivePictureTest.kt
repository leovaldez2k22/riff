package com.musicglass.desktop

import java.io.ByteArrayOutputStream
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Owner, 9 December 2026 ("do the live picture too, fix the native decoder"): how a live station's picture is prepared
 * for Media Foundation, without the network or the native decoder.
 */
class LivePictureTest {
    private val base = URI("https://manifest.googlevideo.com/api/manifest/hls_variant/id/x/file/index.m3u8")

    @Test fun `the section CRC is MPEG-2's`() {
        assertEquals(0x0376E6E7, mpegCrc32("123456789".toByteArray()))
    }

    @Test fun `the tallest picture that fits is picked, else the smallest, never sound alone`() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=4000000,CODECS="avc1.4d4028,mp4a.40.2",RESOLUTION=1920x1080
            hd1080.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS="avc1.4d401f,mp4a.40.2",RESOLUTION=1280x720
            hd720.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.4d401e,mp4a.40.2",RESOLUTION=854x480
            sd480.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS="mp4a.40.2"
            audio.m3u8
        """.trimIndent()
        assertEquals(base.resolve("hd720.m3u8"), pickLiveVideoPlaylist(base, master, 720))
        assertEquals(base.resolve("sd480.m3u8"), pickLiveVideoPlaylist(base, master, 600))
        assertEquals(base.resolve("sd480.m3u8"), pickLiveVideoPlaylist(base, master, 144))
        val soundOnly = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS=\"mp4a.40.2\"\naudio.m3u8"
        assertNull(pickLiveVideoPlaylist(base, soundOnly, 720))
        val media = "#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXTINF:5.0,\nseg1.ts"
        assertEquals(base, pickLiveVideoPlaylist(base, media, 720))
    }

    @Test fun `a segment keeps only its video, with a made clock and its times near zero`() {
        val onAir = 52_703L * 90_000L
        val segment = packets(
            pat(),
            pmt(),
            pes(AUDIO, 0xC0, onAir),
            pes(VIDEO, 0xE0, onAir),
            pes(AUDIO, 0xC0, onAir + 3_000),
            pes(VIDEO, 0xE0, onAir + 3_000),
        )
        val out = ByteArrayOutputStream()
        TsVideoOnly().segment(segment, out)
        val kept = out.toByteArray().toList().chunked(188).map { it.toByteArray() }

        assertTrue(kept.none { pidOf(it) == AUDIO }, "the sound's packets are left out")
        // The program table lists the video alone, names the made clock's PID, and its CRC holds.
        val table = kept.single { pidOf(it) == PMT }
        val t = 5
        val length = ((table[t + 1].toInt() and 0x0F) shl 8) or (table[t + 2].toInt() and 0xFF)
        assertEquals(0, mpegCrc32(table.copyOfRange(t, t + 3 + length)), "CRC over the section and its CRC is zero")
        assertEquals(CLOCK, ((table[t + 8].toInt() and 0x1F) shl 8) or (table[t + 9].toInt() and 0xFF))
        assertEquals(13 + 5, length, "one stream left in the table")
        assertEquals(0x1B, table[t + 12].toInt() and 0xFF)
        // Three clocks lock Media Foundation's clock before the first frame, then one goes ahead of every frame.
        val order = kept.map { pidOf(it) }
        assertEquals(listOf(PAT, PMT, CLOCK, CLOCK, CLOCK, CLOCK, VIDEO, CLOCK, VIDEO), order)
        val clocks = kept.filter { pidOf(it) == CLOCK }.map(::pcrOf)
        assertEquals(clocks.sorted(), clocks, "the made clock only moves on")
        // The first frame lands one second after zero, the next 1/30 s later.
        val frames = kept.filter { pidOf(it) == VIDEO }.map(::ptsOf)
        assertEquals(listOf(90_000L, 93_000L), frames)
        assertTrue(clocks.last() < frames.last(), "a frame's clock comes before it is due")
    }

    @Test fun `every segment is read on its own, from near zero again`() {
        val filter = TsVideoOnly()
        val first = ByteArrayOutputStream().also { filter.segment(packets(pat(), pmt(), pes(VIDEO, 0xE0, 1_000_000L)), it) }
        val second = ByteArrayOutputStream().also { filter.segment(packets(pat(), pmt(), pes(VIDEO, 0xE0, 1_450_000L)), it) }
        fun firstFrame(out: ByteArrayOutputStream) =
            out.toByteArray().toList().chunked(188).map { it.toByteArray() }.first { pidOf(it) == VIDEO }.let(::ptsOf)
        assertEquals(90_000L, firstFrame(first))
        assertEquals(90_000L, firstFrame(second))
    }

    private fun packets(vararg each: ByteArray): ByteArray = each.fold(ByteArray(0)) { all, p -> all + p }

    private fun packet(pid: Int, start: Boolean, payload: ByteArray): ByteArray {
        val p = ByteArray(188) { 0xFF.toByte() }
        p[0] = 0x47
        p[1] = ((if (start) 0x40 else 0) or ((pid shr 8) and 0x1F)).toByte()
        p[2] = pid.toByte()
        p[3] = 0x10
        System.arraycopy(payload, 0, p, 4, payload.size)
        return p
    }

    private fun section(body: ByteArray): ByteArray {
        val crc = mpegCrc32(body)
        return byteArrayOf(0) + body + byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte())
    }

    private fun pat(): ByteArray = packet(PAT, true, section(byteArrayOf(
        0x00, 0xB0.toByte(), 13, 0x00, 0x01, 0xC1.toByte(), 0, 0,
        0x00, 0x01, (0xE0 or (PMT shr 8)).toByte(), PMT.toByte(),
    )))

    /** A program table as YouTube's: AAC and H.264, and no PCR (PID 0x1FFF). */
    private fun pmt(): ByteArray = packet(PMT, true, section(byteArrayOf(
        0x02, 0xB0.toByte(), 23, 0x00, 0x01, 0xC1.toByte(), 0, 0,
        0xFF.toByte(), 0xFF.toByte(), 0xF0.toByte(), 0x00,
        0x0F, (0xE0 or (AUDIO shr 8)).toByte(), AUDIO.toByte(), 0xF0.toByte(), 0x00,
        0x1B, (0xE0 or (VIDEO shr 8)).toByte(), VIDEO.toByte(), 0xF0.toByte(), 0x00,
    )))

    /** A PES header carrying [pts] alone. */
    private fun pes(pid: Int, stream: Int, pts: Long): ByteArray = packet(pid, true, byteArrayOf(
        0, 0, 1, stream.toByte(), 0, 0, 0x84.toByte(), 0x80.toByte(), 5,
        (0x21 or ((pts shr 29).toInt() and 0x0E)).toByte(), (pts shr 22).toByte(), (((pts shr 14).toInt() and 0xFE) or 1).toByte(),
        (pts shr 7).toByte(), (((pts shl 1).toInt() and 0xFE) or 1).toByte(),
    ))

    private fun pidOf(p: ByteArray) = ((p[1].toInt() and 0x1F) shl 8) or (p[2].toInt() and 0xFF)

    private fun pcrOf(p: ByteArray): Long = ((p[6].toLong() and 0xFF) shl 25) or ((p[7].toLong() and 0xFF) shl 17) or
        ((p[8].toLong() and 0xFF) shl 9) or ((p[9].toLong() and 0xFF) shl 1) or ((p[10].toLong() and 0x80) shr 7)

    private fun ptsOf(p: ByteArray): Long {
        val at = 4 + 9
        return ((p[at].toLong() and 0x0E) shl 29) or ((p[at + 1].toLong() and 0xFF) shl 22) or ((p[at + 2].toLong() and 0xFE) shl 14) or
            ((p[at + 3].toLong() and 0xFF) shl 7) or ((p[at + 4].toLong() and 0xFE) shr 1)
    }

    private companion object {
        const val PAT = 0
        const val PMT = 0x1000
        const val VIDEO = 0x100
        const val AUDIO = 0x101
        const val CLOCK = 0x1F00
    }
}
