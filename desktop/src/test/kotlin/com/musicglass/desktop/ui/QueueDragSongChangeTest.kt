package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner, 22 November 2026: dragging a queue row while the song changed left the row lifted over its neighbour. */
class QueueDragSongChangeTest {
    private val base = FixtureTracks.all.first()
    private val entries = listOf("Now", "Bravo", "Charlie", "Delta", "Echo").mapIndexed { i, title ->
        QueueEntry("e$i", base.copy(id = "youtube:song$i", title = title, artist = "Artist $i"))
    }

    @Test fun aDragGoesOnWhenTheSongChangesAndDropsOnTheQueueAsItIsThen(): Unit = withOffscreenUi { ui ->
        val current = mutableStateOf("e0")
        val revision = mutableStateOf(1L)
        val moves = mutableListOf<Triple<String, Int, Long>>()
        val scene = ImageComposeScene(600, 700, Density(1f), ui) {
            RiffTheme(true) {
                QueueView(currentTrack = entries.first { it.queueId == current.value }.song, queueEntries = entries,
                    queueRevision = revision.value, currentEntryId = current.value, lastRemovedItem = null,
                    onPlayQueueEntry = { _, _ -> }, onReorder = { _, _ -> }, onReorderEntry = { _, _, _ -> },
                    onMoveEntryToPosition = { id, index, rev -> moves += Triple(id, index, rev) },
                    onRemoveEntry = {}, onUndoRemove = {}, onOpenAlbum = {}, onOpenArtist = {})
            }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun row(title: String) = nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.startsWith("$title, ") } }
        fun handle(title: String) = nodes().filter { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Drag to reorder") }
            .minBy { kotlin.math.abs(it.boundsInRoot.center.y - row(title).boundsInRoot.center.y) }
        var time = 0L
        suspend fun frames(n: Int = 12) = repeat(n) { Snapshot.sendApplyNotifications(); scene.render(time).close(); time += 16_000_000L; yield() }
        try {
            frames(20)
            val start = handle("Charlie").boundsInRoot.center
            val pitch = row("Delta").boundsInRoot.top - row("Charlie").boundsInRoot.top
            val held = PointerButtons(isPrimaryPressed = true)
            scene.sendPointerEvent(PointerEventType.Press, start, buttons = held)
            for (i in 1..6) { scene.sendPointerEvent(PointerEventType.Move, Offset(start.x, start.y + pitch * .2f * i), buttons = held); frames(1) }
            val before = row("Charlie").boundsInRoot.top
            // The song changes mid-drag: Bravo plays, so it leaves Up next and the rows below it move up a row.
            Snapshot.withMutableSnapshot { current.value = "e1"; revision.value = 2L }
            frames(40)
            assertTrue(kotlin.math.abs(row("Charlie").boundsInRoot.top - before) <= 2f,
                "the dragged row stays under the pointer: ${row("Charlie").boundsInRoot.top} vs $before")
            scene.sendPointerEvent(PointerEventType.Move, Offset(start.x, start.y + pitch * 1.3f), buttons = held); frames(2)
            scene.sendPointerEvent(PointerEventType.Release, Offset(start.x, start.y + pitch * 1.3f), buttons = PointerButtons()); frames(30)
            assertEquals(1, moves.size, "one move: $moves")
            assertEquals("e2", moves.single().first)
            assertEquals(2L, moves.single().third, "the drop uses the queue's revision after the song change")
            assertEquals(4, moves.single().second, "Charlie, held a row and a third lower, lands on Echo's place")
            val charlie = row("Charlie").boundsInRoot
            val over = nodes().filter { it.id != row("Charlie").id && it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.contains(", Artist") } &&
                it.boundsInRoot.overlaps(charlie.deflate(4f)) }
            assertTrue(over.isEmpty(), "no row is left lifted over another: Charlie $charlie, over it ${over.map { it.config.getOrNull(SemanticsProperties.ContentDescription) to it.boundsInRoot }}")
        } finally { scene.close() }
    }
}
