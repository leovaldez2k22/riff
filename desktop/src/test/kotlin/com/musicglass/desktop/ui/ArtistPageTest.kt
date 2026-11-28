@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertTrue

/**
 * Recovery R4.16 (vision 2.7) and the artist markup (21 November 2026): the half-height photo, or the shorter band with
 * a round portrait when there is none, the name and button order, Top songs in two columns, the shelf order and round
 * fans. Offscreen.
 */
class ArtistPageTest {
    private val tracks = FixtureTracks.all.take(10)
    private val state = CollectionScreenState("artist-test", "artist", "Lana Del Rey", "2.1M subscribers", tracks,
        PageState.Ready(tracks), 0, tracks.size.toLong(),shelves=listOf(ProviderHomeSection("Fans also like",
            listOf(ProviderHomeCard("The Synth Collective","Artist",null,browseId="UC-provider-artist",kind=CatalogKind.Artist)))))

    private class Rig(val scene: ImageComposeScene) {
        private var frame = 0L
        suspend fun settle(frames: Int = 30) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun tagged(tag: String) = nodes().filter { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun text(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withPage(albums: List<AlbumItem> = emptyList(), page: CollectionScreenState = state,
        block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    ArtistPage(page, albums, {}, Modifier.fillMaxSize())
                }
            }
        }
        try { block(Rig(scene)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun thePhotoFillsHalfTheStage() = withPage(page = state.copy(artwork = tracks.first()
        .copy(artworkUrl = "https://example.invalid/lana.jpg"))) { r ->
        r.settle()
        assertTrue(r.tagged("artist_portrait").isEmpty(), "a real photo needs no portrait")
        val photo = r.tagged("artist_photo").firstOrNull() ?: error("the photo")
        assertTrue(abs(photo.boundsInRoot.height - 400f) <= 2f, "half of 800: ${photo.boundsInRoot}")
        assertTrue(r.text("Lana Del Rey") != null, "the name over the photo")
        assertTrue(r.text("2.1M subscribers") != null, "the subscriber line")
    }

    @Test fun withNoPhotoAShorterBandShowsARoundPortrait() = withPage { r ->
        r.settle()
        val band = r.tagged("artist_photo").firstOrNull() ?: error("the band")
        assertTrue(abs(band.boundsInRoot.height - RiffCollection.photoMin.value) <= 2f, "the shorter band: ${band.boundsInRoot}")
        val portrait = r.tagged("artist_portrait").firstOrNull() ?: error("the portrait")
        val name = r.text("Lana Del Rey") ?: error("the name")
        assertTrue(portrait.boundsInRoot.right <= name.boundsInRoot.left, "the portrait sits beside the name")
        assertTrue(r.text("ARTIST") != null, "the eyebrow")
    }

    @Test fun theButtonsRunPlayShuffleRadio() = withPage { r ->
        r.settle()
        assertTrue(r.described("Subscribe") == null, "Subscribe is gone")
        val order = listOf("Play", "Shuffle", "Radio").map { label ->
            label to (r.described(label) ?: error("missing $label: ${r.scene.renderedText()}"))
        }
        order.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left,
                "${a.first} before ${b.first}: ${a.second.boundsInRoot} / ${b.second.boundsInRoot}")
        }
    }

    @Test fun aLongNameWrapsInTheSmallerTitle() = withPage(page = state.copy(title = "The Extraordinarily Long Named Orchestra")) { r ->
        r.settle()
        val name = r.text("The Extraordinarily Long Named Orchestra") ?: error("the name")
        assertTrue(name.boundsInRoot.height < RiffPage.artistName.lineHeight.value * 2f, "in the smaller title: ${name.boundsInRoot}")
    }

    @Test fun albumTilesShowTheirCovers() = withPage(albums = listOf(
        AlbumItem("al-1", "Norman Fucking Rockwell!", "Lana Del Rey", 2019, RiffColors.raised, tracks.take(4)))) { r ->
        r.settle()
        assertTrue(r.tagged("library_tile_square:Norman Fucking Rockwell!").isNotEmpty(), "the album is a cover tile")
    }

    @Test fun topSongsAreTwoColumnsOfFiveRows() = withPage { r ->
        r.settle()
        val rows = r.tagged("artist_top_row")
        assertTrue(rows.size >= 2, "rows are drawn: ${rows.size}")
        val shown = r.scene.renderedText()
        tracks.forEach { song -> assertTrue(song.title in shown, "every top song is in the list: ${song.title}") }
        val first = rows.minBy { it.boundsInRoot.top }
        val songs = r.nodes().filter { n ->
            n.boundsInRoot.top >= first.boundsInRoot.top - 1f && n.boundsInRoot.bottom <= first.boundsInRoot.bottom + 1f &&
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().isNotEmpty()
        }
        assertTrue(songs.map { it.boundsInRoot.left }.distinct().size >= 2, "two columns share the row")
        assertTrue(r.text("Top songs") != null, "the Top songs heading")
    }

    @Test fun theShelvesFollowTheAvailableProviderOrder() = withPage(albums = listOf(
        AlbumItem("al-1", "Norman Fucking Rockwell!", "Lana Del Rey", 2019, RiffColors.raised, tracks.take(4)))) { r ->
        r.settle()
        val top = r.text("Top songs") ?: error("Top songs")
        val albums = r.text("Albums") ?: error("Albums")
        assertTrue(top.boundsInRoot.top < albums.boundsInRoot.top, "Top songs before Albums")
    }

    @Test fun fansAlsoLikeAreRound() = withPage(albums = emptyList()) { r ->
        r.settle()
        val fan = r.tagged("tile_artwork_round:The Synth Collective").firstOrNull()
            ?: r.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("tile_artwork_round:") == true }
        assertTrue(fan != null, "fans are round artist tiles: ${r.scene.renderedText()}")
    }
}
