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
        val cards=List(40){n->ProviderHomeCard("Episode $n","Show",null,videoId="episode"+n.toString().padStart(4,'0'),kind=CatalogKind.Episode,durationMs=120000L+n)}
        val shelves=listOf(ProviderHomeSection("Shows",cards,ProviderMoreEndpoint("VLshows","real-params")))
        assertEquals(shelves,decodePublicFeed(encodePublicFeed(shelves)))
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
}
