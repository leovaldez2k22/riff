package com.musicglass.desktop

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Step 13 of the revamp (25 December 2026): the album booklet, skipping talk in music videos, and world radio. */
class OutsideServicesTest {
    private val id = "dQw4w9WgXcQ"

    // --- talking in music videos

    private fun part(from: Double, to: Double, length: Double = 200.0, votes: Int = 3, action: String = "skip") =
        """{"category":"music_offtopic","actionType":"$action","segment":[$from,$to],"videoDuration":$length,"votes":$votes}"""
    private fun answer(vararg parts: String) = """[{"videoID":"other123456","segments":[${part(1.0, 90.0)}]},{"videoID":"$id","segments":[${parts.joinToString(",")}]}]"""

    @Test fun `only a piece of the video's fingerprint is sent`() {
        assertTrue(talkPartsAddress(id).startsWith("https://sponsor.ajay.app/api/skipSegments/" + videoFingerprint(id).take(5) + "?"))
        assertFalse(talkPartsAddress(id).contains(id)); assertFalse(talkPartsAddress(id).contains(videoFingerprint(id).take(6)))
        assertTrue(openDataDestination(URI(talkPartsAddress(id))))
    }

    @Test fun `parts of this video in this length are kept and nothing else`() {
        val found = talkParts(answer(part(150.0, 200.0), part(0.0, 4.013), part(20.0, 30.0, length = 240.0), part(40.0, 50.0, votes = -2), part(60.0, 70.0, action = "mute"), part(80.0, 80.5)), id, 200_000)
        assertEquals(listOf(TalkPart(0, 4_013), TalkPart(150_000, 200_000)), found)
        assertTrue(talkParts("[]", id, 200_000).isEmpty())
    }

    @Test fun `a part is passed over, and talking up to the end ends the song`() {
        val parts = listOf(TalkPart(0, 4_000), TalkPart(150_000, 200_000))
        assertEquals(4_000L, talkSkip(parts, 100, 200_000)?.second)
        assertNull(talkSkip(parts, 3_800, 200_000)); assertNull(talkSkip(parts, 90_000, 200_000))
        assertEquals(199_700L, talkSkip(parts, 151_000, 200_000)?.second)
    }

    // --- the album booklet

    private fun release(id: Int, title: String, artist: String, tracks: Int, date: String, score: Int = 100) =
        """{"id":"00000000-0000-0000-0000-00000000000$id","score":$score,"title":"$title","date":"$date","track-count":$tracks,"artist-credit":[{"name":"$artist","artist":{"name":"$artist"}}]}"""

    @Test fun `only the same album by the same artist with as many songs counts`() {
        val text = """{"releases":[${release(1, "Parachutes", "Coldplay", 10, "2001")},${release(2, "Parachutes", "Coldplay", 10, "2000-07-10")},${release(3, "Parachutes", "Coldplay", 12, "2000")},
            ${release(4, "Parachutes", "Someone", 10, "2000")},${release(5, "Parachutes Live", "Coldplay", 10, "2000")},${release(6, "Parachutes", "Coldplay", 10, "1999", score = 60)}]}"""
        assertEquals(listOf("2000-07-10", "2001"), sleeveReleases(text, "Parachutes (Deluxe Edition)", "coldplay", 10).map { it.date })
        assertFalse(sleeveSearch("Say \"Hi\"", "A").contains("%22Hi%22%22"))
        assertTrue(metadataDestination(URI(sleeveSearch("Parachutes", "Coldplay"))))
    }

    private fun picture(types: String, n: Int) = """{"types":[$types],"approved":true,"image":"http://coverartarchive.org/release/x/$n.jpg","thumbnails":{"250":"http://coverartarchive.org/release/x/$n-250.jpg","500":"http://coverartarchive.org/release/x/$n-500.jpg","1200":"http://coverartarchive.org/release/x/$n-1200.jpg"}}"""

    @Test fun `the booklet comes first, the front is left out and pictures of another host are refused`() {
        val pages = sleevePages("""{"images":[${picture("\"Front\"", 1)},${picture("\"Medium\"", 2)},${picture("\"Back\"", 3)},${picture("\"Booklet\"", 4)},${picture("\"Booklet\"", 5)},${picture("", 6)},
            {"types":["Back"],"thumbnails":{"250":"https://example.com/a.jpg"}}]}""")
        assertEquals(listOf("Booklet", "Booklet", "Back", "Disc"), pages.map { it.kind })
        assertEquals("https://coverartarchive.org/release/x/4-1200.jpg", pages.first().large)
    }

    @Test fun `a sleeve is asked for once and remembered, also when there is none`() = runBlocking {
        var asked = 0
        val folder = Files.createTempDirectory("sleeves").toFile()
        val books = AlbumBooklets(folder, { asked++; """{"releases":[${release(1, "Parachutes", "Coldplay", 10, "2000")}]}""" }, { asked++; """{"images":[${picture("\"Back\"", 3)}]}""" })
        assertEquals(1, books.find("Parachutes", "Coldplay", 10).size); assertEquals(1, books.find("Parachutes", "Coldplay", 10).size)
        assertEquals(2, asked)
        val none = AlbumBooklets(folder, { asked++; """{"releases":[]}""" }, { asked++; null })
        assertTrue(none.find("Nothing", "Nobody", 9).isEmpty()); assertTrue(none.find("Nothing", "Nobody", 9).isEmpty())
        assertEquals(3, asked); folder.deleteRecursively(); Unit
    }

    // --- radio stations of the world

    private val station = "0a1b2c3d-1111-2222-3333-444455556666"
    private fun row(id: String = station, codec: String = "MP3", hls: Int = 0, ok: Int = 1) =
        """{"stationuuid":"$id","name":" Radio  One ","country":"The Netherlands","tags":"pop,top 40,x","codec":"$codec","hls":$hls,"lastcheckok":$ok,"bitrate":128}"""

    @Test fun `only stations that answer and that Riff can read are listed`() {
        val found = worldStations("[${row()},${row(id = station.replace('0', '1'), codec = "UNKNOWN")},${row(id = station.replace('0', '2'), hls = 1)},${row(id = station.replace('0', '3'), ok = 0)},${row(id = "x")}]").single()
        assertEquals("Radio One", found.name); assertEquals("Netherlands \u00b7 pop, top 40 \u00b7 128 kbps", found.line)
        assertTrue(openDataDestination(URI("https://de1.api.radio-browser.info" + stationsPath(StationQuery("NL", "Hip hop", "a&b=c"), 60))))
        assertFalse(stationsPath(StationQuery(name = "a&b=c"), 0).contains("b=c"))
    }

    @Test fun `a station plays as live sound through its own ticket and is kept with the session`() {
        val song = WorldStation(station, "Radio One", "Netherlands").song()
        assertTrue(song.isLive)
        assertEquals(station, stationTicketId(audioTicket(song)))
        assertNull(liveTicketId(audioTicket(song))); assertNull(stationTicketId("riff-station:../../x"))
        assertEquals(DurableAudioSource.Provider("station:$station"), describeAudioSource(song.playbackSource))
        assertEquals(listOf("play"), songActions(song, ActionContext({})).map { it.id })
    }

    @Test fun `another server is asked when one does not answer`() = runBlocking {
        val asked = ArrayList<String>()
        val radio = WorldRadio({ url -> asked += URI(url).host; if (asked.size == 1) throw IOException("down") else """{"ok":true,"url":"http://radio.example/stream"}""" }, { listOf("de1.api.radio-browser.info", "nl1.api.radio-browser.info") })
        assertEquals("http://radio.example/stream", radio.address(station)); assertEquals(2, asked.size)
    }

    @Test fun `a station may never point into the home network`() {
        fun at(vararg bytes: Int) = { _: String -> arrayOf(InetAddress.getByAddress(ByteArray(bytes.size) { bytes[it].toByte() })) }
        checkedStationAddress(URI("http://radio.example/a"), at(93, 184, 216, 34))
        listOf(at(127, 0, 0, 1), at(192, 168, 1, 1), at(10, 0, 0, 1), at(169, 254, 1, 1), at(0xFD, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)).forEach { look ->
            assertThrows(IllegalArgumentException::class.java) { checkedStationAddress(URI("http://radio.example/a"), look) }
        }
        assertThrows(IllegalArgumentException::class.java) { checkedStationAddress(URI("file:///c:/a"), at(93, 184, 216, 34)) }
        assertEquals("https://a.example/s", streamInPlaylist("[playlist]\nFile1=https://a.example/s\n")); assertEquals("http://b.example", streamInPlaylist("#EXTM3U\nhttp://b.example"))
    }

    @Test fun `a station's sound is handed on and called again after it hung up`() {
        var calls = 0
        val source = StationByteSource(URI("http://radio.example/a"), open = { calls++; if (calls <= 2) ByteArrayInputStream(ByteArray(1_000) { calls.toByte() }) else throw IOException("gone") }, stallMs = 20_000)
        source.use {
            val out = ByteArray(1_500); var got = 0
            while (got < out.size) got += it.readAt(got.toLong(), out, got, out.size - got)
            assertEquals(1, out[999].toInt()); assertEquals(2, out[1_000].toInt()); assertEquals(-1L, it.length())
        }
        assertThrows(IllegalStateException::class.java) { source.readAt(0, ByteArray(1), 0, 1) }
    }

    @Test fun `a station that never answers says so`() {
        StationByteSource(URI("http://radio.example/a"), open = { throw IOException("refused") }).use { source ->
            assertThrows(IOException::class.java) { source.readAt(0, ByteArray(4), 0, 4) }
        }
    }
}
