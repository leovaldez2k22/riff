@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.12 (vision 2.2): the search results page. The header, the chips the provider's kinds produce, the top
 * result card beside Songs, the Albums/Artists/Playlists shelves, and a single filter narrowing the page. Offscreen.
 */
class SearchResultsTest {
    private val top = ProviderHomeCard("Levitating", "Dua Lipa", null, videoId = "dua-levitating",
        kind = CatalogKind.Song, durationMs = 203_000)
    private val second = ProviderHomeCard("Don't Start Now", "Dua Lipa", null, videoId = "dua-dont",
        kind = CatalogKind.Song, durationMs = 183_000)
    private val album = ProviderHomeCard("Future Nostalgia", "Dua Lipa", null, browseId = "VL-future",
        kind = CatalogKind.Album)
    private val artist = ProviderHomeCard("Dua Lipa", "Artist", null, browseId = "UC-dua", kind = CatalogKind.Artist)
    private val playlist = ProviderHomeCard("Dua Lipa Radio", "Playlist", null, browseId = "VL-radio",
        kind = CatalogKind.Playlist)
    private val cards = listOf(top, second, album, artist, playlist)

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 20) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().filter {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withResults(
        state: SearchScreenState = SearchScreenState("dua", DesktopCatalog(), SearchSuggestions(),
            emptyList(), null, top, cards),
        block: suspend (Rig) -> Unit,
    ) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<String>()
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    SearchStage(state, { command ->
                        calls += when (command) {
                            is DesktopCommand.PlayTrack -> "play:${command.track.title}"
                            is DesktopCommand.BrowseProvider -> "browse:${command.id}"
                            else -> command::class.simpleName.orEmpty()
                        }
                    })
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun pendingSearchDoesNotShowNoResults() = withResults(
        SearchScreenState("local fixture", DesktopCatalog(), SearchSuggestions(), emptyList(),
            "Searching…", null, emptyList(), updating = true),
    ) { r ->
        r.settle()
        assertTrue(r.text("Searching…").isNotEmpty())
        assertTrue(r.text("No results").isEmpty())
    }

    @Test fun localMatchIsPlayableWhileTheProviderIsPending() = withResults(
        SearchScreenState("local fixture", DesktopCatalog(), SearchSuggestions(), emptyList(),
            "Searching…", null, emptyList(), updating = true,
            matches = listOf(EmptyDesktopTrack.copy(id = "fixture", title = "Local fixture", sourcePath = "fixture.flac"))),
    ) { r ->
        r.settle()
        val row = r.text("Local fixture").single()
        r.click(row)
        r.settle()
        assertEquals(listOf("play:Local fixture"), r.calls)
    }

    @Test fun theHeaderShowsSearchTitleAndTheQueryInTheField() = withResults { r ->
        r.settle()
        assertTrue(r.text("Search").isNotEmpty(), "the header title: ${r.scene.renderedText()}")
        val field = r.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "search_query_field" }
            ?: error("missing search_query_field")
        assertEquals("dua", field.config.getOrNull(SemanticsProperties.EditableText)?.text, "the query in the field")
    }

    @Test fun thePillsShowAllLockedKindsInOrder() = withResults { r ->
        r.settle()
        val order = listOf("All", "Songs", "Videos", "Albums", "Artists", "Playlists", "Podcasts", "Lyrics in downloads")
        val positions = order.map { label ->
            label to (r.text(label).firstOrNull() ?: error("missing $label: ${r.scene.renderedText()}"))
        }
        positions.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left,
                "${a.first} before ${b.first}: ${a.second.boundsInRoot} / ${b.second.boundsInRoot}")
            assertTrue(abs(a.second.boundsInRoot.top - b.second.boundsInRoot.top) <= 1f,
                "${a.first} and ${b.first} share the one pill row")
        }
    }

    @Test fun allShowsTheTopCardSongsAndTheShelves() = withResults { r ->
        r.settle()
        assertTrue(r.text("Levitating").isNotEmpty(), "the top card's name")
        assertTrue(r.text("Songs").isNotEmpty(), "the Songs heading")
        assertTrue(r.text("Don't Start Now").isNotEmpty(), "a song row")
        assertTrue(r.text("Artists").isNotEmpty(), "the Artists shelf under the top split: ${r.scene.renderedText()}")
        // The top card's Play button dispatches the song.
        val play = r.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            .any { d -> d == "Play Levitating" } } ?: error("the top card's Play")
        r.click(play)
        r.settle()
        assertTrue("play:Levitating" in r.calls, "Play dispatches the top song: ${r.calls}")
    }

    @Test fun aSingleFilterShowsOnlyThatKind() = withResults { r ->
        r.settle()
        val albums = r.text("Albums").firstOrNull() ?: error("the Albums pill")
        r.click(albums)
        r.settle(24)
        assertTrue(r.text("Future Nostalgia").isNotEmpty(), "the album tile: ${r.scene.renderedText()}")
        assertTrue(r.text("Levitating").isEmpty(), "the top card scrolled out of view")
    }

    /** Feature 29 (25 December 2026): a kind asks YouTube Music; one without rows says so, and the pills stay put. */
    @Test fun aKindIsAskedForAndAnEmptyOneSaysSo() = withResults(
        SearchScreenState("dua", DesktopCatalog(), SearchSuggestions(), emptyList(), null, top, cards, kindPage = SearchKindPage("Videos", "dua"),
            correction = SearchCorrection("dua lipa", "dua lippa", suggested = false)),
    ) { r ->
        r.settle()
        val pillsTop = r.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "redesign_search_pills" }.boundsInRoot.top
        assertTrue(r.text("No videos for \"dua\"").isNotEmpty(), "the notice: ${r.scene.renderedText()}")
        assertTrue(r.text("Search instead for".let { "\u00b7  $it" }).isNotEmpty(), "the spelling line: ${r.scene.renderedText()}")
        r.click(r.text("dua lippa").single()); r.settle()
        assertTrue("SubmitSearch" in r.calls, "${r.calls}")
        r.click(r.text("Albums").first()); r.settle(24)
        assertTrue("SearchForKind" in r.calls, "${r.calls}")
        assertTrue(r.text("Future Nostalgia").isNotEmpty(), "the albums the mixed answer held stand in: ${r.scene.renderedText()}")
        val after = r.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "redesign_search_pills" }.boundsInRoot.top
        assertEquals(pillsTop, after, "the pills did not scroll")
    }

    /** Redesign v2 (T3.3): song lines drop the kind prefix, Songs sit beside Best match, and Lyrics in downloads switches mode. */
    @Test fun songLinesDropTheKindAndLyricsInDownloadsSwitchesMode() = withResults { r ->
        r.settle()
        assertEquals("Dua Lipa", searchSongLine("Song · Dua Lipa"))
        assertEquals("Ivy Hale", searchSongLine("Video • Ivy Hale"))
        assertEquals("Songbird Choir", searchSongLine("Songbird Choir"))
        val topNode = r.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "search_top" }
        val songsNode = r.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "results_songs" }
        assertTrue(songsNode.boundsInRoot.left > topNode.boundsInRoot.right,
            "Songs sit beside the Best match card: ${topNode.boundsInRoot} vs ${songsNode.boundsInRoot}")
        val lyrics = r.text("Lyrics in downloads").single()
        val podcasts = r.text("Podcasts").first { it.boundsInRoot.top < lyrics.boundsInRoot.bottom }
        assertTrue(lyrics.boundsInRoot.left > podcasts.boundsInRoot.right, "Lyrics in downloads follows the kinds")
        r.click(lyrics); r.settle()
        assertTrue("SetSearchMode" in r.calls, "Lyrics in downloads switches the mode: ${r.calls}")
    }
}
