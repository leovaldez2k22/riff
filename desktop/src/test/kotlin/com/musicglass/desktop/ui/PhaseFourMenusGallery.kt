package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import java.io.File

/** Recovery R4.20: the shortcut panel and a hovered tooltip with its key cap. */
internal object PhaseFourMenusGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private fun waitFrames(frames: Int = 26): (ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    private fun hoverThenWait(frames: Int = 12, wait: Int = 50,
        target: String): (ImageComposeScene) -> Boolean {
        var count = 0
        return { scene ->
            count++
            if (count == frames) {
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.firstOrNull {
                    it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { c -> c.toString() == target } ||
                        it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == target }
                }?.let { scene.sendPointerEvent(PointerEventType.Move, it.boundsInRoot.center) }
            }
            count >= wait
        }
    }

    @androidx.compose.runtime.Composable
    private fun PanelDemo() {
        CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) { RiffShortcutHelp {} }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun TooltipDemo() {
        CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                        Box(Modifier.fillMaxSize()) { RiffTooltip("Shuffle", "S") { RiffButton("Shuffle", {}) } }
                    }
                }
            }
        }
    }

    fun render(): List<File> = listOf(
        OffscreenGallery.renderScreen("20-menus/Shortcuts", IntSize(1200, 900), 1f, settled = waitFrames()) {
            PanelDemo()
        },
        OffscreenGallery.renderScreen("20-menus/Tooltip", IntSize(600, 300), 1f,
            settled = hoverThenWait(target = "Shuffle")) { TooltipDemo() })
}
