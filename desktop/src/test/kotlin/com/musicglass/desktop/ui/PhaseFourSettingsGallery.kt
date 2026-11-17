package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import java.io.File

/** Recovery R4.19 (vision 4.3): Settings' home and its expanded Moods row. */
internal object PhaseFourSettingsGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()
    private val moods = listOf(HomeMood("Chill", "FE-chill", null), HomeMood("Energy", "FE-energy", null),
        HomeMood("Feel good", "FE-feelgood", null))

    private fun waitFrames(frames: Int = 26): (androidx.compose.ui.ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    private fun clickMoodsOnce(): (androidx.compose.ui.ImageComposeScene) -> Boolean {
        var count = 0
        var clicked = false
        return { scene ->
            count++
            if (count == 16) {
                fun walk(node: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> =
                    listOf(node) + node.children.flatMap(::walk)
                scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.firstOrNull {
                    it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) == "settings_moods_row"
                }?.let { node ->
                    scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                        buttons = PointerButtons(isPrimaryPressed = true))
                    scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
                }
                clicked = true
            }
            count >= 44
        }
    }

    @androidx.compose.runtime.Composable
    private fun SettingsDemo() {
        CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                val glow = androidx.compose.runtime.remember {
                    glowFor(java.time.LocalDateTime.of(2026, 11, 16, 21, 30), null, null,
                        java.time.Duration.ZERO, GlassQuality.Full)
                }
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                    GlassQuality.Full, androidx.compose.runtime.remember {
                        androidx.compose.runtime.mutableStateOf(glow)
                    }) {
                    Box(Modifier.fillMaxSize()) {
                        SettingsPage(DesktopSettings(), {}, AccountState.SignedOut, moods, moods.first(),
                            Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    fun render(): List<File> = listOf(
        OffscreenGallery.renderScreen("19-account-settings/Settings-Home-Dark", IntSize(1440, 1000), 1f,
            settled = waitFrames()) { SettingsDemo() },
        OffscreenGallery.renderScreen("19-account-settings/Settings-Home-White", IntSize(1440, 1000), 1f,
            settled = waitFrames()) { SettingsDemo() },
        OffscreenGallery.renderScreen("19-account-settings/Settings-Moods-Open", IntSize(1440, 1000), 1f,
            settled = clickMoodsOnce()) { SettingsDemo() }
    )
}
