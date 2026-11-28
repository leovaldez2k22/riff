package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner pass, 27 November 2026: at 150 % scale, scrolling Downloads & data to its end left the page blank. Settings
 * pages now lay their cards out in one plain scroll ([RiffCardColumns]); every page keeps its cards at its end.
 */
class SettingsScrollEndTest {
    @Test fun columnsFollowTheStaggeredGridsAdaptiveCount() {
        assertEquals(1, cardColumnCount(200f, 300f, 16f))
        assertEquals(3, cardColumnCount(940f, 300f, 16f))
        assertEquals(2, cardColumnCount(930f, 300f, 16f))
    }

    @Test fun everySettingsPageKeepsItsCardsWhenScrolledToItsEnd() {
        val sections = listOf(SettingsSection.Sound, SettingsSection.Playback, SettingsSection.Appearance, SettingsSection.Lyrics,
            SettingsSection.Downloads, SettingsSection.Privacy, SettingsSection.Library, SettingsSection.Desktop, SettingsSection.Shortcuts, SettingsSection.About)
        val blank = mutableListOf<SettingsSection>()
        for (section in sections) withOffscreenUi { ui ->
            val scene = ImageComposeScene(1820, 700, Density(1.5f), ui) { RiffTheme(true) {
                RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                    SettingsStage(DesktopSettings(), {}, initialSection = section, embedded = true, onSection = {})
                }
            } }
            try {
                var frame = 0L
                suspend fun settle() { repeat(12) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() } }
                settle(); Thread.sleep(200); settle()
                val before = scene.renderedText().size
                repeat(3) { scene.sendPointerEvent(PointerEventType.Scroll, Offset(900f, 350f), scrollDelta = Offset(0f, 10f)); settle() }
                if (scene.renderedText().isEmpty() && before > 0) blank += section
            } finally { scene.close() }
        }
        assertTrue(blank.isEmpty(), "these pages went blank at their end: $blank")
    }
}
