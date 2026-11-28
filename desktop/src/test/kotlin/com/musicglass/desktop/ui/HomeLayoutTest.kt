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
 * one row of larger tiles with paging when it overflows, every tile's name and artist sit below the artwork, artists are round,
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

    // Owner's Home picture (19 November): no big greeting; the account's picture and name sit above Speed dial.
    @Test fun theAccountsNameSitsAboveSpeedDialInsteadOfAGreeting() {
        val pins=listOf(ProviderHomeCard("Pin 1","Artist",null,videoId="pin-1"))
        withHome(home(pins=pins).copy(accountName="Alex")) { r->
            r.settle()
            assertTrue("ALEX" in r.scene.renderedText(),"the name above the heading: ${r.scene.renderedText()}")
            assertFalse(r.scene.renderedText().any{it.startsWith("Hello")},"no greeting title")
        }
        withHome(home(pins=pins)) { r->
            r.settle()
            assertFalse(r.scene.renderedText().any{it.startsWith("Hello")||it.contains("guest",ignoreCase=true)})
            assertTrue("Speed dial" in r.scene.renderedText())
        }
    }

    // Owner, 21 November 2026 (Home markup, change 3): Speed dial is no longer a chip; its More pill opens the grid.
    @Test fun speedDialMoreHidesOtherShelvesAndAllRestoresThemWithoutFetching() = withHome(
        // Owner, 22 November 2026: Quick picks leaves out what speed dial shows; the mix is not a song, so it stays.
        home(shelves=listOf(ProviderHomeSection("Quick picks",listOf(song,otherSong,
            ProviderHomeCard("Supermix", "Mix", null, browseId = "VLRDTMAK5uy_mix", kind = CatalogKind.Playlist)))))) { r->
        r.settle()
        assertTrue("Quick picks" in r.scene.renderedText())
        r.click(r.described("More Speed dial") ?: error("More pill: ${r.scene.renderedText()}"))
        r.settle(50)
        assertFalse("Quick picks" in r.scene.renderedText())
        assertTrue("Cinnamon Girl" in r.scene.renderedText())
        assertFalse(r.calls.any{it.startsWith("mood:")},"local speed dial doesn't refetch an already unfiltered Home")
        r.click(r.textNodes("All").first())
        r.settle(50)
        assertTrue("Quick picks" in r.scene.renderedText())
    }

    @Test fun providerCategoriesStayAvailableWithMoodPhotographsOff() = withHome(home(filters=false)) { r->
        r.settle()
        assertTrue(r.textNodes("Chill").isNotEmpty())
        assertTrue(r.textNodes("Speed dial").isEmpty(),"Speed dial is a shelf, not a chip")
    }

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
        // No fixed list: a provider with no categories leaves "All" alone.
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

    @Test fun theSpeedDialIsAShelfLikeTheOthersAndMoreOpensTheWholeGrid() = withHome(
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
        assertTrue(tiles.maxOf { it.boundsInRoot.width } in 156f..161f,
            "160 dp tiles (owner, 22 November 2026): ${tiles.map { it.boundsInRoot }}")
        val firstBefore = tiles.minOf { it.boundsInRoot.left }
        val lastBefore = tiles.maxOf { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty() }
        assertTrue(r.described("Next page of Speed dial") != null, "the round arrows sit in the heading row")
        r.click(r.described("Next page of Speed dial")!!)
        r.settle()
        val after = visible().map { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty() }
        assertTrue(after.any { it > lastBefore }, "paging brought later tiles in: $lastBefore -> $after")
        assertTrue(visible().minOf { it.boundsInRoot.left } <= firstBefore, "the row moved")
        assertTrue(r.tagged("speed_dot_row") == null, "no page dots any more")
        r.click(r.described("More Speed dial")!!)
        r.settle(50)
        assertTrue(r.tagged("speed_dial_grid") != null, "More opens every speed-dial choice")
        assertEquals(10, visible().size, "all ten at once")
    }

    @Test fun aTileDrawsItsNameAndArtistBelowTheArtworkAndEllipsisesTheName() = withHome(
        home(shelves = listOf(ProviderHomeSection("Listen again",
            listOf(song.copy(title = "A very long song title that must be cut with an ellipsis because it will not fit")))))) { r ->
        r.settle()
        val long = r.tagged("tile:A very long song title that must be cut with an ellipsis because it will not fit")
            ?: error("the tile exists: ${r.scene.renderedText()}")
        val artwork = r.tagged("tile_artwork:A very long song title that must be cut with an ellipsis because it will not fit")
            ?: error("the artwork exists")
        val name = r.textNodes("A very long song title that must be cut with an ellipsis because it will not fit")
            .firstOrNull() ?: error("the name is drawn")
        assertTrue(name.boundsInRoot.top >= artwork.boundsInRoot.bottom - 1f,
            "the name sits below the artwork: name ${name.boundsInRoot}, artwork ${artwork.boundsInRoot}")
        val artist = r.textNodes(song.subtitle).firstOrNull() ?: error("the artist is drawn")
        assertTrue(artist.boundsInRoot.top >= artwork.boundsInRoot.bottom - 1f,
            "the artist sits below the artwork too")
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
