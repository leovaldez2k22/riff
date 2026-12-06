package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Riff Desktop 0.50.0 Wave B / Track 4 shared groundwork:
 * - T4.1: the `0.88x` type scale and BOOT-10's one Satoshi family;
 * - T4.2: output device classification and the form-factor JSON default;
 * - T4.3: card facts/straplines, `RecordDetails`' two-fetch cap and cancellation, `PlayCountEnricher` deduplication;
 * - T4.4: Drift spiral geometry, pointer/wheel/keyboard state, and the accessible list fallback.
 */
class WaveBSharedGroundworkTest {
    // --- T4.1: the global type scale and the single font family ---

    @Test fun theCanonicalScaleIsEightyEightPercentAndDesktopTokensUseIt() {
        assertEquals(0.88f, RIFF_TYPE_SCALE)
        assertEquals(34.sp.scaled(), RiffLyricsPage.text)
        assertEquals(54.sp.scaled(), RiffLyricsPage.textLine)
        assertEquals(26.sp.scaled(), RiffImmersive.titleSize)
        assertEquals(32.sp.scaled(), RiffHome.titleSize)
        assertEquals(20.sp.scaled(), RiffCollection.playText)
        assertEquals(11.sp.scaled(), RiffTurntable.labelTextSize)
    }

    @Test fun bothTypographyAccessorsShareOneSatoshiFamily() {
        // BOOT-10: one lazy family, not two registrations of the same six descriptors. With Inter (an absent local
        // Satoshi) the two optical sizes are intentionally different families, so the claim is exact for Satoshi.
        assertEquals(RiffUsesSatoshi, InterDisplayFamily === InterFamily)
        assertNotNull(InterDisplayFamily)
        assertNotNull(InterFamily)
        Unit
    }

    // --- T4.2: the two-tone output icons' classification and JSON compatibility ---

    @Test fun outputDevicesAreClassifiedByNameFirstAndFormFactorSecond() {
        val cases = listOf(
            Triple(1, "Speakers (Realtek(R) Audio)", OutputDeviceKind.Speaker),
            Triple(3, "Headphones (WH-1000XM5)", OutputDeviceKind.Headphones),
            Triple(5, "Jabra Headset", OutputDeviceKind.Headphones),
            Triple(3, "Wired Earphones (3.5 mm jack)", OutputDeviceKind.WiredEarphones),
            Triple(0, "Galaxy Buds2 Pro", OutputDeviceKind.WirelessEarphones),
            Triple(0, "AirPods Pro", OutputDeviceKind.WirelessEarphones),
            Triple(0, "Bluetooth Speaker", OutputDeviceKind.Speaker),
            Triple(0, "Internal Speakers", OutputDeviceKind.Laptop),
            Triple(9, "Digital Audio (HDMI)", OutputDeviceKind.Tv),
            Triple(0, "Samsung TV", OutputDeviceKind.Tv),
            Triple(4, "Microphone (USB)", OutputDeviceKind.Speaker),
            Triple(2, "S/PDIF Pass-through", OutputDeviceKind.Speaker),
            Triple(10, "Line Out", OutputDeviceKind.Speaker),
            Triple(9, "LG OLED", OutputDeviceKind.Tv),
        )
        for ((formFactor, name, expected) in cases) assertEquals(expected, classifyOutputDevice(formFactor, name), "$formFactor $name")
        // Every kind has its own icon in the new family.
        assertEquals(OutputDeviceKind.entries.size, OutputDeviceKind.entries.map { it.outputIcon() }.distinct().size)
    }

    @Test fun anOldOutputListWithoutFormFactorsStillDecodesAndNewOnesStayCompatible() {
        val legacy = """{"endpoints":[{"id":"a","name":"Speakers","default":true},{"id":"b","name":"TV","default":false}]}"""
        val decoded = decodeAudioEndpoints(legacy)
        assertEquals(listOf(0, 0), decoded.map { it.formFactor })
        assertTrue(decoded.first().isDefault)

        // 0 is absent from the wire, so an older audio worker reads the same shape it always did.
        val plain = encodeAudioEndpoints(listOf(AudioEndpoint("a", "Speakers", true)))
        assertFalse(plain.contains("formFactor"))
        assertEquals(0, decodeAudioEndpoints(plain).single().formFactor)

        val withFactor = decodeAudioEndpoints(encodeAudioEndpoints(listOf(AudioEndpoint("a", "Living room", false, 9))))
        assertEquals(9, withFactor.single().formFactor)
        assertFailsWith<IllegalArgumentException> {
            decodeAudioEndpoints("""{"endpoints":[{"id":"a","name":"X","default":false,"formFactor":11}]}""")
        }
        Unit
    }

    // --- T4.3: catalog facts, record details and play-count enrichment ---

    @Test fun cardFactsReadTheCountYearBadgesAndWidePicture() {
        val item = buildJsonObject {
            put("subtitle", buildJsonObject {
                put("runs", buildJsonArray {
                    add(buildJsonObject { put("text", "Album"); put("navigationEndpoint", buildJsonObject { put("browseId", "MPREb_album") }) })
                    add(buildJsonObject { put("text", "2019") })
                    add(buildJsonObject { put("text", "851M plays") })
                })
            })
            put("badges", buildJsonArray { add(buildJsonObject { put("icon", buildJsonObject { put("iconType", "MUSIC_EXPLICIT_BADGE") }) }) })
            put("aspectRatio", "16_9")
        }
        val facts = assertNotNull(cardFacts(item))
        assertEquals("851M plays", facts.count)
        assertEquals(851_000_000L, facts.number)
        assertEquals("851M", facts.short)
        assertEquals(2019, facts.year)
        assertTrue(facts.explicit)
        assertTrue(facts.wide)
        assertNull(cardFacts(buildJsonObject { put("title", "nothing to read") }))
    }

    @Test fun aShelfsStraplineIsReadAndOldCachedSectionsDefaultToNone() {
        val root = buildJsonObject {
            put("musicCarouselShelfRenderer", buildJsonObject {
                put("header", buildJsonObject {
                    put("musicCarouselShelfBasicHeaderRenderer", buildJsonObject {
                        put("title", buildJsonObject { put("runs", buildJsonArray { add(buildJsonObject { put("text", "Albums") }) }) })
                        put("strapline", buildJsonObject { put("runs", buildJsonArray { add(buildJsonObject { put("text", "SNUG MUSIC THAT FEELS LIKE A HUG") }) }) })
                    })
                })
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("musicResponsiveListItemRenderer", buildJsonObject {
                            put("title", buildJsonObject { put("runs", buildJsonArray { add(buildJsonObject { put("text", "Night Visions") }) }) })
                            put("navigationEndpoint", buildJsonObject { put("browseEndpoint", buildJsonObject {
                                put("browseId", "MPREb_album1"); put("pageType", "MUSIC_PAGE_TYPE_ALBUM")
                            }) })
                            put("subtitle", buildJsonObject { put("runs", buildJsonArray { add(buildJsonObject { put("text", "2024") }) }) })
                        })
                    })
                })
            })
        }
        val section = parseHomeSectionsWithStraplines(root).single()
        assertEquals("Albums", section.title)
        assertEquals("SNUG MUSIC THAT FEELS LIKE A HUG", section.strapline)

        // A snapshot written before the field existed decodes with the default, not a failure.
        val old = decodePublicFeed(buildJsonArray {
            add(buildJsonObject {
                put("title", "Shows")
                put("cards", buildJsonArray {
                    add(buildJsonObject { put("title", "A show"); put("subtitle", ""); put("kind", "Podcast"); put("browse", "MPSPshow") })
                })
            })
        })
        assertNull(old.single().strapline)
    }

    @Test fun artistSectionsOrderShelvesAndPlaySharesNeedEveryCount() {
        fun card(title: String, subtitle: String, kind: CatalogKind, facts: CardFacts? = null, video: String? = null) =
            ProviderHomeCard(title, subtitle, null, videoId = video, browseId = if (video == null) "MPREb_$title" else null, kind = kind, facts = facts)
        val albums = ProviderHomeSection("Albums", listOf(card("Albums", "2021", CatalogKind.Album)))
        val singles = ProviderHomeSection("Singles", listOf(card("Single", "Single • 2025", CatalogKind.Album)))
        val songs = ProviderHomeSection("Songs", listOf(card("Song", "Artist", CatalogKind.Song, video = "aaaaaaaaaaa")))
        val videos = ProviderHomeSection("Videos", listOf(card("Video", "Artist", CatalogKind.Song, CardFacts(wide = true), video = "bbbbbbbbbbb")))
        val similar = ProviderHomeSection("Fans also like", listOf(card("Other", "Artist", CatalogKind.Artist)))
        val sections = artistSections(listOf(albums, singles, songs, videos, similar))
        assertEquals(songs, sections.songs)
        assertEquals(albums, sections.albums)
        assertEquals(singles, sections.singles)
        assertEquals(videos, sections.videos)
        assertEquals(similar, sections.similar)

        assertEquals(listOf(.5f, 1f), playShares(listOf(
            card("One", "", CatalogKind.Song, CardFacts("5 plays", 5), video = "ccccccccccc"),
            card("Two", "", CatalogKind.Song, CardFacts("10 plays", 10), video = "ddddddddddd"),
        )))
        assertNull(playShares(listOf(card("One", "", CatalogKind.Song, CardFacts("5 plays", 5), video = "ccccccccccc"))), "one row has no bar")
        assertNull(playShares(listOf(card("One", "", CatalogKind.Song, CardFacts("5 plays", 5), video = "ccccccccccc"),
            card("Two", "", CatalogKind.Song, null, video = "ddddddddddd"))), "a missing count has no bar")
    }

    @Test fun recordDetailsRunAtMostTwoLoadersAndRememberABoundedNumberOfPages() = runBlocking {
        val active = AtomicInteger()
        val most = AtomicInteger()
        val details = RecordDetails(load = { id ->
            val now = active.incrementAndGet()
            if (now > most.get()) most.set(now)
            try {
                delay(40)
                Result.success(DesktopCatalogPage(
                    listOf(ProviderHomeCard("Song", "Artist", null, videoId = id.takeLast(11).padStart(11, 'a'), durationMs = 60_000, albumId = id)),
                    null, title = id, albumTracks = listOf(ProviderHomeCard("Song", "Artist", null, videoId = "aaaaaaaaaaa", durationMs = 60_000)),
                ))
            } finally { active.decrementAndGet() }
        }, maxPages = 2)
        val cards = (0 until 6).map { ProviderHomeCard("Record $it", "", null, browseId = "MPREb_$it", kind = CatalogKind.Album) }
        coroutineScope { cards.map { card -> async { details.want(card) } }.awaitAll() }
        assertTrue(most.get() <= MAX_CONCURRENT_RECORD_FETCHES, "at most two loaders, saw ${most.get()}")
        assertEquals(0, active.get())
        assertEquals(2, details.pageCount, "older records are dropped")
        assertNotNull(details.page(cards.last()))
        assertNull(details.page(cards.first()))
    }

    @Test fun recordDetailsIsCancelledCleanlyByAFastBrowse() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val active = AtomicInteger()
        val details = RecordDetails(load = {
            active.incrementAndGet()
            try { started.complete(Unit); kotlinx.coroutines.awaitCancellation() } finally { active.decrementAndGet() }
        })
        val card = ProviderHomeCard("Record", "", null, browseId = "MPREb_fast", kind = CatalogKind.Album)
        val job = async { details.want(card) }
        started.await()
        job.cancel()
        job.join()
        assertEquals(0, active.get())
        assertNull(details.page(card))
        assertNull(details.error(card), "a fast browse is not an album failure")
    }

    @Test fun recordTracksAndTheRecordLineCarryTheAlbumsOwnFacts() {
        val card = ProviderHomeCard("Night Visions", "2012", null, browseId = "MPREb_nv", kind = CatalogKind.Album)
        val page = DesktopCatalogPage(emptyList(), null, title = "Night Visions", artworkUrl = "https://cover", artistName = "Imagine Dragons",
            headerSongCount = 2, albumTracks = listOf(
                ProviderHomeCard("Radioactive", "", null, videoId = "aaaaaaaaaaa", durationMs = 187_000),
                ProviderHomeCard("Demons", "", null, videoId = "bbbbbbbbbbb", durationMs = 177_000),
            ))
        val tracks = recordTracks(card, page)
        assertEquals(2, tracks.size)
        assertEquals("MPREb_nv", tracks.first().albumId)
        assertEquals("https://cover", tracks.first().artworkUrl)
        assertEquals("Imagine Dragons", tracks.first().subtitle)
        assertEquals("2012 · 2 songs · 6 min", recordLine(card, page))
    }

    @Test fun playCountsArePublishedInYouTubeWords() {
        assertEquals("1.7B plays", formatPlayCount(1_700_000_000L))
        assertEquals("851M plays", formatPlayCount(851_000_000L))
        assertEquals("4.5K plays", formatPlayCount(4_500L))
        assertEquals("1 play", formatPlayCount(1L))
        assertEquals("906M plays", normalizePlayCountLabel("906M views"))
        assertEquals("906M plays", normalizePlayCountLabel("906M plays"))
    }

    @Test fun theQueuePassResolvesOnceAndRemembersTheTrack() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        val fetcher = PlayCountFetcher { url, body ->
            calls += url to body
            """{"queueDatas":[{"content":{"playlistPanelVideoRenderer":{"videoId":"aaaaaaaaaaa","longBylineText":{"runs":[{"text":"1.7B views"}]}}}}]}"""
        }
        PlayCountEnricher(fetch = fetcher).use { enricher ->
            val card = ProviderHomeCard("Song", "Artist", null, videoId = "aaaaaaaaaaa", kind = CatalogKind.Song)
            enricher.enrich(listOf(card, card.copy(title = "Same song again")), dataSaver = false)
            assertEquals("1.7B plays", enricher.counts["aaaaaaaaaaa"])
            assertEquals(1, calls.size)
            val body = Json.parseToJsonElement(calls.single().second).jsonObject
            assertEquals(listOf("aaaaaaaaaaa"), body["videoIds"]!!.jsonArray.map { it.jsonPrimitive.content })
            assertTrue(calls.single().first.endsWith("/youtubei/v1/music/get_queue"))

            enricher.enrich(listOf(card), dataSaver = false)
            assertEquals(1, calls.size, "an attempted track is not asked again")
        }
    }

    @Test fun oneAnonymousAlbumBrowseAnswersEveryTrackOnIt() = runBlocking {
        val urls = mutableListOf<String>()
        val fetcher = PlayCountFetcher { url, body ->
            urls += url
            when {
                url.endsWith("/music/get_queue") -> """{"queueDatas":[]}"""
                url.endsWith("/browse") -> """{"musicPlaylistShelfRenderer":{"contents":[
                    {"musicResponsiveListItemRenderer":{"title":{"runs":[{"text":"One"}]},"navigationEndpoint":{"watchEndpoint":{"videoId":"bbbbbbbbbbb"}},"subtitle":{"runs":[{"text":"851M plays"}]}}},
                    {"musicResponsiveListItemRenderer":{"title":{"runs":[{"text":"Two"}]},"navigationEndpoint":{"watchEndpoint":{"videoId":"ccccccccccc"}},"subtitle":{"runs":[{"text":"406M plays"}]}}}
                ]}}"""
                else -> error("unexpected $url")
            }
        }
        PlayCountEnricher(fetch = fetcher).use { enricher ->
            val album = "MPREb_album"
            enricher.enrich(listOf(
                ProviderHomeCard("One", "", null, videoId = "bbbbbbbbbbb", kind = CatalogKind.Song, albumId = album),
                ProviderHomeCard("Two", "", null, videoId = "ccccccccccc", kind = CatalogKind.Song, albumId = album),
            ), dataSaver = false)
            assertEquals(1, urls.count { it.endsWith("/browse") }, "one browse for the album")
            assertEquals(0, urls.count { it.endsWith("/player") }, "the album answered both")
            assertEquals("851M plays", enricher.counts["bbbbbbbbbbb"])
            assertEquals("406M plays", enricher.counts["ccccccccccc"])
        }
    }

    @Test fun aConcurrentEnqueueOfTheSameTrackMakesOneRequest() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val fetcher = PlayCountFetcher { url, _ ->
            if (url.endsWith("/music/get_queue")) {
                calls.incrementAndGet()
                gate.await()
                """{"queueDatas":[]}"""
            } else """{"videoDetails":{"viewCount":"1234"}}"""
        }
        PlayCountEnricher(fetch = fetcher).use { enricher ->
            val card = ProviderHomeCard("Song", "", null, videoId = "aaaaaaaaaaa", kind = CatalogKind.Song)
            coroutineScope {
                val first = async { enricher.enrich(listOf(card), dataSaver = false) }
                val second = async { enricher.enrich(listOf(card), dataSaver = false) }
                yield()
                gate.complete(Unit)
                listOf(first, second).awaitAll()
            }
            assertEquals(1, calls.get(), "the second enqueue sees the track in flight")
        }
    }

    // --- T4.4: Drift geometry and input ---

    @Test fun theSpiralIsDeterministicAndTheRightNeighbourIsOneStepAway() {
        val places = DriftLayout.places(7)
        assertEquals(7, places.size)
        assertEquals(Offset.Zero, places.first())
        assertEquals(places, DriftLayout.places(7))
        assertEquals(7, places.distinct().size)
        val right = DriftLayout.step(places, 0, 1, 0)
        assertEquals(Offset(DriftLayout.STEP, 0f), places[right])
        assertEquals(0, DriftLayout.step(places, right, -1, 0))
        val down = DriftLayout.step(places, 0, 0, 1)
        assertTrue(places[down].y > 0f)
        // The edge rule compares the middle's distance with the last loaded place: with only seven places everything is
        // near the edge, so a fuller field is the meaningful case (as on a long artist page).
        val many = DriftLayout.places(400)
        assertTrue(DriftLayout.nearEdge(many, many.last()))
        assertFalse(DriftLayout.nearEdge(many, Offset.Zero))
    }

    @Test fun theLensKeepsTheMiddleBigAndDropsWhatIsTooFarAway() {
        val middle = assertNotNull(DriftLayout.spot(0f, 0f))
        assertEquals(1f, middle.alpha)
        assertTrue(middle.scale > 0f)
        assertNull(DriftLayout.spot(10_000f, 0f))
        val visible = DriftLayout.visible(DriftLayout.places(49), Offset.Zero, 800f, 800f, 110f, 1f)
        val zoomed = DriftLayout.visible(DriftLayout.places(49), Offset.Zero, 800f, 800f, 110f, 2.6f)
        assertTrue(visible.contains(0))
        assertTrue(zoomed.size < visible.size, "zooming in shows fewer covers: ${zoomed.size} of ${visible.size}")
    }

    @Test fun theWheelPansByDefaultAndZoomsWithCtrlAndTheKeysMapToActions() {
        val pan = DriftLayout.wheel(Offset(0f, 1f), ctrl = false, zoom = 1f, panStep = RiffDrift.wheelPan,
            minZoom = RiffDrift.minZoom, maxZoom = RiffDrift.maxZoom, zoomStep = RiffDrift.wheelZoom)
        assertEquals(Offset(0f, RiffDrift.wheelPan), pan.pan)
        assertEquals(1f, pan.zoom)
        val zoomIn = DriftLayout.wheel(Offset(0f, -1f), ctrl = true, zoom = 1f, panStep = RiffDrift.wheelPan,
            minZoom = RiffDrift.minZoom, maxZoom = RiffDrift.maxZoom, zoomStep = RiffDrift.wheelZoom)
        assertTrue(zoomIn.zoom > 1f)
        assertEquals(Offset.Zero, zoomIn.pan)

        assertEquals(DriftLayout.KeyAction.Left, DriftLayout.keyAction(Key.DirectionLeft))
        assertEquals(DriftLayout.KeyAction.Right, DriftLayout.keyAction(Key.DirectionRight))
        assertEquals(DriftLayout.KeyAction.Up, DriftLayout.keyAction(Key.DirectionUp))
        assertEquals(DriftLayout.KeyAction.Down, DriftLayout.keyAction(Key.DirectionDown))
        assertEquals(DriftLayout.KeyAction.Open, DriftLayout.keyAction(Key.Enter))
        assertEquals(DriftLayout.KeyAction.Open, DriftLayout.keyAction(Key.Spacebar))
        assertEquals(DriftLayout.KeyAction.Escape, DriftLayout.keyAction(Key.Escape))
        assertEquals(DriftLayout.KeyAction.None, DriftLayout.keyAction(Key.A))
    }

    @Test fun draggingTheFieldMovesTheMiddleAndWheelAndKeysUpdateTheState() = runBlocking {
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock)
        val state = DriftState(0, scope)
        state.set(13, MotionPolicy(false, 1f))
        val right = DriftLayout.step(state.places, 0, 1, 0)

        // A click-drag left by one step brings the right-hand cover to the middle (a pointer moves the field itself).
        state.drag(Offset(-DriftLayout.STEP, 0f))
        yield()
        assertEquals(right, state.middle)

        // The wheel pans; Ctrl zooms and Escape's reset returns to the designed size.
        val before = state.at
        state.wheel(Offset(0f, 1f), ctrl = false)
        yield()
        assertTrue(state.at != before)
        state.wheel(Offset(0f, -1f), ctrl = true)
        assertTrue(state.zoom > 1f)
        state.resetZoom()
        assertEquals(1f, state.zoom)

        // Keyboard navigation sets the target at once and settles on it as the field's clock advances.
        val next = DriftLayout.step(state.places, state.middle, 1, 0)
        state.step(1, 0)
        assertEquals(next, state.target)
        repeat(700) { clock.sendFrame(it * 16_000_000L) }
        assertEquals(next, state.middle)
    }

    @Test fun theFieldIsOneAccessibleThingAndItsListFallbackIsReadable() = withOffscreenUi { ui ->
        val cards = listOf(
            ProviderHomeCard("First record", "Artist One", null, videoId = "aaaaaaaaaaa", kind = CatalogKind.Album),
            ProviderHomeCard("Second record", "Artist Two", null, videoId = "bbbbbbbbbbb", kind = CatalogKind.Album),
            ProviderHomeCard("Third record", "Artist Three", null, videoId = "ccccccccccc", kind = CatalogKind.Album),
        )
        val state = DriftState(0, CoroutineScope(Dispatchers.Unconfined))
        val scene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(true) { DriftField(state, cards, androidx.compose.ui.Modifier.fillMaxSize(), describe = { i -> cards[i].title }) }
        }
        try {
            frames(scene)
            val field = nodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "drift_field" }
            assertNotNull(field, "the field has its own test tag")
            assertEquals(listOf("First record"), field.config.getOrNull(SemanticsProperties.ContentDescription))
            assertEquals("1 of 3", field.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(listOf("Next record", "Previous record"),
                field.config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label })
        } finally { scene.close() }

        val listScene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(true) { DriftField(state, cards, androidx.compose.ui.Modifier.fillMaxSize(), listFallback = true) }
        }
        try {
            frames(listScene)
            val texts = listScene.renderedText()
            assertTrue(texts.containsAll(listOf("First record", "Second record", "Third record")), texts.toString())
            val row = nodes(listScene).firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Second record") == true }
            assertNotNull(row, "every fallback row is a named button")
        } finally { listScene.close() }
        Unit
    }

    private suspend fun frames(scene: ImageComposeScene) {
        repeat(6) {
            Snapshot.sendApplyNotifications()
            scene.render(System.nanoTime()).close()
            delay(10)
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
    }
}
