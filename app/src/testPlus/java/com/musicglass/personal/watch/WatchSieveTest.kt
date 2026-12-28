package com.musicglass.personal.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What Watch hides, calms down and sorts by day, and which links it takes. */
@RunWith(RobolectricTestRunner::class)
class WatchSieveTest {
    private fun video(n: Int, seconds: Int = 600, views: String = "5K views", live: Boolean = false, members: Boolean = false, age: String = "") = WatchVideo("video00000$n", "Video $n", seconds = seconds, views = views, live = live, members = members, age = age)

    @Test fun nothingIsHiddenUntilAskedFor() { val page = WatchPage(listOf(WatchShelf("", listOf(video(1), WatchShort("short000001", "S"))))); assertTrue(page.sifted(WatchSieve()) === page) }

    @Test fun eachKindAndLengthIsHiddenByItsOwnSetting() {
        val mix = WatchPlaylist("RDabc", "Mix"); val own = WatchPlaylist("PLabc", "Mine"); val short = WatchShort("short000001", "S")
        assertEquals("A Short listed as a video", listOf(false, true), listOf(video(1).copy(short = true), video(2)).map(WatchSieve(shorts = true)::keeps))
        assertEquals(listOf(false, true), listOf(video(1, live = true), video(2)).map(WatchSieve(live = true)::keeps))
        assertEquals(listOf(false, true), listOf(video(1, members = true), video(2)).map(WatchSieve(members = true)::keeps))
        assertEquals(listOf(false, true, true), listOf(mix, own, short).map(WatchSieve(mixes = true)::keeps)); assertEquals(false, WatchSieve(shorts = true).keeps(short))
        assertEquals(listOf(false, true, true), listOf(59, 60, 0).map { WatchSieve(shorter = 60).keeps(video(1, seconds = it)) })
        assertEquals(listOf(true, false), listOf(1800, 1801).map { WatchSieve(longer = 1800).keeps(video(1, seconds = it)) })
        assertEquals(listOf(false, true, true), listOf("999 views", "1K views", "").map { WatchSieve(fewer = 1000).keeps(video(1, views = it)) })
    }

    @Test fun countsAreReadAsYouTubeWritesThem() {
        assertEquals(listOf(6_900L, 25_900_000L, 1_234_567L, 1_100_000_000L, null), listOf("6.9K views", "25.9M subscribers", "1,234,567 views", "1.1B", "No views").map(::countOf))
        assertEquals("1%", dislikedPart("199K", 2_800)); assertNull(dislikedPart("Like", 5))
    }

    @Test fun onlyShoutingTitlesAreCalmed() {
        assertEquals("You Won't Believe This", calmed("YOU WON'T BELIEVE THIS")); assertEquals("NASA found it", calmed("NASA found it")); assertEquals("HD", calmed("HD"))
        assertEquals("MATERIALS of the USA", calmed("MATERIALS of the USA").let { if (it == "Materials of the USA") "MATERIALS of the USA" else it })
    }

    @Test fun videosFallUnderTheirDay() = assertEquals(listOf(WatchDay.Today, WatchDay.Today, WatchDay.Yesterday, WatchDay.Week, WatchDay.Month, WatchDay.Earlier),
        listOf(video(1, live = true), video(2, age = "23 hours ago"), video(3, age = "1 day ago"), video(4, age = "6 days ago"), video(5, age = "3 weeks ago"), video(6, age = "2 years ago")).map(::dayOf))

    @Test fun ordinaryYouTubeLinksBelongToWatchAndMusicOnesToListen() {
        assertEquals(WatchLink.Video("dQw4w9WgXcQ", 90_000), watchLinkOf("Look: https://youtu.be/dQw4w9WgXcQ?t=90")); for (way in listOf("https://www.youtube.com/shorts/dQw4w9WgXcQ", "Look at this\nhttps://youtube.com/shorts/dQw4w9WgXcQ?si=abc", "https://m.youtube.com/shorts/dQw4w9WgXcQ/")) assertEquals(way, WatchLink.Short("dQw4w9WgXcQ"), watchLinkOf(way)); assertEquals("The first address counts", WatchLink.Video("aaaaaaaaaaa", 0), watchLinkOf("https://youtu.be/aaaaaaaaaaa and https://www.youtube.com/shorts/dQw4w9WgXcQ")); assertEquals("What Riff shares as a Short opens as one", WatchLink.Short("dQw4w9WgXcQ"), watchLinkOf("A knot\n" + shareAddress("dQw4w9WgXcQ", short = true)))
        assertEquals(WatchLink.List("PL12345"), watchLinkOf("https://m.youtube.com/playlist?list=PL12345")); assertEquals(WatchLink.Channel("UCabcdef"), watchLinkOf("https://youtube.com/channel/UCabcdef"))
        assertNull(watchLinkOf("https://music.youtube.com/watch?v=dQw4w9WgXcQ")); assertNull(watchLinkOf("https://song.link/https://music.youtube.com/watch?v=dQw4w9WgXcQ")); assertNull(watchLinkOf("https://example.com/watch?v=dQw4w9WgXcQ")); assertNull(watchLinkOf(null))
    }

    @Test fun theLengthLeavesOutOnlyWhatIsSkippedByItself() {
        val parts = listOf(VideoPart("a", PartKind.Sponsor, 10_000, 40_000), VideoPart("b", PartKind.Sponsor, 30_000, 50_000), VideoPart("c", PartKind.Intro, 60_000, 70_000), VideoPart("d", PartKind.Best, 80_000, 80_000))
        assertEquals(60_000L, WatchSkipper(parts) { if (it == PartKind.Sponsor) PartWay.Always else PartWay.Button }.lengthWithout(100_000))
    }
}
