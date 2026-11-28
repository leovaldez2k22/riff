@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.TrackRecord
import com.musicglass.desktop.automix.BlendMode
import com.musicglass.desktop.automix.DesktopAutomixAnalysis
import com.musicglass.desktop.automix.DownloadAnalysis
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * PLAN.md Phase 15 Wave B verification:
 * - Task 15.4: "Lyric line in player" switch (`playerLyricLine`, default on)
 * - Task 15.5: "Audio format line in player" switch (`playerStats`, default off) independent from `showStatsForNerds`
 * - Task 15.6: "Analyse ahead" switch (`analyseAhead`, default on) suppresses background pre-analysis when off
 */
class Phase15WaveBTest {
    @get:Rule val temp = TemporaryFolder()
    private val song = FixtureTracks.all.first().copy(title = "Night Drive", artist = "Chromatics")

    private fun renderFullPlayer(
        playerLyricLine: Boolean = true,
        playerStats: Boolean = false,
        showStatsForNerds: Boolean = true,
        openMenu: Boolean = false,
        check: (descriptions: List<String>, text: List<String>) -> Unit,
    ) = withOffscreenUi { ui ->
        val position = mutableStateOf(30_000L)
        val state = FullPlayerState(
            track = song,
            playing = true,
            buffering = false,
            volume = 0.7f,
            shuffle = false,
            repeatMode = RepeatMode.Off,
            sing = false,
            saved = false,
            accountLike = false,
            visualizerShown = false,
            sleepText = null,
            outputName = "This PC",
            lyricLine = "Neon streetlights",
            formatLine = "Opus · 48.0 kHz · 160 kbps · Stereo",
            showStatsForNerds = showStatsForNerds,
            playerLyricLine = playerLyricLine,
            playerStats = playerStats,
        )
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    RiffFullPlayer(
                        state = state,
                        position = position,
                        progress = 1f,
                        onClose = {},
                        dispatch = {},
                        onSeek = {},
                        onTogglePlay = {},
                        onNext = {},
                        onPrevious = {},
                        onToggleShuffle = {},
                        onToggleRepeat = {},
                        onVolume = {},
                        onLike = {},
                        onLyrics = {},
                        onQueue = {},
                        onMiniPlayer = {},
                    )
                }
            }
        }
        try {
            var frame = 0L
            suspend fun settle(n: Int = 6) {
                repeat(n) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
            }
            settle()
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            fun nodes() = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
            if (openMenu) {
                val more = nodes().first {
                    it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == "More song options" }
                }
                scene.sendPointerEvent(PointerEventType.Press, more.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Release, more.boundsInRoot.center, buttons = PointerButtons())
                settle(4)
            }
            val descriptions = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.map { it.toString() }
            check(descriptions, scene.renderedText())
        } finally {
            scene.close()
        }
    }

    @Test
    fun task15_4_playerLyricLineShowsWhenOnAndHidesWhenOff() {
        var lyricsCountOn = 0
        var lyricsCountOff = 0
        renderFullPlayer(playerLyricLine = true) { descriptions, _ ->
            // Lyrics appears both as the inline lyric row above the seek bar and as the bottom Lyrics tab
            lyricsCountOn = descriptions.count { it == "Lyrics" }
        }
        renderFullPlayer(playerLyricLine = false) { descriptions, _ ->
            lyricsCountOff = descriptions.count { it == "Lyrics" }
        }
        assertTrue(lyricsCountOn >= 2, "Expected inline lyric row + bottom Lyrics tab when playerLyricLine=true, got $lyricsCountOn")
        assertEquals(lyricsCountOn - 1, lyricsCountOff, "Turning playerLyricLine off should remove the inline lyric row")
    }

    @Test
    fun task15_5_playerStatsAndShowStatsForNerdsWorkIndependentlyInAllFourCombinations() {
        val combos = listOf(
            false to false,
            true to false,
            false to true,
            true to true,
        )
        for ((playerStats, nerdStats) in combos) {
            renderFullPlayer(playerStats = playerStats, showStatsForNerds = nerdStats, openMenu = true) { descriptions, text ->
                val hasFormatLine = "Audio format" in descriptions && text.any { it.contains("Opus") }
                val hasNerdRow = "Stats for nerds" in text
                assertEquals(playerStats, hasFormatLine, "playerStats=$playerStats, nerdStats=$nerdStats -> formatLine mismatch")
                assertEquals(nerdStats, hasNerdRow, "playerStats=$playerStats, nerdStats=$nerdStats -> Stats for nerds mismatch")
            }
        }
    }

    @Test
    fun task15_6_analyseAheadOffPreventsBackgroundPreAnalysis() {
        val dir = temp.newFolder("automix-ahead-off")
        val leasesRequested = AtomicInteger(0)
        var aheadEnabled = false
        val owner = DesktopAutomixAnalysis(dir, analyseAhead = { aheadEnabled })
        try {
            val primedOff = owner.prime(
                mode = BlendMode.Automix,
                input = { leasesRequested.incrementAndGet(); null },
            )
            assertFalse(primedOff, "prime() must refuse background pre-analysis when analyseAhead is off")
            assertEquals(0, leasesRequested.get())

            val downloadAnalysis = DownloadAnalysis(
                directory = dir,
                policy = { BlendMode.Automix to true },
                powerSave = { false },
                onMainsPower = { true },
                analyseAhead = { aheadEnabled },
                owner = owner,
            )
            val track = TrackRecord("guest", "youtube:AbCdEfGhIjK", "Song", "Artist", "", 180_000L, sourceKind = "youtube")
            downloadAnalysis.completed(track) {
                leasesRequested.incrementAndGet()
                DownloadExportLease(File(dir, "unused.m4a")) {}
            }
            assertEquals(0, leasesRequested.get(), "DownloadAnalysis must not acquire leases when analyseAhead is off")

            aheadEnabled = true
            val primedOn = owner.prime(
                mode = BlendMode.Automix,
                input = { leasesRequested.incrementAndGet(); null },
            )
            assertTrue(primedOn, "prime() should accept background pre-analysis when analyseAhead is on")
        } finally {
            owner.close()
        }
    }
}
