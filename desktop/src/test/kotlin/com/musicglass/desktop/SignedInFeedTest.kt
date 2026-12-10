package com.musicglass.desktop
import com.musicglass.data.*
import io.ktor.client.engine.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

@OptIn(io.ktor.utils.io.InternalAPI::class)
class SignedInFeedTest {
    @get:Rule val temporary=TemporaryFolder()
    private fun payload(title:String)="""{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"simpleText":"$title"}}},"contents":[{"musicTwoRowItemRenderer":{"title":{"simpleText":"Song"},"navigationEndpoint":{"watchEndpoint":{"videoId":"aaaaaaaaaaa"}}}}]}}"""
    private suspend fun waitFor(condition:()->Boolean){withTimeout(20000){while(!condition())delay(10)}}
    private inner class Fixture(probe: MusicSessionProbe = acceptingMusicProbe, gateway:suspend (String,DesktopCommand.BrowseProvider)->DesktopCatalogPage):AutoCloseable {
        val directory=temporary.newFolder();lateinit var runtime:DesktopAccountRuntime
        val host=DesktopHost(directory=directory,audioBridge=testAudioBridge(directory),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,
            accountRuntimeFactory={d,a,s->runtime=DesktopAccountRuntime(d,a,s,FakeMusicBrowser(),FakeMusicVault(),probe,healthWait={});runtime},
            catalogGateway={request->gateway(request.accountScope?:Scopes.GUEST,request)},searchProvider={emptyList()})
        suspend fun signIn(id:String){runtime.sessions.accept(fakeMusicSession(id))}
        fun homeTitle()=(host.snapshot.homeFeed as? PageState.Ready)?.items?.firstOrNull()?.title
        fun podcastTitle()=(host.snapshot.podcastFeed as? PageState.Ready)?.items?.firstOrNull()?.title
        override fun close(){host.close()}
    }
    @Test fun signInAndOutUseSeparateCachesAndRefreshTheAnonymousShelves():Unit=runBlocking {
        val calls=ConcurrentHashMap<String,AtomicInteger>()
        Fixture{owner,request->calls.computeIfAbsent("$owner:${request.id}"){AtomicInteger()}.incrementAndGet();parseDesktopCatalogPage(Json.parseToJsonElement(payload("$owner:${request.id}")))}.use{f->
            f.host.dispatch(DesktopCommand.LoadHome());f.host.dispatch(DesktopCommand.LoadPublicFeed(true));waitFor{f.homeTitle()=="guest:FEmusic_home"&&f.podcastTitle()=="guest:public-podcasts"}
            f.signIn("account-A");val owner=musicScopeFor("account-A");waitFor{f.homeTitle()=="$owner:FEmusic_home"&&f.podcastTitle()=="$owner:public-podcasts"}
            assertEquals(owner,f.host.snapshot.homeFeedScope);assertEquals(1,calls["guest:FEmusic_home"]!!.get());assertEquals(1,calls["guest:public-podcasts"]!!.get())
            // Owner bug HO1, 10 December 2026: an account change (also each start, once the saved session is accepted) showed
            // the saved copy and never refreshed, so Home said "Showing cached Home" for good. The saved copy still shows at
            // once; a fresh one then replaces it.
            f.runtime.signOut(f.host.accounts.token.value).join()
            waitFor{f.homeTitle()=="guest:FEmusic_home"&&f.podcastTitle()=="guest:public-podcasts"&&(f.host.snapshot.homeFeed as PageState.Ready).cached.not()&&(f.host.snapshot.podcastFeed as PageState.Ready).cached.not()}
            assertEquals(2,calls["guest:FEmusic_home"]!!.get());assertEquals(2,calls["guest:public-podcasts"]!!.get());assertFalse(f.host.snapshot.toString().contains("invented-token"))
        }
    }
    /** Android podcastSections(genre), audited 23 November 2026: each chip is its own feed, and an account change keeps it. */
    @Test fun podcastGenreChipsLoadTheirOwnFeedAndAnAccountChangeKeepsTheChip():Unit=runBlocking {
        Fixture{owner,request->parseDesktopCatalogPage(Json.parseToJsonElement(payload("$owner:${request.id}")))}.use{f->
            f.host.dispatch(DesktopCommand.LoadPublicFeed(true,"Tech"));waitFor{f.podcastTitle()=="guest:public-podcasts:Tech"}
            f.host.dispatch(DesktopCommand.LoadPublicFeed(true,"Featured"));waitFor{f.podcastTitle()=="guest:public-podcasts"}
            f.host.dispatch(DesktopCommand.LoadPublicFeed(true,"True crime"));waitFor{f.podcastTitle()=="guest:public-podcasts:True crime"}
            f.signIn("account-B");val owner=musicScopeFor("account-B");waitFor{f.podcastTitle()=="$owner:public-podcasts:True crime"}
            // Owner check, 27 November 2026: the chip went back to For you after the Account page. The host keeps it now.
            assertEquals("True crime",f.host.snapshot.podcastGenre)
            f.host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts));f.host.dispatch(DesktopCommand.RefreshPage)
            waitFor{f.host.snapshot.podcastFeed is PageState.Ready};assertEquals("$owner:public-podcasts:True crime",f.podcastTitle())
            assertEquals("True crime",f.host.snapshot.podcastGenre)
        }
    }
    @Test fun lateOldAccountResponseCannotReplaceTheNewOwner():Unit=runBlocking {
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val old=musicScopeFor("account-A")
        Fixture{owner,request->if(owner==old&&request.id=="FEmusic_home"){entered.complete(Unit);withContext(NonCancellable){release.await()}}
            parseDesktopCatalogPage(Json.parseToJsonElement(payload("$owner:${request.id}")))}.use{f->
            f.host.dispatch(DesktopCommand.LoadHome());waitFor{f.homeTitle()!=null}
            f.signIn("account-A");entered.await();f.signIn("account-B");val next=musicScopeFor("account-B");waitFor{f.homeTitle()=="$next:FEmusic_home"};release.complete(Unit);delay(100)
            assertEquals("$next:FEmusic_home",f.homeTitle());assertEquals(next,f.host.snapshot.homeFeedScope)
        }
    }
    @Test fun expiryInEitherFeedKeepsTheOwnerAndShowsAnonymousRecovery():Unit=runBlocking {
        for(failing in listOf("FEmusic_home","public-podcasts")){
            val guestCalls=AtomicInteger()
            val probes = AtomicInteger()
            Fixture(MusicSessionProbe {
                if (probes.incrementAndGet() == 1) MusicProbeResult.Accepted(fakeMusicProfile) else MusicProbeResult.Refused
            }){owner,request->if(owner==Scopes.GUEST)guestCalls.incrementAndGet()else if(request.id==failing)throw MusicSessionRefused()
                parseDesktopCatalogPage(Json.parseToJsonElement(payload("$owner:${request.id}")))}.use{f->
                f.host.dispatch(DesktopCommand.LoadHome());f.host.dispatch(DesktopCommand.LoadPublicFeed(true));waitFor{f.homeTitle()!=null&&f.podcastTitle()!=null};val before=guestCalls.get()
                f.signIn("account-expired");waitFor{f.host.snapshot.accountState is AccountState.Expired&&f.homeTitle()=="guest:FEmusic_home"&&f.podcastTitle()=="guest:public-podcasts"}
                assertEquals(musicScopeFor("account-expired"),f.host.accounts.token.value.scope);assertNull(f.runtime.sessions.lease());assertFalse(f.host.snapshot.sessionBannerDismissed)
                // HO1 (10 December 2026): the anonymous Home and Podcasts each refresh once after the saved copy, no more.
                waitFor{guestCalls.get()>=before+2};delay(300);assertEquals(before+2,guestCalls.get())
            }
        }
    }
    @Test fun providerReplacementClosesOutgoingClientsAndRejectsOldLeases():Unit=runBlocking {
        val a=AccountSessionCoordinator();val sessions=DesktopMusicSessions(temporary.newFolder(),a,FakeMusicVault(),acceptingMusicProbe);val closed=AtomicInteger();val opened=AtomicInteger()
        val pool=ScopedMusicProvider(sessions){opened.incrementAndGet();object:MusicFeedClient {
            override suspend fun readFeed(command:DesktopCommand.BrowseProvider)=DesktopCatalogPage(emptyList(),null)
            override suspend fun readPodcasts(genre:String)=emptyList<ProviderHomeSection>()
            override fun close(){closed.incrementAndGet()}
        }}
        pool.client(null);sessions.accept(fakeMusicSession("one"));val old=sessions.lease()!!;pool.client(old);assertEquals(1,closed.get())
        sessions.accept(fakeMusicSession("two"));pool.client(sessions.lease());assertEquals(2,closed.get());assertFailsWith<CancellationException>{pool.client(old)}
        sessions.signOut();pool.client(null);assertEquals(3,closed.get());pool.close();assertEquals(opened.get(),closed.get())
    }
    private class Engine(val status:Int=200,val body:String,val setCookies:List<String> = emptyList()):HttpClientEngineBase("music-feed-fixture") {
        override val supportedCapabilities=setOf(io.ktor.client.plugins.HttpTimeoutCapability)
        override val config=HttpClientEngineConfig();val calls=mutableListOf<HttpRequestData>()
        override suspend fun execute(data:HttpRequestData):HttpResponseData {calls+=data;return HttpResponseData(HttpStatusCode.fromValue(status),io.ktor.util.date.GMTDate(),headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.SetCookie to setCookies),HttpProtocolVersion.HTTP_1_1,ByteReadChannel(body.toByteArray()),callContext())}
    }
    @Test fun realAdapterUsesPrivateSessionOnlyForItsOwnMusicRequests():Unit=runBlocking {
        for(signedIn in listOf(false,true)){
            val engine=Engine(body=payload("Shelf"));DesktopProvider(temporary.newFolder(),musicSession=if(signedIn)fakeMusicSession()else null,engine=engine).use{provider->
                assertEquals("Shelf",provider.catalog().sections.single().title)
                val request=engine.calls.single();assertEquals("music.youtube.com",request.url.host)
                if(signedIn){assertTrue(request.headers[HttpHeaders.Cookie].orEmpty().contains("SAPISID=invented-token-123"));assertEquals("0",request.headers["X-Goog-AuthUser"])}else assertNull(request.headers[HttpHeaders.Cookie])
                provider.readPodcasts()
                assertTrue(engine.calls.size>=3)
                engine.calls.forEach{call->assertEquals("music.youtube.com",call.url.host);assertEquals(signedIn,call.headers[HttpHeaders.Cookie].orEmpty().contains("SAPISID=invented-token-123"))}
            }
        }
    }
    @Test fun successfulHostResponsesResealAndRefreshTheNextRequest(): Unit = runBlocking {
        val accounts = AccountSessionCoordinator()
        val vault = FakeMusicVault()
        val sessions = DesktopMusicSessions(temporary.newFolder(), accounts, vault, acceptingMusicProbe)
        val secret = fakeMusicSession()
        assertTrue(sessions.accept(secret))
        val lease = assertNotNull(sessions.lease())
        val rotations = mutableListOf<MusicCookieRotation>()
        val engine = Engine(body = payload("Shelf"), setCookies = listOf("SIDCC=fixture-rotated", "SAPISID=ignored"))
        DesktopProvider(temporary.newFolder(), musicSession = secret, engine = engine, onRotatedCookies = { rotations += it }).use { provider ->
            provider.catalog()
            assertTrue(sessions.persistRotatedCookies(lease, rotations.single()))
            provider.catalog()
            val sent = engine.calls.last().headers[HttpHeaders.Cookie].orEmpty()
            assertTrue(sent.contains("SIDCC=fixture-rotated"))
            assertTrue(sent.contains("SAPISID=invented-token-123"))
            assertFalse(sent.contains("SAPISID=ignored"))
        }
    }
    @Test fun authenticationRefusalIsDistinctFromRateLimitOrBotRefusal():Unit=runBlocking {
        for((status,body) in listOf(401 to "{}",200 to """{"error":{"status":"UNAUTHENTICATED"}}""",403 to "{}",429 to "{}")){
            DesktopProvider(temporary.newFolder(),musicSession=fakeMusicSession(),engine=Engine(status,body)).use{p->
                val failure=runCatching{p.catalog()}.exceptionOrNull()!!
                assertEquals(status==401||status==200,failure is MusicSessionRefused,"status=$status type=${failure.javaClass.simpleName}")
            }
        }
    }
    @Test fun isolatedProbeUsesARealRequestAndDistinguishesRefusalFromUnverified():Unit=runBlocking {
        for((status,body,expected) in listOf(Triple(401,"{}",MusicProbeResult.Refused),Triple(403,"{}",MusicProbeResult.Unverified),Triple(200,"""{"error":{"status":"UNAUTHENTICATED"}}""",MusicProbeResult.Refused))){
            val engine=Engine(status,body);val result=DesktopMusicSessionProbe(engineFactory={engine}).verify(fakeMusicSession());assertEquals(expected,result,"status=$status requests=${engine.calls.size}")
            assertEquals("music.youtube.com",engine.calls.single().url.host);assertTrue(engine.calls.single().headers[HttpHeaders.Cookie].orEmpty().contains("SAPISID=invented-token-123"))
        }
        val valid="""{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Fixture listener"}}}"""
        assertIs<MusicProbeResult.Accepted>(DesktopMusicSessionProbe(engineFactory={Engine(200,valid)}).verify(fakeMusicSession()))
    }
    @Test fun scopedKeysAndMemoryBoundsNeverAliasOwners(){
        var now=0L;val cache=ScopedFeedMemory<String>(2){now}
        val guest=homeFeedKey("guest",DesktopCommand.BrowseProvider());val account=homeFeedKey(musicScopeFor("A"),DesktopCommand.BrowseProvider())
        cache.put(guest,"public");cache.put(account,"private");assertEquals("public",cache.get(guest));assertEquals("private",cache.get(account));assertNotEquals(publicFeedKey("guest",true,"All"),publicFeedKey(account.scope,true,"All"))
        now=600001;assertNull(cache.get(guest));cache.put(guest,"new");cache.put(ScopedFeedKey("local","other"),"other");assertNull(cache.get(account))
    }
}
