package com.musicglass.desktop

import com.musicglass.data.PageState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Parity register, NotInterested.kt: a mark hides the song from Home, takes it out of the queue, and Undo brings it back. */
class NotInterestedHostTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val folders = org.junit.rules.TemporaryFolder()
    private fun yt(n: Int, id: String) = FixtureTracks.all[n].copy(id = "youtube:$id", sourcePath = "youtube:$id", scope = "guest")
    private val a = yt(0, "aaaaaaaaaaa"); private val b = yt(1, "bbbbbbbbbbb"); private val c = yt(2, "ccccccccccc")
    private fun card(id: String) = ProviderHomeCard("Song $id", "", null, videoId = id)

    @Test fun aSongMarkedNotInterestedLeavesTheQueueAndUndoBringsItBack() = runBlocking {
        val host = hosts.create()
        host.dispatch(DesktopCommand.PlayCollection(listOf(a, b, a, c), 0))
        withTimeout(10_000) { host.state.first { it.queueEntries.size == 4 && it.currentTrack?.id == a.id } }
        host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.NotInterested(
            NotInterestedEntry(key = "aaaaaaaaaaa", title = a.title, subtitle = a.artist, song = true))))
        val after = withTimeout(10_000) { host.state.first { it.queueEntries.size == 2 } }
        assertEquals(listOf(b.id, c.id), after.queueEntries.map { it.song.id }, "every occurrence goes")
        assertEquals(b.id, after.queueEntries.first { it.queueId == after.currentEntryId }.song.id, "the next survivor plays")
        assertEquals(listOf("aaaaaaaaaaa"), after.notInterestedEntries.map { it.key })
        assertEquals("Got it. Riff won't suggest this.", after.notificationMessage)

        host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.UndoNotInterested("aaaaaaaaaaa")))
        val undone = withTimeout(10_000) { host.state.first { it.notInterestedEntries.isEmpty() } }
        assertEquals("Riff can suggest this again.", undone.notificationMessage)
    }

    @Test fun aSongNotInTheQueueLeavesTheQueueAlone() = runBlocking {
        val host = hosts.create()
        host.dispatch(DesktopCommand.PlayCollection(listOf(b, c), 1))
        withTimeout(10_000) { host.state.first { it.queueEntries.size == 2 && it.currentTrack?.id == c.id } }
        val revision = host.snapshot.queueRevision
        host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.NotInterested(NotInterestedEntry(key = "aaaaaaaaaaa"))))
        withTimeout(10_000) { host.state.first { it.notInterestedEntries.isNotEmpty() } }
        assertEquals(revision, host.snapshot.queueRevision)
        assertEquals(c.id, host.snapshot.currentTrack?.id)
    }

    @Test fun homeHidesMarkedCardsAndEmptiedShelvesButKeepsForgottenFavourites() {
        val feed: PageState<ProviderHomeSection> = PageState.Ready(listOf(
            ProviderHomeSection("Quick picks", listOf(card("aaaaaaaaaaa"), card("bbbbbbbbbbb"))),
            ProviderHomeSection("Only hidden", listOf(card("aaaaaaaaaaa"))),
            ProviderHomeSection("Your forgotten favorites", listOf(card("aaaaaaaaaaa"))),
        ), cursor = "next")
        val shown = feed.withoutNotInterested(setOf("aaaaaaaaaaa")) as PageState.Ready
        assertEquals(listOf("Quick picks", "Your forgotten favorites"), shown.items.map { it.title })
        assertEquals(listOf("bbbbbbbbbbb"), shown.items.first().cards.map { it.videoId })
        assertEquals("next", shown.cursor)
        assertSame(feed, feed.withoutNotInterested(emptySet()))
        assertEquals(listOf(card("bbbbbbbbbbb")), listOf(card("aaaaaaaaaaa"), card("bbbbbbbbbbb")).withoutNotInterested(setOf("aaaaaaaaaaa")))
    }

    @Test fun aHiddenAlbumLeavesTheQueueAloneAndItsCardLeavesHome() = runBlocking {
        val host = hosts.create()
        host.dispatch(DesktopCommand.PlayCollection(listOf(a, b), 0))
        withTimeout(10_000) { host.state.first { it.queueEntries.size == 2 } }
        val album = ProviderHomeCard("An album", "Artist", null, browseId = "MPREfixture", kind = CatalogKind.Album, notInterestedToken = "NI")
        host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.NotInterested(
            NotInterestedEntry(album.key(), album.title, album.subtitle, null, song = false), album.notInterestedToken)))
        val after = withTimeout(10_000) { host.state.first { it.notInterestedEntries.isNotEmpty() } }
        assertEquals(2, after.queueEntries.size)
        assertEquals("Got it. Riff will hide this.", after.notificationMessage)
        assertEquals(emptyList(), listOf(album).withoutNotInterested(after.notInterestedEntries.mapTo(HashSet()) { it.key }))
    }

    @Test fun hiddenItemsAreReadBackAtStartup() = runBlocking {
        val dir = folders.newFolder()
        NotInterestedStore(java.io.File(dir, "not-interested.json")).add(NotInterestedEntry(key = "aaaaaaaaaaa"))
        val host = hosts.create(directory = dir)
        assertEquals(listOf("aaaaaaaaaaa"), withTimeout(10_000) { host.state.first { it.initialized } }.notInterestedEntries.map { it.key })
    }
}
