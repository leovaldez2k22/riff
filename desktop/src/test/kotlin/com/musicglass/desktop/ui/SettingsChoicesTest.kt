package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.desktop.automix.BlendMode
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner, 27 December 2026: "cannot click and turn on automix", and Skip silence "stuck". Real clicks, one after another. */
class SettingsChoicesTest {
    private class Page(val scene: ImageComposeScene) {
        var frame = 0L; var clock = 1_000L
        suspend fun settle() = repeat(6) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        private fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        suspend fun click(tag: String) {
            val at = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }.first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.boundsInRoot.center
            clock += 1_000; scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), timeMillis = clock)
            clock += 40; scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), timeMillis = clock)
            settle()
        }
    }

    @Test fun everyBlendModeCanBeChosenFromTheOffStateAndBack() = withOffscreenUi { ui ->
        var enabled by mutableStateOf(false); var mode by mutableStateOf(BlendMode.Crossfade)
        val scene = ImageComposeScene(700, 500, Density(1f), ui) { RiffTheme(false) {
            BlendBetweenSongsTile(enabled, mode, 6_000, onToggle = { val old = mode; enabled = it; mode = old },
                onSelectMode = { mode = it; enabled = true }, onLengthChange = {}, modifier = Modifier.fillMaxWidth())
        } }
        try {
            val page = Page(scene); page.settle()
            for (index in listOf(2, 0, 1, 2, 1, 0, 2)) {
                page.click("settings_blend_mode_$index")
                assertEquals(BlendMode.entries.first { it.name == listOf("Crossfade", "Smart", "Automix")[index] }, mode)
                assertTrue(enabled)
            }
        } finally { scene.close() }
    }

    @Test fun skipSilenceGoesToEveryChoiceAndBack() = withOffscreenUi { ui ->
        for (start in listOf(DesktopSettings(), DesktopSettings(skipEndSilence = true), DesktopSettings(skipEndSilence = true, skipAllSilence = true))) {
            var state by mutableStateOf(start)
            val scene = ImageComposeScene(900, 300, Density(1f), ui) { RiffTheme(false) {
                SkipSilenceTile(state, "") { command -> when (command) {
                    is DesktopCommand.SetSkipEndSilence -> state = state.copy(skipEndSilence = command.enabled)
                    is DesktopCommand.SetSkipAllSilence -> state = state.copy(skipAllSilence = command.enabled)
                    else -> error("unexpected $command")
                } }
            } }
            try {
                val page = Page(scene); page.settle()
                for (index in listOf(0, 1, 0, 2, 1, 2, 0)) {
                    page.click("settings_skip_silence_$index")
                    assertEquals((index > 0) to (index == 2), state.skipEndSilence to state.skipAllSilence, "choice $index")
                }
            } finally { scene.close() }
        }
    }

    /** A blue square behind the record: none of the picture's fully clear pixels may lie inside the outline it is drawn in. */
    @Test fun theRecordsPictureHasNoClearPixelInsideItsOutline() {
        val picture = vinylRaster(grooveRings(null), emptyList()).toPixelMap()
        val outline = DeckGeometry.of(androidx.compose.ui.geometry.Size(picture.width.toFloat(), picture.height.toFloat())).recordOutline()
        var inside = 0
        for (y in 0 until picture.height) for (x in 0 until picture.width)
            if (hypot(x + .5f - outline.center.x, y + .5f - outline.center.y) <= outline.width / 2f + 1f) {
                inside++; assertTrue(picture[x, y].alpha > 0f, "clear at $x, $y")
            }
        assertTrue(inside > 50_000, "$inside")
    }
}
