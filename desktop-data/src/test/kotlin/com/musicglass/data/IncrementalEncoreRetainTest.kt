package com.musicglass.data

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneOffset
import kotlin.test.assertEquals

/**
 * Behavioral regression test for DESK-DATA-01: incremental Encore & daily_total removal in [HistoryRepository.retain]
 * must produce the exact same rollup tables as a full rebuild for both cap overflow and retention-window pruning.
 */
class IncrementalEncoreRetainTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun capOverflowAndRetentionPruningMatchFullRebuild() {
        val dir = temp.newFolder()
        SqliteLibraryRepository(dir).use { store ->
            val scope = Scopes.LOCAL
            store.upsert(TrackRecord(scope, "t1", "Song One", artist = "Artist A", album = "Album X", durationMs = 180_000L))
            store.upsert(TrackRecord(scope, "t2", "Song Two", artist = "Artist B", album = "Album Y", durationMs = 180_000L))
            store.upsert(TrackRecord(scope, "t3", "Song Three", artist = "Artist A", album = "Album X", durationMs = 180_000L))
            val history = HistoryRepository(store, zone = ZoneOffset.UTC, maximumOccurrences = 2)
            store.setPrivacy(scope, PrivacyPreferences(saveHistory = true, retentionDays = 30, keepTotals = false))

            val now = System.currentTimeMillis()
            val day1 = now - 40L * 86_400_000L
            val day2 = now - 35L * 86_400_000L
            val dayRecent = now - 2L * 86_400_000L

            // Record 2 recent occurrences + 1 old occurrence; test both cap overflow and retention pruning
            history.record(ListeningSpan(scope, "s1", "occ-1", "t1", day1, 5000L, true))
            history.record(ListeningSpan(scope, "s2", "occ-2", "t2", day2, 5000L, true))
            history.record(ListeningSpan(scope, "s3", "occ-3", "t3", dayRecent, 5000L, true))
            // Also prune by retention window explicitly
            history.retain(scope, now = now)

            fun dumpTables(): List<List<String>> = listOf(
                store.query("SELECT day,listened_ms FROM daily_total WHERE scope=? ORDER BY day", scope) { "${it.getString(1)}:${it.getLong(2)}" },
                store.query("SELECT day,kind,key,plays,listened_ms FROM encore_daily WHERE scope=? ORDER BY day,kind,key", scope) { "${it.getString(1)}|${it.getString(2)}|${it.getString(3)}|${it.getInt(4)}|${it.getLong(5)}" },
                store.query("SELECT kind,key,plays,listened_ms,first_day,last_day FROM encore_lifetime WHERE scope=? ORDER BY kind,key", scope) { "${it.getString(1)}|${it.getString(2)}|${it.getInt(3)}|${it.getLong(4)}|${it.getString(5)}|${it.getString(6)}" },
                store.query("SELECT day,hour,listened_ms FROM encore_hourly WHERE scope=? ORDER BY day,hour", scope) { "${it.getString(1)}|${it.getInt(2)}|${it.getLong(3)}" },
            )

            val afterIncremental = dumpTables()
            assertEquals(1, afterIncremental[0].size, "only occ-3's day should remain in daily_total")

            // Now force a full rebuild and verify exact parity
            store.transaction {
                execute("DELETE FROM daily_total WHERE scope=?", scope)
                val days = linkedMapOf<String, Long>()
                forEachRow("SELECT started_ms,listened_ms FROM history_span WHERE scope=?", scope) { row ->
                    historyDayParts(row.getLong(1), row.getLong(2), ZoneOffset.UTC).forEach { (d, ms) -> days[d] = (days[d] ?: 0L) + ms }
                }
                days.forEach { (d, ms) -> execute("INSERT INTO daily_total VALUES(?,?,?)", scope, d, ms) }
                EncoreRollup(store, ZoneOffset.UTC).rebuild(scope)
            }
            val afterFullRebuild = dumpTables()
            assertEquals(afterFullRebuild, afterIncremental, "incremental retain must match full rebuild identically")
        }
    }
}
