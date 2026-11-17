package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.encore.*
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** Recovery R4.18 (vision 4.1): the calm Encore top, its lower cards, and M39's count-up/bars. */
internal object PhaseFourEncoreGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val period = EncorePeriod(EncoreRange.Week, LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 16))
    private val songs = (1..5).map { EncoreItem("song", "s$it", "Song $it", "Artist $it", null, 9 - it, (9 - it) * 60_000L) }
    private val artists = (1..5).map { EncoreItem("artist", "a$it", "Artist $it", "Artist", null, 6 - it, (6 - it) * 60_000L) }
    private val albums = (1..5).map { EncoreItem("album", "al$it", "Album $it", "Artist", null, 5 - it, (5 - it) * 60_000L) }
    private val summary = EncoreSummary(period, 22_320_000L, false, 42, 12, 6, 3, null, emptyList(),
        LongArray(24) { hour -> if (hour == 22) 100L else ((hour * 13) % 40 + 6).toLong() }, null,
        mapOf(EncoreSort.Minutes to mapOf("song" to songs, "artist" to artists, "album" to albums)),
        EncoreHabits(4, 3, 900_000L, .3f, .8f, "Song 1", 3, mapOf("YouTube Music" to 8, "Local files" to 2)),
        (0 until 112).associate { day -> LocalDate.of(2026, 8, 24).plusDays(day.toLong()) to
            if (day % 7 == 0) 0L else ((day * 37L) % 3_600_000L) },
        22, EncorePersonality.NightOwl, listOf(EncoreMilestone.Hours10, EncoreMilestone.Play1000), null)

    private fun waitFrames(frames: Int = 30): (androidx.compose.ui.ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    @androidx.compose.runtime.Composable
    private fun EncoreDemo(cover: Int = 0xFF151823.toInt(), reduced: Boolean = true, shell: Boolean = true) {
        CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(reduced) {
                if (shell) {
                    val glow = androidx.compose.runtime.remember {
                        glowFor(java.time.LocalDateTime.of(2026, 11, 16, 21, 30), null, null,
                            java.time.Duration.ZERO, GlassQuality.Full)
                    }
                    RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { cover }) },
                        GlassQuality.Full, androidx.compose.runtime.remember {
                            androidx.compose.runtime.mutableStateOf(glow)
                        }) {
                        Box(Modifier.fillMaxSize()) {
                            EncorePage(summary, EncoreRange.Week, {}, "9 Nov \u2013 15 Nov", {}, null, {})
                        }
                    }
                } else Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
                    EncorePage(summary, EncoreRange.Week, {}, "9 Nov \u2013 15 Nov", {}, null, {})
                }
            }
        }
    }

    fun render(): List<File> = listOf(
        OffscreenGallery.renderScreen("18-encore/Encore-Top-Dark", IntSize(1440, 1000), 1f, settled = waitFrames()) {
            EncoreDemo(0xFF151823.toInt())
        },
        OffscreenGallery.renderScreen("18-encore/Encore-Top-White", IntSize(1440, 1000), 1f, settled = waitFrames()) {
            EncoreDemo(0xFFFFFFFF.toInt())
        },
        OffscreenGallery.renderScreen("18-encore/Encore-Lower", IntSize(1440, 1400), 1f, settled = waitFrames()) {
            EncoreDemo(shell = false)
        },
        PhaseFourGallery.renderMotionStrip("M39-number", IntSize(900, 700), frames = listOf(0f, .2f, .5f, 1f),
            durationMs = 1400, folder = "18-encore") { trigger -> if (trigger) EncoreDemo(reduced = false) }
    )
}
