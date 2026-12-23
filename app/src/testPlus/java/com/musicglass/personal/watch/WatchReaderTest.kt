package com.musicglass.personal.watch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Read from YouTube's own answers of 23 December 2026, signed out, cut down by tmp/yt/fixtures.py. */
class WatchReaderTest {
    private fun answer(name: String): JsonElement = Json.parseToJsonElement(javaClass.getResource("/watch/$name.json")!!.readText())

    @Test fun aSignedOutHomeIsEmptyAndDoesNotFail() {
        assertEquals(emptyList<WatchItem>(), readPage(answer("home")).items)
        assertEquals(WatchPage(), readPage(JsonNull))
    }

    @Test fun aSearchHasVideosWithEverythingShownUnderThem() {
        val found = readSearch(answer("search")); val video = found.page.videos.first()
        assertEquals("cMNH4nmOims", video.id); assertEquals("Licet Studios", video.channel); assertEquals("UCoc16w6cfFa8UKMwaMx1GWQ", video.channelId)
        assertEquals("24M views", video.views); assertEquals("6 years ago", video.age); assertEquals(603, video.seconds)
        assertFalse(video.live); assertEquals(listOf("4K", "CC"), video.marks); assertNotNull(video.avatar)
        assertNotNull("more results can be asked for", found.page.next); assertNull(found.correction)
        assertTrue(found.page.items.any { it is WatchShort })
    }

    @Test fun nothingIsListedTwice() = listOf("search", "channel", "next").forEach { name ->
        val keys = (if (name == "next") readDetails(answer(name), "aqz-KE-bpKQ")!!.related else readPage(answer(name))).items.map { it.key }
        assertEquals(name, keys.distinct(), keys)
    }

    @Test fun aLiveVideoIsMarkedAndHasNoLength() {
        val live = readSearch(answer("search_live")).page.videos.first()
        assertTrue(live.live); assertEquals(0, live.seconds); assertEquals("977 watching", live.views)
        assertFalse("LIVE is not a mark as well", "LIVE" in live.marks)
    }

    @Test fun aTypingMistakeGivesWhatWasMeant() =
        assertEquals(WatchCorrection("selling strom", shown = false), readSearch(answer("search_typo")).correction)

    @Test fun aChannelIsFoundByName() {
        val channel = readSearch(answer("search_channel")).page.items.filterIsInstance<WatchChannel>().first()
        assertEquals("Veritasium", channel.name); assertEquals("@veritasium", channel.handle); assertEquals("21.5M subscribers", channel.subscribers)
        assertTrue(channel.avatar!!.startsWith("https://"))
    }

    @Test fun aChannelsHomeKeepsItsRows() {
        val page = readChannel(answer("channel"), "UCBR8-60-B28hp2BmDPdntcQ")!!
        assertEquals("YouTube", page.channel.name); assertEquals("@YouTube", page.channel.handle); assertEquals("46.9M subscribers", page.channel.subscribers)
        assertTrue(page.tabs.map { it.title }.containsAll(listOf("Home", "Videos"))); assertTrue(page.tabs.first { it.title == "Home" }.selected)
        assertTrue(page.page.shelves.count { it.title.isNotBlank() } >= 2)
    }

    @Test fun aChannelsVideosCarryItsName() {
        val page = readChannel(answer("channel_videos"), "UCBR8-60-B28hp2BmDPdntcQ")!!.page
        assertTrue(page.videos.isNotEmpty()); assertNotNull(page.next)
        page.videos.forEach { video -> assertTrue(video.title, video.channel.isNotBlank()); assertTrue(video.title, video.views.isNotBlank() && video.age.isNotBlank() && video.seconds > 0) }
    }

    @Test fun aChannelsShortsAreShorts() {
        val page = readChannel(answer("shorts_channel"), "UCBR8-60-B28hp2BmDPdntcQ")!!.page
        val shorts = page.items.filterIsInstance<WatchShort>()
        assertEquals(page.items.size, shorts.size); assertTrue(shorts.isNotEmpty() && shorts.all { it.title.isNotBlank() && it.views.isNotBlank() && it.channelId != null })
    }

    @Test fun aPlaylistListsItsVideos() = assertTrue(readPage(answer("playlist")).videos.let { list -> list.size >= 4 && list.all { it.seconds > 0 && it.channel.isNotBlank() } })

    @Test fun theVideoPageHasItsPartsAndWhatToWatchNext() {
        val page = readDetails(answer("next"), "aqz-KE-bpKQ")!!
        assertEquals("Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film", page.video.title); assertEquals("23M views", page.video.views)
        assertEquals("Blender", page.channel!!.name); assertEquals("1.26M subscribers", page.channel!!.subscribers); assertEquals("111K", page.likes)
        assertTrue(page.description.isNotBlank()); assertNotNull(page.comments); assertNull(page.chat); assertFalse(page.video.live)
        assertEquals(3, page.related.videos.size); assertNotNull(page.related.next); assertTrue(page.related.videos.all { it.channel.isNotBlank() }); assertEquals("3M views", page.related.videos.first().views); assertEquals("1 year ago", page.related.videos.first().age)
    }

    @Test fun aLiveVideoHasItsChat() {
        val page = readDetails(answer("next_live"), "lT3xVtEeJyg")!!
        assertTrue(page.video.live); assertNotNull(page.chat)
    }

    @Test fun chaptersAreReadInOrder() {
        val chapters = readDetails(answer("next_chapters"), "HGl75kurxok")!!.chapters
        assertTrue(chapters.size > 2); assertEquals(0, chapters.first().startSeconds); assertEquals(chapters.sortedBy { it.startSeconds }, chapters)
    }

    @Test fun commentsJoinTheirWordsAndTheirPlace() {
        val page = readComments(answer("comments")); val first = page.list.first()
        assertEquals("5,283", page.count); assertTrue(page.list.size >= 4); assertNotNull(page.next); assertEquals(2, page.sorts.size)
        assertTrue(first.author.startsWith("@viewer")); assertTrue(first.text.startsWith("Comment number")); assertEquals("2K", first.likes)
        assertEquals(16, first.replies); assertNotNull(first.repliesToken); assertEquals("3 years ago", first.age)
    }

    @Test fun timesAreRead() {
        assertEquals(65, clockSeconds("1:05")); assertEquals(3723, clockSeconds("1:02:03")); assertEquals(0, clockSeconds("LIVE")); assertEquals(0, clockSeconds(null))
    }

    @Test fun theEndlessRowOfShortsGoesOn() {
        val page = readShorts(answer("reel")); val short = page.items.single() as WatchShort
        assertEquals("ToPuVvVi6Sg", short.id); assertTrue(!page.next.isNullOrBlank())
    }
    @Test fun aShortAmongTheVideosIsKnownAsOne() {
        fun listed(more: String) = readPage(kotlinx.serialization.json.Json.parseToJsonElement("""{"contents":[{"videoRenderer":{"videoId":"ToPuVvVi6Sg","title":{"simpleText":"Waves"}$more}}]}""")).items.single() as WatchVideo
        assertTrue(listed(""","thumbnailOverlays":[{"thumbnailOverlayTimeStatusRenderer":{"style":"SHORTS","text":{"simpleText":"SHORTS"}}}]""").short)
        assertTrue(listed(""","navigationEndpoint":{"reelWatchEndpoint":{"videoId":"ToPuVvVi6Sg"}}""").short); assertTrue(!listed("").short)
    }
    @Test fun suggestionsAreReadOutOfTheScriptTheyComeIn() {
        val script = """window.google.ac.h(["sail",[["sailing",0,[512]],["sailing storm",0],["sailing",0]],{"k":1}])"""
        assertEquals(listOf("sailing", "sailing storm"), readSuggestions(kotlinx.serialization.json.Json, script)); assertTrue(readSuggestions(kotlinx.serialization.json.Json, "<html>").isEmpty())
    }
}
