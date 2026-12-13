package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.yield
import org.junit.Test

/**
 * Verifies drag-and-drop edge-scrolling in the desktop queue:
 * - Dragging near the upper or lower viewport bounds smoothly auto-scrolls the list.
 * - The dragged row stays strictly locked to the pointer on every scroll frame with zero detachment.
 * - Dropping after scrolling past the original item's slot lands accurately on the target row under the pointer.
 */
class QueueDragEdgeScrollTest {
    @get:org.junit.Rule
    internal val hosts = DesktopHostTestFixture()
    private val base = FixtureTracks.all.first()
    private val entries = (0 until 32).map { i ->
        QueueEntry("e$i", base.copy(id = "youtube:edge$i", title = "Track $i", artist = "Artist $i"))
    }

    @Test
    fun edgeScrollVelocityAndPointerSyncMathAreSymmetricAndAccurate() {
        val viewport = 500f
        val zone = 64f

        // Dead zone in the middle produces zero scroll velocity.
        assertEquals(0f, queueEdgeScrollVelocityPxPerSec(250f, viewport, zone, density = 1f))
        assertEquals(0f, queueEdgeScrollVelocityPxPerSec(64f, viewport, zone, density = 1f))
        assertEquals(0f, queueEdgeScrollVelocityPxPerSec(436f, viewport, zone, density = 1f))

        // Upper edge zone produces negative (upward) velocity that accelerates closer to/past the top edge.
        val upGentle = queueEdgeScrollVelocityPxPerSec(50f, viewport, zone, density = 1f)
        val upEdge = queueEdgeScrollVelocityPxPerSec(0f, viewport, zone, density = 1f)
        val upOvershoot = queueEdgeScrollVelocityPxPerSec(-40f, viewport, zone, density = 1f)
        assertTrue(upGentle < 0f && upEdge < upGentle && upOvershoot <= upEdge,
            "upward velocity should accelerate toward edge: gentle=$upGentle edge=$upEdge overshoot=$upOvershoot")

        // Lower edge zone is strictly symmetric with upper edge zone.
        val downGentle = queueEdgeScrollVelocityPxPerSec(450f, viewport, zone, density = 1f)
        val downEdge = queueEdgeScrollVelocityPxPerSec(500f, viewport, zone, density = 1f)
        assertEquals(-upGentle, downGentle, 0.01f)
        assertEquals(-upEdge, downEdge, 0.01f)

        // Density scales velocity proportionally.
        assertEquals(downEdge * 2f, queueEdgeScrollVelocityPxPerSec(500f, viewport, zone, density = 2f), 0.01f)

        // Small viewport caps edge zone at 25% so a middle dead zone always remains.
        assertEquals(0f, queueEdgeScrollVelocityPxPerSec(80f, viewportHeightPx = 160f, edgeZonePx = 64f, density = 1f))
        assertTrue(queueEdgeScrollVelocityPxPerSec(20f, viewportHeightPx = 160f, edgeZonePx = 64f, density = 1f) < 0f)

        // Pointer-synced dragged row top is exact inside viewport bounds and anchors cleanly outside.
        assertEquals(18f, queueDraggedRowTopPx(pointerYInViewport = 50f, grabOffsetY = 32f, viewportHeightPx = 500f), 0.001f)
        assertEquals(-32f, queueDraggedRowTopPx(pointerYInViewport = -60f, grabOffsetY = 32f, viewportHeightPx = 500f), 0.001f)
        assertEquals(468f, queueDraggedRowTopPx(pointerYInViewport = 560f, grabOffsetY = 32f, viewportHeightPx = 500f), 0.001f)

        // Viewport-Y drop target works even when the dragged row has scrolled completely out of visible rows.
        val visibleAfterScroll = listOf(
            QueueRowPlace("e18", 0, 64),
            QueueRowPlace("e19", 68, 64),
            QueueRowPlace("e20", 136, 64),
        )
        assertEquals("e19", queueDropTargetAtViewportY("e1", draggedCentreY = 95f, rows = visibleAfterScroll))
    }

    @Test
    fun draggingToLowerEdgeAutoScrollsAndKeepsDraggedRowSyncedToPointer(): Unit = withOffscreenUi { ui ->
        val moves = mutableListOf<Triple<String, Int, Long>>()
        val viewportHeight = 420
        lateinit var listState: androidx.compose.foundation.lazy.LazyListState
        val scene = ImageComposeScene(520, viewportHeight, Density(1f), ui) {
            RiffTheme(true) {
                listState = rememberRiffLazyListState()
                QueueView(
                    currentTrack = entries.first().song,
                    queueEntries = entries,
                    queueRevision = 7L,
                    currentEntryId = "e0",
                    lastRemovedItem = null,
                    onPlayQueueEntry = { _, _ -> },
                    onReorder = { _, _ -> },
                    onReorderEntry = { _, _, _ -> },
                    onMoveEntryToPosition = { id, index, rev -> moves += Triple(id, index, rev) },
                    onRemoveEntry = {},
                    onUndoRemove = {},
                    onOpenAlbum = {},
                    onOpenArtist = {},
                    listState = listState,
                )
            }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun findRow(title: String): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d == "$title, Artist ${title.removePrefix("Track ")}" }
        }
        fun handleFor(title: String): SemanticsNode {
            val rowNode = requireNotNull(findRow(title)) { "Missing row $title" }
            return nodes()
                .filter { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Drag to reorder") }
                .minBy { abs(it.boundsInRoot.center.y - rowNode.boundsInRoot.center.y) }
        }

        var time = 0L
        suspend fun stepFrame() {
            Snapshot.sendApplyNotifications()
            scene.render(time).close()
            time += 16_000_000L
            yield()
        }

        try {
            repeat(15) { stepFrame() }
            val initialFirstVisible = listState.firstVisibleItemIndex
            val initialLastVisible = listState.layoutInfo.visibleItemsInfo.last().index
            val row1 = requireNotNull(findRow("Track 1"))
            val start = handleFor("Track 1").boundsInRoot.center
            val grabOffsetY = start.y - row1.boundsInRoot.top
            val held = PointerButtons(isPrimaryPressed = true)

            // Press and drag down into the lower edge-scroll zone near the bottom of the 420px viewport.
            val edgeY = viewportHeight - 14f
            scene.sendPointerEvent(PointerEventType.Press, start, buttons = held)
            stepFrame()
            for (step in 1..6) {
                val y = start.y + (edgeY - start.y) * (step / 6f)
                scene.sendPointerEvent(PointerEventType.Move, Offset(start.x, y), buttons = held)
                stepFrame()
            }

            // Hold pointer steady in the bottom edge zone for 45 frames (~720ms) and assert:
            // 1) The list keeps auto-scrolling downward past initially visible tracks.
            // 2) On EVERY frame, Track 1's visual top remains strictly synced to (edgeY - grabOffsetY).
            val expectedTop = edgeY - grabOffsetY
            repeat(45) { frameIndex ->
                stepFrame()
                val draggedNode = requireNotNull(findRow("Track 1")) {
                    "Dragged Track 1 vanished on scroll frame $frameIndex"
                }
                val error = abs(draggedNode.boundsInRoot.top - expectedTop)
                assertTrue(
                    error <= 1.5f,
                    "Dragged row detached from pointer on frame $frameIndex: top=${draggedNode.boundsInRoot.top} expected=$expectedTop (err=$error)",
                )
            }

            val scrolledFirstVisible = listState.firstVisibleItemIndex
            assertTrue(
                scrolledFirstVisible >= initialFirstVisible + 5,
                "Lower edge drag should auto-scroll far past initial viewport: initialFirst=$initialFirstVisible scrolledFirst=$scrolledFirstVisible",
            )
            // Verify Track 1's original slot has scrolled completely off-screen while the drag stays alive.
            assertTrue(
                listState.layoutInfo.visibleItemsInfo.none { it.key == "e1" },
                "Original slot e1 should have scrolled off-screen during edge-scroll",
            )

            // Release the pointer and confirm Track 1 drops accurately onto the scrolled-in region.
            scene.sendPointerEvent(PointerEventType.Release, Offset(start.x, edgeY), buttons = PointerButtons())
            repeat(10) { stepFrame() }

            assertEquals(1, moves.size, "Expected exactly one move on drop: $moves")
            val (movedId, targetIndex, rev) = moves.single()
            assertEquals("e1", movedId)
            assertEquals(7L, rev)
            assertTrue(
                targetIndex >= initialLastVisible + 3,
                "Expected drop onto scrolled-in lower track (targetIndex=$targetIndex, initialLastVisible=$initialLastVisible)",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun draggingToUpperEdgeAutoScrollsUpwardAndKeepsDraggedRowSyncedToPointer(): Unit = withOffscreenUi { ui ->
        val moves = mutableListOf<Triple<String, Int, Long>>()
        val viewportHeight = 420
        lateinit var listState: androidx.compose.foundation.lazy.LazyListState
        val scene = ImageComposeScene(520, viewportHeight, Density(1f), ui) {
            RiffTheme(true) {
                listState = rememberRiffLazyListState()
                QueueView(
                    currentTrack = entries.first().song,
                    queueEntries = entries,
                    queueRevision = 11L,
                    currentEntryId = "e0",
                    lastRemovedItem = null,
                    onPlayQueueEntry = { _, _ -> },
                    onReorder = { _, _ -> },
                    onReorderEntry = { _, _, _ -> },
                    onMoveEntryToPosition = { id, index, rev -> moves += Triple(id, index, rev) },
                    onRemoveEntry = {},
                    onUndoRemove = {},
                    onOpenAlbum = {},
                    onOpenArtist = {},
                    listState = listState,
                )
            }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun findRow(title: String): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d == "$title, Artist ${title.removePrefix("Track ")}" }
        }
        fun handleFor(title: String): SemanticsNode {
            val rowNode = requireNotNull(findRow(title)) { "Missing row $title" }
            return nodes()
                .filter { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Drag to reorder") }
                .minBy { abs(it.boundsInRoot.center.y - rowNode.boundsInRoot.center.y) }
        }

        var time = 0L
        suspend fun stepFrame() {
            Snapshot.sendApplyNotifications()
            scene.render(time).close()
            time += 16_000_000L
            yield()
        }

        try {
            repeat(15) { stepFrame() }
            // Scroll down via mouse wheel so we start in the lower half of the queue.
            repeat(30) {
                scene.sendPointerEvent(
                    PointerEventType.Scroll,
                    position = Offset(260f, 200f),
                    scrollDelta = Offset(0f, 2f),
                )
                stepFrame()
            }
            repeat(25) { stepFrame() }

            val startFirstVisible = listState.firstVisibleItemIndex
            assertTrue(startFirstVisible >= 12, "Wheel scroll should move down into queue first: firstVisible=$startFirstVisible")

            // Pick a visible track near the lower half of the current viewport.
            val visibleItems = listState.layoutInfo.visibleItemsInfo
            val pickedItem = visibleItems[visibleItems.size / 2]
            val pickedNum = (pickedItem.key as String).removePrefix("e").toInt()
            val pickedTitle = "Track $pickedNum"
            val pickedRow = requireNotNull(findRow(pickedTitle))
            val start = handleFor(pickedTitle).boundsInRoot.center
            val grabOffsetY = start.y - pickedRow.boundsInRoot.top
            val held = PointerButtons(isPrimaryPressed = true)

            // Drag into the upper edge-scroll zone (y = 14px).
            val topEdgeY = 14f
            scene.sendPointerEvent(PointerEventType.Press, start, buttons = held)
            stepFrame()
            for (step in 1..6) {
                val y = start.y + (topEdgeY - start.y) * (step / 6f)
                scene.sendPointerEvent(PointerEventType.Move, Offset(start.x, y), buttons = held)
                stepFrame()
            }

            // Hold pointer steady in the top edge zone for 45 frames and assert upward scroll + strict pointer sync.
            val expectedTop = topEdgeY - grabOffsetY
            repeat(45) { frameIndex ->
                stepFrame()
                val draggedNode = requireNotNull(findRow(pickedTitle)) {
                    "Dragged $pickedTitle vanished on upward scroll frame $frameIndex"
                }
                val error = abs(draggedNode.boundsInRoot.top - expectedTop)
                assertTrue(
                    error <= 1.5f,
                    "Dragged row detached during upward edge-scroll on frame $frameIndex: top=${draggedNode.boundsInRoot.top} expected=$expectedTop",
                )
            }

            val scrolledFirstVisible = listState.firstVisibleItemIndex
            assertTrue(
                scrolledFirstVisible <= startFirstVisible - 5,
                "Upper edge drag should auto-scroll upward: startFirst=$startFirstVisible scrolledFirst=$scrolledFirstVisible",
            )

            // Release pointer and confirm the track lands on an earlier slot.
            scene.sendPointerEvent(PointerEventType.Release, Offset(start.x, topEdgeY), buttons = PointerButtons())
            repeat(10) { stepFrame() }

            assertEquals(1, moves.size, "Expected one upward move on drop: $moves")
            val (movedId, targetIndex, rev) = moves.single()
            assertEquals("e$pickedNum", movedId)
            assertEquals(11L, rev)
            assertTrue(
                targetIndex <= startFirstVisible - 3,
                "Expected drop onto scrolled-in upper track (targetIndex=$targetIndex, startFirst=$startFirstVisible, picked=$pickedNum)",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun redesignQueueHelpersPreservePlaybackOrderAndRemoteMoveAnchors() {
        val u1 = QueueEntry("u1", base.copy(id = "youtube:u1", title = "U1"), automatic = false)
        val u2 = QueueEntry("u2", base.copy(id = "youtube:u2", title = "U2"), automatic = false)
        val a1 = QueueEntry("a1", base.copy(id = "youtube:a1", title = "A1"), automatic = true)
        val a2 = QueueEntry("a2", base.copy(id = "youtube:a2", title = "A2"), automatic = true)

        // Normal split puts user entries in Up next and trailing automatic entries in Autoplay.
        val (upNormal, autoNormal) = splitUpcomingAndAutoplay(listOf(u1, u2, a1, a2))
        assertEquals(listOf("u1", "u2"), upNormal.map { it.queueId })
        assertEquals(listOf("a1", "a2"), autoNormal.map { it.queueId })

        // Dragging an automatic track above a user track keeps visual order identical to true playback order.
        val (upPromoted, autoPromoted) = splitUpcomingAndAutoplay(listOf(a2, u1, u2, a1))
        assertEquals(listOf("a2", "u1", "u2"), upPromoted.map { it.queueId })
        assertEquals(listOf("a1"), autoPromoted.map { it.queueId })

        // All-automatic radio queues keep everything under Autoplay.
        val (upAllAuto, autoAllAuto) = splitUpcomingAndAutoplay(listOf(a1, a2))
        assertTrue(upAllAuto.isEmpty())
        assertEquals(listOf("a1", "a2"), autoAllAuto.map { it.queueId })

        // Remote phone queue Move anchor: moving down lands AFTER target; moving up lands BEFORE target.
        val ids = listOf("a", "b", "c", "d")
        assertEquals("c", remoteQueueMoveAfterId(ids, draggedIndex = 1, targetIndex = 2))
        assertEquals("d", remoteQueueMoveAfterId(ids, draggedIndex = 1, targetIndex = 3))
        assertEquals("a", remoteQueueMoveAfterId(ids, draggedIndex = 2, targetIndex = 1))
        assertEquals(null, remoteQueueMoveAfterId(ids, draggedIndex = 2, targetIndex = 0))
    }

    @Test
    fun redesignQueuePanelHandleDragAndRowBodyDragReorderCleanly(): Unit = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val host = hosts.create()
        val testSongs = (0 until 8).map { i ->
            base.copy(id = "youtube:rq$i", title = "Redesign Track $i", artist = "Artist $i")
        }
        host.dispatch(DesktopCommand.PlayCollection(testSongs, startIndex = 0))
        val snap = host.snapshot
        val position = androidx.compose.runtime.mutableLongStateOf(0L)
        val playerState = FullPlayerState(
            track = snap.currentTrack,
            playing = true,
            buffering = false,
            volume = 1f,
            shuffle = false,
            repeatMode = RepeatMode.Off,
            sing = false,
            saved = false,
            visualizerShown = false,
            sleepText = null,
            outputName = "Speakers",
            lyricLine = null,
        )

        val scene = ImageComposeScene(600, 620, Density(1f), ui) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDesktopHost provides host) {
                RiffTheme(true) {
                    FullPlayerRedesignQueuePanel(
                        state = playerState,
                        position = position,
                        dispatch = { cmd ->
                            commands += cmd
                            host.dispatch(cmd)
                        },
                        compact = false,
                    )
                }
            }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun handleOf(title: String): SemanticsNode = requireNotNull(
            nodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Reorder $title")
            },
        ) { "Missing drag handle for $title" }
        fun rowOf(title: String): SemanticsNode = requireNotNull(
            nodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Play $title")
            },
        ) { "Missing row for $title" }

        var time = 0L
        suspend fun stepFrame() {
            Snapshot.sendApplyNotifications()
            scene.render(time).close()
            time += 16_000_000L
            yield()
        }

        try {
            repeat(12) { stepFrame() }
            val upcoming = host.snapshot.queueEntries.drop(1)
            assertEquals(7, upcoming.size, "Expected 7 upcoming tracks before drag")

            // 1) Drag handle of Track 1 down onto Track 3.
            val startHandle = handleOf("Redesign Track 1").boundsInRoot.center
            val targetRow3 = rowOf("Redesign Track 3").boundsInRoot.center
            val held = PointerButtons(isPrimaryPressed = true)
            scene.sendPointerEvent(PointerEventType.Press, startHandle, buttons = held)
            stepFrame()
            for (step in 1..8) {
                val y = startHandle.y + (targetRow3.y - startHandle.y) * (step / 8f)
                scene.sendPointerEvent(PointerEventType.Move, Offset(startHandle.x, y), buttons = held)
                stepFrame()
            }
            scene.sendPointerEvent(PointerEventType.Release, Offset(startHandle.x, targetRow3.y), buttons = PointerButtons())
            repeat(8) { stepFrame() }

            val move1 = commands.filterIsInstance<DesktopCommand.MoveQueueEntryToPosition>()
            assertEquals(1, move1.size, "Handle drag should emit exactly one move: $commands")
            assertEquals(upcoming[0].queueId, move1.single().entryId)
            assertEquals(3, move1.single().targetIndex)
            assertTrue(commands.none { it is DesktopCommand.PlayQueueEntry }, "Dragging the handle must never trigger play")

            // 2) Drag body of Track 4 up onto Track 2.
            commands.clear()
            val startRow4 = rowOf("Redesign Track 4").boundsInRoot.center
            val targetRow2 = rowOf("Redesign Track 2").boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, startRow4, buttons = held)
            stepFrame()
            for (step in 1..8) {
                val y = startRow4.y + (targetRow2.y - startRow4.y) * (step / 8f)
                scene.sendPointerEvent(PointerEventType.Move, Offset(startRow4.x, y), buttons = held)
                stepFrame()
            }
            scene.sendPointerEvent(PointerEventType.Release, Offset(startRow4.x, targetRow2.y), buttons = PointerButtons())
            repeat(8) { stepFrame() }

            val move2 = commands.filterIsInstance<DesktopCommand.MoveQueueEntryToPosition>()
            assertEquals(1, move2.size, "Row-body drag should emit exactly one move: $commands")
            assertEquals(upcoming[3].queueId, move2.single().entryId)
            assertEquals(1, move2.single().targetIndex)
            assertTrue(commands.none { it is DesktopCommand.PlayQueueEntry }, "Dragging a row body must not trigger play on release")
        } finally {
            scene.close()
        }
    }
}
