package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Play from a cover, and YouTube's own stations (24 and 25 December 2026). Everything here is scripted. */
class OnlineCollectionsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private fun card(name: String) = ProviderHomeCard(name, "Band", null, videoId = name.padEnd(11, 'x').take(11))
    private fun context(host: DesktopHost) = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!condition()) { check(System.nanoTime() < end) { "Timed out: $what" }; Thread.sleep(10) }
    }
    private fun with(block: (DesktopHost, HostContext) -> Unit) {
        val directory = kotlin.io.path.createTempDirectory("riff-online-").toFile()
        DesktopHost(directory = directory, audioBridge = testAudioBridge(directory), executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() }).use { host ->
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            val context = context(host)
            context.onlineCollections.pages = { request, _ -> when (request.cursor) {
                null -> DesktopCatalogPage(listOf(card("one"), card("two")), "more")
                "more" -> DesktopCatalogPage(listOf(card("three")), null)
                else -> error("asked twice")
            } }
            block(host, context)
        }
    }
    private fun titles(host: DesktopHost) = host.snapshot.queueEntries.map { it.song.title }

    @Test fun playStartsWithTheFirstPartAndTheRestJoins() = with { host, _ ->
        host.dispatch(DesktopCommand.PlayOnline("VLPLa", "Mix", CollectionUse.Play))
        await("every song") { titles(host) == listOf("one", "two", "three") }
        assertEquals("one", host.snapshot.currentTrack.title)
    }
    /** Owner, 27 December 2026: songs opened as videos. Like the phone, a playlist plays them in the song player. */
    @Test fun aPlaylistsMusicVideosPlayAsSongs() = with { host, context ->
        val clip = card("clip").copy(musicVideo = true, songId = "audio000001")
        context.onlineCollections.pages = { _, _ -> DesktopCatalogPage(listOf(clip), null) }
        host.dispatch(DesktopCommand.PlayOnline("VLPLa", "Mix", CollectionUse.Play))
        await("the song") { titles(host) == listOf("clip") }
        assertEquals("youtube:${clip.videoId}" to false, host.snapshot.currentTrack.let { it.id to it.isVideo }, "the recording the list names")
        context.onlineCollections.pages = { _, _ -> DesktopCatalogPage(listOf(clip.copy(title = "watched")), null) }
        host.dispatch(DesktopCommand.PlayOnline("VLPLb", "Top 100 Music Videos Global", CollectionUse.Play))
        await("the video") { titles(host) == listOf("watched") }
        assertTrue(host.snapshot.currentTrack.isVideo, "a playlist of videos opens videos")
    }
    @Test fun everyListOfSongsPlaysSongs() {
        val clip = card("clip").copy(musicVideo = true, songId = "audio000001")
        assertEquals("youtube:audio000001" to false, checkNotNull(clip.toSeeAllEntry(0, "guest", SeeAllKind.Songs).song).let { it.id to it.isVideo })
        assertTrue(checkNotNull(clip.toSeeAllEntry(0, "guest", SeeAllKind.Videos).song).isVideo)
        val liked = AccountLibraryView(owner = "account_a", pages = mapOf(AccountLibraryKind.Favorites to com.musicglass.data.PageState.Ready(listOf(clip))))
        assertEquals("youtube:${clip.videoId}" to false, deduplicatedLikedSongs(liked).single().let { it.id to it.isVideo }, "the id its like belongs to")
        assertFalse(listsVideos("My mix")); assertTrue(listsVideos("Video hits"))
    }
    @Test fun playNextKeepsTheSongThatPlays() = with { host, _ ->
        host.dispatch(DesktopCommand.PlayCollection(listOf(FixtureTracks.cinnamonGirl, FixtureTracks.cinnamonGirl.copy(id = "youtube:bbbbbbbbbbb", title = "After"))))
        host.dispatch(DesktopCommand.PlayOnline("VLPLa", "Mix", CollectionUse.Next))
        await("the songs") { host.snapshot.queueEntries.size == 5 }
        assertEquals(listOf(FixtureTracks.cinnamonGirl.title, "one", "two", "three", "After"), titles(host))
    }
    @Test fun anEmptyOrFailingListSaysSo() = with { host, context ->
        context.onlineCollections.pages = { _, _ -> DesktopCatalogPage(emptyList(), null) }
        host.dispatch(DesktopCommand.PlayOnline("VLPLa", "Mix", CollectionUse.Play))
        await("the words") { host.snapshot.notificationMessage == "Mix has no songs to play" }
        context.onlineCollections.pages = { _, _ -> throw IllegalStateException("broken") }
        host.dispatch(DesktopCommand.PlayOnline("VLPLa", "Mix", CollectionUse.Play))
        await("the failure") { host.snapshot.notificationMessage == "Could not load Mix. Try again" }
    }
    @Test fun anAccountsListNeedsThatAccount() = with { host, _ ->
        host.dispatch(DesktopCommand.PlayOnline("VLPLa", "Mix", CollectionUse.Play, "account_other"))
        assertEquals("Sign in again to play Mix", host.snapshot.notificationMessage)
    }
    @Test fun aPlaylistsStationNeedsAPlaylist() {
        assertEquals("RDAMPLPLabc", playlistStation("VLPLabc")?.playlistId); assertEquals("RDAMPLPLabc", playlistStation("PLabc")?.playlistId)
        assertNull(playlistStation("VLLM"), "liked songs have none"); assertNull(playlistStation(null)); assertNull(playlistStation("MPREb_x"))
    }
    @Test fun anEpisodeStartsWhereItWasLeft() = with { host, context ->
        val episode = FixtureTracks.cinnamonGirl.copy(id = "youtube:eeeeeeeeeee", isEpisode = true, durationMs = 3_600_000)
        assertEquals(0L, context.placeOf(episode), "never heard")
        context.mutableState.value = context.snapshot.copy(episodeProgress = listOf(com.musicglass.data.EpisodeProgressRecord("local", "eeeeeeeeeee", positionMs = 1_200_000, durationMs = 3_600_000, updatedMs = 5)))
        assertTrue(context.placeOf(episode) in 1_180_000L..1_200_000L, "${context.placeOf(episode)}")
        assertEquals(0L, context.placeOf(episode.copy(isEpisode = false)))
    }
}
