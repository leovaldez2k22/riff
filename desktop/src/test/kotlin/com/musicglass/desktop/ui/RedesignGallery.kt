package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Offscreen gallery for the `redesign-v2` build (`-PriffGallerySection=redesign-v2`).
 * Renders states at 1920x1080 (exact locked PNG names) plus 1280x800 (`@1280`) and 800x600 (`@800`).
 */
internal object RedesignGallery {
    var output: File = File("../artifacts/desktop/gallery/redesign-v2")

    private val sizeFull = IntSize(1920, 1080)
    private val sizeMedium = IntSize(1280, 800)
    private val sizeSmall = IntSize(800, 600)

    private val fixedGlowTime: LocalDateTime = LocalDateTime.of(2026, 12, 7, 21, 0)

    private fun settled(frames: Int = 30): (ImageComposeScene) -> Boolean {
        var count = 0
        return { count++ >= frames }
    }

    fun render(host: DesktopHost): List<File> {
        val previousOutput = OffscreenGallery.output
        OffscreenGallery.output = output
        output.mkdirs()
        val only = System.getProperty("riff.gallery.only")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        val files = mutableListOf<File>()
        try {
            val glow = glowFor(fixedGlowTime, null, null, Duration.ZERO, GlassQuality.Full)
            fun include(name: String): Boolean = only == null || name in only
            fun renderState(
                name: String,
                snapshot: HostSnapshot,
                positionMs: Long = 78_000L,
                includeResponsive: Boolean = true,
            ) {
                if (!include(name)) return
                files += OffscreenGallery.renderScreen(name, sizeFull, 1f, settled = settled(), exactName = true) {
                    RiffTheme(true) {
                        OffscreenGallery.Shell(
                            host = host,
                            snapshot = snapshot,
                            size = sizeFull,
                            position = remember { mutableStateOf(positionMs) },
                            glow = glow,
                        )
                    }
                }
                if (includeResponsive) {
                    for ((suffix, size) in listOf("@1280" to sizeMedium, "@800" to sizeSmall)) {
                        files += OffscreenGallery.renderScreen("$name$suffix", size, 1f, settled = settled(), exactName = true) {
                            RiffTheme(true) {
                                OffscreenGallery.Shell(
                                    host = host,
                                    snapshot = snapshot,
                                    size = size,
                                    position = remember { mutableStateOf(positionMs) },
                                    glow = glow,
                                )
                            }
                        }
                    }
                }
            }

            // Track 0 baseline: today's Home against 01-home-top.png.
            renderState("01-home-top", RedesignFixtures.homeSnapshot(host))
        } finally {
            OffscreenGallery.output = previousOutput
        }
        return files
    }
}
