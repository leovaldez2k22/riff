package com.musicglass.personal

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeDetailsTest {
    private fun at(h: Int, m: Int, s: Int) = (h * 3600 + m * 60 + s) * 1000L

    @Test fun lengthsAreReadFromTheirWords() {
        assertEquals(28 * 60, lengthSeconds(" • 28 min")); assertEquals(3900, lengthSeconds("1 hr 5 min")); assertEquals(544, lengthSeconds("9 min 4 sec"))
        assertEquals(14_340, lengthSeconds("3 hr 59 min")); assertNull(lengthSeconds("")); assertNull(lengthSeconds("3 Std.")); assertNull(lengthSeconds("Played"))
    }

    @Test fun chaptersInTheWaysPeopleWriteThem() {
        assertEquals(listOf(Chapter(0, "Intro"), Chapter(at(0, 3, 12), "The case"), Chapter(at(1, 2, 3), "The end")), chapters("Hello.\n0:00 Intro\n(03:12) - The case\n[1:02:03] The end\nBye", at(2, 0, 0)))
        assertEquals(listOf("King Of Crush", "The Hill"), chapters("#3 -- King Of Crush -- 0:54 -- A railroad company\n#2 -- The Hill -- 10:20 -- Two boys", 0).map { it.title })
        assertEquals(listOf("Intro", "Guests"), chapters("00:00 - 03:12 Intro\n03:12 – 20:00 Guests", 0).map { it.title })
        assertEquals(listOf("Opening", "News"), chapters("⏱️ 0:00 | Opening\n🎙️ 5:00 | News", 0).map { it.title })
        assertEquals(listOf("Intro", "Part one"), chapters("1. 0:00 Intro\n2. 4:10 Part one", 0).map { it.title })
    }

    @Test fun whatIsNotAListOfChapters() {
        assertTrue(chapters("Live every Tuesday at 10:30", 0).isEmpty()); assertTrue(chapters("", 0).isEmpty()); assertTrue(chapters("0:00\n5:00", 0).isEmpty())
        assertTrue("scores and ratios are not times", chapters("We won 3.10:25 and 10:255\nAspect 16:9", 0).isEmpty())
        // A time before the list, one that goes back, and one after the end.
        assertEquals(listOf(0L, at(0, 5, 0)), chapters("Live at 10:30 tonight\n0:00 Start\n5:00 Middle\n3:00 Back\n59:00 Beyond", at(0, 40, 0)).map { it.startMs })
    }

    @Test fun theChapterOfAMoment() {
        val list = listOf(Chapter(1000, "a"), Chapter(5000, "b"))
        assertEquals(-1, chapterAt(list, 0)); assertEquals(0, chapterAt(list, 1000)); assertEquals(1, chapterAt(list, 9000)); assertEquals(-1, chapterAt(emptyList(), 5))
    }

    @Test fun storyboardsKnowWhereAMomentIs() {
        val levels = frameLevels("https://i.ytimg.com/sb/abc/storyboard3_L\$L/\$N.jpg?sqp=x|48#27#100#10#10#0#default#rs\$one|80#45#174#10#10#10000#M\$M#rs\$two|broken|160#90#174#5#5#10000#M\$M#rs\$three")
        assertEquals(listOf(48, 80, 160), levels.map { it.width })
        assertEquals(FrameSpot("https://i.ytimg.com/sb/abc/storyboard3_L0/default.jpg?sqp=x&sigh=rs\$one", 0, 5 * 27), levels[0].at(50_000, 100_000))
        assertEquals(FrameSpot("https://i.ytimg.com/sb/abc/storyboard3_L1/M1.jpg?sqp=x&sigh=rs\$two", 20 % 10 * 80, 2 * 45), levels[1].at(1_200_000, 1_727_000))
        assertEquals("the last one is the last there is", levels[2].at(1_730_000, 1_727_000), levels[2].at(9_999_000, 1_727_000))
        assertTrue(levels[2].at(0, 0).sheet.contains("L3/M0.jpg"))
        assertTrue("only YouTube's own pictures", frameLevels("https://example.com/\$L/\$N|48#27#100#10#10#0#default#x").isEmpty()); assertTrue(frameLevels("").isEmpty())
    }

    @Test fun anEpisodesRowSaysWhoseItIs() {
        val card = parseCatalogCards(Json.parseToJsonElement(EPISODE_ROW)).single(); val episode = card.episode()!!
        assertEquals(CatalogKind.Episode, card.kind); assertEquals("The Show", card.subtitle)
        assertEquals(Episode("aaaaaaaaaaa", "The episode", "The Show", "MPSPPLone", card.artworkUrl, 1680, "873K views", "1d ago", "About it\n0:00 Start"), episode)
        assertEquals("The Show", episode.track.artist); assertTrue(!episode.track.isMusic); assertEquals(1_680_000L, episode.track.durationMs)
        val bare = parseCatalogCards(Json.parseToJsonElement(EPISODE_ROW.replace(Regex(""""secondTitle":\{.*?\]\},"""), ""))).single()
        assertEquals("MPSPPLtwo", bare.of("MPSPPLtwo", "Another").episode()!!.showId); assertEquals("MPSPPLone", card.of("MPSPPLtwo", "Another").albumId)
    }
}
internal const val EPISODE_ROW = """{"musicMultiRowListItemRenderer":{"onTap":{"watchEndpoint":{"videoId":"aaaaaaaaaaa","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_PODCAST_EPISODE"}}}},"subtitle":{"runs":[{"text":"873K views"},{"text":" • "},{"text":"1d ago"}]},"playbackProgress":{"musicPlaybackProgressRenderer":{"playbackProgressPercentage":0,"durationText":{"runs":[{"text":" • "},{"text":"28 min"}]}}},"title":{"runs":[{"text":"The episode","navigationEndpoint":{"browseEndpoint":{"browseId":"MPEDaaaaaaaaaaa"}}}]},"secondTitle":{"runs":[{"text":"The Show","navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPLone"}}}]},"description":{"runs":[{"text":"About it\n0:00 Start"}]}}}"""
