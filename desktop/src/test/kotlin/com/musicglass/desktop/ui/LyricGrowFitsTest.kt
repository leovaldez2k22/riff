package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertTrue

/** Owner, 22 November 2026: the lyrics page's current line, grown, ran past the column's edge. */
class LyricGrowFitsTest {
    @Test fun theGrownCurrentLineStaysInsideTheColumn(): Unit = withOffscreenUi { ui ->
        val text = "Want you to take me for a ride ride, take me all the way tonight and never let me go"
        var at = 0
        val parts = text.split(" ").mapIndexed { i, w -> val from = text.indexOf(w, at); at = from + w.length; LyricPart(i * 300L, i * 300L + 280L, from, at) }
        val width = 500
        val scene = ImageComposeScene(width, 600, Density(1f), ui) {
            RiffTheme(false) { Box(Modifier.fillMaxSize()) {
                KaraokeLine(LyricLine(0, 30_000, text, parts, knownEnd = true), active = true, backingActive = false, position = { 1_000L },
                    motion = MotionPolicy(false, 1f), backingTag = "backing", roomy = true)
            } }
        }
        try {
            var time = 0L
            repeat(90) { Snapshot.sendApplyNotifications(); scene.render(time).close(); time += 16_000_000L; yield() }
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            val line = scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
                .first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == text } }
            assertTrue(line.boundsInRoot.right <= width + .5f, "the grown line ends at ${line.boundsInRoot.right}, past $width")
            assertTrue(line.boundsInRoot.right >= width * .97f, "it still uses the column: ${line.boundsInRoot.right}")
        } finally { scene.close() }
    }
}
