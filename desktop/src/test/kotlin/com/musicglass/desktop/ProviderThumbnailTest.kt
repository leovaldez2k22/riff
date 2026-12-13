package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner, 9 December 2026 + 13 December 2026 (#3, #12, #14): artwork hosts, WebP ingest, stable Home append, and Listen again See all. */
class ProviderThumbnailTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aBiggerPictureOnAnUntrustedHostDoesNotWinOverACacheablePicture() {
        val node = Json.parseToJsonElement("""{"thumbnails":[
            {"url":"https://lh3.googleusercontent.com/a=w226-h226","width":226,"height":226},
            {"url":"https://evil.example/img/placeholder.png","width":544,"height":544}]}""")
        assertEquals("https://lh3.googleusercontent.com/a=w226-h226", providerThumbnail(node))
    }

    @Test fun gstaticYouTubeMixCoversAndProtocolRelativeUrlsAreAccepted() {
        val mix = Json.parseToJsonElement("""{"thumbnails":[
            {"url":"https://www.gstatic.com/youtube/media/ytm/images/pbg/replay-mix-544.png","width":544,"height":544}]}""")
        assertEquals("https://www.gstatic.com/youtube/media/ytm/images/pbg/replay-mix-544.png", providerThumbnail(mix))

        val protocolRelative = Json.parseToJsonElement("""[
            {"url":"https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg","width":320,"height":180},
            {"url":"//yt3.ggpht.com/x=s900","width":900,"height":900}]""")
        assertEquals("https://yt3.ggpht.com/x=s900", providerThumbnail(protocolRelative))
    }

    @Test fun theLargestAreaWinsAndNonHttpsIsIgnored() {
        val node = Json.parseToJsonElement("""[
            {"url":"https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg","width":320,"height":180},
            {"url":"https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg","width":480,"height":360},
            {"url":"http://yt3.ggpht.com/x=s900","width":900,"height":900}]""")
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg", providerThumbnail(node))
        assertNull(providerThumbnail(Json.parseToJsonElement("""{"url":"http://i.ytimg.com/a.jpg"}""")))
    }

    @Test fun webpCoverBytesIngestThroughSkiaFallback(): Unit = runBlocking {
        val webp = checkNotNull(
            ProviderThumbnailTest::class.java.getResourceAsStream("/cover-fallback/cover_fallback_01.webp")
                ?.use { it.readBytes() },
        )
        val repo = ArtworkRepository(folder.newFolder("art"), folder.newFolder("incoming"))
        val cached = repo.ingest(webp)
        assertTrue(cached.width > 0 && cached.height > 0, "WebP artwork decodes to non-empty dimensions")
        assertNotNull(repo.metadata(cached.key))
    }

    @Test fun stableAppendHomeShelvesNeverReordersExistingCategoriesOnContinuation() {
        val card = ProviderHomeCard("Track", "Artist", null, "abcdefghijk", null, CatalogKind.Song)
        val page1 = listOf(
            ProviderHomeSection("Quick picks", listOf(card)),
            ProviderHomeSection("Listen again", listOf(card)),
            ProviderHomeSection("Trending now", listOf(card)),
        )
        val seenOrder = homeOrderedShelves(page1).mapTo(mutableListOf()) { it.title }
        assertEquals(listOf("Quick picks", "Listen again", "Trending now"), seenOrder)

        val page2 = page1 + listOf(
            ProviderHomeSection("Forgotten favourites", listOf(card)),
            ProviderHomeSection("Albums for you", listOf(card)),
        )
        val afterScroll = stableAppendHomeShelves(page2, seenOrder)
        assertEquals(
            listOf("Quick picks", "Listen again", "Trending now", "Forgotten favourites", "Albums for you"),
            afterScroll.map { it.title },
            "late continuation shelves append at the bottom instead of rearranging above existing shelves",
        )
    }

    @Test fun listenAgainSeeAllUsesMoreContentButtonNotUserProfileLink() {
        val root = Json.parseToJsonElement("""
            {"musicCarouselShelfRenderer": {
              "header": {"musicCarouselShelfBasicHeaderRenderer": {
                "title": {"runs": [{"text": "Listen again"}]},
                "strapline": {"runs": [{"text": "Leo", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCuserprofile123"}}}]},
                "moreContentButton": {"buttonRenderer": {"navigationEndpoint": {"browseEndpoint": {"browseId": "FEmusic_listen_again", "params": "p1"}}}}
              }},
              "contents": [{"musicTwoRowItemRenderer": {
                "title": {"runs": [{"text": "Song A"}]},
                "navigationEndpoint": {"watchEndpoint": {"videoId": "abcdefghijk"}}
              }}]
            }}
        """.trimIndent())
        val section = parseHomeSections(root).single()
        assertEquals("FEmusic_listen_again", section.more?.browseId)
        assertEquals("p1", section.more?.params)
    }
}
