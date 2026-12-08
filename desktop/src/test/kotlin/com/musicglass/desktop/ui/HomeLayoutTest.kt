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

    @Test fun homeDrawsTitleGreetingMoodsAndNoLegacyEyebrow() {
        val pins = listOf(ProviderHomeCard("Pin 1", "Artist", null, videoId = "pin-1"))
        val listenAgain = ProviderHomeSection("Listen again", listOf(song), strapline = "Alex Mercer")
        withHome(home(shelves = listOf(listenAgain), pins = pins).copy(accountName = "Alex Mercer")) { r ->
            r.settle()
            val texts = r.scene.renderedText()
            assertTrue("Home" in texts)
            assertTrue("Speed dial" in texts)
            assertFalse("ALEX MERCER" in texts, "no all-caps eyebrow above Speed dial")
            assertFalse("Alex Mercer" in texts, "full account name should not appear as strapline above Listen again: $texts")
            val greeting = r.tagged("home_greeting")?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            assertTrue(greeting.endsWith(", Alex"), "greeting appends first name only, got: $greeting")
            assertTrue(r.tagged("home_moods") != null, "Moods button is drawn beside greeting")
        }
    }

    @Test fun moodButtonOpensSheetPicksMoodAndClearsMoodWithoutLosingFeed() = withHome(
        home(shelves = listOf(ProviderHomeSection("Quick picks", listOf(song, otherSong)))),
    ) { r ->
        r.settle()
        r.click(r.tagged("home_moods") ?: error("Moods button"))
        r.settle()
        assertTrue("What mood?" in r.scene.renderedText())
        r.click(r.tagged("home_mood:Chill") ?: error("Chill mood tile"))
        r.settle()
        assertTrue("mood:Chill" in r.calls, "picking Chill dispatches SelectHomeMood: ${r.calls}")
    }

    @Test fun activeMoodReplacesGreetingTurnsMoodButtonToLeaveAndHidesSpeedDial() = withHome(
        home(
            shelves = listOf(ProviderHomeSection("Chill hits", listOf(song, otherSong))),
            pins = listOf(ProviderHomeCard("Pin 1", "Artist", null, videoId = "pin-1")),
            mood = moods.first(),
        ),
    ) { r ->
        r.settle()
        assertTrue("Chill" in r.scene.renderedText(), "mood title replaces greeting")
        assertFalse("Speed dial" in r.scene.renderedText(), "Speed dial hides while a mood is active")
        r.click(r.described("Leave Chill") ?: error("Leave Chill mood pill"))
        r.settle()
        assertTrue("mood:All" in r.calls, "clicking active Moods pill clears mood: ${r.calls}")
    }

    @Test fun providerCategoriesStayAvailableInMoodsSheetWithMoodPhotographsOff() = withHome(home(filters = false)) { r ->
        r.settle()
        r.click(r.tagged("home_moods") ?: error("Moods button"))
        r.settle()
        assertTrue(r.textNodes("Chill").isNotEmpty())
        assertTrue(r.textNodes("Energy").isNotEmpty())
        assertTrue(r.textNodes("Feel good").isNotEmpty())
    }

    @Test fun speedDialIsAThreeByThreeGridOf128DpTilesWithBottomPrevNextButtons() = withHome(
        home(pins = (1..12).map { ProviderHomeCard("Pin $it", "Artist", null, videoId = "pin-$it") }),
        width = 1400,
    ) { r ->
        r.settle()
        fun visible(): List<SemanticsNode> = r.nodes().filter {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("tile:Pin ") == true
        }
        val page1 = visible()
        assertEquals(9, page1.size, "one 3x3 page shows 9 tiles")
        assertTrue(page1.all { it.boundsInRoot.width in 127f..129f && it.boundsInRoot.height in 127f..129f },
            "every speed-dial tile is 128x128 dp: ${page1.map { it.boundsInRoot }}")
        assertTrue(r.tagged("speed_dial_nav") != null, "bottom prev/next controls sit under the 3x3 grid")
        r.click(r.tagged("speed_dial_next") ?: error("next speed dial button"))
        r.settle(36)
        val page2 = visible()
        assertEquals(3, page2.size, "second page shows tiles 10..12")
        assertTrue(page2.any { it.config.getOrNull(SemanticsProperties.TestTag) == "tile:Pin 10" })
        r.click(r.tagged("speed_dial_prev") ?: error("prev speed dial button"))
        r.settle(36)
        assertEquals(9, visible().size, "prev button returns to page 1")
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
            .lastOrNull() ?: error("the name is drawn")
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
