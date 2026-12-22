@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R4.7 (G8, M21, M22), revised 17 November: the volume pill opens only when the wheel moves the speaker, sits
 * entirely above the bar with the 10 dp gap, hides shortly after the last notch, shows the percentage and moves 5 % a
 * wheel notch. Offscreen; no window.
 */
class VolumePillTest {
    private class Rig(val scene: ImageComposeScene, val volumes: MutableList<Float>, val barTopPx: Float) {
        private var frame = 0L
        suspend fun settle(frames: Int = 8) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun descriptions(): List<String> = nodes().flatMap {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.map { it.toString() }
        fun pill(): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.PaneTitle)?.toString() == "Volume"
        }
        fun icon(): SemanticsNode = nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == "Volume" }
        }
        fun pointer(type: PointerEventType, at: Offset, scroll: Float = 0f) {
            val buttons = if (type == PointerEventType.Release) PointerButtons()
            else PointerButtons(isPrimaryPressed = type == PointerEventType.Press)
            scene.sendPointerEvent(type, at, buttons = buttons,
                scrollDelta = if (scroll == 0f) Offset.Zero else Offset(0f, scroll))
        }
        fun moveInto(node: SemanticsNode) = pointer(PointerEventType.Move, node.boundsInRoot.center)
        suspend fun openPill() {
            settle(2)
            moveInto(icon())
            pointer(PointerEventType.Scroll, icon().boundsInRoot.center, scroll = -1f)
            settle()
        }
    }

    private fun withPill(volume: Float = .5f, reduced: Boolean = true, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val volumes = mutableListOf<Float>()
        val shown = mutableStateOf(volume)
        val scene = ImageComposeScene(960, 420, Density(1f), ui) {
            RiffTheme(reduced) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.weight(1f))
                        PlayerBar(FixtureTracks.all.first(), false, false, remember { mutableStateOf(42_000L) },
                            shown.value, false, RepeatMode.Off,
                            onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {},
                            onVolumeChange = { volumes += it; shown.value = it },
                            onToggleShuffle = {}, onToggleRepeat = {}, onOpenFocusedPlayer = {},
                            onLyrics = {}, onSing = {})
                    }
                }
            }
        }
        // The bar is RiffPlayerBar.height at the bottom of a 420 px window, and 1 dp is 1 px at Density(1f).
        try { block(Rig(scene, volumes, 420f - RiffPlayerBar.height.value)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun scrollingTheSpeakerOpensThePillEntirelyAboveTheBarWithTheGap() = withPill { r ->
        r.settle()
        assertTrue(r.pill() == null, "the pill starts closed")
        r.openPill()
        val pill = r.pill() ?: error("the pill opens on hover")
        val bounds = pill.boundsInRoot
        assertEquals("Volume", pill.config.getOrNull(SemanticsProperties.PaneTitle)?.toString())
        val gap = RiffPlayerBar.volumeGap.value // 1 dp = 1 px at Density(1f)
        assertTrue(bounds.bottom <= r.barTopPx - gap + 1f,
            "the pill's bottom ${bounds.bottom} sits one gap ($gap) above the bar's top ${r.barTopPx}")
        assertTrue(bounds.top >= 0f, "the pill fits in the window")
        assertEquals(RiffPlayerBar.volumeWidth.value, bounds.width, 1f, "the pill is 52 dp wide")
        assertTrue(bounds.height in 170f..220f, "the pill is about its 196 dp: ${bounds.height}")
        assertTrue("55 %" in r.scene.renderedText(), "the percentage is shown: ${r.scene.renderedText()}")
    }

    @Test fun thePillItselfAndItsSliderShareTheSpeakerIconSCentreLine() = withPill { r ->
        r.settle(8)
        val icon = r.icon().boundsInRoot
        r.openPill()
        val pill = r.pill() ?: error("the pill opens on hover")
        val pillCentre = pill.boundsInRoot.center.x
        val iconCentre = icon.center.x
        assertTrue(kotlin.math.abs(pillCentre - iconCentre) <= 1f,
            "the pill's centre ($pillCentre) is the icon's ($iconCentre)")
        // The seek bar also reports a range; the pill's slider is the one inside the pill's bounds.
        val pillBounds = pill.boundsInRoot
        val slider = r.nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null &&
                it.boundsInRoot.left >= pillBounds.left - 1f && it.boundsInRoot.right <= pillBounds.right + 1f
        } ?: error("the pill's slider node exists")
        assertTrue(kotlin.math.abs(slider.boundsInRoot.center.x - pillCentre) <= 1f,
            "the slider's centre (${slider.boundsInRoot.center.x}) is the pill's ($pillCentre)")
    }

    @Test fun thePillStaysOpenWhileTheWheelKeepsMoving() = withPill { r ->
        r.openPill()
        val pill = r.pill() ?: error("the pill opens on wheel")
        val at = pill.boundsInRoot.center
        repeat(3) { r.pointer(PointerEventType.Scroll, at, scroll = -1f); r.settle(2) }
        assertTrue(r.pill() != null, "the pill stays visible while the wheel is moving")
    }

    /** Desktop list H3: the pill took the mouse as it opened, so later notches over the speaker and the next click were lost. */
    @Test fun theWheelGoesOnOverTheSpeakerWithThePillOpen() = withPill { r ->
        r.settle(2)
        r.moveInto(r.icon())
        val at = r.icon().boundsInRoot.center
        repeat(6) { r.pointer(PointerEventType.Scroll, at, scroll = -1f); r.settle(3) }
        assertEquals(listOf(.55f, .6f, .65f, .7f, .75f, .8f), r.volumes.map { Math.round(it * 100f) / 100f })
        assertTrue(r.pill() != null)
    }

    @Test fun restingOnTheSpeakerWithoutScrollingLeavesItClosed() = withPill(reduced = false) { r ->
        r.settle()
        r.moveInto(r.icon())
        repeat(6) { Thread.sleep(90L); r.settle(2) }
        assertTrue(r.pill() == null, "hovering does not open the volume pill")
    }

    @Test fun thePillHidesShortlyAfterTheLastNotch() = withPill { r ->
        r.openPill()
        assertTrue(r.pill() != null)
        Thread.sleep(RiffPlayerBar.volumePillHoldMs + 200L)
        r.settle(4)
        assertTrue(r.pill() == null, "the pill hides after the wheel stops")
    }

    @Test fun theWheelMovesFivePercentANotch() = withPill { r ->
        r.openPill()
        val pill = r.pill() ?: error("the pill opens on wheel")
        val at = pill.boundsInRoot.center
        r.pointer(PointerEventType.Scroll, at, scroll = -1f)
        r.settle(2)
        r.pointer(PointerEventType.Scroll, at, scroll = -1f)
        r.settle(2)
        assertEquals(listOf(.55f, .6f, .65f), r.volumes.map { Math.round(it * 100f) / 100f }, "three notches up is 15 %")
        assertTrue("65 %" in r.scene.renderedText(), "the pill follows: ${r.scene.renderedText()}")
        r.pointer(PointerEventType.Scroll, at, scroll = 1f)
        r.settle(2)
        assertEquals(.6f, Math.round(r.volumes.last() * 100f) / 100f, "one notch down")
    }

    @Test fun thePillIsVolumeOnlyWithoutTheBarsOtherControls() = withPill { r ->
        r.openPill()
        assertTrue(r.pill() != null)
        assertFalse("Queue" in r.descriptions() || "Volume 55 percent" !in r.descriptions(),
            "the pill names its value and has no queue: ${r.descriptions()}")
        assertTrue(r.scene.renderedText().any { it.endsWith(" %") }, "a percentage, not a bare number")
    }
}
