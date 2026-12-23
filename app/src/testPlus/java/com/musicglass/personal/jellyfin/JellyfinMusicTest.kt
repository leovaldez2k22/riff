package com.musicglass.personal.jellyfin

import com.musicglass.personal.HistoryEntry
import com.musicglass.personal.PlaybackSnapshot
import com.musicglass.personal.SavedQueueItem
import com.musicglass.personal.SnapshotDecode
import com.musicglass.personal.decodePlaybackSnapshotDetailed
import com.musicglass.personal.encodePlaybackSnapshot
import com.musicglass.personal.fromCatalog
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.playableId
import com.musicglass.personal.queueKinds
import com.musicglass.personal.validHistoryEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A server's music: what is read of it, how it is played, and that its songs stay apart from YouTube's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JellyfinMusicTest {
    private var direct = true
    private val server = StandInServer(::answer)
    private val account = JellyfinAccount(JellyfinServer("s1", "Den", server.url, "12.4.0"), "u1", "Ann", false, "token-123456")
    private val music = JellyfinMusic(JellyfinApi(JellyfinDevice("d", "Phone", "1.0")), account)
    @After fun stop() = server.close()

    private fun song(n: Int, extra: String = "") = """{"Type":"Audio","Id":"song$n","Name":"Song $n","Artists":["Ann","Bob"],"Album":"First","AlbumId":"al1","AlbumPrimaryImageTag":"tag1","RunTimeTicks":400000000$extra}"""
    private fun answer(it: Asked): Said = when {
        it.auth?.contains("Token=\"token-123456\"") != true -> Said(401)
        it.path == "/Items/song1/PlaybackInfo" -> Said(200, """{"MediaSources":[{"Id":"m1","SupportsDirectPlay":$direct,"TranscodingUrl":"/audio/a-b/master.m3u8?DeviceId=d&ApiKey=token-123456&Tag=x"}]}""")
        it.path == "/Artists/AlbumArtists" -> Said(200, """{"Items":[{"Id":"ar1","Name":"Ann","ImageTags":{}}],"TotalRecordCount":1}""")
        it.path == "/Playlists/p1/Items" -> Said(200, """{"Items":[${song(2)},{"Type":"Movie","Id":"mv","Name":"A film"},${song(1)}],"TotalRecordCount":3}""")
        it.path == "/Items" && "includeItemTypes=Playlist" in it.query!! -> Said(200, """{"Items":[{"Id":"p1","Name":"Mine","MediaType":"Audio","ImageTags":{"Primary":"tag9"}},{"Id":"p2","Name":"Films","MediaType":"Video"}],"TotalRecordCount":2}""")
        it.path == "/Items" && "includeItemTypes=MusicAlbum" in it.query!! -> Said(200, """{"Items":[{"Id":"al1","Name":"First","AlbumArtist":"Ann","ProductionYear":2024,"ImageTags":{"Primary":"tag1"}},{"Id":"bad id","Name":"x"},{"Id":"al2"}],"TotalRecordCount":120}""")
        it.path == "/Items" -> Said(200, """{"Items":[${song(1, ",\"ImageTags\":{\"Primary\":\"own\"}")},${song(2)}],"TotalRecordCount":2}""")
        else -> Said(404)
    }

    @Test fun albumsArtistsAndPlaylistsAreCards() {
        val albums = music.cards(JellyfinShelf.Albums); assertEquals(listOf(JellyfinCard("al1", "First", "Ann · 2024", "${server.url}/Items/al1/Images/Primary?maxWidth=720&quality=90&tag=tag1", JellyfinShelf.Albums)), albums.items); assertEquals(120, albums.total)
        assertEquals("Ann", music.cards(JellyfinShelf.Artists).items.single().title); assertEquals(listOf("Mine"), music.cards(JellyfinShelf.Playlists).items.map { it.title })
    }
    @Test fun aSongCarriesItsServersMarkAndItsCover() {
        val (one, two) = music.songsIn("al1", JellyfinShelf.Albums); assertEquals("jf:s1:song1", one.videoId); assertEquals("Ann, Bob", one.artist); assertEquals(40_000L, one.durationMs); assertNull(one.artistId); assertNull(one.albumId)
        assertTrue(one.artworkUrl!!.endsWith("/Items/song1/Images/Primary?maxWidth=720&quality=90&tag=own")); assertTrue(two.artworkUrl!!.contains("/Items/al1/Images/Primary"))
        assertEquals(listOf("Song 2", "Song 1"), music.songsIn("p1", JellyfinShelf.Playlists).map { it.title })
    }
    @Test fun theTokenIsInNoAddress() {
        music.songs(); music.sound("song1"); assertTrue(server.asked.none { "token-123456" in it.uri.toString() }); assertTrue(music.songs().items.none { "token" in it.artworkUrl.orEmpty() })
        assertEquals(JellyfinSound("${server.url}/Audio/song1/stream?static=true&mediaSourceId=m1", false), music.sound("song1"))
        direct = false; assertEquals(JellyfinSound("${server.url}/audio/a-b/master.m3u8?DeviceId=d&Tag=x", true), music.sound("song1"))
        assertEquals("/a?b=1", withoutToken("/a?b=1&ApiKey=x")); assertEquals("/a?b=1", withoutToken("/a?api_key=x&b=1")); assertEquals("/a", withoutToken("/a?ApiKey=x"))
    }
    @Test fun aListIsReadPartByPartAndSaysWhatWentWrong() = runBlocking {
        val parts = JellyfinParts(Dispatchers.IO) { from -> if (from == 200) throw JellyfinException(JellyfinTrouble.Unreachable) else JellyfinPage(listOf(from), 300) }
        parts.more(); parts.more(); assertEquals(listOf(0, 100), parts.items); assertFalse(parts.whole); parts.more(); assertEquals(JellyfinTrouble.Unreachable.said(), parts.trouble); assertEquals(listOf(0, 100), parts.items)
        val one = JellyfinParts(Dispatchers.IO) { JellyfinPage(listOf("a"), 0) }; one.more(); one.more(); assertEquals(listOf("a"), one.items); assertTrue(one.whole)
    }
    @Test fun aServersSongIsNeverTakenForOneOfYouTubes() {
        val id = JellyfinId("s1", "song1").toString(); assertEquals(JellyfinId("s1", "song1"), JellyfinId.of(id)); assertNull(JellyfinId.of("yt:abcdefghijk")); assertNull(JellyfinId.of("jf:s1:../x"))
        assertEquals(id, mediaIdOf(id)); assertEquals("yt:abcdefghijk", mediaIdOf("abcdefghijk")); assertTrue(fromCatalog(id)); assertTrue(playableId(id)); assertFalse(playableId("jf:s1")); assertFalse(playableId("jf:s1:a b"))
        val play = HistoryEntry(id, "Song", "Ann", null, 1, eventId = "11111111-1111-1111-1111-111111111111"); assertTrue(validHistoryEvent(play)); assertNull(play.videoId); assertEquals(id, play.track()!!.videoId)
        assertEquals(1, queueKinds(listOf("yt:a", "local:1")).size); assertEquals(2, queueKinds(listOf("yt:a", id)).size)
    }
    @Test fun aSavedQueueKeepsAServersSong() {
        val id = "jf:s1:song1"; val saved = PlaybackSnapshot(listOf(SavedQueueItem(id, "Song", "Ann", null), SavedQueueItem("yt:abcdefghijk", "Other", "Bob", null)), 0, 5_000)
        val read = decodePlaybackSnapshotDetailed(encodePlaybackSnapshot(saved)) as SnapshotDecode.Ok; assertEquals(listOf(id, "yt:abcdefghijk"), read.snapshot.queue.map { it.mediaId })
        assertTrue(decodePlaybackSnapshotDetailed(encodePlaybackSnapshot(saved).replace("jf:s1:song1", "jf:s1:so ng")) is SnapshotDecode.Invalid)
    }
}
