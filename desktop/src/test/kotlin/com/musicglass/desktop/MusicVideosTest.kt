package com.musicglass.desktop

import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class MusicVideosTest {
    @get:Rule val temporary = TemporaryFolder()
    private val song = EmptyDesktopTrack.copy(id = "youtube:song0000001", title = "Everything Is Romantic (feat. Guest)", artist = "Band", artistId = "UCband", scope = "guest", durationMs = 200_000)
    private fun video(title: String, by: String = "Band \u2022 3M views \u2022 3:20", official: Boolean = true, id: String = "video000001", artistId: String? = null, views: Long? = null) =
        ProviderHomeCard(title, by, null, videoId = id, musicVideo = true, officialMusicVideo = official, artistId = artistId, facts = views?.let { CardFacts(count = "$it views", number = it) })

    @Test fun onlyTheOfficialVideoOfThatSongMatches() {
        for (title in listOf("Everything is romantic", "Band - Everything is romantic (Official Video)", "Everything is romantic - Band [4K Remastered]")) assertTrue(officialVideoMatches(song, video(title)), title)
        for (title in listOf("Everything is romantic (Lyric Video)", "Everything is romantic (Live at Night)", "Everything is romantic and more", "Romantic", "Everything is romantic (Slowed)")) assertFalse(officialVideoMatches(song, video(title)), title)
        assertFalse(officialVideoMatches(song, video("Everything is romantic", official = false)), "a fan's upload")
        assertFalse(officialVideoMatches(song, video("Everything is romantic", by = "Somebody else \u2022 1M views")))
        assertTrue(officialVideoMatches(song, video("Everything is romantic", by = "BandVEVO \u2022 1M views", artistId = "UCband")), "the same artist by its page")
        assertTrue(officialVideoMatches(song.copy(title = "Everything Is Romantic (Live)"), video("Everything Is Romantic (Live)")))
        val wrong = video("Another song"); val right = video("Everything is romantic", id = "video000002")
        assertEquals("video000002", officialVideo(song, listOf(wrong, right))?.videoId)
        val cover = right.copy(videoId = "video000003", durationMs = 291_000L, facts = CardFacts(count = "1M views", number = 1_000_000L))
        val real = right.copy(durationMs = 273_000L, facts = CardFacts(count = "1.4B views", number = 1_400_000_000L))
        assertEquals("video000002", officialVideo(song.copy(durationMs = 267_000L), listOf(wrong, cover, real))?.videoId, "the one as long as the song")
        assertEquals("video000002", officialVideo(song.copy(durationMs = 0L), listOf(cover, real))?.videoId, "no length: the one watched most (Yellow by Coldplay, 28 December 2026)")
        assertEquals("video000003", officialVideo(song.copy(durationMs = 0L), listOf(cover.copy(facts = null), real.copy(facts = null)))?.videoId, "no length and no views: the first match")
        assertEquals("video000002", officialVideo(song.copy(durationMs = 267_000L), listOf(right))?.videoId, "a length is not needed")
    }

    private suspend fun waitFor(condition: () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(10) }
    private fun host(): DesktopHost { val directory = temporary.newFolder()
        return DesktopHost(directory = directory, audioBridge = testAudioBridge(directory, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }), executor = { it.run() }, audioExecutor = { it.run() }) }

    @Test fun theVideoTakesTheSongsPlaceAndTheQueueGoesOnBothWays(): Unit = runBlocking { host().use { host ->
        val next = song.copy(id = "youtube:song0000002", title = "Next")
        host.dispatch(DesktopCommand.PlayCollection(listOf(song, next), 0)); waitFor { host.snapshot.currentTrack.id == song.id }
        var asked = ""; host.musicVideoSearch = { asked = it; listOf(video("Everything is romantic")) }
        host.dispatch(DesktopCommand.WatchMusicVideo(song)); waitFor { host.snapshot.currentTrack.id == "youtube:video000001" }
        assertTrue(asked.startsWith("Everything Is Romantic") && asked.endsWith("Band"), asked)
        assertTrue(host.snapshot.currentTrack.isVideo); assertTrue(host.snapshot.queueEntries.any { it.song.id == next.id }, "the queue stays")
        host.dispatch(DesktopCommand.PlayVideoAsSong(host.snapshot.currentTrack)); waitFor { host.snapshot.currentTrack.id == song.id }
        assertTrue(host.snapshot.queueEntries.any { it.song.id == next.id })
    } }

    /** 28 December 2026: "Yellow" by Coldplay and its video "Yellow" are one recording to "Play next", so the next song played. */
    @Test fun aVideoWithTheVerySameNameStillTakesTheSongsPlace(): Unit = runBlocking { host().use { host ->
        val yellow = song.copy(title = "Yellow", artist = "Band"); val next = song.copy(id = "youtube:song0000002", title = "Next", artist = "Band")
        host.dispatch(DesktopCommand.PlayCollection(listOf(yellow, next), 0)); waitFor { host.snapshot.currentTrack.id == yellow.id }
        host.musicVideoSearch = { listOf(video("Yellow")) }
        repeat(2) {
            host.dispatch(DesktopCommand.WatchMusicVideo(yellow)); waitFor { host.snapshot.currentTrack.id != yellow.id }
            assertEquals("youtube:video000001", host.snapshot.currentTrack.id); assertTrue(host.snapshot.currentTrack.isVideo)
            host.dispatch(DesktopCommand.PlayVideoAsSong(host.snapshot.currentTrack)); waitFor { host.snapshot.currentTrack.id != "youtube:video000001" }
            assertEquals(yellow.id, host.snapshot.currentTrack.id)
        }
        assertEquals(listOf(next.id), host.snapshot.queueEntries.dropWhile { it.song.id != yellow.id }.drop(1).map { it.song.id }.filter { it == next.id })
    } }

    @Test fun withoutAVideoTheSongPlaysOnAndSaysSo(): Unit = runBlocking { host().use { host ->
        host.dispatch(DesktopCommand.PlayTrack(song)); waitFor { host.snapshot.currentTrack.id == song.id }
        host.musicVideoSearch = { listOf(video("Something else")) }
        host.dispatch(DesktopCommand.WatchMusicVideo(song)); waitFor { host.snapshot.notificationMessage?.startsWith("No official video found") == true }
        assertEquals(song.id, host.snapshot.currentTrack.id)
    } }
}
