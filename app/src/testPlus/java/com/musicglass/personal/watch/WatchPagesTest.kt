package com.musicglass.personal.watch

import com.musicglass.personal.SeekSnap
import com.musicglass.personal.StreamWishes
import com.musicglass.personal.streamHints
import com.musicglass.personal.wishedPictures
import com.metrolist.innertubex.extraction.AudioQuality
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The topics, the hype, the like buttons that move and the You page, from made-up answers in YouTube's shapes; and the sums behind the player. Nothing here reaches YouTube. */
class WatchPagesTest {
    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test fun theTopicsOfTheCommentsAreRead() {
        fun topic(name: String, token: String?) = """{"topicSummary":{"content":"$name"},"comments":[{"commentText":{"content":"So good"},"avatar":{"image":{"sources":[{"url":"s"},{"url":"l"}]}}}],"onTap":{"innertubeCommand":{"x":{"continuations":[{"reloadContinuationData":{${if (token == null) "" else "\"continuation\":\"$token\""}}}]}}}}"""
        val all = readTalkTopics(json("""{"a":{"commentTopicsModel":{"header":{"primaryText":{"content":"Summarized by AI"}},"items":[${topic("The boat", "T1")},${topic("Nowhere to go", null)},${topic("The storm", "T2")}]}}}"""))
        assertEquals(listOf(CommentTopic("The boat", "So good", "l", "T1"), CommentTopic("The storm", "So good", "l", "T2")), all); assertTrue(readTalkTopics(json("{}")).isEmpty())
    }
    @Test fun theHypeOfAVideoIsReadAndOnlyAHypeCommandIsKept() {
        fun part(inside: String) = """{"basicContentViewModel":$inside}"""
        fun panel(command: String) = json("""{"items":[${part("""{"headline":{"content":"This video"}}""")},${part("""{"headline":{"content":"24 hours"},"paragraphs":[{"text":{"content":"time left"}}]}""")},${part("""{"headline":{"content":"350+"},"paragraphs":[{"text":{"content":"fans hyped"}}]}""")},
            ${part("""{"paragraphs":[{"headline":{"content":"How to hype"},"text":{"content":"Pick a video"}}]}""")}],"button":{"innertubeCommand":$command}}""")
        val one = readHype(panel("""{"signInEndpoint":{}}"""))!!; assertEquals(listOf("24 hours" to "time left", "350+" to "fans hyped"), one.facts); assertEquals(listOf("How to hype" to "Pick a video"), one.parts); assertNull(one.give)
        fun command(url: String) = """{"commandMetadata":{"webCommandMetadata":{"apiUrl":"$url"}},"hypeVideoEndpoint":{"videoId":"v"}}"""
        assertEquals(HypeCommand("hype/hype_video", json("""{"videoId":"v"}""").jsonObject), readHype(panel(command("/youtubei/v1/hype/hype_video")))!!.give)
        listOf("/youtubei/v1/like/like", "/youtubei/v1/../hype", "https://elsewhere/hype").forEach { assertNull(it, readHype(panel(command(it)))!!.give) }; assertNull(readHype(json("{}")))
    }
    @Test fun aVideoTellsItsOwnLikeButtonAndHypePanel() {
        val root = json("""{"contents":{"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"A game"}]},"superTitleLink":{"runs":[{"text":"175K hype points","navigationEndpoint":{"showEngagementPanelEndpoint":{"identifier":{"tag":"PAhype_info_panel"},"globalConfiguration":{"params":"P"}}}}]}},"videoSecondaryInfoRenderer":{}},
            "frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"other":{}}},{"payload":{"likeButtonAnimationEntity":{"animationLightUrl":"L","animationDarkUrl":"D"}}}]}}}""")
        val known = readDetails(root, "abcdefghijk")!!; assertEquals("175K hype points", known.hype); assertEquals("P", known.hypeParams); assertEquals("D", known.cheer)
    }
    @Test fun aHypeCommandIsAlsoFoundInTheVideosOwnAnswerButNotOneThatOnlyAsks() {
        fun answer(url: String) = json("""{"contents":{"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"A game"}]}},"videoSecondaryInfoRenderer":{},"slim":[{"button":{"onTap":{"commandMetadata":{"webCommandMetadata":{"apiUrl":"$url"}},"hypeVideoEndpoint":{"videoId":"v"}}}}]}}""")
        assertEquals("hype/hype_video", readDetails(answer("/youtubei/v1/hype/hype_video"), "abcdefghijk")!!.hypeGive?.path)
        listOf("/youtubei/v1/hype/get_hype_rules", "/youtubei/v1/hype/list", "/youtubei/v1/hype_leaderboard", "/youtubei/v1/like/like").forEach { assertNull(it, readDetails(answer(it), "abcdefghijk")!!.hypeGive) }
        assertEquals("names and paths, never what they hold", setOf("hypeVideoEndpoint", "/youtubei/v1/hype/hype_video"), hypeNames(answer("/youtubei/v1/hype/hype_video")))
    }
    @Test fun aPostTellsItsCommentsAndWhereTheyAre() {
        val post = readPage(json("""{"backstagePostThreadRenderer":{"post":{"backstagePostRenderer":{"postId":"P1","authorText":{"runs":[{"text":"Someone"}]},"contentText":{"runs":[{"text":"Hello"}]},"voteCount":{"simpleText":"12K"},
            "actionButtons":{"commentActionButtonsRenderer":{"replyButton":{"buttonRenderer":{"text":{"simpleText":"1K"},"navigationEndpoint":{"browseEndpoint":{"browseId":"FEpost_detail","params":"PP"}}}}}}}}}}""")).items.single() as WatchPost
        assertEquals("1K", post.talk); assertEquals("post:page:PP", post.talkToken); assertEquals("12K", post.likes)
    }
    @Test fun theLibraryStandsAsYouTubesDoes() {
        val liked = WatchPlaylist("LL", "Liked"); val later = WatchPlaylist("WL", "Later"); val found = listOf(WatchPlaylist("b", "boats"), WatchPlaylist("WL", "Watch later", picture = "p"), WatchPlaylist("a", "Ants"))
        assertEquals(listOf("LL", "b", "WL", "a"), library(found, liked, later, LibraryOrder.Recent).map { it.id }); assertEquals("p", library(found, liked, later, LibraryOrder.Recent)[2].picture)
        assertEquals("Watch later is there even when YouTube leaves it out", listOf("LL", "WL", "b"), library(found.take(1), liked, later, LibraryOrder.Recent).map { it.id })
        assertEquals(listOf("a", "b", "WL", "LL"), library(found, liked, later, LibraryOrder.Up).map { it.id }); assertEquals(listOf("LL", "WL", "b", "a"), library(found, liked, later, LibraryOrder.Down).map { it.id })
    }
    @Test fun aListTellsTheColourBehindItAndTheKindsOfLists() {
        val page = readPage(json("""{"contents":{"chipBarViewModel":{"chips":[{"chipViewModel":{"text":"Recently added","selected":true,"tapCommand":{"innertubeCommand":{"continuationCommand":{"token":"R"}}}}},{"chipViewModel":{"text":"Music","tapCommand":{"innertubeCommand":{"continuationCommand":{"token":"M"}}}}}]},
            "items":[{"lockupViewModel":{"contentId":"PLx","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST","metadata":{"lockupMetadataViewModel":{"title":{"content":"Boats"}}},"contentImage":{"collectionThumbnailViewModel":{"stackColor":{"lightTheme":1,"darkTheme":4284900966}}}}}]}}"""))
        assertEquals(listOf(WatchTopic("Recently added", "R", true), WatchTopic("Music", "M", false)), page.topics); assertEquals(0xFF666666.toInt(), (page.items.single() as WatchPlaylist).stack)
    }
    @Test fun postsStandAmongTheVideosByAge() {
        fun video(id: String, age: String, live: Boolean = false) = WatchVideo(id, id, age = age, live = live)
        fun post(id: String, age: String) = WatchPost(id, "A", null, null, "Hi", age)
        val videos = listOf(video("live", "", true), video("v1", "2 hours ago"), video("v2", "3 days ago")); val posts = listOf(post("old", "2 months ago"), post("p2", "1 day ago"), post("p1", "1 hour ago (edited)"), post("p3", "5 days ago"))
        assertEquals(listOf("v:live", "o:p1", "v:v1", "o:p2", "v:v2", "o:p3"), amid(videos, posts, 10_080).map { if (it is WatchVideo) "v:" + it.id else it.key }); assertEquals(4, amid(emptyList(), posts, Long.MAX_VALUE).size)
    }

    @Test fun theSeekBarSnapsBackToWhereItPlays() {
        var hits = 0; val snap = SeekSnap(100_000, 3_000); fun at(ms: Long) = snap.place(ms) { hits++ }
        assertEquals("A finger that only begins is not held", 101_000, at(101_000)); assertEquals(110_000, at(110_000)); assertFalse(snap.held)
        assertEquals(100_000, at(102_500)); assertTrue(snap.held); assertEquals(1, hits); assertEquals("It holds on a little longer than it takes", 100_000, at(103_500)); assertEquals(104_000, at(104_000)); assertEquals(100_000, at(98_000)); assertEquals(2, hits)
    }
    @Test fun theSeekBarHoldsWhereAChapterStarts() {
        var hits = 0; val snap = SeekSnap(100_000, 3_000, listOf(0, 200_000, 300_000, 304_000)); fun at(ms: Long) = snap.place(ms) { hits++ }
        assertEquals(150_000, at(150_000)); assertEquals(200_000, at(198_000)); assertEquals(1, hits); assertFalse("Letting go there moves the video", snap.held)
        assertEquals("It holds on a little longer than it takes", 200_000, at(203_500)); assertEquals(204_000, at(204_000)); assertEquals(200_000, at(202_000)); assertEquals(2, hits)
        assertEquals("Between short chapters every place is within reach", 302_000, at(302_000)); assertEquals(304_000, at(303_500)); assertEquals(300_000, at(300_500)); assertEquals(4, hits)
        assertEquals(100_000, at(101_000)); assertTrue(snap.held); assertEquals("The very start is none", 1_000, at(1_000)); assertEquals(5, hits)
    }
    @Test fun aHoldIsFastUntilItIsLiftedOrLocked() {
        val hold = FastHold(); hold.moved(2f); hold.lift(); assertFalse(hold.locked || hold.on); hold.press(); assertTrue(hold.on); hold.lift(); assertFalse(hold.on)
        hold.press(); hold.moved(.6f); assertEquals(.6f, hold.ring, 0f); hold.moved(1.2f); assertTrue(hold.full); assertFalse("Only letting go locks it", hold.locked); hold.moved(.9f); assertTrue(hold.full); hold.moved(.4f); assertFalse(hold.full); hold.lift(); assertFalse("Back up again it is not kept", hold.on)
        hold.press(); hold.moved(1f); hold.lift(); assertTrue("Drawn down it stays", hold.on && hold.locked); assertEquals(0f, hold.ring, 0f)
        hold.press(); hold.moved(.5f); hold.lift(); assertTrue("Holding alone does not end it", hold.on && hold.locked)
        hold.press(); hold.moved(1f); hold.drop(); assertTrue("Nor does a finger that was taken away", hold.locked)
        hold.press(); hold.moved(1f); hold.lift(); assertFalse("Drawn down once more it ends", hold.on || hold.locked); hold.press(); hold.moved(1f); hold.lift(); hold.end(); assertFalse(hold.on || hold.locked)
    }
    @Test fun aVideoGoesUpToEightTimesAsFast() {
        assertEquals(8f, WATCH_SPEEDS.last(), 0f); WATCH_SPEEDS.forEach { assertEquals(it, speedAt(speedPlace(it)), .001f) }; assertEquals(8f, speedAt(9f), 0f); assertEquals(.25f, speedAt(-9f), 0f)
    }
    @Test fun wordsKeptTwiceAreShownOnce() { assertEquals(listOf("Boats", "a b"), tidyWords(listOf("Boats", " boats ", "", "a\nb"))) }
    @Test fun aCardHalfInSightKeepsMoving() { assertEquals(listOf("b", "c"), cardsInSight(listOf(Triple("a", -300, 400), Triple("b", 100, 400), Triple("c", 500, 400), Triple("d", 900, 400)), 0, 1000)) }
    @Test fun aShortShrinksIntoWhatItsCommentsLeave() {
        assertEquals(ShortPlace(0f, 1f), shortPlace(2000f, 0f, 1800f, 80f, 0f)); val shrunk = shortPlace(2000f, 0f, 1800f, 80f, 1280f)
        assertTrue(shrunk.top >= 0f); assertTrue("It ends where the comments begin", shrunk.top + 1800 * shrunk.scale <= 720.5f); assertTrue(shrunk.scale < .41f)
    }
    @Test fun aTallVideoIsMeasuredByItsShortSide() {
        fun format(w: Int, h: Int) = """{"mimeType":"video/mp4; codecs=\"avc1\"","width":$w,"height":$h,"bitrate":1}"""
        val asked = wishedPictures(json("""{"adaptiveFormats":[${format(606, 1080)},${format(1080, 1920)}]}""").jsonObject, StreamWishes()); assertNotNull(asked)
        val sizes = Regex("\"height\":(\\d+)").findAll(asked.toString()).map { it.groupValues[1].toInt() }.toList(); assertEquals("1080p of a tall video is 1080 lines across, no longer 606", listOf(606, 1080), sizes)
        assertNull("A wide one stays as it came", wishedPictures(json("""{"adaptiveFormats":[${format(1920, 1080)}]}""").jsonObject, StreamWishes()))
    }
    @Test fun howSongsSoundSaysNothingAboutAVideo() {
        fun height(own: Boolean) = streamHints(video = true, live = false, download = false, quality = AudioQuality.LOW, premium = false, maxVideoHeight = 1080, ownPicture = own).maxVideoHeight
        assertEquals(1080, height(true)); assertEquals(360, height(false))
    }
}
