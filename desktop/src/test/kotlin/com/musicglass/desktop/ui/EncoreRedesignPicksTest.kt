@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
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
import com.musicglass.data.encore.*
import kotlinx.coroutines.yield
import java.time.LocalDate
import kotlin.test.*

/**
 * Desktop list J3, J4 (22 December 2026): any day you picked became "your biggest day", any hour "your hour", and the
 * pick jumped back every two seconds while music played. "Not once lately" listed what you play most.
 */
class EncoreRedesignPicksTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private fun summary(tuesday: Long, before: List<EncoreItem> = emptyList()) = EncoreSummary(
        EncorePeriod(EncoreRange.Week, monday, monday.plusDays(7)), 1_380_000L + tuesday, false, 42, 12, 6, 3, null,
        (0..6L).map { EncoreBar(monday.plusDays(it), null, listOf(1_380_000L, tuesday, 0, 0, 0, 0, 0)[it.toInt()], null) },
        LongArray(24) { if (it == 9) 1_800_000L else 0L }, null,
        mapOf(EncoreSort.Minutes to mapOf("album" to listOf(EncoreItem("album", "x", "Played all week", "Band", null, 9, 900_000L)))),
        EncoreHabits(4, 3, 900_000L, .3f, .8f, "Song", 3, emptyMap()), emptyMap(), 9, null, emptyList(), null, onThisDay = before)

    @Test fun aPickedDayAndHourAreCalledWhatTheyAreAndStayPicked() = withOffscreenUi { ui ->
        val shown = mutableStateOf<EncoreSummary?>(summary(540_000L))
        val scene = ImageComposeScene(1500, 3600, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null) {
                    EncoreRedesignPage(shown.value, EncoreRange.Week, {}, "This week", null, null, {}, {}, {}, {}, {}, {}, 0, {}, false, null)
                }
            }
        }
        try {
            var frame = 0L
            suspend fun settle() = repeat(40) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
            fun nodes(): List<SemanticsNode> {
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
            }
            fun click(at: Offset) {
                scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
            }
            fun has(vararg words: String) = words.forEach { assertTrue(it in scene.renderedText(), "\"$it\" in ${scene.renderedText()}") }
            settle()
            has("Monday was your biggest day", "Your hour is 9 am")
            assertTrue(nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == "encore_memories" }, "nothing from a year ago, so no shelf")

            click(nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Tue" } }.boundsInRoot.center)
            val dial = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "encore_dial" }.boundsInRoot
            click(Offset(dial.right - dial.width / 8, dial.center.y)); settle()
            has("Tuesday", "9 m listened", "6 am")
            assertFalse("Monday was your biggest day" in scene.renderedText()); assertFalse("Tuesday was your biggest day" in scene.renderedText()); assertFalse("Your hour is 6 am" in scene.renderedText())

            shown.value = summary(600_000L); settle()
            has("Tuesday", "10 m listened", "6 am")

            shown.value = summary(600_000L, listOf(EncoreItem("song", "y", "Last December", "Band", null, 3, 600_000L))); settle()
            has("What you played a year ago today", "Last December")
        } finally { scene.close() }
    }
}
