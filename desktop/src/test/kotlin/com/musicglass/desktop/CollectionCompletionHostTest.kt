package com.musicglass.desktop

import com.musicglass.data.PageState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Parity register, ProviderCatalogRepository.kt: an album or playlist loads its whole track list, as Android's completeCollection. */
class CollectionCompletionHostTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private fun song(n: Int) = ProviderHomeCard("Song $n", "", null, videoId = "v" + n.toString().padStart(10, '0'))
    private fun page(from: Int, count: Int, next: String?) = DesktopCatalogPage((from until from + count).map(::song), next)
    private suspend fun DesktopHost.settled(): PageState.Ready<ProviderHomeCard> = withTimeout(10_000) {
        state.first { (it.catalogPage as? PageState.Ready)?.cursor == null && it.catalogPage is PageState.Ready }.catalogPage as PageState.Ready
    }

    @Test fun aPlaylistFollowsItsPagesToTheEnd() = runBlocking {
        val asked = java.util.concurrent.CopyOnWriteArrayList<String?>()
        val host = hosts.create(catalogGateway = { command ->
            asked += command.cursor
            when (command.cursor) { null -> page(0, 100, "p2"); "p2" -> page(100, 100, "p3"); else -> page(200, 50, null) }
        })
        host.dispatch(DesktopCommand.BrowseProvider("VLPLfixture"))
        val ready = host.settled()
        assertEquals(250, ready.items.size)
        assertEquals((0 until 250).map { song(it).videoId }, ready.items.map { it.videoId })
        assertEquals(listOf(null, "p2", "p3"), asked.toList())
        assertNull(host.snapshot.catalogTruncation)
    }

    @Test fun aRepeatedTokenOrBarrenPagesStopTheListAndSaySo() = runBlocking {
        val repeat = hosts.create(catalogGateway = { command -> if (command.cursor == null) page(0, 10, "again") else page(10, 10, "again") })
        repeat.dispatch(DesktopCommand.BrowseProvider("VLPLrepeat"))
        assertEquals(20, repeat.settled().items.size)
        assertEquals(COLLECTION_REPEATED_NOTICE, repeat.snapshot.catalogTruncation)

        var n = 0
        val barren = hosts.create(catalogGateway = { command -> if (command.cursor == null) page(0, 10, "t0") else { n++; page(0, 10, "t$n") } })
        barren.dispatch(DesktopCommand.BrowseProvider("MPREbarren"))
        assertEquals(30, barren.settled().items.size, "two pages that add nothing, then it stops")
        assertEquals(COLLECTION_REPEATED_NOTICE, barren.snapshot.catalogTruncation)
    }

    @Test fun aListPastTwoThousandTracksIsCutAndSaysSo() = runBlocking {
        val host = hosts.create(catalogGateway = { command ->
            val from = command.cursor?.removePrefix("p")?.toInt() ?: 0
            page(from, 300, "p${from + 300}")
        })
        host.dispatch(DesktopCommand.BrowseProvider("VLPLlong"))
        val ready = host.settled()
        assertEquals(COLLECTION_TRACK_LIMIT, ready.items.count { it.videoId != null })
        assertEquals(COLLECTION_LIMIT_NOTICE, host.snapshot.catalogTruncation)
    }

    @Test fun aLaterPageThatFailsKeepsWhatLoadedForLoadMore() = runBlocking {
        val host = hosts.create(catalogGateway = { command ->
            when (command.cursor) { null -> page(0, 100, "p2"); "p2" -> error("offline"); else -> page(100, 1, null) }
        })
        host.dispatch(DesktopCommand.BrowseProvider("VLPLflaky"))
        val partial = withTimeout(10_000) { host.state.first { (it.catalogPage as? PageState.Ready)?.items?.size == 100 } }.catalogPage as PageState.Ready
        Thread.sleep(300)
        val now = host.snapshot.catalogPage as PageState.Ready
        assertEquals(100, now.items.size); assertEquals("p2", now.cursor, "the failed page stays for Load more: $partial")
        assertNull(host.snapshot.catalogTruncation)
    }

    @Test fun otherCatalogPagesStillWaitForLoadMore() = runBlocking {
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val host = hosts.create(catalogGateway = { command -> asked.incrementAndGet(); page(0, 5, "more") })
        host.dispatch(DesktopCommand.BrowseProvider("FEmusic_moods"))
        withTimeout(10_000) { host.state.first { (it.catalogPage as? PageState.Ready)?.cursor == "more" } }
        Thread.sleep(300)
        assertEquals(1, asked.get())
    }
}
