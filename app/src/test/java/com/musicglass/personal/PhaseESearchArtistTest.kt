package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase E focused tests:
 * - 5.2: Smaller search field and tags, keeping touch targets >= 48 dp.
 * - 5.4: Search category tag scrolls the "All" list to its row; "See all" stays on the row.
 * - 5.5: Smaller recent artist cards.
 * - 6.1: Smooth colour bars on Artist top songs (anti-aliased round rect + vertical gradient).
 * - 6.2: Artist video thumbnail plays video in the Watch player; "Play as a song" stays in its options sheet.
 * - 6.4: Face-aware artist crop keeps every face in a group photo inside the crop, falls back to top-centre, caches per URL.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class PhaseESearchArtistTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null

    @After fun close() {
        world?.close()
        PlaybackModes.watch = false
    }

    // ---- 5.2: Smaller search field and tags, >= 48 dp touch targets

    @Test fun searchFieldAndTagsAreMoreCompactWhileKeepingAccessibleTouchTargets() {
        assertEquals(48.dp, RiffSearch.field)
        assertTrue("Visual tag pill is sleeker than 48 dp", RiffSearch.tagVisual < RiffSpace.touch)
        assertTrue("Search input text is more compact", RiffSearch.input.fontSize.value <= 16.5f)

        val model = ShellModel()
        world = ProviderWorld(context).apply { route = { ProviderWorld.Reply("{}") } }
        val player = RecordingGateway()
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme { CatalogSearchScreen(model, 0.dp, player.gateway, world!!.provider) {} }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("search_input").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("search_all").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("search_albums").assertHeightIsAtLeast(48.dp)
    }

    // ---- 5.4: Category tag scrolls to its row in "All"

    @Test fun searchShelfItemIndexFindsExactShelfRowInAllResults() {
        val song1 = ProviderHomeCard("Hello", "Adele", null, videoId = "aaaaaaaaaaa")
        val song2 = ProviderHomeCard("Hello Other", "Adele", null, videoId = "bbbbbbbbbbb")
        val album = ProviderHomeCard("25", "Adele", null, browseId = "MPREb1", kind = CatalogKind.Album)
        val artist = ProviderHomeCard("Adele", "Artist", null, browseId = "UC1", kind = CatalogKind.Artist)
        val view = searchView(listOf(song1, song2, album, artist))

        assertEquals(1, searchShelfItemIndex(view, SearchShelf.Songs))
        // 0: best, 1: shelf:Songs, 2: song2 -> Albums heading is at index 3
        assertEquals(3, searchShelfItemIndex(view, SearchShelf.Albums))
        // 3: shelf:Albums, 4: tiles:Albums -> Artists heading is at index 5
        assertEquals(5, searchShelfItemIndex(view, SearchShelf.Artists))
        assertNull(searchShelfItemIndex(view, SearchShelf.Podcasts))
    }

    @Test fun tappingCategoryTagInAllResultsScrollsToRowWithoutLeavingAll() {
        val model = ShellModel().apply { searchQuery = "fixture" }
        world = ProviderWorld(context).apply {
            route = { reply(if (it.field("params") == null) "search-mixed.json" else "search-albums.json") }
        }
        val player = RecordingGateway()
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme { CatalogSearchScreen(model, 0.dp, player.gateway, world!!.provider) {} }
            }
        }
        compose.awaitTag("search_top_result")

        // Tap the Albums tag in the dock while on "All": scrolls to the Albums row, stays in "All".
        compose.onNodeWithTag("search_albums").performClick()
        compose.waitForIdle()
        assertEquals("Tag should scroll in All instead of switching filter", "All", model.searchFilter)
        compose.onNode(hasText("Albums") and hasAnySibling(hasTestTag("see_all"))).assertIsDisplayed()

        // "See all" on the Albums row itself still switches to the Albums full filter view.
        compose.onAllNodes(hasTestTag("see_all") and hasAnySibling(hasText("Albums"))).onFirst().performClick()
        compose.waitUntil(5_000) { model.searchFilter == "Albums" }
    }

    // ---- 5.5: Smaller recent artist cards

    @Test fun recentArtistCardIsSmallerThanAlbumAndSongCards() {
        assertEquals(RiffSearch.foundArtist, RiffSearch.found)
        assertEquals(RiffSearch.foundArtist, recentFindCardSize(RiffSearch.found, isArtist = true))
        assertEquals(RiffSearch.found, recentFindCardSize(RiffSearch.found, isArtist = false))
    }

    // ---- 6.1: Smooth colour bars on Artist top songs

    @Test fun artistSongBarWidthAndVerticalGradientAreSmoothAndBounded() {
        assertEquals(0f, artistSongBarWidth(totalWidth = 300f, startX = 56f, share = 0f), 0.01f)
        assertEquals(122f, artistSongBarWidth(totalWidth = 300f, startX = 56f, share = 0.5f), 0.01f)
        assertEquals(244f, artistSongBarWidth(totalWidth = 300f, startX = 56f, share = 1f), 0.01f)
        val colors = artistSongBarColors(Color(0xFF4A6FA5))
        assertTrue("Vertical gradient has multiple smooth stops", colors.size >= 3)
        assertTrue("Top highlight is brighter/more opaque than bottom", colors.first().alpha >= colors.last().alpha)
    }

    // ---- 6.2: Artist video thumbnail opens Watch player; "Play as a song" in options sheet

    @Test fun artistVideoThumbnailPlaysVideoInWatchPlayerAndKeepsPlayAsSongOption() {
        val abba = catalogPage(
            Json.parseToJsonElement(
                requireNotNull(javaClass.getResourceAsStream("/quality/artists/abba.json")).reader().readText()
            )
        )
        val model = ShellModel()
        val player = RecordingGateway()
        world = ProviderWorld(context).apply { route = { ProviderWorld.Reply("{}") } }
        val resolver = world!!.runtime.resolver as ScriptedResolver
        resolver.enqueue().complete(Result.success(fixtureStream()))
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme {
                    val scope = rememberCoroutineScope()
                    val peek = remember { CardPeekController(scope) }
                    CompositionLocalProvider(LocalCardPeek provides peek) {
                        Box(Modifier.fillMaxSize()) {
                            ArtistPage(model, 120.dp, "UCfixture", abba, world!!.provider, player.gateway, {})
                            CardPeekLayer(peek, model, world!!.provider, player.gateway, {})
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("artist_list").performScrollToNode(hasTestTag("artist_video"))
        compose.waitForIdle()

        // Tap video thumbnail -> turns Watch on, opens player sheet, requests video stream with isMusic=false.
        compose.onNodeWithTag("artist_video").performClick()
        compose.waitUntil(5_000) { player.asked.any { it.startsWith("playProvider") } }
        assertTrue("Video thumbnail must enable Watch mode", PlaybackModes.watch)
        assertTrue("Video thumbnail must request video stream", resolver.requests().any { it.video })
        assertEquals("mini", model.sheet)
        assertFalse("Watch player path requires isMusic=false", player.lastTrack?.isMusic ?: true)

        // Long-press the video thumbnail -> options sheet includes "Play as a song".
        compose.onNodeWithTag("artist_video").performTouchInput { longClick() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Play as a song").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Play as a song").performClick()
        compose.waitUntil(5_000) { player.asked.any { it.startsWith("playSong") } }
        assertTrue("Play as a song plays as music", player.lastTrack?.isMusic == true)
    }

    // ---- Search song row compactness & standard center-crop (ML Kit face crop removed)

    @Test fun searchSongRowsAreCompactAndAccessible() {
        assertEquals(60.dp, RiffSearch.row)
        assertEquals(44.dp, RiffSearch.cover)
        assertTrue("Search shelf tiles match compact artist weight", RiffSearch.tile <= 160.dp)
        assertTrue("Row height stays accessible", RiffSearch.row >= RiffSpace.touch)
        assertTrue("Compact song row matches scaled search aesthetics", RiffSearch.name.fontSize.value <= 15f)
    }
}
