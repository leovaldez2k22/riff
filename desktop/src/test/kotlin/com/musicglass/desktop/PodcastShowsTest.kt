package com.musicglass.desktop

import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** Step 12 of the revamp (25 December 2026): whole shows, followed shows, half-heard episodes and the radio's facts. */
class PodcastShowsTest {
    private val now = LocalDateTime.of(2026, 1, 20, 12, 0)
    private fun day(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day).toEpochDay()
    private fun episode(id: String, title: String = id) = Episode(id.padEnd(11, 'x'), title, "Show", "MPSPPLshow", null, 1800)

    @Test fun `the first menu's orders are read and an episode's own menu is not`() {
        fun item(label: String, token: String) = """{"menuNavigationItemRenderer":{"text":{"simpleText":"$label"},"navigationEndpoint":{"browseSectionListReloadEndpoint":{"continuation":{"reloadContinuationData":{"continuation":"$token"}}}}}}"""
        val root = Json.parseToJsonElement("""{"header":[${item("Latest", "a")},${item("Oldest", "b")},${item("Popular", "c")},${item("Creator provided", "d")}],
            "rows":[{"musicMultiRowListItemRenderer":{"menu":[${item("Oldest", "wrong")}]}}]}""")
        assertEquals(listOf("Latest" to "a", "Oldest" to "b", "Popular" to "c"), showOrders(root).map { it.label to it.token })
    }

    @Test fun `an episode's day is read from every way YouTube says it`() {
        assertEquals(day(2026, 1, 18), episodeDay("2d ago", now))
        assertEquals(day(2026, 1, 20), episodeDay("3 hours ago", now))
        assertEquals(day(2026, 1, 6), episodeDay("2 weeks ago", now))
        assertEquals(day(2025, 12, 14), episodeDay("Dec 14", now))
        assertEquals(day(2026, 1, 4), episodeDay("Jan 4", now))
        assertEquals(day(2023, 12, 4), episodeDay("Dec 4, 2023", now))
        assertNull(episodeDay("soon", now)); assertNull(episodeDay(null, now))
        assertEquals("Yesterday", episodeDayWords(day(2026, 1, 19), day(2026, 1, 20)))
        assertEquals("Dec 14, 2025", episodeDayWords(day(2025, 12, 14), day(2026, 1, 20)))
    }

    @Test fun `every half-heard episode with a name can go on, also when the feed forgot it`() {
        val places = listOf("aaaaaaaaaaa" to 5L, "bbbbbbbbbbb" to 9L, "ccccccccccc" to 7L).associate { (id, at) -> id to EpisodePlace(id, "", "", null, null, 60_000, 1_800_000, false, at) }
        val named = carryOn(places, listOf(episode("aaaaaaaaaaa", "In the feed")), mapOf("bbbbbbbbbbb" to EpisodeName("Remembered", "Its show")))
        assertEquals(listOf("Remembered", "In the feed"), named.map { it.title })
    }

    @Test fun `followed shows come back from their file as they were`() {
        val show = FollowedShow("MPSPPLshow", "Show", "Maker", "https://i.ytimg.com/a.jpg", listOf(FollowedEpisode(episode("aaa", "One"), day(2026, 1, 3))))
        val back = decodeFollowed(encodeFollowed(listOf(show))).single()
        assertEquals(show.id to show.title, back.id to back.title)
        assertEquals(show.episodes.single().day, back.episodes.single().day)
        assertEquals("One", back.episodes.single().episode.title)
        assertTrue(decodeFollowed(Json.parseToJsonElement("""[{"id":"http://bad","title":"x"},7]""")).isEmpty())
    }

    @Test fun `new episodes of followed shows stand newest first and an unknown day last`() {
        val a = FollowedShow("MPSPPLa", "A", episodes = listOf(FollowedEpisode(episode("a1"), 10), FollowedEpisode(episode("a2"), null)))
        val b = FollowedShow("MPSPPLb", "B", episodes = listOf(FollowedEpisode(episode("b1"), 12)))
        assertEquals(listOf("b1", "a1", "a2"), newestFollowed(listOf(a, b)).map { it.episode.title })
    }

    @Test fun `a show is read page by page, starts over in another order and stops at the end`() = runBlocking {
        val asked = ArrayList<String?>()
        val state = ShowPageState("MPSPPLshow") { id, token ->
            asked += token
            when (token) {
                null -> ShowPage(id, "Show", episodes = listOf(episode("e1"), episode("e2")), next = "p2", orders = listOf(ProviderSort("Latest", "new"), ProviderSort("Oldest", "old")))
                "p2" -> ShowPage(id, episodes = listOf(episode("e2"), episode("e3")), next = "p3")
                "p3" -> ShowPage(id, next = "p4")
                "old" -> ShowPage(id, episodes = listOf(episode("e3")))
                else -> throw IOException("no")
            }
        }
        state.open(); state.more()
        assertEquals(listOf("e1", "e2", "e3"), state.episodes.map { it.title })
        state.more(); assertNull(state.next)
        state.order("Oldest"); assertEquals(listOf("e3"), state.episodes.map { it.title }); assertNull(state.next)
        state.more(); assertEquals(listOf(null, "p2", "p3", "old"), asked)
        state.order("Latest"); assertTrue(state.failed)
    }

    @Test fun `a station tells its listeners and since when it plays`() {
        val root = Json.parseToJsonElement("""[{"videoViewCountRenderer":{"viewCount":{"simpleText":"29 watching now"},"isLive":true,"originalViewCount":"29"}},
            {"updateDateTextAction":{"dateText":{"simpleText":"Started streaming on Dec 16, 2025"}}}]""")
        assertEquals(29L, stationNow(root)?.listeners)
        assertEquals("On air since December 2025", onAirSince("Started streaming on Dec 16, 2025", 2026))
        assertEquals("On air since December", onAirSince("Started streaming on Dec 16, 2025", 2025))
        assertEquals("On air for 3 hours", onAirSince("Started streaming 3 hours ago"))
        assertNull(stationNow(Json.parseToJsonElement("{}")))
        // The page opened from the player bar says the same as the one opened in the building.
        assertEquals("3.7K tuned in \u00b7 On air since November", stationNowLine(StationNow(3_700L, "On air since November"), 12L))
        assertEquals("12 tuned in", stationNowLine(null, 12L))
        assertEquals("Live", stationNowLine(StationNow(null, null), 0L))
    }

    @Test fun `a channel that could not be asked is not called off air`() {
        val check = RadioCheck(answered = setOf("a"), failed = setOf("b"))
        assertNull(check.note("a")); assertEquals(NOT_CHECKED, check.note("b")); assertEquals(STILL_ASKING, check.note("c"))
        assertEquals(NOT_CHECKED, check.copy(done = true).note("c"))
    }
}
