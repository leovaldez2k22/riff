package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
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

}
