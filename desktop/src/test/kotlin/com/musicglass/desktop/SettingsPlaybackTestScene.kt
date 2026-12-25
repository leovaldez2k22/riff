@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package com.musicglass.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import java.io.File
import kotlinx.coroutines.yield
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal fun checkPlaybackSilenceSetting(
    choice: Int,
    expected: List<DesktopCommand>,
    screenshot: File,
    apply: (DesktopSettings, DesktopCommand) -> DesktopSettings,
) = withOffscreenUi { ui ->
    val sent = mutableListOf<DesktopCommand>()
    var state by mutableStateOf(DesktopSettings())
    var section by mutableStateOf<SettingsSection?>(null)
    val scene = ImageComposeScene(1200, 1600, Density(1f), ui) {
        RiffTheme(true) {
            RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                SettingsPage(state, { command ->
                    if (command is DesktopCommand.SetSettingsSection) section = command.section
                    else {
                        sent += command
                        state = apply(state, command)
                    }
                }, AccountState.SignedOut, section = section)
            }
        }
    }
    var frame = 0L
    suspend fun render() {
        repeat(8) {
            Snapshot.sendApplyNotifications()
            scene.render(frame++ * 16_000_000L).close()
            yield()
        }
    }
    fun descendants(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::descendants)
    fun nodes() = scene.semanticsOwners.flatMap { descendants(it.rootSemanticsNode) }
    // One choice since 25 December 2026: off, between songs, everywhere.
    fun setting(at: Int) = nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "settings_skip_silence_$at" }
    fun chosen() = (0..2).single { setting(it).config.getOrNull(SemanticsProperties.Selected) == true }
    fun click(node: SemanticsNode) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.width > 0 && bounds.height > 0, "Control is visible: " + node.config)
        scene.sendPointerEvent(PointerEventType.Press, bounds.center, buttons = PointerButtons(isPrimaryPressed = true))
        scene.sendPointerEvent(PointerEventType.Release, bounds.center, buttons = PointerButtons())
    }
    try {
        render()
        click(nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "settings_tile:" + SettingsTile.Playback.label })
        render()
        assertEquals(SettingsSection.Playback, section)
        assertEquals(0, chosen())
        click(setting(choice))
        render()
        assertEquals(expected, sent)
        assertEquals(choice, chosen())
        screenshot.parentFile.mkdirs()
        scene.render(frame * 16_000_000L).use { image ->
            image.encodeToData()!!.use { screenshot.writeBytes(it.bytes) }
        }
    } finally {
        scene.close()
    }
    assertTrue(java.awt.Window.getWindows().isEmpty())
}
