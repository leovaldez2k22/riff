@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Recovery R4.3: the pop-up host. Placement clamps and flips like the phone, the unfold is the phone's shape, the pop-up
 * stays until it has folded, Esc dismisses, and the page's Kyant reader count returns to 0.
 */
class RiffGlassPopupTest {
    private val window = IntSize(1200, 800)
    private val panel = IntSize(260, 300)

    @Test fun placementSitsBelowTheAnchorAndFlipsAboveAtTheBottom() {
        val anchor = Rect(100f, 100f, 140f, 140f)
        val below = popupOffset(anchor, window, panel, PopupPlacement.Below, 12, 0, 0); assertEquals(100, below.x); assertEquals(140, below.y)
        val low = Rect(100f, 650f, 140f, 690f)
        val above = popupOffset(low, window, panel, PopupPlacement.Below, 12, 0, 0); assertEquals(100, above.x); assertEquals(350, above.y, "no room below, so it opens above the anchor")
    }

    @Test fun placementKeepsTheMarginAndClearsThePlayerBar() {
        val atEdge = Rect(-200f, 20f, 40f, 60f)
        val clamped = popupOffset(atEdge, window, panel, PopupPlacement.Below, 12, 0, 0)
        assertEquals(12, clamped.x, "never closer than the margin")
        val tall = IntSize(260, 600)
        val cleared = popupOffset(Rect(100f, 700f, 140f, 740f), window, tall, PopupPlacement.Below, 12, 0, 120)
        assertTrue(cleared.y + tall.height <= 800 - 120, "stays above the player bar: $cleared")
        val end = popupOffset(Rect(1000f, 100f, 1040f, 140f), window, panel, PopupPlacement.End, 12, 0, 0)
        assertEquals(1040 - 260, end.x, "End aligns to the anchor's end edge")
    }

    @Test fun theUnfoldStartsAsAFortyDpFootprintAndEndsAsThePanel() {
        val (startRect, startCorner) = unfoldRect(0f, Offset(130f, 150f), 260f, 300f, cornerPx = 28f, radiusPx = 20f)
        assertEquals(Rect(110f, 130f, 150f, 170f), startRect, "a 40 dp square around the anchor")
        assertEquals(20f, startCorner)
        val (endRect, endCorner) = unfoldRect(1f, Offset(130f, 150f), 260f, 300f, cornerPx = 28f, radiusPx = 20f)
        assertEquals(Rect(0f, 0f, 260f, 300f), endRect)
        assertEquals(28f, endCorner)
    }

    @Test fun aTinyPieceClampsTheFootprintInside() {
        val (rect, corner) = unfoldRect(0f, Offset(5f, 5f), 30f, 20f, cornerPx = 28f, radiusPx = 20f)
        assertEquals(10f, corner, "the radius is at most half the shorter side")
        assertTrue(rect.left >= 0f && rect.top >= 0f && rect.right <= 30f && rect.bottom <= 20f, "$rect")
    }

    @Test fun openingASecondPopupClosesTheFirstAndASubMenuSharesItsParent() {
        var firstAsked = 0
        var secondAsked = 0
        RiffPopupRegistry.claim("menu-a") { firstAsked++ }
        RiffPopupRegistry.claim("menu-a") { }
        assertEquals(0, firstAsked, "a sub-menu names its parent, so nothing is dismissed")
        RiffPopupRegistry.claim("menu-b") { secondAsked++ }
        assertEquals(1, firstAsked, "a second pop-up asks the first to close")
        RiffPopupRegistry.release("menu-a")
        RiffPopupRegistry.claim("menu-c") { }
        assertEquals(1, secondAsked, "the first pop-up's late release did not give the slot away")
        RiffPopupRegistry.release("menu-c")
    }

    /** Composes a host over a shell with a page layer; returns the scene, the backdrop and the expanded state. */
    private fun rig(reduced: Boolean, block: suspend (ImageComposeScene, RiffBackdrop, androidx.compose.runtime.MutableState<Boolean>) -> Unit) =
        withOffscreenUi { ui ->
            val expanded = mutableStateOf(true)
            var backdrop: RiffBackdrop? = null
            val scene = ImageComposeScene(900, 700, Density(1f), ui) {
                RiffTheme(reduced) {
                    RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                        val b = LocalRiffBackdrop.current
                        backdrop = b
                        Box(Modifier.fillMaxSize().then(if (b != null) Modifier.kyantPageSource(b) else Modifier)) {
                            Box(Modifier.size(80.dp))
                        }
                        if (b != null) CompositionLocalProvider(LocalRiffBackdrop provides b) {
                            RiffGlassPopup(expanded = expanded.value, onDismissRequest = { expanded.value = false },
                                anchor = Rect(200f, 200f, 240f, 230f), placement = PopupPlacement.Below,
                                paneTitle = "Song options", clearPlayerBar = false) {
                                RiffGlassMenuRow("Add to queue", onClick = {})
                                RiffGlassMenuDivider()
                                RiffGlassMenuRow("Add to playlist", onClick = {})
                            }
                        }
                    }
                }
            }
            try {
                var frame = 0L
                suspend fun settle(frames: Int = 20) { repeat(frames) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667L).close(); kotlinx.coroutines.delay(6) } }
                settle()
                assertNotNull(backdrop)
                block(scene, backdrop!!, expanded)
            } finally { scene.close() }
        }

    @Test fun escDismissesThePopup() = rig(reduced = false) { scene, _, expanded ->
        scene.sendKeyEvent(KeyEvent(key = Key.Escape, type = KeyEventType.KeyDown))
        Snapshot.sendApplyNotifications(); scene.render(2_000_000_000L).close()
        assertEquals(false, expanded.value, "Esc asks the owner of the state to dismiss")
    }

    @Test fun thePopupStaysUntilItHasFoldedThenLeaves() = rig(reduced = false) { scene, backdrop, expanded ->
        
        assertTrue(scene.renderedText().contains("Add to queue"), "the menu is on screen")
        assertEquals(0, backdrop.pageReaders, "the pop-up is opaque and reads no layer (no glass, 10 December 2026)")
        expanded.value = false
        Snapshot.sendApplyNotifications()
        repeat(3) { Snapshot.sendApplyNotifications(); scene.render((100 + it) * 16_666_667L).close(); kotlinx.coroutines.delay(6) }
        assertTrue(scene.renderedText().contains("Add to queue"), "still composed while folding")
        repeat(30) { Snapshot.sendApplyNotifications(); scene.render((200 + it) * 16_666_667L).close(); kotlinx.coroutines.delay(6) }
        assertTrue(!scene.renderedText().contains("Add to queue"), "gone once the fold has finished")
        assertEquals(0, backdrop.pageReaders, "still nothing reads the page")
    }

    @Test fun reducedMotionLeavesAtOnce() = rig(reduced = true) { scene, _, expanded ->
        expanded.value = false
        repeat(3) { Snapshot.sendApplyNotifications(); scene.render(3_000_000_000L + it * 16_000_000L).close(); kotlinx.coroutines.delay(6) }
        assertTrue(!scene.renderedText().contains("Add to queue"), "reduced motion does not wait")
    }

}
