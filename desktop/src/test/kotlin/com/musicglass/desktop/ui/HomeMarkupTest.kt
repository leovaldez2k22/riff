package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner, 21 November 2026: the Home markup's six changes. Home ignores the 1280 dp column, rails run to the window's
 * edge, Quick picks shows as rows of songs, and the bar's film and the sidebar card keep their glass.
 */
class HomeMarkupTest {
    private companion object { const val WIDTH = 1400 }
    private val songs = (1..9).map { ProviderHomeCard("Song $it", "Song · Artist $it", null, videoId = "pick-$it") }
    private val albums = (1..12).map { ProviderHomeCard("Album $it", "Album · Artist", null, browseId = "MPRE-$it", kind = CatalogKind.Album) }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }
    private fun tag(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.TestTag).orEmpty()

    private fun withHome(shelves: List<ProviderHomeSection>, width: Int = WIDTH, block: (ImageComposeScene) -> Unit) = withOffscreenUi { ui ->
        val state = HomeScreenState(PageState.Ready(shelves), emptyList(), null, emptyList(), true, emptyList())
        val scene = ImageComposeScene(width, 1400, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    HomeStage(state, {}, null)
                }
            }
        }
        try {
            repeat(30) { frame -> Snapshot.sendApplyNotifications(); yield(); scene.render(frame * 16_666_667L).close() }
            block(scene)
        } finally { scene.close() }
    }

    /** Listen again fills the speed dial, so Quick picks keeps its own songs. */
    private val again = (1..SPEED_DIAL_SIZE).map { ProviderHomeCard("Again $it", "Song · Artist", null, videoId = "again-$it") }

    @Test fun quickPicksShowAsColumnsOfFourSongRows() = withHome(listOf(ProviderHomeSection("Listen again", again), ProviderHomeSection("Quick picks", songs))) { scene ->
        val all = nodes(scene)
        val columns = all.filter { tag(it) == "pick_column" }
        assertEquals(3, columns.size, "nine songs make columns of 4, 4 and 1")
        val rows = all.filter { tag(it).startsWith("pick:") }.sortedBy { it.boundsInRoot.top }
        assertTrue(rows.isNotEmpty(), "song rows")
        assertTrue(rows.none { tag(it).startsWith("tile:") }, "no tiles in Quick picks")
        val first = all.first { tag(it) == "pick:Song 1" }
        val second = all.first { tag(it) == "pick:Song 2" }
        assertTrue(second.boundsInRoot.top > first.boundsInRoot.bottom - 1f, "Song 2 sits below Song 1 in the same column")
        assertTrue(isPicksShelf(ProviderHomeSection("Your quick picks", songs)))
        assertTrue(!isPicksShelf(ProviderHomeSection("Albums for you", albums)))
    }

    /** Owner, 22 November 2026: speed dial and Quick picks showed the same songs; Quick picks gives way. */
    @Test fun quickPicksLeavesOutWhatSpeedDialShows() {
        val picks = ProviderHomeSection("Quick picks", songs)
        val speed = withSpeedDialPins(emptyList(), homeSpeedDialCandidates(emptyList(), listOf(ProviderHomeSection("Listen again", songs.take(3)), picks)))
        assertEquals(songs, speed, "with too few to fill it, speed dial takes Quick picks' songs too")
        assertEquals(null, withoutSpeedDialSongs(picks, speed), "nothing left: no Quick picks shelf")
        val some = withoutSpeedDialSongs(picks, songs.take(5))!!
        assertEquals(songs.drop(5), some.cards); assertEquals("Quick picks", some.title)
        assertEquals(picks, withoutSpeedDialSongs(picks, emptyList()))
    }

    @Test fun homeDoesNotRepeatSpeedDialSongsInQuickPicks() = withHome(listOf(ProviderHomeSection("Listen again", again.take(4)),
        ProviderHomeSection("Quick picks", songs), ProviderHomeSection("Albums for you", albums))) { scene ->
        val all = nodes(scene)
        assertTrue(all.none { tag(it).startsWith("pick:") }, "every pick is already in the speed dial")
        assertTrue(all.none { tag(it) == "pick_column" })
    }

    @Test fun railsRunToTheWindowsEdgeWhileHeadingsKeepTheMargin() = withHome(listOf(ProviderHomeSection("Albums for you", albums))) { scene ->
        val tiles = nodes(scene).filter { tag(it).startsWith("tile:Album ") }
        val right = tiles.maxOf { it.boundsInRoot.right }
        assertTrue(right + RiffHome.tileGap.value >= WIDTH - 1f, "tiles run on to the window's edge (at most a gap short): $right of $WIDTH")
        val heading = nodes(scene).first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == "Albums for you" } }
        val next = nodes(scene).first { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d == "Next page of Albums for you" } }
        assertTrue(next.boundsInRoot.right <= WIDTH - (RiffSpace.screenEdge + RiffHome.pageEnd).value + 1f,
            "the arrows keep the page margin: ${next.boundsInRoot}")
        assertTrue(heading.boundsInRoot.left < 100f)
    }

    @Test fun theBarsFilmDarkensWithoutReachingTheVeilThatHidTheGlass() {
        val combined = 1f - (1f - RiffSidebar.DOCK_TINT_ALPHA) * (1f - RiffPlayerBar.FILM)
        assertTrue(combined in .5f..<.58f, "bar film $combined")
    }
}
