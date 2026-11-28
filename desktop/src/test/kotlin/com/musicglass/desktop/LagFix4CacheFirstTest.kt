package com.musicglass.desktop

import com.musicglass.data.PageState
import com.musicglass.data.Scopes
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Lag audit Fix 4 (27 November 2026): pages show their saved copy first and Podcasts "For you" reuses loaded Home. */
class LagFix4CacheFirstTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val temp = TemporaryFolder()

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    @Test
    fun browseShowsSavedCopyImmediatelyWhileRefreshingInBackground() {
        val rawFirst = """{"header":{"musicDetailHeaderRenderer":{"title":{"runs":[{"text":"Cached Playlist"}]}}},"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{"contents":[{"musicResponsiveListItemRenderer":{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Cached Song","navigationEndpoint":{"watchEndpoint":{"videoId":"aaaaaaaaaaa"}}}]}}}]}}]}}]}}}}]}}}"""
        val rawFresh = """{"header":{"musicDetailHeaderRenderer":{"title":{"runs":[{"text":"Fresh Playlist"}]}}},"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{"contents":[{"musicResponsiveListItemRenderer":{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Fresh Song","navigationEndpoint":{"watchEndpoint":{"videoId":"bbbbbbbbbbb"}}}]}}}]}}]}}]}}}}]}}}"""
        val calls = AtomicInteger(0)
        val secondEntered = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()
        val host = hosts.create(
            enableDataLayer = true,
            catalogGateway = { _ ->
                if (calls.incrementAndGet() == 1) {
                    DesktopCatalogPage(
                        cards = listOf(ProviderHomeCard("Cached Song", "Artist", null, videoId = "aaaaaaaaaaa")),
                        next = null,
                        title = "Cached Playlist",
                        raw = rawFirst,
                    )
                } else {
                    secondEntered.complete(Unit)
                    releaseSecond.await()
                    DesktopCatalogPage(
                        cards = listOf(ProviderHomeCard("Fresh Song", "Artist", null, videoId = "bbbbbbbbbbb")),
                        next = null,
                        title = "Fresh Playlist",
                        raw = rawFresh,
                    )
                }
            },
        )
        host.awaitIdle().get(15, TimeUnit.SECONDS)

        // First visit populates CatalogCacheRepository.
        host.dispatch(DesktopCommand.BrowseProvider("VL-test-cache"))
        await("first browse ready") { (host.snapshot.catalogPage as? PageState.Ready)?.items?.firstOrNull()?.title == "Cached Song" }
        assertFalse((host.snapshot.catalogPage as PageState.Ready).cached)

        // Navigate away and open the same playlist again while the network refresh is blocked.
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home))
        host.awaitActor().get(5, TimeUnit.SECONDS)
        host.dispatch(DesktopCommand.BrowseProvider("VL-test-cache"))

        runBlocking { secondEntered.await() }
        await("cached page shown immediately before network completes") {
            val ready = host.snapshot.catalogPage as? PageState.Ready
            ready != null && ready.cached && ready.items.firstOrNull()?.title == "Cached Song"
        }

        // Release network refresh -> fresh page replaces cached copy.
        releaseSecond.complete(Unit)
        await("fresh page replaces cached copy") {
            val ready = host.snapshot.catalogPage as? PageState.Ready
            ready != null && !ready.cached && ready.items.firstOrNull()?.title == "Fresh Song"
        }
        assertEquals(2, calls.get())
    }

    @OptIn(InternalAPI::class)
    @Test
    fun podcastsForYouReusesCachedHomePageWithoutRefetchingHome() = runBlocking {
        val homeRaw = """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"header":{"chipCloudRenderer":{"chips":[{"chipCloudChipRenderer":{"text":{"runs":[{"text":"Podcasts"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"FEmusic_home","params":"podcast-params"}}}}]}},"contents":[{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Popular podcasts"}]}}},"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Show One"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPP123"}}}}]}}]}}}}]}}}"""
        val podcastFilterRaw = """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Top shows"}]}}},"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Dedicated Show"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPP456"}}}}]}}]}}}}]}}}"""
        val requests = mutableListOf<String>()
        val engine = object : HttpClientEngineBase("lag-fix4-fixture") {
            override val supportedCapabilities = setOf(HttpTimeoutCapability)
            override val config = HttpClientEngineConfig()
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                val bodyBytes = (data.body as? OutgoingContent.ByteArrayContent)?.bytes() ?: ByteArray(0)
                requests += String(bodyBytes, Charsets.UTF_8)
                return HttpResponseData(
                    HttpStatusCode.OK,
                    GMTDate(),
                    headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    HttpProtocolVersion.HTTP_1_1,
                    ByteReadChannel(podcastFilterRaw.toByteArray()),
                    callContext(),
                )
            }
        }
        val provider = DesktopProvider(configDirectory = temp.newFolder(), engine = engine)
        try {
            val cachedHome = DesktopCatalogPage(
                cards = emptyList(),
                next = null,
                title = "Home",
                sections = listOf(ProviderHomeSection("Popular podcasts", listOf(ProviderHomeCard("Show One", "", null, browseId = "MPSPP123", kind = CatalogKind.Podcast)))),
                raw = homeRaw,
            )
            val sections = provider.podcastSections("For you", cachedHome = cachedHome)
            assertEquals(1, requests.size, "Should issue only the Podcasts filter request, never re-fetch Home: $requests")
            assertTrue(requests.single().contains("podcast-params"), "Single request should target Podcasts filter params")
            assertTrue(sections.any { it.title == "Top shows" } && sections.any { it.title == "Popular podcasts" }, "Got $sections")
        } finally {
            provider.close()
        }

        // Also verify HomeFeedController.cachedHomePage returns the loaded Home page for PublicFeedController.
        val host = hosts.create(
            enableDataLayer = true,
            catalogGateway = { _ ->
                DesktopCatalogPage(
                    cards = emptyList(),
                    next = null,
                    title = "Home",
                    sections = listOf(ProviderHomeSection("Popular podcasts", listOf(ProviderHomeCard("Show One", "", null, browseId = "MPSPP123", kind = CatalogKind.Podcast)))),
                    raw = homeRaw,
                )
            },
        )
        host.awaitIdle().get(15, TimeUnit.SECONDS)
        host.dispatch(DesktopCommand.LoadHome())
        await("home loaded") { host.snapshot.homeFeed is PageState.Ready }
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        val stored = assertNotNull(context.homeFeed.cachedHomePage(Scopes.GUEST))
        assertEquals(homeRaw, stored.raw)
    }
}
