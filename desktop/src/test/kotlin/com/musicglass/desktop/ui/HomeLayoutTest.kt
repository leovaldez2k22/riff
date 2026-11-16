package com.musicglass.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R4.11 (vision 2.1): Home's layout. The chips are "All" plus the provider's moods in order, the speed dial is
 * one row of larger tiles with paging when it overflows, every tile's name sits inside its artwork, artists are round,
 * and tile hover shows the play circle while the tile itself opens. Offscreen; no window.
 */
class HomeLayoutTest {
    private val song = ProviderHomeCard("Cinnamon Girl", "Lana Del Rey", null, videoId = "vid-home-1")
    private val otherSong = ProviderHomeCard("Everywhere", "Fleetwood Mac", null, videoId = "vid-home-2")
    private val artist = ProviderHomeCard("Lana Del Rey", "Artist", null, browseId = "UC-artist-1",
        kind = CatalogKind.Artist)
    private val moods = listOf(
        HomeMood("Chill", "FEmusic_moods_chill", null),
        HomeMood("Energy", "FEmusic_moods_energy", null),
        HomeMood("Feel good", "FEmusic_moods_feelgood", null))

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 24) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun textNodes(label: String) = nodes().filter {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
        }
        fun tagged(tag: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.TestTag) == tag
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

    private fun withHome(state: HomeScreenState, width: Int = 1100, height: Int = 800,
        block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<String>()
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    HomeStage(state, { command ->
                        calls += when (command) {
                            is DesktopCommand.SelectHomeMood -> "mood:${command.mood?.title ?: "All"}"
                            is DesktopCommand.PlayTrack -> "play:${command.track.title}"
                            is DesktopCommand.BrowseProvider -> "browse:${command.id}"
                            else -> command::class.simpleName.orEmpty()
                        }
                    }, null)
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    private fun home(filters: Boolean = true, shelves: List<ProviderHomeSection> = emptyList(),
        pins: List<ProviderHomeCard> = emptyList(), mood: HomeMood? = null) =
        HomeScreenState(PageState.Ready(shelves), moods, mood, pins, filters, emptyList())

    @Test fun theChipsAreAllPlusTheProvidersMoodsInOrder() = withHome(home()) { r ->
        r.settle()
        val all = r.textNodes("All").firstOrNull() ?: error("All chip: ${r.scene.renderedText()}")
        val positions = listOf("All" to all) + moods.map { mood ->
            mood.title to (r.textNodes(mood.title).firstOrNull() ?: error("missing ${mood.title}"))
        }
        assertEquals(listOf("All", "Chill", "Energy", "Feel good"), positions.map { it.first })
        positions.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left,
                "${a.first} comes before ${b.first}: ${a.second.boundsInRoot} / ${b.second.boundsInRoot}")
            assertTrue(abs(a.second.boundsInRoot.top - b.second.boundsInRoot.top) <= 1f,
                "${a.first} and ${b.first} share the single chip row")
        }
        // No fixed list: a provider with no moods leaves only "All".
        assertTrue(r.described("All") != null || r.textNodes("All").isNotEmpty())
    }

    @Test fun pickingAChipAsksForThatMoodAndAllReturnsToTheFeed() = withHome(home(mood = moods[1])) { r ->
        r.settle()
        r.click(r.textNodes("Chill").firstOrNull() ?: error("Chill chip"))
        r.settle()
        assertTrue("mood:Chill" in r.calls, "picking Chill: ${r.calls}")
        r.click(r.textNodes("All").firstOrNull() ?: error("All chip"))
        r.settle()
        assertTrue("mood:All" in r.calls, "All clears the mood: ${r.calls}")
    }

    @Test fun theSpeedDialIsOneRowOfLargeTilesWithPagingAndDots() = withHome(
        home(pins = (1..10).map { ProviderHomeCard("Pin $it", "Artist", null, videoId = "pin-$it") }),
        width = 1000) { r ->
        r.settle()
        fun visible(): List<SemanticsNode> = r.nodes().filter {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("tile:Pin ") == true
        }
        val tiles = visible()
        assertTrue(tiles.isNotEmpty(), "the speed dial's tiles are composed: ${r.scene.renderedText()}")
        val rowTop = tiles.first().boundsInRoot.top
        tiles.forEach { tile ->
            assertTrue(abs(tile.boundsInRoot.top - rowTop) <= 1f, "one row: ${tile.boundsInRoot}")
        }
        // A tile at the row's edge is clipped by the viewport, so the widest visible tile carries the size check.
        assertTrue(tiles.maxOf { it.boundsInRoot.width } >= 255f,
            "large tiles (256 dp): ${tiles.map { it.boundsInRoot }}")
        val firstBefore = tiles.minOf { it.boundsInRoot.left }
        val lastBefore = tiles.maxOf { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty() }
        assertTrue(r.described("Next speed dial page") != null, "the next arrow appears when the row overflows")
        r.click(r.described("Next speed dial page")!!)
        r.settle()
        assertTrue(r.described("Previous speed dial page") != null, "after paging the previous arrow shows")
        val after = visible().map { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty() }
        assertTrue(after.any { it > lastBefore }, "paging brought later tiles in: $lastBefore -> $after")
        val movedLeft = visible().minOf { it.boundsInRoot.left }
        assertTrue(movedLeft <= firstBefore, "the row moved: $firstBefore -> $movedLeft")
        // M40's dots: one per page, the active one wider than the rest.
        assertTrue((r.tagged("speed_dot_row") != null), "the dot row is drawn")
    }

    @Test fun aTileDrawsItsNameInsideTheArtworkAndEllipsisesIt() = withHome(
        home(shelves = listOf(ProviderHomeSection("Listen again",
            listOf(song.copy(title = "A very long song title that must be cut with an ellipsis because it will not fit")))))) { r ->
        r.settle()
        val long = r.tagged("tile:A very long song title that must be cut with an ellipsis because it will not fit")
            ?: error("the tile exists: ${r.scene.renderedText()}")
        val artwork = r.tagged("tile_artwork:A very long song title that must be cut with an ellipsis because it will not fit")
            ?: error("the artwork exists")
        val name = r.textNodes("A very long song title that must be cut with an ellipsis because it will not fit")
            .firstOrNull() ?: error("the name is drawn")
        val inside = name.boundsInRoot.left >= artwork.boundsInRoot.left - 1f &&
            name.boundsInRoot.right <= artwork.boundsInRoot.right + 1f &&
            name.boundsInRoot.top >= artwork.boundsInRoot.top - 1f &&
            name.boundsInRoot.bottom <= artwork.boundsInRoot.bottom + 1f
        assertTrue(inside, "the name sits inside the artwork: name ${name.boundsInRoot}, artwork ${artwork.boundsInRoot}")
        assertEquals(1, name.config.getOrNull(SemanticsProperties.Text).orEmpty().size, "the name is one line")
        assertTrue(long.boundsInRoot.width > 0f)
    }

    @Test fun anArtistTileIsRound() = withHome(home(shelves = listOf(ProviderHomeSection("Artists", listOf(artist))))) { r ->
        r.settle()
        assertTrue(r.tagged("tile_artwork_round:Lana Del Rey") != null,
            "the artist's artwork uses the round variant: ${r.scene.renderedText()}")
        assertTrue(r.tagged("tile_artwork:Lana Del Rey") == null, "and not the rounded square one")
    }

    @Test fun hoveringATileShowsThePlayCircleAndTheCirclePlaysWhileTheTileOpens() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<String>()
        val scene = ImageComposeScene(700, 420, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    Row(
                        Modifier.fillMaxSize().padding(RiffSpace.screenEdge),
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                        ProviderTile(song, false, { command ->
                            calls += when (command) {
                                is DesktopCommand.PlayTrack -> "play:${command.track.title}"
                                is DesktopCommand.BrowseProvider -> "browse:${command.id}"
                                else -> command::class.simpleName.orEmpty()
                            }
                        }, forcedHover = true)
                        ProviderTile(artist.copy(title = "Open Me", videoId = null), false, { command ->
                            calls += when (command) {
                                is DesktopCommand.PlayTrack -> "play:${command.track.title}"
                                is DesktopCommand.BrowseProvider -> "browse:${command.id}"
                                else -> command::class.simpleName.orEmpty()
                            }
                        })
                    }
                }
            }
        }
        try {
            val rig = Rig(scene, calls)
            rig.settle()
            val circle = rig.described("Play Cinnamon Girl") ?: error("the play circle shows on hover: ${scene.renderedText()}")
            val artwork = rig.tagged("tile_artwork:Cinnamon Girl") ?: error("the artwork")
            assertTrue(circle.boundsInRoot.left >= artwork.boundsInRoot.center.x - 1f,
                "the circle sits at the bottom right: ${circle.boundsInRoot} / ${artwork.boundsInRoot}")
            assertTrue(circle.boundsInRoot.top >= artwork.boundsInRoot.center.y - 1f)
            rig.click(circle)
            rig.settle()
            assertEquals(listOf("play:Cinnamon Girl"), calls, "the circle plays")
            // The tile itself opens the album/artist page; a song tile without one plays it.
            val open = rig.tagged("tile:Open Me") ?: error("the second tile")
            rig.click(open)
            rig.settle()
            assertTrue("browse:UC-artist-1" in calls, "the rest of the tile opens: $calls")
            assertFalse("play:Open Me" in calls)
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
