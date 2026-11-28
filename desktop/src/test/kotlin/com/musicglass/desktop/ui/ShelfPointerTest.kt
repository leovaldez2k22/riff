package com.musicglass.desktop

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R3.9 (finding F5): a shelf pages with arrows, a fitting shelf has none, hovering a song tile offers Play,
 * and the wheel keeps scrolling the page while Shift+wheel scrolls the shelf. Offscreen; no window or provider.
 */
class ShelfPointerTest {
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
    }
    private fun descriptions(scene: ImageComposeScene) =
        nodes(scene).flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.map { it.toString() }
    private fun node(scene: ImageComposeScene, description: String): SemanticsNode = nodes(scene).first {
        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
    }
    private fun click(scene: ImageComposeScene, description: String) {
        val at = node(scene, description).boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
        scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
    }
    private fun disabled(scene: ImageComposeScene, description: String): Boolean {
        val bounds = node(scene, description).boundsInRoot
        return nodes(scene).any { it.boundsInRoot == bounds && SemanticsProperties.Disabled in it.config }
    }

    private fun withShelf(tiles: Int, reduced: Boolean = false, block: suspend (ImageComposeScene, LazyListState) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val state = LazyListState()
        val scene = ImageComposeScene(800, 300, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced, 1f)) {
                    Box(Modifier.fillMaxSize()) {
                        RiffShelf("Shelf", state = state) {
                            items(tiles) { index -> Box(Modifier.width(150.dp).fillMaxHeight()) { RiffText("Tile $index") } }
                        }
                    }
                }
            }
        }
        var frame = 0L
        suspend fun settle() { repeat(40) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close(); delay(5) } }
        try { settle(); block(scene, state) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theArrowsPageByOneScreenfulAndComeBack() = withShelf(20) { scene, state ->
        val page = state.layoutInfo.visibleItemsInfo.size
        assertTrue(page > 0, "the row laid out")
        assertTrue(page < 20, "the shelf overflows for the test to mean anything")
        assertTrue(disabled(scene, "Previous page of Shelf"), "Previous starts disabled")
        assertFalse(disabled(scene, "Next page of Shelf"), "Next can act")
        click(scene, "Next page of Shelf")
        settleFrames(scene, state) { state.firstVisibleItemIndex == page }
        assertEquals(page, state.firstVisibleItemIndex, "Next moves one screenful")
        click(scene, "Previous page of Shelf")
        settleFrames(scene, state) { state.firstVisibleItemIndex == 0 }
        assertEquals(0, state.firstVisibleItemIndex, "Previous returns to the start")
    }

    @Test fun theArrowsStopAtTheEnds() = withShelf(20) { scene, state ->
        assertFalse(disabled(scene, "Next page of Shelf"), "Next can act at the start")
        state.scrollToItem(19)
        settleFrames(scene, state) { !state.canScrollForward }
        assertTrue(disabled(scene, "Next page of Shelf"), "Next is disabled at the end")
        assertFalse(disabled(scene, "Previous page of Shelf"), "Previous can act at the end")
    }

    /** Render frames until [condition] holds, so an animated page can finish. */
    private suspend fun settleFrames(scene: ImageComposeScene, state: LazyListState, condition: () -> Boolean) {
        var frame = 0L
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "the shelf did not settle: index=${state.firstVisibleItemIndex}" }
            Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close(); delay(5)
        }
        repeat(2) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close() }
    }

    @Test fun aFittingShelfHasNoArrows() = withShelf(3) { scene, _ ->
        val descriptions = descriptions(scene)
        assertFalse(descriptions.any { it.startsWith("Previous page of") }, "no Previous when it fits: $descriptions")
        assertFalse(descriptions.any { it.startsWith("Next page of") }, "no Next when it fits: $descriptions")
    }

    @Test fun reducedMotionPagesWithoutAnimating() = withShelf(20, reduced = true) { scene, state ->
        val page = state.layoutInfo.visibleItemsInfo.size
        click(scene, "Next page of Shelf")
        // One frame only: an instant scroll lands, an animation would still be at 0.
        Snapshot.sendApplyNotifications(); scene.render(16_666_667L).close()
        assertEquals(page, state.firstVisibleItemIndex, "reduced motion jumps a whole screenful at once")
    }

    @Test fun hoveringASongTileShowsPlayWhichPlaysTheSong() = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val card = ProviderHomeCard("Cinnamon Girl", "Lana Del Rey", null, videoId = "ats00000001")
        val scene = ImageComposeScene(400, 300, Density(1f), ui) {
            RiffTheme(true) { Box(Modifier.fillMaxSize()) { ProviderTile(card, false, { commands += it }) } }
        }
        try {
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(it * 16_666_667L).close(); yield() }
            assertFalse("Play Cinnamon Girl" in descriptions(scene), "no button before hovering")
            val at = nodes(scene).first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Cinnamon Girl" } }.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Move, at)
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(100_000_000L + it * 16_666_667L).close(); yield() }
            assertTrue("Play Cinnamon Girl" in descriptions(scene), "hovering shows the tile's Play button: ${descriptions(scene)}")
            click(scene, "Play Cinnamon Girl")
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(300_000_000L + it * 16_666_667L).close(); yield() }
            assertTrue(commands.any { it is DesktopCommand.PlayTrack && it.track.title == "Cinnamon Girl" }, "Play dispatches PlayTrack: $commands")
            assertFalse(commands.any { it is DesktopCommand.BrowseProvider }, "the Play button does not browse")
        } finally { scene.close() }
    }

    @Test fun hoveringACollectionTileShowsNoPlayButton() = withOffscreenUi { ui ->
        val card = ProviderHomeCard("Gallery collection", "Riff fixtures", null, browseId = "VLgallery", kind = CatalogKind.Playlist)
        val scene = ImageComposeScene(400, 300, Density(1f), ui) {
            RiffTheme(true) { Box(Modifier.fillMaxSize()) { ProviderTile(card, false, {}) } }
        }
        try {
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(it * 16_666_667L).close(); yield() }
            val at = nodes(scene).first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Gallery collection" } }.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Move, at)
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(100_000_000L + it * 16_666_667L).close(); yield() }
            assertTrue(descriptions(scene).none { it.startsWith("Play ") }, "collection tiles get no Play button: ${descriptions(scene)}")
        } finally { scene.close() }
    }

    @Test fun aPlainWheelScrollsThePageNotTheShelf() = withWheelPage { scene, page, shelf ->
        val over = nodes(scene).first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Tile 0" } }.boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Scroll, over, scrollDelta = Offset(0f, 120f))
        settleWheel(scene)
        assertTrue(page.value > 0, "a plain wheel scrolls the page: ${page.value}")
        assertEquals(0, shelf.firstVisibleItemIndex, "a plain wheel leaves the shelf where it was")
    }

    @Test fun shiftWheelScrollsTheShelfNotThePage() = withWheelPage { scene, page, shelf ->
        val over = nodes(scene).first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Tile 0" } }.boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Scroll, over, scrollDelta = Offset(0f, 120f), keyboardModifiers = PointerKeyboardModifiers(isShiftPressed = true))
        settleWheel(scene)
        assertTrue(shelf.firstVisibleItemIndex > 0 || shelf.firstVisibleItemScrollOffset > 0, "Shift+wheel scrolls the shelf")
        assertEquals(0, page.value, "Shift+wheel does not move the page")
    }

    private var wheelFrame = 0L
    private suspend fun settleWheel(scene: ImageComposeScene) {
        repeat(20) { Snapshot.sendApplyNotifications(); scene.render(++wheelFrame * 16_666_667).close(); delay(5) }
    }

    /** A shelf inside a vertically scrollable page, with the page's and the shelf's states exposed. */
    private fun withWheelPage(block: suspend (ImageComposeScene, ScrollState, LazyListState) -> Unit) = withOffscreenUi { ui ->
        val page = ScrollState(0)
        val shelf = LazyListState()
        val scene = ImageComposeScene(800, 400, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize().verticalScroll(page)) {
                    Column {
                        Spacer(Modifier.height(180.dp))
                        RiffShelf("Shelf", state = shelf) {
                            items(20) { index -> Box(Modifier.width(150.dp).fillMaxHeight()) { RiffText("Tile $index") } }
                        }
                        Spacer(Modifier.height(900.dp))
                    }
                }
            }
        }
        try { settleWheel(scene); block(scene, page, shelf) } finally { scene.close() }
    }
}
