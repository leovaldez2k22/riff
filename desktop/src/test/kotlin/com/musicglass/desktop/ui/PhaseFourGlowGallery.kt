package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.5b: the living glow's images. Five bands, a mood, the paused dimming, a red song tint, and the Night render
 * beside the owner's reference picture at the same width.
 */
internal object PhaseFourGlowGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 11, 16, hour, minute)

    fun render(host: DesktopHost): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 900)
        val state = host.state.value.copy(
            homeFeed = com.musicglass.data.PageState.Ready(PhaseFourShellGallery.sections),
            currentRoute = WorkspaceRoute.Home,
            navigationEntry = host.state.value.navigationEntry.copy(route = WorkspaceRoute.Home, args = RouteArgs()),
            inspectorTab = InspectorTab.Queue,
            reducedMotion = false,
            glassQuality = GlassQuality.Full,
        )
        val bands = listOf("Dawn" to at(6, 30), "Day" to at(12, 30), "Evening" to at(17, 30),
            "Night" to at(21, 30), "LateNight" to at(2, 30))
        for ((name, moment) in bands) {
            files += OffscreenGallery.renderScreen("05b-glow/Glow-$name", size, 1f) {
                OffscreenGallery.Shell(host, state, size,
                    glow = glowFor(moment, null, null, Duration.ZERO, GlassQuality.Full))
            }
        }
        val night = at(21, 30)
        files += OffscreenGallery.renderScreen("05b-glow/Glow-Mood-Relax", size, 1f) {
            OffscreenGallery.Shell(host, state, size, glow = glowFor(night, null, "Relax", Duration.ZERO, GlassQuality.Full))
        }
        files += OffscreenGallery.renderScreen("05b-glow/Glow-Paused", size, 1f) {
            OffscreenGallery.Shell(host, state, size,
                glow = glowFor(night, null, null, Duration.ofMinutes(2), GlassQuality.Full))
        }
        files += OffscreenGallery.renderScreen("05b-glow/Glow-Tinted", size, 1f) {
            OffscreenGallery.Shell(host, state, size,
                glow = glowFor(night, Color(0xFFB3122E), null, Duration.ZERO, GlassQuality.Full))
        }
        files += renderNightVsReference(File(output, "05b-glow/Glow-Night-1440x900-1.0.png"))
        return files
    }

    /** The Night render on the left, the owner's reference on the right, both 800 px wide. */
    private fun renderNightVsReference(night: File): File = withOffscreenUi { ui ->
        val file = File(output, "05b-glow/Glow-Night-vs-reference.png").apply { parentFile.mkdirs() }
        val ours = org.jetbrains.skia.Image.makeFromEncoded(night.readBytes())
        val reference = org.jetbrains.skia.Image.makeFromEncoded(
            File("../docs/desktop/references/home-reference-2026-11-16.webp").readBytes())
        val width = 800
        val oursHeight = width * ours.height / ours.width
        val refHeight = width * reference.height / reference.width
        val height = maxOf(oursHeight, refHeight)
        val oursBitmap = ours.toComposeImageBitmap()
        val refBitmap = reference.toComposeImageBitmap()
        val scene = ImageComposeScene(width * 2 + 16, height, Density(1f), ui) {
            Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(oursBitmap, dstOffset = IntOffset(0, 0), dstSize = IntSize(width, oursHeight))
                    drawImage(refBitmap, dstOffset = IntOffset(width + 16, 0), dstSize = IntSize(width, refHeight))
                }
            }
        }
        try {
            repeat(2) { index -> Snapshot.sendApplyNotifications(); scene.render(index * 16_000_000L).close() }
            val start = System.nanoTime()
            scene.render(2 * 16_000_000L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
            renderTimes[file.name] = System.nanoTime() - start
            println("RENDERED ${file.name}")
            ours.close()
            reference.close()
            file
        } finally {
            scene.close()
        }
    }
}
