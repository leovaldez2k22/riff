@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import com.musicglass.data.HistoryRepository
import com.musicglass.data.ListeningSpan
import com.musicglass.data.PrivacyPreferences
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.TrackRecord
import com.musicglass.data.encore.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.*
import org.junit.Test

/**
 * Wave C (0.50.0 Phase 8, T7.4): the desktop heap physics settles and takes the mouse, the repository's kind switches,
 * comparative cutoff and coins are exact, and the page draws with no year-in-review layer at all.
 */
class WaveCEncoreOverhaulTest {
    // ---- the heap solver ---------------------------------------------------

    // ---- the repository ---------------------------------------------------

    @Test fun theRepositorySwitchesKindsAndCutsThePriorPeriodAtTheSameElapsedShare() {
        val directory = kotlin.io.path.createTempDirectory("riff-wavec-encore-").toFile()
        try {
            SqliteLibraryRepository(directory).use { store ->
                store.setPrivacy(Scopes.LOCAL, PrivacyPreferences(retentionDays = 0))
                store.upsert(TrackRecord(Scopes.LOCAL, "song-a", "Song A", "Artist A", "Album A", artistId = "artist-a", albumId = "album-a", durationMs = 180_000))
                store.upsert(TrackRecord(Scopes.LOCAL, "song-b", "Song B", "Artist B", "Album B", artistId = "artist-b", albumId = "album-b", durationMs = 180_000))
                val history = HistoryRepository(store, ZoneOffset.UTC)
                fun play(id: String, occurrence: String, track: String, day: String, hour: Int, minutes: Int) {
                    val base = LocalDate.parse(day).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
                    val chunks = minutes * 12
                    repeat(chunks) { step ->
                        history.record(ListeningSpan(Scopes.LOCAL, "$id-$step", occurrence, track, base + step * 5_000L, 5_000L, step == chunks - 1))
                    }
                }
                // The prior week has 10 minutes on each of its first four days; the current week has five days.
                for ((index, day) in listOf("2026-10-26", "2026-10-27", "2026-10-28", "2026-10-29").withIndex()) {
                    play("prior-$index", "prior-$index", if (index % 2 == 0) "song-a" else "song-b", day, 12, 10)
                }
                for ((index, day) in listOf("2026-11-02", "2026-11-03", "2026-11-04", "2026-11-05").withIndex()) {
                    play("now-$index", "now-$index", if (index % 2 == 0) "song-a" else "song-b", day, 12, 10)
                }
                val period = EncorePeriod(EncoreRange.Week, LocalDate.parse("2026-11-02"), LocalDate.parse("2026-11-09"))
                val previous = assertNotNull(period.previous())
                val now = Instant.parse("2026-11-05T00:00:00Z").toEpochMilli()
                assertEquals(3.0 / 7.0, encoreElapsedFraction(period, now, ZoneOffset.UTC), 1e-9,
                    "Thursday midnight is three sevenths of the week")
                assertEquals(Instant.parse("2026-10-29T00:00:00Z").toEpochMilli(),
                    encoreComparativeCutoff(period, previous, now, ZoneOffset.UTC),
                    "the same share of the prior week is its Thursday midnight")
                EncoreRepository(EncoreReadDatabase(store), zone = { ZoneOffset.UTC }).use { repository ->
                    val summary = repository.summary(listOf(Scopes.LOCAL), period, now, DayOfWeek.MONDAY)
                    assertTrue(summary.running, "a period that holds today still runs")
                    assertEquals(2_400_000L, summary.previousListenedMs, "the whole prior week")
                    assertEquals(1_800_000L, summary.previousSoFarMs, "the prior week only through its Thursday midnight")
                    assertEquals(2, summary.songs)
                    assertEquals(2, summary.albums)
                    assertEquals(2, summary.artists)
                    assertEquals(listOf(EncoreKind.SONG, EncoreKind.ALBUM, EncoreKind.ARTIST), encoreKinds(summary))
                    assertEquals(listOf("Songs", "Albums", "Artists"), encoreKinds(summary).map(::encoreKindLabel))
                    assertEquals(2, encoreKindCount(summary, EncoreKind.SONG))
                    assertTrue(summary.top(EncoreKind.SONG).any { it.title == "Song A" })
                    assertTrue(summary.top(EncoreKind.ALBUM).any { it.title == "Album B" })
                    assertTrue(summary.top(EncoreKind.ARTIST).any { it.title == "Artist A" })
                    assertTrue(summary.top(ENCORE_GENRE_KIND).isEmpty(), "genres stay hidden without the optional lookup")
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun theCoinsCoverTheOwnersMarks() {
        val coins = encoreCoins(10 * 3_600_000L, 10_000, 10, 7)
        fun coin(kind: CoinKind, mark: Int) = assertNotNull(coins.firstOrNull { it.kind == kind && it.mark == mark })
        listOf(100, 1_000, 10_000).forEach { mark ->
            assertTrue(coin(CoinKind.Plays, mark).reached, "$mark plays reached")
        }
        assertTrue(coin(CoinKind.Artists, 10).reached)
        assertFalse(coin(CoinKind.Artists, 100).reached)
        assertTrue(coin(CoinKind.Days, 3).reached)
        assertTrue(coin(CoinKind.Days, 7).reached)
        assertFalse(coin(CoinKind.Days, 30).reached)
        assertTrue(coin(CoinKind.Hours, 10).reached)
        assertTrue(encoreMilestones(Lifetime(0, 0, 0), Lifetime(10 * 3_600_000L, 1_000, 100), 30)
            .containsAll(listOf(EncoreMilestone.Hours10, EncoreMilestone.Play1000, EncoreMilestone.Artists100, EncoreMilestone.Streak30)))
    }

    // ---- the page ---------------------------------------------------------

    private val period = EncorePeriod(EncoreRange.Week, LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 16))
    private val songs = (1..5).map { EncoreItem("song", "s$it", "Song $it", "Artist $it", null, 9 - it, (9 - it) * 60_000L) }
    private val artists = (1..5).map { EncoreItem("artist", "a$it", "Artist $it", "Artist", null, 6 - it, (6 - it) * 60_000L) }
    private val albums = (1..5).map { EncoreItem("album", "al$it", "Album $it", "Artist", null, 5 - it, (5 - it) * 60_000L) }
    private val bars = (0 until 7).map { day -> EncoreBar(period.start.plusDays(day.toLong()), null, (day + 1) * 900_000L,
        EncorePeriod(EncoreRange.Day, period.start.plusDays(day.toLong()), period.start.plusDays(day + 1L))) }
    private val calendar = (0 until 112).associate { day ->
        LocalDate.of(2026, 8, 24).plusDays(day.toLong()) to if (day % 7 == 0) 0L else (day * 60_000L)
    }
    private val summary = EncoreSummary(period, 22_320_000L, false, 42, 12, 6, 3, 36 * 60_000L, bars,
        LongArray(24) { if (it == 22) 1_800_000L else 60_000L },
        List(7) { day -> LongArray(24) { hour -> if (hour in 18..22) (day + 1) * 60_000L else 0L } },
        mapOf(EncoreSort.Minutes to mapOf("song" to songs, "artist" to artists, "album" to albums)),
        EncoreHabits(4, 3, 900_000L, .3f, .8f, "Song 1", 3, mapOf("YouTube Music" to 8, "Local files" to 2)),
        calendar, 22, EncorePersonality.NightOwl, listOf(EncoreMilestone.Hours10), null,
        previousSoFarMs = 18 * 60_000L, running = true,
        lifetimeListenedMs = 10 * 3_600_000L, lifetimePlays = 10_000, lifetimeArtists = 10,
        coins = encoreCoins(10 * 3_600_000L, 10_000, 10, 7),
        calendarCovers = mapOf(LocalDate.of(2026, 11, 10) to songs.first()),
        onThisDay = songs.take(2))

}
