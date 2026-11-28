package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * PLAN.md Task 3.4 (Invariant 1): a clock tick recomposes only the composable that shows the time. The workspace
 * ([DesktopWorkspace], the window's content below the title bar) is composed offscreen in an [ImageComposeScene], so no
 * window opens (screen hold); each test checks that. [recompositionProbe] counts each region's recompositions.
 *
 * The position comes from a test clock through the same [rememberPlaybackPosition] that `main()` uses, and the host's
 * snapshot is held still: that anchors leave the snapshot alone is PlaybackClockTest's job. Here the question is only
 * whether a position read leaks into a region that should not recompose.
 */
class ShellRecompositionTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private val counts = ConcurrentHashMap<String, Int>()

    @After fun clearProbe() { RecompositionProbes.listener = null }

    @Test fun homeWithQueueInspector_tickRecomposesOnlyTheDockTime() =
        assertOnlyDockTimeRecomposes(WorkspaceRoute.Home, InspectorTab.Queue, setOf("shell", "sidebar", "stage", "dock", "dock-time", "dock-clock"))

    @Test fun focusedPlayerWithLyricsInspector_tickRecomposesOnlyTheDockTime() =
        assertOnlyDockTimeRecomposes(WorkspaceRoute.FocusedPlayer, InspectorTab.Lyrics,
            setOf("shell", "sidebar", "stage", "dock", "dock-time", "dock-clock"),
            expectRoute = WorkspaceRoute.Home, overlay = true)

    private fun assertOnlyDockTimeRecomposes(route: WorkspaceRoute, tab: InspectorTab, regions: Set<String>,
        expectRoute: WorkspaceRoute = route, overlay: Boolean = false) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty(), "a window was open before the test")
        val host = hosts.create()
        host.dispatch(DesktopCommand.SetRoute(route))
        if (!overlay) host.dispatch(DesktopCommand.ToggleInspector(tab))
        val snapshot = host.state.value
        assertEquals(expectRoute, snapshot.currentRoute)
        if (overlay) assertTrue(host.state.value.playerOpen, "the command opens the overlay instead of changing the page")
        val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, snapshot.inspectorTab)
        assertFalse(constraints.isInspectorVisible, "R4.9: no inspector column exists")

        val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = snapshot.currentEntryId, positionMs = 0, anchorNanos = 0, playing = true))
        RecompositionProbes.listener = { region -> counts.merge(region, 1, Int::plus) }
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            CompositionLocalProvider(
                LocalDesktopHost provides host,
                LocalArtworkRepository provides host.artworkRepository,
                LocalDesktopCatalog provides host.catalog.collectAsState().value,
            ) {
                Column(Modifier.fillMaxSize()) {
                    DesktopWorkspace(host, snapshot, rememberPlaybackPosition(clock), constraints, remember { FocusRequester() }, 0)
                }
            }
        }
        try {
            var frame = 0L
            fun render() { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close() }
            // Keep delayed lyrics layout and rendering on the same dispatcher.
            // Settle: the first frames compose everything and take in the catalog, which the host builds off the UI thread.
            repeat(20) { render(); yield() }
            assertEquals(regions, counts.keys.toSet(), "every region composed once (probes seen: ${counts.keys})")
            repeat(10) { render(); yield() }
            val before = HashMap(counts)

            repeat(100) { i ->
                clock.value = clock.value.copy(positionMs = (i + 1) * 1_000L, anchorNanos = System.nanoTime())
                val expected=(before["dock-clock"]?:0)+i+1
                val deadline=System.nanoTime()+2_000_000_000L
                do {render();yield();check(System.nanoTime()<deadline){"Clock collector did not publish tick ${i+1}"}}while((counts["dock-clock"]?:0)<expected)
            }

            val extra = regions.associateWith { (counts[it] ?: 0) - (before[it] ?: 0) }
            assertEquals(100, extra.getValue("dock-clock"), "the dock clock shows every one-second tick: $extra")
            assertEquals(0, extra.getValue("dock-time"), "the seek bar draws playedPx in draw phase without recomposing: $extra")
            if("player-time" in regions)assertEquals(100,extra.getValue("player-time"))
            assertEquals(emptyMap(), extra.filterKeys { it !in setOf("dock-clock","player-time") }.filterValues { it != 0 }, "extra recompositions: $extra")
            // Lag audit, 27 November 2026: the audio clock ticks every 100 ms; ticks inside one second rebuild nothing.
            val held = HashMap(counts)
            repeat(9) { i ->
                clock.value = clock.value.copy(positionMs = 100_000L + (i + 1) * 100L, anchorNanos = System.nanoTime())
                repeat(3) { render(); yield() }
            }
            val sub = regions.associateWith { (counts[it] ?: 0) - (held[it] ?: 0) }
            assertEquals(emptyMap(), sub.filterValues { it != 0 }, "sub-second ticks recomposed: $sub")
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty(), "the offscreen scene opened a window")
    }
}