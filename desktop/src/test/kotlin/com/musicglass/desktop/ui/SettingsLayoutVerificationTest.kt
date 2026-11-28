@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Behavioral & headless offscreen layout verification for Settings Home (equalized tile row heights, 4x2 wide and
 * 2x4 compact) and all Settings sub-pages at 100% and 150% scale. Renders offscreen PNGs for visual inspection.
 */
class SettingsLayoutVerificationTest {
    private val moods = listOf(HomeMood("Chill", "FE-chill", null), HomeMood("Energy", "FE-energy", null))

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }

    private fun renderAndSave(name: String, width: Int, height: Int, density: Float, section: SettingsSection?,
        verify: (ImageComposeScene) -> Unit = {}) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty(), "must remain strictly headless")
        val scene = ImageComposeScene(width, height, Density(density), ui) {
            CompositionLocalProvider(
                LocalDesktopHost provides null,
                LocalArtworkRepository provides null,
                LocalGlassStyle provides desktopGlassStyle(GlassQuality.Frost),
            ) {
                RiffTheme(true) {
                    val glow = remember {
                        glowFor(java.time.LocalDateTime.of(2026, 11, 29, 1, 0), null, null, java.time.Duration.ZERO, GlassQuality.Frost)
                    }
                    RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                        GlassQuality.Frost, remember { mutableStateOf(glow) }) {
                        Box(Modifier.fillMaxSize()) {
                            SettingsPage(DesktopSettings(), {}, AccountState.SignedOut, moods, moods.first(),
                                Modifier.fillMaxSize(), section = section)
                        }
                    }
                }
            }
        }
        try {
            var frame = 0L
            repeat(20) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667L).close() }
            verify(scene)
            val outDir = File("../artifacts/desktop/settings-redesign").apply { mkdirs() }
            val bytes = scene.render(++frame * 16_666_667L).use { it.encodeToData()!!.use { d -> d.bytes } }
            File(outDir, "$name.png").writeBytes(bytes)
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty(), "must not open any window")
    }

    @Test fun settingsHomeTileRowsHaveEqualHeightsWideAndCompact() {
        // Wide 4x2 at 100%
        renderAndSave("Settings-Home-100-wide", 1440, 960, 1f, null) { scene ->
            val tiles = SettingsTile.entries.map { tile ->
                nodes(scene).first { it.config.getOrNull(SemanticsProperties.TestTag) == "settings_tile:${tile.label}" }
            }
            val row0 = tiles.take(4)
            val row1 = tiles.drop(4)
            row0.forEach { assertTrue(abs(it.boundsInRoot.height - row0.first().boundsInRoot.height) <= 1f, "row 0 equal height") }
            row1.forEach { assertTrue(abs(it.boundsInRoot.height - row1.first().boundsInRoot.height) <= 1f, "row 1 equal height") }
            row0.forEach { assertTrue(abs(it.boundsInRoot.top - row0.first().boundsInRoot.top) <= 1f, "row 0 aligned top") }
            row1.forEach { assertTrue(abs(it.boundsInRoot.top - row1.first().boundsInRoot.top) <= 1f, "row 1 aligned top") }
            assertTrue(row0.all { it.boundsInRoot.bottom < row1.first().boundsInRoot.top }, "row 0 does not overlap row 1")
        }
        // Compact 2x4 at 100%
        renderAndSave("Settings-Home-100-compact", 860, 960, 1f, null) { scene ->
            val tiles = SettingsTile.entries.map { tile ->
                nodes(scene).first { it.config.getOrNull(SemanticsProperties.TestTag) == "settings_tile:${tile.label}" }
            }
            for (r in 0 until 4) {
                val left = tiles[r * 2].boundsInRoot
                val right = tiles[r * 2 + 1].boundsInRoot
                assertTrue(abs(left.height - right.height) <= 1f, "compact row $r equal height: $left vs $right")
                assertTrue(abs(left.top - right.top) <= 1f, "compact row $r aligned top")
                assertTrue(left.right < right.left, "compact row $r no horizontal overlap")
            }
        }
        // 150% scale
        renderAndSave("Settings-Home-150", 1440, 960, 1.5f, null) { scene ->
            val tiles = SettingsTile.entries.map { tile ->
                nodes(scene).first { it.config.getOrNull(SemanticsProperties.TestTag) == "settings_tile:${tile.label}" }
            }
            assertEquals(8, tiles.size)
            for (r in 0 until 4) {
                val left = tiles[r * 2].boundsInRoot
                val right = tiles[r * 2 + 1].boundsInRoot
                assertTrue(abs(left.height - right.height) <= 1.5f, "150% row $r equal height: $left vs $right")
            }
        }
    }

    @Test fun allSettingsSubPagesRenderCleanlyAt100And150Scale() {
        for (tile in SettingsTile.entries) {
            renderAndSave("Settings-${tile.section.name}-100", 1440, 1000, 1f, tile.section) { scene ->
                assertTrue(scene.renderedText().any { it == tile.label }, "${tile.label} header present at 100%")
            }
            renderAndSave("Settings-${tile.section.name}-150", 1440, 1000, 1.5f, tile.section) { scene ->
                assertTrue(scene.renderedText().any { it == tile.label }, "${tile.label} header present at 150%")
            }
        }
    }
}
