package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.*

/** Owner, 11 December 2026: the boost level slider trailed the cursor; the thumb follows the mouse, not the saved value. */
class SettingsSliderDragTest {
    @Test fun theThumbFollowsTheMouseWhileTheSavedValueLags() {
        val sent = mutableListOf<Float>()
        val saved = mutableFloatStateOf(0f)
        val scene = ImageComposeScene(600, 300, Density(1f), Dispatchers.Unconfined) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    Box(Modifier.width(500.dp).padding(20.dp)) {
                        // The saved value takes only the first step, as a slow save would during a drag.
                        SettingsSliderTile("Boost level", RiffIcons.Volume, "", saved.floatValue, emptyList(), { f ->
                            sent += f; if (sent.size == 1) saved.floatValue = f
                        }, Modifier.fillMaxWidth(), labelAt = { "${boostPercentAt(it)}%" })
                    }
                }
            }
        }
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        fun walkAll() = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        fun frames() = repeat(5) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
        fun thumb(): Float = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
            .firstNotNullOf { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) }.current
        try {
            frames()
            val node = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
                .first { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }
            val y = node.boundsInRoot.center.y
            val left = node.boundsInRoot.left + 30f; val right = node.boundsInRoot.right - 30f
            scene.sendPointerEvent(PointerEventType.Press, Offset(left, y), buttons = PointerButtons(isPrimaryPressed = true))
            frames()
            for (i in 1..10) {
                scene.sendPointerEvent(PointerEventType.Move, Offset(left + (right - left) * i / 10, y), buttons = PointerButtons(isPrimaryPressed = true))
                frames()
            }
            assertTrue(thumb() > 0.9f, "the held thumb is at the mouse: ${thumb()} (sent ${sent.lastOrNull()})")
            val texts = walkAll().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
            assertTrue("${boostPercentAt(thumb())}%" in texts, "the percentage follows the thumb: $texts")
            scene.sendPointerEvent(PointerEventType.Release, Offset(right, y), buttons = PointerButtons())
            frames()
            val last = sent.last()
            assertEquals(last, thumb(), 0.001f, "the value under the thumb is sent when it is let go")
            assertTrue(sent.size < 10, "a drag sends a few values, not every step: ${sent.size}")
            saved.floatValue = 0.3f
            frames()
            assertEquals(last, thumb(), 0.001f, "a stale saved value doesn't pull the thumb back after release")
            saved.floatValue = last
            frames()
            saved.floatValue = 0.25f
            frames()
            assertEquals(0.25f, thumb(), 0.001f, "once the last value is saved, saved changes show again")
        } finally { scene.close() }
    }
}
