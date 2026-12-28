package com.musicglass.personal.watch

import com.musicglass.personal.EpisodePlace
import com.musicglass.personal.LyricLine
import com.musicglass.personal.ProviderTrack
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchMusicTest {
    private fun json(text: String) = Json.parseToJsonElement(text)
    private fun kind(said: String?) = readMusicKind(json(if (said == null) """{"videoDetails":{"videoId":"a"}}""" else """{"videoDetails":{"musicVideoType":"MUSIC_VIDEO_TYPE_$said"}}"""))
    @Test fun whatYouTubeMusicCallsAVideo() { assertEquals(listOf(MusicKind.Official, MusicKind.Song, MusicKind.Fan, MusicKind.Episode, MusicKind.None), listOf("OMV", "ATV", "UGC", "PODCAST_EPISODE", null).map(::kind)); assertEquals("A kind that is new is music all the same", MusicKind.Fan, kind("OFFICIAL_SOURCE_MUSIC")) }
    @Test fun theAlbumHasARecordingOfItsOwn() {
        fun one(id: String, kind: String) = """{"playlistPanelVideoRenderer":{"videoId":"$id","navigationEndpoint":{"watchEndpoint":{"watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_$kind"}}}}}}"""
        fun pair(a: String, b: String) = json("""{"contents":[{"playlistPanelVideoWrapperRenderer":{"primaryRenderer":$a,"counterpart":[{"counterpartRenderer":$b}]}}]}""")
        assertEquals("fxsong00001", readAlbumSong(pair(one("fxvideo0001", "OMV"), one("fxsong00001", "ATV")), "fxvideo0001")); assertEquals("fxsong00001", readAlbumSong(pair(one("fxsong00001", "ATV"), one("fxvideo0001", "OMV")), "fxvideo0001"))
        assertNull(readAlbumSong(pair(one("fxvideo0001", "OMV"), one("fxsong00001", "ATV")), "other000001")); assertNull(readAlbumSong(json("{}"), "fxvideo0001"))
    }
    @Test fun theSongInAVideosName() { assertEquals("Song" to "Artist", songOf(WatchVideo("a", "Artist - Song (Official Music Video) [4K]", "ArtistVEVO"))); assertEquals("Song" to "Artist", songOf(WatchVideo("a", "Song", "Artist - Topic"))); assertEquals("Song (Live)" to "B", songOf(WatchVideo("a", "Song (Live)", "B"))) }
    @Test fun theLineThatIsSung() { val lines = listOf(1000L, 3000L).map { LyricLine(it, it + 500, "x") }; assertEquals(listOf(-1, 0, 0, 1), listOf(0L, 1000, 2999, 9000).map { lyricAt(lines, it) }); assertEquals(-1, lyricAt(listOf(LyricLine(-1, -1, "x")), 5)) }
    @Test fun aSongOpensAtItsVideo() = runBlocking {
        val song = ProviderTrack("fxsong00001", "Song", "Artist")
        suspend fun to(track: ProviderTrack, id: String?) = watchLinkFor(track, 7000) { Result.success(id) }.getOrThrow()
        assertEquals(WatchLink.Video("fxvideo0001", 0), to(song, "fxvideo0001")); assertEquals("The song is the video", WatchLink.Video("fxsong00001", 7000), to(song, "fxsong00001")); assertEquals(WatchLink.Search("Song Artist"), to(song, null)); assertEquals(WatchLink.Video("fxsong00001", 7000), to(song.copy(isMusic = false), null)) }
    @Test fun anEpisodeGoesOnWhereItWasLeftLast() {
        fun heard(ms: Long, at: Long, done: Boolean = false) = EpisodePlace("e", "E", "S", null, null, ms, 3_600_000, done, at)
        fun seen(ms: Long, at: Long) = WatchPlace(WatchVideo("e", ""), ms, 3_600_000, at)
        assertEquals(60_000, laterPlace(heard(60_000, 9), seen(90_000, 5))); assertEquals(90_000, laterPlace(heard(60_000, 5), seen(90_000, 9))); assertEquals(90_000, laterPlace(null, seen(90_000, 1))); assertEquals(0, laterPlace(heard(1, 9, true), seen(90_000, 5))); assertEquals(0, laterPlace(null, null)) }
    @Test fun aShowIsAList() { assertEquals("PLabc", showList("MPSPPLabc")); assertNull(showList("MPSP")); assertNull(showList("UCx")); assertNull(showList(null)) }
}
