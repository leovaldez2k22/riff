@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.encore.*
import kotlinx.coroutines.yield
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.18 (vision 4.1) and the owner's Encore markup (21 November 2026): the five period chips and the period in
 * words, the count-up number with its tiles, the facts line, the three top lists side by side and what their rows open,
 * the single bright peak, the lower section order, Save CSV and the quiet page.
 */
class EncorePageTest {
    private val period = EncorePeriod(EncoreRange.Week, LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 16))
    private val songs = (1..5).map { EncoreItem("song", "s$it", "Song $it", "Artist", null, it, it * 60_000L) }
    private val artists = (1..5).map { EncoreItem("artist", "a$it", "Artist $it", "Artist", null, it, it * 60_000L) }
    private val summary = EncoreSummary(period, 22_320_000L, false, 42, 12, 6, 3, null, emptyList(),
        LongArray(24) { if (it == 22) 100L else 10L }, null,
        mapOf(EncoreSort.Minutes to mapOf("song" to songs, "artist" to artists, "album" to emptyList())),
        EncoreHabits(4, 3, 900_000L, .3f, .8f, "Song 1", 3, mapOf("YouTube Music" to 8, "Local files" to 2)),
        emptyMap(), 22, EncorePersonality.NightOwl, listOf(EncoreMilestone.Hours10), null)

    private class Rig(val scene: ImageComposeScene, val ranges: MutableList<EncoreRange>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 30) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private val opened = mutableListOf<EncoreItem>()
    private var exported = 0

    private fun withPage(next: (() -> Unit)? = null, shown: EncoreSummary = summary, block: suspend (Rig) -> Unit) =
        withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val ranges = mutableListOf<EncoreRange>()
        val scene = ImageComposeScene(1200, 1000, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    EncorePage(shown, EncoreRange.Week, { ranges += it }, "9 Nov \u2013 15 Nov", null, next, { exported++ },
                        onOpenItem = { opened += it })
                }
            }
        }
        try { block(Rig(scene, ranges)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun thePeriodSwitchHasFiveOptionsAndNextIsDisabledAtTheCurrentOne() = withPage { r ->
        r.settle()
        listOf("Day", "Week", "Month", "Year", "All time").forEach { assertTrue(r.text(it) != null, "chip $it") }
        val next = r.described("Next period") ?: error("the next arrow")
        assertTrue(next.config.getOrNull(SemanticsProperties.Disabled) != null, "next is disabled on the current period")
    }

    @Test fun theWeekSentenceAndNumberUseThePhoneWording() = withPage { r ->
        r.settle()
        assertTrue(r.text("This week you listened for") != null, "the sentence: ${r.scene.renderedText()}")
        assertTrue(r.text(encoreNumberText(summary.listenedMs)) != null, "the reduced count-up shows the true value")
    }

    @Test fun theFactsLineHasStreakNewAndFinished() {
        assertEquals("4 day streak \u00b7 30% new to you \u00b7 80% finished, not skipped", factsLine(summary))
    }

    @Test fun theTopListsSitSideBySideAndOpenTheirRows() = withPage { r ->
        r.settle()
        val songs = r.text("Top songs") ?: error("Top songs: ${r.scene.renderedText()}")
        val artists = r.text("Top artists") ?: error("Top artists")
        assertTrue(r.text("Top albums") != null, "Top albums")
        assertTrue(kotlin.math.abs(songs.boundsInRoot.top - artists.boundsInRoot.top) <= 1f &&
            songs.boundsInRoot.left < artists.boundsInRoot.left, "side by side")
        assertTrue(r.text("Song 1") != null && r.text("Artist 1") != null, "both lists show at once")
        r.click(r.text("Artist 1") ?: error("the artist row"))
        r.settle()
        assertEquals(listOf("a1"), opened.map { it.key }, "the row opens its artist")
    }

    @Test fun theHeadlineHasItsTilesAndSaveCsvIsAPill() = withPage { r ->
        r.settle()
        listOf("42 plays", "12 songs", "6 artists").forEach { assertTrue(r.described(it) != null, "the tile $it") }
        r.click(r.described("Save CSV") ?: error("the Save CSV pill"))
        r.settle()
        assertEquals(1, exported, "Save CSV exports")
        assertTrue(r.described("Encore options") == null, "no options menu")
    }

    @Test fun aQuietPeriodKeepsTheChipsAndOffersHome() = withPage(shown = summary.copy(plays = 0, listenedMs = 0L)) { r ->
        r.settle()
        assertTrue(r.text("Week") != null, "the chips stay: ${r.scene.renderedText()}")
        assertTrue(r.text("Your Encore is quiet") != null && r.text("Play something") != null, "the empty card")
    }

    @Test fun thePeriodReadsInWords() {
        val today = LocalDate.of(2026, 11, 21)
        assertEquals("This week · 16–22 Nov", encorePeriodWords(EncorePeriod(EncoreRange.Week,
            LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23)), today))
        assertEquals("Last week · 9–15 Nov", encorePeriodWords(period, today))
        assertEquals("27 Oct – 2 Nov", encorePeriodWords(EncorePeriod(EncoreRange.Week,
            LocalDate.of(2026, 10, 27), LocalDate.of(2026, 11, 3)), today))
        assertEquals("Today", encorePeriodWords(EncorePeriod(EncoreRange.Day, today, today.plusDays(1)), today))
        assertEquals("October 2026", encorePeriodWords(EncorePeriod(EncoreRange.Month,
            LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1)), today))
        assertEquals("2025", encorePeriodWords(EncorePeriod(EncoreRange.Year, LocalDate.of(2025, 1, 1),
            LocalDate.of(2026, 1, 1)), today))
    }

    @Test fun thePeakLabelNamesTheBusiestHour() = withPage { r ->
        r.settle()
        assertTrue(r.text("Peak at 22:00") != null, "the peak label: ${r.scene.renderedText()}")
        assertEquals(22, summary.hours.indices.maxByOrNull { summary.hours[it] })
    }

    @Test fun theTallLowerPageRenders() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1440, 1600, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    EncorePage(summary, EncoreRange.Week, {}, "9 Nov \u2013 15 Nov", null, null, {})
                }
            }
        }
        try {
            var frame = 0L
            repeat(30) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        } finally { scene.close() }
    }

    @Test fun theTallCalendarPageRenders() = withOffscreenUi { ui ->
        val filled = summary.copy(calendar = (0 until 112).associate { day ->
            LocalDate.of(2026, 8, 24).plusDays(day.toLong()) to if (day % 7 == 0) 0L else (day * 60_000L)
        })
        val scene = ImageComposeScene(1440, 1400, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    EncorePage(filled, EncoreRange.Week, {}, "9 Nov \u2013 15 Nov", null, null, {})
                }
            }
        }
        try {
            var frame = 0L
            repeat(30) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        } finally { scene.close() }
    }

    @Test fun theLowerSectionsRunInOrder() = withPage { r ->
        r.settle()
        // Larger app text intentionally puts these sections below the fold. Inspect their visible bounds after scrolling.
        r.scene.sendPointerEvent(PointerEventType.Scroll,androidx.compose.ui.geometry.Offset(1000f,800f),
            scrollDelta=androidx.compose.ui.geometry.Offset(0f,500f))
        r.settle()
        val calendar = r.text("Listening habits") ?: error("Listening habits")
        val milestones = r.text("Milestones") ?: error("Milestones")
        val sources = r.text("Where it played from") ?: error("Where it played from")
        assertTrue(calendar.boundsInRoot.top < milestones.boundsInRoot.top &&
            calendar.boundsInRoot.top < sources.boundsInRoot.top, "Listening habits comes first")
        assertTrue(kotlin.math.abs(milestones.boundsInRoot.top - sources.boundsInRoot.top) <= 1f,
            "Milestones sits beside Where it played from")
        assertTrue(r.text("10 hours listened") != null, "the milestone wording")
        assertTrue(r.text("80%") != null, "a source percentage")
    }
}
