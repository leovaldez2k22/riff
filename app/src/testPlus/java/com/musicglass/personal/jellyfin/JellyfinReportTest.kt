package com.musicglass.personal.jellyfin

import com.musicglass.personal.jellyfin.JellyfinReport.What
import com.musicglass.personal.watch.PartKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a server is told of playing, and what else it knows of a song or a film. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JellyfinReportTest {
    private val told = mutableListOf<String>()
    private val report = JellyfinReport { id, what, place, paused -> told += "${id.item} $what $place${if (paused) " paused" else ""}" }

    @Test fun aSongIsBegunFollowedAndLeft() {
        report.tick("jf:s:a", 0, playing = false, now = 0); assertTrue(told.isEmpty())
        report.tick("jf:s:a", 100, true, 5_000); report.tick("jf:s:a", 5_100, true, 10_000); report.tick("jf:s:a", 10_100, true, 15_000)
        report.tick("jf:s:a", 12_000, false, 20_000); report.tick("jf:s:a", 12_000, false, 25_000); report.tick("jf:s:a", 12_500, true, 30_000)
        report.tick("yt:abcdefghijk", 0, true, 35_000); report.tick("yt:abcdefghijk", 9, true, 40_000)
        assertEquals(listOf("a Began 100", "a Goes 10100", "a Goes 12000 paused", "a Goes 12500", "a Over 12500 paused"), told)
    }
    @Test fun oneThatOnlyWaitedIsNotSpokenOf() {
        report.tick("jf:s:a", 0, false, 0); report.tick("jf:s:b", 7, true, 5_000); report.tick(null, 0, false, 10_000)
        assertEquals(listOf("b Began 7", "b Over 7 paused"), told)
        assertEquals("""{"ItemId":"b","PositionTicks":70000,"IsPaused":false,"CanSeek":true,"PlayMethod":"DirectPlay"}""", JellyfinReport.said("b", 7, false).toString())
    }

    @Test fun lyricsKeepTheirTimesOnlyWhereAllHaveThem() {
        val timed = lyricsOf(listOf("Second" to 10_000L, " First " to 1_000L, "" to 5_000L), 30_000)!!
        assertEquals(listOf("First", "Second"), timed.lines.map { it.text }); assertEquals(listOf(1_000L, 10_000L), timed.lines.map { it.startMs }); assertEquals(listOf(10_000L, 30_000L), timed.lines.map { it.endMs })
        assertFalse(lyricsOf(listOf("One" to null, "Two" to 4L), 30_000)!!.timed); assertNull(lyricsOf(listOf("" to null), 1))
    }

    private val server = StandInServer { when {
        it.path == "/MediaSegments/f1" -> Said(200, """{"Items":[{"Id":"p1","Type":"Intro","StartTicks":50000,"EndTicks":900000},{"Id":"p2","Type":"Unknown","StartTicks":0,"EndTicks":9},{"Id":"p3","Type":"Outro","StartTicks":9000000,"EndTicks":9000000}]}""")
        it.path == "/Items" && "includeItemTypes=Audio&" in it.query.orEmpty() -> Said(200, """{"Items":[{"Type":"Audio","Id":"a1","Name":"A song"}],"TotalRecordCount":1}""")
        it.path == "/Items" && "MusicArtist" in it.query.orEmpty() -> Said(200, """{"Items":[{"Type":"MusicArtist","Id":"r1","Name":"A band"},{"Type":"MusicAlbum","Id":"b1","Name":"An album"},{"Type":"Book","Id":"k1","Name":"A book"}]}""")
        it.path == "/Items" -> Said(200, """{"Items":[{"Type":"Series","Id":"s1","Name":"A series"},{"Type":"Movie","Id":"f1","Name":"A film"}]}""")
        else -> Said(404) } }
    @After fun stop() = server.close()
    private val api = JellyfinApi(JellyfinDevice("d", "Phone", "1.0")); private val account = JellyfinAccount(JellyfinServer("s1", "Den", server.url, "12.4.0"), "u1", "Ann", false, "token-123456")

    @Test fun wordsFindMusicAndFilms() {
        val found = JellyfinMusic(api, account).find("a & b"); assertEquals(listOf("jf:s1:a1"), found.songs.map { it.videoId }); assertEquals(listOf(JellyfinShelf.Artists to "A band", JellyfinShelf.Albums to "An album"), found.cards.map { it.shelf to it.title })
        assertEquals(listOf(JellyfinKind.Series, JellyfinKind.Film), JellyfinVideos(api, account).find("a").map { it.kind }); assertTrue(server.asked.any { "searchTerm=a & b" in it.query.orEmpty() })
    }
    @Test fun onlyKnownPartsWithALengthAreSkipped() {
        val part = JellyfinVideos(api, account).parts("f1").single(); assertEquals(PartKind.Intro, part.kind); assertEquals(5L, part.startMs); assertEquals(90L, part.endMs)
    }
}
