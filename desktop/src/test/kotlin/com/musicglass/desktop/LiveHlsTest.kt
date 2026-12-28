package com.musicglass.desktop

import java.io.ByteArrayOutputStream
import java.net.URI
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Desktop live streams (owner, 27 November 2026): the live-only route, without the network or the native decoder. */
class LiveHlsTest {
    private val base = URI("https://manifest.googlevideo.com/api/manifest/hls_variant/id/x/file/index.m3u8")

    @Test fun `only live songs get the live ticket and song tickets are unchanged`() {
        val song = SongItem("youtube:abcdefghijk", "Song", "A", "", 1000, RiffColors.raised, IntArray(36), emptyList(), scope = "guest")
        assertEquals("youtube:abcdefghijk", audioTicket(song))
        assertEquals("riff-live:abcdefghijk", audioTicket(song.copy(isLive = true)))
        val account = song.copy(scope = "account_" + "a".repeat(64))
        assertTrue(audioTicket(account).startsWith("riff-music:"))
        assertEquals("riff-live:abcdefghijk", audioTicket(account.copy(isLive = true)))
        assertEquals("abcdefghijk", liveTicketId("riff-live:abcdefghijk"))
        assertNull(liveTicketId("youtube:abcdefghijk"))
        assertNull(liveTicketId("riff-live:../../etc"))
        assertFailsWith<IllegalArgumentException> { liveTicket("bad id") }
    }

    @Test fun `manifest challenge is solved in the path and the token moves into it`(): Unit = runBlocking {
        val raw = "https://manifest.googlevideo.com/api/manifest/hls_variant/n/CHALLENGE/expire/1/file/index.m3u8?pot=TOKEN%3D&keep=1"
        val prepared = prepareLiveManifest(raw) { if (it == "CHALLENGE") "solved_1" else null }
        assertEquals("https://manifest.googlevideo.com/api/manifest/hls_variant/n/solved_1/expire/1/pot/TOKEN=/file/index.m3u8?keep=1", prepared)
        assertFailsWith<java.io.IOException> { prepareLiveManifest(raw) { null } }
        assertFailsWith<IllegalArgumentException> { prepareLiveManifest("https://example.com/x.m3u8") { "a" } }
    }

    @Test fun `an audio rendition is preferred, then audio-only, then full AAC, or the smallest when saving data`() {
        val rendition = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",DEFAULT=YES,URI="audio/index.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="a"
            v360/index.m3u8
        """.trimIndent()
        assertEquals(base.resolve("audio/index.m3u8"), pickLiveAudioPlaylist(base, rendition))
        val variants = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.4d401e,mp4a.40.2"
            v360/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=290000,CODECS="avc1.42c00b,mp4a.40.5"
            v144/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=50000,CODECS="avc1.42c00b"
            silent/index.m3u8
        """.trimIndent()
        assertEquals(base.resolve("v360/index.m3u8"), pickLiveAudioPlaylist(base, variants))
        assertEquals(base.resolve("v144/index.m3u8"), pickLiveAudioPlaylist(base, variants, saveData = true))
        val audioOnly = variants + "\n#EXT-X-STREAM-INF:BANDWIDTH=400000,CODECS=\"mp4a.40.2\"\naudio-only/index.m3u8"
        assertEquals(base.resolve("audio-only/index.m3u8"), pickLiveAudioPlaylist(base, audioOnly))
        val media = "#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXTINF:5.0,\nseg/1.ts"
        assertEquals(base, pickLiveAudioPlaylist(base, media))
        assertFailsWith<IllegalArgumentException> { pickLiveAudioPlaylist(base, "<html>") }
    }

    @Test fun `media playlist gives sequence, segments, target and end`() {
        val list = parseLiveMediaPlaylist(base, """
            #EXTM3U
            #EXT-X-TARGETDURATION:5
            #EXT-X-MEDIA-SEQUENCE:120
            #EXTINF:5.005,
            sq/120.ts
            #EXT-X-PROGRAM-DATE-TIME:2026-11-27T10:00:00Z
            #EXTINF:5.005,
            sq/121.ts
        """.trimIndent())
        assertEquals(5, list.targetDurationS); assertEquals(120, list.mediaSequence)
        assertEquals(listOf(base.resolve("sq/120.ts"), base.resolve("sq/121.ts")), list.segments)
        assertEquals(false, list.ended); assertNull(list.initSegment)
        assertTrue(parseLiveMediaPlaylist(base, "#EXTM3U\n#EXT-X-ENDLIST").ended)
    }

    @Test fun `TS segments become the AAC frames alone, across packet and segment boundaries`() {
        val audio1 = ByteArray(400) { (it % 251).toByte() }
        val audio2 = ByteArray(90) { (200 - it).toByte() }
        val stream = ts(audio1, audio2)
        val demuxer = TsAudioDemuxer()
        val out = ByteArrayOutputStream()
        // An uneven split: the second "segment" starts mid-packet, as a carried remainder.
        demuxer.segment(stream.copyOfRange(0, 188 * 4 + 50), out)
        demuxer.segment(stream.copyOfRange(188 * 4 + 50, stream.size), out)
        assertContentEquals(audio1 + audio2, out.toByteArray())
    }

    @Test fun `a sound-only segment is its AAC frames after the ID3 time stamp`() {
        val frames = byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0x50, 0x80.toByte(), 0x29, 0x7F, 0xFC.toByte(), 1, 2, 3)
        // An ID3 tag as YouTube sends it: ten bytes, then a frame of 63 (its size is written seven bits to a byte).
        val tag = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0x3F) + ByteArray(63)
        val out = ByteArrayOutputStream()
        TsAudioDemuxer().apply { segment(tag + frames, out); segment(frames, out) }
        assertContentEquals(frames + frames, out.toByteArray())
    }

    @Test fun `the better sound-only stream is taken, the small one with Data Saver`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:URI="small.m3u8",TYPE=AUDIO,GROUP-ID="233",NAME="Default",DEFAULT=YES,AUTOSELECT=YES
            #EXT-X-MEDIA:URI="good.m3u8",TYPE=AUDIO,GROUP-ID="234",NAME="Default",DEFAULT=YES,AUTOSELECT=YES
            #EXT-X-STREAM-INF:BANDWIDTH=546239,CODECS="avc1.4D4015,mp4a.40.5",AUDIO="233"
            low.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=630239,CODECS="avc1.4D4015,mp4a.40.2",AUDIO="234"
            high.m3u8
        """.trimIndent()
        assertEquals(base.resolve("good.m3u8"), pickLiveAudioPlaylist(base, master, signedOut = true))
        assertEquals(base.resolve("good.m3u8"), pickLiveAudioPlaylist(base, master))
        assertEquals(base.resolve("small.m3u8"), pickLiveAudioPlaylist(base, master, saveData = true, signedOut = true))
    }

    @Test fun `a station whose sound cannot be read says so at once`() {
        val list = "#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:0\n" + (0 until 4).joinToString("") { "#EXTINF:1.0,\nhttps://r1.googlevideo.com/$it\n" }
        val source = LiveHlsByteSource(URI("https://r1.googlevideo.com/x.m3u8"), fetch = { uri, _ -> if (uri.path.endsWith("m3u8")) list.toByteArray() else ByteArray(500) { 7 } }, stallMs = 60_000)
        val started = System.nanoTime()
        source.use { assertFailsWith<java.io.IOException> { it.readAt(0, ByteArray(10), 0, 10) } }
        assertTrue(System.nanoTime() - started < 10_000_000_000)
    }

    @Test fun `the live source follows the playlist, skips what it fell behind on and renews an expired manifest`() {
        val first = URI("https://r1.googlevideo.com/live/index.m3u8")
        val renewed = URI("https://r2.googlevideo.com/live/index.m3u8")
        var polls = 0
        var expiredOnce = false
        val segments = (0..20).associate { URI("https://r1.googlevideo.com/live/sq/$it.ts") to ts(ByteArray(100) { b -> it.toByte() }) } +
            (0..20).associate { URI("https://r2.googlevideo.com/live/sq/$it.ts") to ts(ByteArray(100) { b -> it.toByte() }) }
        fun playlist(host: String, from: Int) = "#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:$from\n" +
            (from until from + 4).joinToString("") { "#EXTINF:1.0,\nhttps://$host.googlevideo.com/live/sq/$it.ts\n" }
        val source = LiveHlsByteSource(first, fetch = { uri, _ ->
            when (uri) {
                first -> { polls++; if (polls == 2 && !expiredOnce) { expiredOnce = true; throw LiveHttpException(403) }; playlist("r1", 0).toByteArray() }
                renewed -> playlist("r2", 6).toByteArray()
                else -> segments.getValue(uri)
            }
        }, renew = { renewed }, stallMs = 5_000)
        source.use {
            val read = ByteArray(200)
            // Starts three segments behind the live edge: 1, 2, 3.
            assertEquals(100, it.readAt(0, read, 0, 100)); assertTrue(read.take(100).all { b -> b == 1.toByte() })
            assertEquals(100, it.readAt(100, read, 0, 100)); assertTrue(read.take(100).all { b -> b == 2.toByte() })
            assertEquals(100, it.readAt(200, read, 0, 100)); assertTrue(read.take(100).all { b -> b == 3.toByte() })
            // The expired manifest was renewed; its playlist starts at 6, so 4 and 5 are skipped.
            assertEquals(100, it.readAt(300, read, 0, 100)); assertTrue(read.take(100).all { b -> b == 6.toByte() })
            assertTrue(it.segmentsSkipped >= 2)
            assertEquals(-1, it.length())
            assertEquals(0L, it.durationMs)
        }
    }

    @Test fun `a station that keeps failing stops with an error instead of hanging`() {
        val source = LiveHlsByteSource(URI("https://r1.googlevideo.com/x.m3u8"), fetch = { _, _ -> throw LiveHttpException(403) }, renew = null, stallMs = 20_000)
        source.use { assertFailsWith<java.io.IOException> { it.readAt(0, ByteArray(10), 0, 10) } }
    }

    /** A minimal MPEG-TS: PAT, PMT (a video and an AAC stream), video filler, then one PES per audio payload. */
    private fun ts(vararg audio: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val pat = byteArrayOf(0, 0x00, 0xB0.toByte(), 13, 0, 1, 0xC1.toByte(), 0, 0, 0, 1, 0xF0.toByte(), 0x00, 0, 0, 0, 0)
        val pmt = byteArrayOf(0, 0x02, 0xB0.toByte(), 23, 0, 1, 0xC1.toByte(), 0, 0, 0xE1.toByte(), 0x00, 0xF0.toByte(), 0x00,
            0x1B, 0xE1.toByte(), 0x00, 0xF0.toByte(), 0x00, 0x0F, 0xE1.toByte(), 0x01, 0xF0.toByte(), 0x00, 0, 0, 0, 0)
        packets(out, 0x0000, pat); packets(out, 0x1000, pmt)
        packets(out, 0x0100, byteArrayOf(0, 0, 1, 0xE0.toByte(), 0, 0, 0x80.toByte(), 0, 0) + ByteArray(300) { 0x55 })
        for (payload in audio) {
            val pes = byteArrayOf(0, 0, 1, 0xC0.toByte(), 0, 0, 0x80.toByte(), 0x80.toByte(), 5, 0x21, 0, 1, 0, 1) + payload
            packets(out, 0x0101, pes)
            packets(out, 0x0100, byteArrayOf(0, 0, 1, 0xE0.toByte(), 0, 0, 0x80.toByte(), 0, 0) + ByteArray(40) { 0x66 })
        }
        return out.toByteArray()
    }

    private fun packets(out: ByteArrayOutputStream, pid: Int, data: ByteArray) {
        var at = 0; var first = true
        while (at < data.size) {
            val n = minOf(184, data.size - at)
            val header = byteArrayOf(0x47, ((if (first) 0x40 else 0) or (pid shr 8)).toByte(), (pid and 0xFF).toByte(), (if (n == 184) 0x10 else 0x30).toByte())
            out.write(header)
            if (n < 184) {
                val length = 183 - n
                out.write(length)
                if (length > 0) { out.write(0); repeat(length - 1) { out.write(0xFF) } }
            }
            out.write(data, at, n); at += n; first = false
        }
    }

    /** Ported from the phone (9cdbfe44): a challenge one player does not solve is asked of the next. */
    @Test fun aChallengeThatOnePlayerDoesNotSolveIsAskedOfTheNext() = kotlinx.coroutines.runBlocking {
        val asked = mutableListOf<String>()
        kotlin.test.assertEquals("n", solveWithPlayers(listOf({ "a" }, { error("no page") }, { "b" }, { "c" })) { asked += it; if (it == "b") "n" else null })
        kotlin.test.assertEquals(listOf("a", "b"), asked)
        kotlin.test.assertNull(solveWithPlayers(listOf({ "a" }, { "b" })) { null })
        kotlin.test.assertEquals("no page", runCatching { solveWithPlayers(listOf({ error("no page") })) { "n" } }.exceptionOrNull()?.message)
    }
}
