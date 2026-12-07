@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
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
 * Redesign v2 Artist page (`08-artist.html`, `LOCKED.md` "Artist page"): 450 dp full-width hero, Play / Shuffle /
 * Radio order, 5 cover-coloured play-bar Top songs beside the interactive 3D Records shelf, and round Fans also like.
 */
class ArtistPageTest {
    private val tracks = FixtureTracks.all.take(10)
    private val state = CollectionScreenState(
        "artist-test",
        "artist",
        "Lana Del Rey",
        "2.1M monthly audience",
        tracks,
        PageState.Ready(tracks),
        0,
        tracks.size.toLong(),
        shelves = listOf(
            ProviderHomeSection(
                "Fans also like",
                listOf(ProviderHomeCard("The Synth Collective", "Artist", null, browseId = "UC-provider-artist", kind = CatalogKind.Artist)),
            ),
        ),
    )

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
    }

    private fun withPage(
        width: Int = 1920,
        height: Int = 1080,
        albums: List<AlbumItem> = emptyList(),
        page: CollectionScreenState = state,
        block: suspend (Rig) -> Unit,
    ) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(
                    LocalDesktopHost provides null,
                    LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                ) {
                    ArtistPage(page, albums, {}, Modifier.fillMaxSize())
                }
            }
        }
        try { block(Rig(scene)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theHeroIs450DpTallWithNameAndAudience() = withPage(
        page = state.copy(artwork = tracks.first().copy(artworkUrl = "https://example.invalid/lana.jpg")),
    ) { r ->
        r.settle()
        val photo = r.tagged("artist_photo").firstOrNull() ?: error("the photo")
        assertTrue(abs(photo.boundsInRoot.height - RiffRedesignArtist.heroHeight.value) <= 2f, "450 dp hero: ${photo.boundsInRoot}")
        assertTrue(r.text("Lana Del Rey") != null, "the name over the photo")
        assertTrue(r.text("2.1M monthly audience") != null, "the audience line")
    }

    @Test fun theButtonsRunPlayShuffleRadio() = withPage { r ->
        r.settle()
        assertTrue(r.described("Subscribe") == null, "Subscribe is gone")
        val order = listOf("Play", "Shuffle", "Radio").map { label ->
            label to (r.described(label) ?: error("missing $label: ${r.scene.renderedText()}"))
        }
        order.zipWithNext().forEach { (a, b) ->
            assertTrue(
                a.second.boundsInRoot.left < b.second.boundsInRoot.left,
                "${a.first} before ${b.first}: ${a.second.boundsInRoot} / ${b.second.boundsInRoot}",
            )
        }
    }

    @Test fun aLongNameWrapsInTheSmallerTitle() = withPage(page = state.copy(title = "The Extraordinarily Long Named Orchestra")) { r ->
        r.settle()
        val name = r.text("The Extraordinarily Long Named Orchestra") ?: error("the name")
        assertTrue(name.boundsInRoot.height < RiffRedesignArtist.heroNameStyle.lineHeight.value * 2f, "smaller title: ${name.boundsInRoot}")
    }

    @Test fun topSongsShowFiveRowsBesideTheRecordShelf() = withPage(
        albums = listOf(AlbumItem("al-1", "Norman Fucking Rockwell!", "Lana Del Rey", 2019, RiffColors.raised, tracks.take(4))),
    ) { r ->
        r.settle()
        assertTrue(r.text("Top songs") != null, "Top songs heading")
        assertTrue(r.tagged("artist_song_0").isNotEmpty(), "first top song")
        assertTrue(r.tagged("artist_song_4").isNotEmpty(), "fifth top song")
        assertTrue(r.tagged("record_card:Norman Fucking Rockwell!").isNotEmpty(), "record sleeve on the right")
    }

    @Test fun fansAlsoLikeAreRound() = withPage(height = 1800, albums = emptyList()) { r ->
        r.settle()
        val fan = r.tagged("tile_artwork_round:The Synth Collective").firstOrNull()
            ?: r.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("tile_artwork_round:") == true }
        assertTrue(fan != null, "fans are round artist tiles: ${r.scene.renderedText()}")
    }
}
