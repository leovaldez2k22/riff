@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.musicglass.data.encore.*
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.yield
import kotlin.test.*

/** Features 3, 4 and 49 (25 December 2026): a song's own history, songs loved and then left alone, and one day's songs. */
class EncoreCardsTest {
    private val may = LocalDate.of(2026, 5, 1)
    private inner class Source(val history: EncoreHistory?, val day: List<EncoreItem> = emptyList()) : EncoreDataSource {
        override val genreLookupState = MutableStateFlow<GenreLookupState>(GenreLookupState.Idle)
        override suspend fun encoreGenreFacts(names: List<String>) = emptyMap<String, List<String>>()
        override suspend fun encoreHistory(kind: String, key: String) = history
        override suspend fun encoreTrack(id: String) = FixtureTracks.cinnamonGirl.copy(id = id)
        override suspend fun encoreArtistPhoto(artist: EncoreItem): String? = null
        override suspend fun encoreDay(day: LocalDate) = this.day
        override fun observeEncore(period: EncorePeriod): Flow<EncoreSummary?> = flowOf(null)
    }
    private fun shown(content: @Composable () -> Unit, check: (String) -> Unit) = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) { CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null) { content() } }
        }
        try { repeat(40) { Snapshot.sendApplyNotifications(); yield(); scene.render(it * 16_666_667L).close() }; check(scene.renderedText().toString()) } finally { scene.close() }
    }

    @Test fun aSongsHistoryHasItsFirstDayPlaysAndRank() = shown({
        SongHistoryDialog(FixtureTracks.cinnamonGirl, Source(EncoreHistory("Song", "Band", null, may, 1234, 7_200_000, listOf(
            EncoreBar(may, null, 60_000, EncorePeriod(EncoreRange.Month, may, may.plusMonths(1))), EncoreBar(may.plusMonths(1), null, 0, EncorePeriod(EncoreRange.Month, may.plusMonths(1), may.plusMonths(2)))), 3))) {}
    }) { text -> listOf("1 May 2026", "1,234", "Number 3", "May 2026", "Jun 2026").forEach { assertTrue(it in text, "$it in $text") } }

    @Test fun aSongNeverPlayedSaysSo() = shown({ SongHistoryDialog(FixtureTracks.cinnamonGirl, Source(null)) {} }) { assertTrue("Not played yet" in it, it) }

    @Test fun aDayHasItsSongs() = shown({
        EncoreDayDialog(may, Source(null, listOf(EncoreItem("song", "a", "Morning song", "Band", null, 3, 600_000))), {}) {}
    }) { text -> listOf("1 May 2026", "Morning song", "3 plays", "Save as a playlist").forEach { assertTrue(it in text, "$it in $text") } }

    @Test fun lovedSongsAreARow() = shown({ EncoreLovedPanel(listOf(EncoreItem("song", "a", "Old favourite", "Band", null, 9, 600_000)), {}, {}) }) { text ->
        listOf("Loved, then stopped", "Old favourite", "9 plays").forEach { assertTrue(it in text, "$it in $text") } }
}
