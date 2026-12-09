package com.musicglass.desktop

import com.musicglass.data.PageState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.*

class PublicFeedTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    private fun waitFor(condition:()->Boolean){val end=System.nanoTime()+8_000_000_000;while(!condition()){check(System.nanoTime()<end){"Public feed did not settle"};Thread.sleep(5)}}
    @Test fun completeCacheKeepsEpisodeDurationsAndSeeAllBeyondTwentySevenCards() {
        val explicitArtwork = "https://i.ytimg.com/vi/episode0000/sddefault.jpg"
        val cards = List(40) { n ->
            ProviderHomeCard("Episode $n", "Show", explicitArtwork.takeIf { n == 0 },
                videoId = "episode" + n.toString().padStart(4, '0'), kind = CatalogKind.Episode, durationMs = 120000L + n)
        }
        val shelves = listOf(ProviderHomeSection("Shows", cards, ProviderMoreEndpoint("VLshows", "real-params")))
        // An older cached video card with no thumbnail gets the same fallback as a newly parsed card.
        val expectedCards = cards.map { card ->
            card.copy(artworkUrl = card.artworkUrl ?: "https://i.ytimg.com/vi/" + card.videoId + "/hqdefault.jpg")
        }
        assertEquals(listOf(shelves.single().copy(cards = expectedCards)), decodePublicFeed(encodePublicFeed(shelves)))
    }
    @Test fun actualPublicFeedCacheReturnsOfflineAndNewCategoryFencesOldCompletion()=runBlocking {
        val offline=AtomicBoolean(false);val gate=CompletableDeferred<Unit>();val started=AtomicBoolean(false)
        val cards=listOf(ProviderHomeCard("Live station","Channel",null,videoId="abcdefghijk",kind=CatalogKind.Live))
        val host=hosts.create(enableDataLayer=true,catalogGateway={request->
            if(request.id=="public-radio:Jazz & café"){started.set(true);gate.await()}
            if(offline.get())throw java.io.IOException("offline")
            DesktopCatalogPage(emptyList(),null,sections=listOf(ProviderHomeSection(request.id,cards)))
        })
        host.dispatch(DesktopCommand.LoadPublicFeed(false));waitFor{host.snapshot.radioFeed is PageState.Ready}
        offline.set(true);host.dispatch(DesktopCommand.LoadPublicFeed(false));waitFor{(host.snapshot.radioFeed as? PageState.Ready)?.cached==true}
        offline.set(false);host.dispatch(DesktopCommand.LoadPublicFeed(false,"Jazz & café"));waitFor{started.get()}
        host.dispatch(DesktopCommand.LoadPublicFeed(false,"All"));waitFor{(host.snapshot.radioFeed as? PageState.Ready)?.items?.firstOrNull()?.title=="public-radio:All"}
        gate.complete(Unit);host.awaitIdle().get();assertEquals("All",host.snapshot.radioCategory)
        assertEquals("public-radio:All",(host.snapshot.radioFeed as PageState.Ready).items.single().title)
    }

    @Test fun navigatingToPodcastsOrRadioLoadsEmptyPublicFeedsAutomatically() = runBlocking {
        val liveCards = listOf(ProviderHomeCard("Live station", "Lofi Girl", null, videoId = "abcdefghijk", kind = CatalogKind.Live))
        val podCards = listOf(ProviderHomeCard("Daily Show", "Show", null, browseId = "MPSPP-1", kind = CatalogKind.Podcast))
        val host = hosts.create(enableDataLayer = true, catalogGateway = { request ->
            val cards = if (request.id.startsWith("public-podcasts")) podCards else liveCards
            DesktopCatalogPage(emptyList(), null, sections = listOf(ProviderHomeSection(request.id, cards)))
        })
        assertEquals(PageState.Empty, host.snapshot.podcastFeed)
        assertEquals(PageState.Empty, host.snapshot.radioFeed)
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))
        waitFor { host.snapshot.podcastFeed is PageState.Ready }
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Radio))
        waitFor { host.snapshot.radioFeed is PageState.Ready }
    }
}
