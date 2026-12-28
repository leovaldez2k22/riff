package com.musicglass.personal.smart

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.LibraryStateDb
import com.musicglass.personal.PhonePlaylistStore
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.UNVERIFIED_SCOPE_KEY
import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 1.0: playlists that fill themselves. Every song and artist here is invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmartListsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2026, 12, 23)
    private fun song(n: Int, artist: String, plays: Int, ago: Long) = SmartSong(ProviderTrack("song%07d".format(n), "Song $n", artist, "https://example.test/$n"), plays, today.minusDays(ago))
    private val songs = listOf(song(1, "Ada", 1, 0), song(2, "Ada & Bo", 4, 40), song(3, "Bo", 5, 7), song(4, "Cleo", 30, 200))
    private val years = mapOf("song0000001" to 1999, "song0000002" to 2000, "song0000004" to 1979)
    private val tags = mapOf("yt:song0000003" to setOf("calm"), "yt:song0000004" to setOf("energetic", "bright"))
    private fun ask(list: SmartList) = fill(list, songs, today, years::get, { tags[it].orEmpty() }).map { it.videoId.takeLast(1).toInt() }
    private val none = SmartList("a", "All")

    @Test fun everyRuleNarrowsTheSongs() {
        assertEquals(listOf(4, 3, 2, 1), ask(none))
        assertEquals(listOf(2, 1), ask(none.copy(artists = listOf("ada"))))
        assertEquals(listOf(3, 2, 1), ask(none.copy(artists = listOf("Ada", "Bo"))))
        assertEquals(listOf(1), ask(none.copy(years = setOf(SmartYears.Nineties))))
        assertEquals(listOf(2, 1), ask(none.copy(years = setOf(SmartYears.Nineties, SmartYears.Noughties))))
        assertEquals(listOf(4), ask(none.copy(years = setOf(SmartYears.Older))))
        assertEquals(listOf(3), ask(none.copy(mood = SmartMood.Calm)))
        assertEquals(listOf(4), ask(none.copy(mood = SmartMood.Happy)))
        assertEquals(listOf(1), ask(none.copy(plays = SmartPlays.Once)))
        assertEquals(listOf(2), ask(none.copy(plays = SmartPlays.Few)))
        assertEquals(listOf(3), ask(none.copy(plays = SmartPlays.Often)))
        assertEquals(listOf(4), ask(none.copy(plays = SmartPlays.Most)))
        assertEquals(listOf(3, 1), ask(none.copy(last = SmartLast.Week)))
        assertEquals(listOf(4, 2), ask(none.copy(last = SmartLast.NotMonth)))
        assertEquals(listOf(4), ask(none.copy(last = SmartLast.NotHalf)))
        assertEquals(emptyList<Int>(), ask(none.copy(last = SmartLast.Week, plays = SmartPlays.Most)))
    }

    @Test fun theOrderAndTheLengthAreKept() {
        assertEquals(listOf(1, 3, 2, 4), ask(none.copy(order = SmartOrder.Latest)))
        assertEquals(listOf(4, 2, 3, 1), ask(none.copy(order = SmartOrder.Longest)))
        assertEquals(listOf(4, 3), ask(none.copy(most = 2)))
        val mixed = none.copy(order = SmartOrder.Mixed)
        assertEquals(ask(mixed), ask(mixed)); assertEquals(setOf(1, 2, 3, 4), ask(mixed).toSet())
    }

    @Test fun rulesAreReadBackAsTheyWereKept() {
        val list = SmartList("x", "Nights \"out\"", listOf("Ada", "Bo"), setOf(SmartYears.Tens, SmartYears.Older), SmartMood.Moody, SmartPlays.Few, SmartLast.NotHalf, SmartOrder.Mixed, 25)
        assertEquals(listOf(list, none), decodeSmart(encodeSmart(listOf(list, none))))
        assertEquals(emptyList<SmartList>(), decodeSmart("nonsense")); assertEquals(emptyList<SmartList>(), decodeSmart(null))
        assertEquals(listOf(SmartList("y", "Later")), decodeSmart("""[{"id":"y","name":"Later","mood":"Unheard","years":["Thirties"],"most":50},{"name":"no id"}]"""))
        assertFalse(none.ruled); assertTrue(list.ruled)
    }

    @Test fun eachAccountHasItsOwnAndClearingItsDataTakesThem() {
        val store = SmartStore(context); val one = "one-${UUID.randomUUID()}"; val two = "two-${UUID.randomUUID()}"
        assertTrue(store.keep(one, none)); assertTrue(store.keep(two, none.copy(name = "Two"))); assertTrue(store.keep(one, none.copy(name = "Again")))
        assertEquals(listOf("Again"), store.lists(one).map { it.name })
        assertFalse(store.keep(UNVERIFIED_SCOPE_KEY, none))
        val phone = PhonePlaylistStore(context); assertTrue(one in phone.owners())
        phone.clear(one)
        assertEquals(emptyList<SmartList>(), store.lists(one)); assertEquals(listOf("Two"), store.lists(two).map { it.name })
        store.delete(two, "a"); assertEquals(emptyList<SmartList>(), store.lists(two))
    }

    @Test fun songsComeFromWhatWasPlayedHere() {
        val name = "smart-${UUID.randomUUID()}.db"; val db = LibraryStateDb(context, name)
        try {
            fun row(scope: String, day: String, key: String, plays: Int) = db.writableDatabase.execSQL("INSERT INTO stats_daily(scope,day,kind,key,title,subtitle,artwork,plays,listened_ms) VALUES (?,?,'song',?,'Song','Ada',NULL,?,1000)", arrayOf<Any>(scope, day, key, plays))
            row("me", "2026-12-01", "yt:song0000001", 2); row("me", "2026-12-20", "yt:song0000001", 3); row("me", "2026-12-20", "yt:song0000002", 1); row("me", "2026-12-20", "file:/a.mp3", 9); row("other", "2026-12-20", "yt:song0000003", 9)
            val found = smartSongs(db.readableDatabase, listOf("me")) { it.videoId == "song0000002" }
            assertEquals(listOf("song0000001"), found.map { it.track.videoId }); assertEquals(5, found.single().plays); assertEquals(LocalDate.of(2026, 12, 20), found.single().last)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun theYearIsReadFromTheSongsLine() {
        fun entry(id: String, line: String) = """{"playlistPanelVideoWrapperRenderer":{"primaryRenderer":{"playlistPanelVideoRenderer":{"videoId":"$id","longBylineText":{"runs":[$line]}}}}}"""
        val answer = """{"queueDatas":[{"content":${entry("aaaaaaaaaaa", """{"text":"Ada"},{"text":" • "},{"text":"1989"},{"text":" • "},{"text":"2014"}""")}},{"content":${entry("bbbbbbbbbbb", """{"text":"Bo"},{"text":" • "},{"text":"12M views"}""")}}]}"""
        assertEquals(mapOf("aaaaaaaaaaa" to 2014), readYears(Json.parseToJsonElement(answer)))
    }
}
