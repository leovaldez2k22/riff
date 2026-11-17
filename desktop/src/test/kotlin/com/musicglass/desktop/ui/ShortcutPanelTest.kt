@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertTrue

/** Recovery R4.20: the shortcut panel shows the registry's real entries in Playback and Moving around. */
class ShortcutPanelTest {
    @Test fun thePanelHasTwoGroupsAndEveryRegistryRow() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    RiffShortcutHelp {}
                }
            }
        }
        try {
            var frame = 0L
            repeat(24) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            val texts = scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.flatMap {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text }
            }
            assertTrue("Keyboard shortcuts" in texts)
            assertTrue("Playback" in texts, "the Playback group")
            assertTrue("Moving around" in texts, "the Moving around group")
            val (playback, moving) = shortcutGroups()
            assertTrue(playback.isNotEmpty() && moving.isNotEmpty(), "both groups have rows")
            (playback + moving).forEach { (label, _) -> assertTrue(label in texts, "the row $label") }
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
