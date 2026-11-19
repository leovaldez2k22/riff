package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import java.awt.Rectangle
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The owner's desktop UI audit (19 November), first batch: F1 the full player over the mini-player, F2 the main title
 * bar's native regions left on the mini-player, F5 the sidebar losing its divider, F6 the queue drop. Offscreen.
 */
class AuditBatchOneTest {
    private val song = FixtureTracks.all.first()

    @Test fun f1TheFullPlayerLeavesAtOnceForTheMiniPlayerAndComesBackOnRestore() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        var frame = 0L
        val snapshot = mutableStateOf(HostSnapshot(currentTrack = song, playerOpen = true))
        var scene: ImageComposeScene? = null
        fun has(description: String): Boolean {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene!!.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }.any {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == description }
            }
        }
        scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(false) {
                RiffPlayerHost(snapshot.value, remember { mutableStateOf(0L) }, {}) { Box(Modifier.fillMaxSize()) }
            }
        }
        fun settle(frames: Int) = repeat(frames) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            scene!!.render(++frame * 16_666_667).close()
        }
        try {
            settle(5)
            assertTrue(has("Player artwork"), "the full player is open in the main window")
            snapshot.value = snapshot.value.copy(windowMode = WindowMode.MiniCompact)
            settle(1)
            assertFalse(has("Player artwork"), "the very next frame of the mini-player has no full player over it")
            assertTrue(snapshot.value.playerOpen, "playerOpen is kept for Restore")
            snapshot.value = snapshot.value.copy(windowMode = WindowMode.Main)
            settle(60)
            assertTrue(has("Player artwork"), "Restore brings the full player back")
        } finally { scene!!.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun f2TheMiniPlayerKeepsNoneOfTheTitleBarsNativeRegions() {
        val caption = Rectangle(300, 0, 700, 44)
        val maximize = Rectangle(1108, 0, 46, 44)
        val (mainCaption, mainMaximize) = chromeRegionsFor(WindowMode.Main, caption, maximize)
        assertEquals(caption, mainCaption); assertEquals(maximize, mainMaximize)
        for (mode in listOf(WindowMode.MiniCompact, WindowMode.MiniExpanded)) {
            val (miniCaption, miniMaximize) = chromeRegionsFor(mode, caption, maximize)
            // Inside a 360 × 160 mini window, away from the resize edge, where the old caption rectangle was.
            assertEquals(0, chromeHitTest(320, 24, 360, 160, 8, false, miniCaption, miniMaximize), "$mode: no caption drag")
            assertEquals(0, chromeHitTest(1120, 24, 1200, 160, 8, false, miniCaption, miniMaximize), "$mode: no maximize")
        }
    }

    @Test fun f5AHandCollapsedSidebarCanBeReopenedAndCollapsesOnlyOnRelease() {
        val wide = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, InspectorTab.Queue, userSidebarWidth = 180.dp)
        assertTrue(wide.isCompactRail, "a sidebar dragged to its minimum is the rail")
        assertFalse(WorkspaceLayoutCalculator.narrowWindow(1440.dp), "a wide window keeps the divider")
        assertTrue(WorkspaceLayoutCalculator.narrowWindow(860.dp), "a narrow window's rail has none")
        // Reopening: any widening of the rail opens it at a usable width.
        val reopened = WorkspaceLayoutCalculator.sidebarCommit(80.dp, collapsed = true)
        assertFalse(WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, InspectorTab.Queue, reopened).isCompactRail,
            "an arrow key or a small drag reopens it ($reopened)")
        assertEquals(72.dp, WorkspaceLayoutCalculator.sidebarCommit(72.dp, collapsed = true), "no widening, no change")
        // Collapsing: mid-drag the wide sidebar stays wide at its minimum; the release collapses it.
        val preview = WorkspaceLayoutCalculator.sidebarPreview(120.dp, collapsed = false)
        assertFalse(WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, InspectorTab.Queue, preview).isCompactRail,
            "the divider stays under the pointer while dragging")
        assertTrue(WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, InspectorTab.Queue,
            WorkspaceLayoutCalculator.sidebarCommit(120.dp, collapsed = false)).isCompactRail, "the release collapses it")
    }

    @Test fun f6TheQueueDropUsesTheRowsMeasuredPlaces() {
        // Rows of 64 px with 8 px gaps, and one taller row with the "Earlier in queue" heading on top.
        val rows = listOf(QueueRowPlace("a", 0, 64), QueueRowPlace("b", 72, 64), QueueRowPlace("c", 144, 96),
            QueueRowPlace("d", 248, 64), QueueRowPlace("e", 320, 64))
        assertNull(queueDropTarget("a", 20f, rows), "a short drag stays put")
        assertEquals("b", queueDropTarget("a", 72f, rows), "one row down")
        assertEquals("d", queueDropTarget("a", 250f, rows), "past the tall row onto d, not three 48 dp rows on")
        assertEquals("e", queueDropTarget("a", 2000f, rows), "past the end lands on the last row")
        assertEquals("a", queueDropTarget("e", -2000f, rows), "past the top lands on the first row")
        assertEquals("c", queueDropTarget("a", 140f, rows), "into the gap above c picks the nearest row")
        assertNull(queueDropTarget("z", 100f, rows), "a row scrolled away does nothing")
    }
}
