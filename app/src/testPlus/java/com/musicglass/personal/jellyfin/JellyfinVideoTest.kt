package com.musicglass.personal.jellyfin

import com.musicglass.personal.watch.asVideo
import com.musicglass.personal.watch.watchPicture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A server's films and series: what is read of them, and how one is played. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JellyfinVideoTest {
    private var direct = true; private var asked = ""
    private val server = StandInServer(::answer)
    private val videos = JellyfinVideos(JellyfinApi(JellyfinDevice("d", "Phone", "1.0")), JellyfinAccount(JellyfinServer("s1", "Den", server.url, "12.4.0"), "u1", "Ann", false, "token-123456"))
    @After fun stop() = server.close()

    private val film = """{"Type":"Movie","Id":"f1","Name":"A film","ProductionYear":2020,"RunTimeTicks":6000000000,"OfficialRating":"PG","CommunityRating":7.26,"Genres":["Drama","War"],"Overview":"About it.","UserData":{"PlaybackPositionTicks":1500000000,"Played":false}}"""
    private fun episode(n: Int) = """{"Type":"Episode","Id":"e$n","Name":"Part $n","SeriesName":"A series","SeriesId":"sh1","ParentIndexNumber":1,"IndexNumber":$n,"RunTimeTicks":600000000,"UserData":{"Played":${n == 1}}}"""
    private fun answer(it: Asked): Said = when {
        it.auth?.contains("Token=\"token-123456\"") != true -> Said(401)
        it.path == "/Items/f1/PlaybackInfo" -> { asked = it.body; Said(200, """{"MediaSources":[{"Id":"m1","SupportsDirectPlay":$direct,"TranscodingUrl":"/videos/a-b/master.m3u8?x=1&ApiKey=token-123456","MediaStreams":[{"Type":"Video"},{"Type":"Subtitle","DeliveryMethod":"External","DeliveryUrl":"/Videos/f1/m1/Subtitles/2/0/Stream.vtt?ApiKey=token-123456","Language":"eng","DisplayTitle":"English","IsDefault":true},{"Type":"Subtitle","DeliveryMethod":"Embed"}]}]}""") }
        it.path == "/Items/f1" -> Said(200, film)
        it.path == "/Shows/sh1/Seasons" -> Said(200, """{"Items":[{"Id":"se1","Name":"Season 1"},{"Id":"no good","Name":"x"}]}""")
        it.path == "/Shows/sh1/Episodes" -> Said(200, """{"Items":[${episode(1)},${episode(2)}],"TotalRecordCount":2}""")
        it.path == "/Items" || it.path == "/UserItems/Resume" -> Said(200, """{"Items":[$film,{"Type":"Audio","Id":"a","Name":"A song"}],"TotalRecordCount":40}""")
        else -> Said(404)
    }

    @Test fun aFilmIsReadWithThePlaceItWasLeftAt() {
        val one = videos.one("f1"); assertEquals("jf:s1:f1", one.id); assertEquals(600, one.seconds); assertEquals(150_000L, one.placeMs); assertEquals(25, one.part); assertEquals("Drama, War", one.genres); assertEquals("PG", one.rating)
        val all = videos.all(JellyfinKind.Film); assertEquals(listOf("A film"), all.items.map { it.title }); assertEquals(40, all.total); assertEquals(1, videos.resume().size)
        val shown = one.asVideo(); assertEquals("jf:s1:f1", shown.id); assertEquals(25, shown.watched); assertEquals("2020", shown.views)
    }
    @Test fun aSeriesHasSeasonsAndEpisodesInOrder() {
        assertEquals(listOf(JellyfinSeason("se1", "Season 1")), videos.seasons("sh1"))
        val (one, two) = videos.episodes("sh1", "se1"); assertEquals(100, one.part); assertEquals(0, two.part); assertEquals("A series · Season 1, episode 2", two.asVideo().channel); assertEquals("sh1", two.seriesId)
    }
    @Test fun aFilmPlaysAsItIsOrConvertedAndNoAddressHasTheToken() {
        val all = { _: String -> true }
        val plain = videos.stream("f1", jellyfinProfile(has = all)); assertEquals("${server.url}/Videos/f1/stream?static=true&mediaSourceId=m1", plain.url); assertFalse(plain.converted)
        assertEquals(listOf(JellyfinWords("${server.url}/Videos/f1/m1/Subtitles/2/0/Stream.vtt", "eng", "English", true)), plain.words); assertTrue(asked.contains("hevc")); assertTrue(asked.contains("eac3"))
        direct = false; val made = videos.stream("f1", jellyfinProfile { false }); assertTrue(made.converted); assertEquals("${server.url}/videos/a-b/master.m3u8?x=1", made.url)
        assertFalse(asked.contains("hevc")); assertFalse(asked.contains("eac3")); assertTrue(asked.contains("h264")); assertTrue(server.asked.none { "token-123456" in it.uri.toString() })
    }
    @Test fun aYouTubeVideoKeepsYouTubesPicture() { assertEquals("https://i.ytimg.com/vi/abcdefghijk/hq720.jpg", watchPicture("abcdefghijk")); assertEquals("", watchPicture("jf:unknown:x")) }
}
