package com.musicglass.personal.watch

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchSkipTest {
    private val sponsor = VideoPart("a", PartKind.Sponsor, 10_000, 40_000); private val intro = VideoPart("b", PartKind.Intro, 60_000, 70_000); private val best = VideoPart("c", PartKind.Best, 90_000, 90_000)

    @Test fun onlyThePartsOfThisVideoAreRead() {
        val parts = readParts(Json.parseToJsonElement("""[{"videoID":"otherVideo1","segments":[{"category":"intro","segment":[0,6.5],"UUID":"x"}]},{"videoID":"dQw4w9WgXcQ","segments":[
            {"category":"sponsor","segment":[30.5,61.25],"UUID":"s"},{"category":"new_kind","segment":[1,2],"UUID":"n"},{"category":"outro","segment":[9,8],"UUID":"wrong"},{"category":"poi_highlight","segment":[12,12],"UUID":"p"}]}]"""), "dQw4w9WgXcQ")
        assertEquals(listOf(VideoPart("p", PartKind.Best, 12_000, 12_000), VideoPart("s", PartKind.Sponsor, 30_500, 61_250)), parts)
    }

    @Test fun aSponsorIsSkippedOnceAndUndoPlaysIt() {
        val skipper = WatchSkipper(listOf(sponsor)) { it.first }
        assertNull(skipper.at(9_000, 0)); assertEquals(40_000L, skipper.at(10_100, 1_000)); assertEquals(sponsor, skipper.skipped)
        assertEquals(10_000L, skipper.undo()); assertNull("After Undo it plays", skipper.at(10_100, 2_000)); assertNull(skipper.offered)
    }
    @Test fun onceMeansThatGoingBackPlaysItWithAButton() {
        val skipper = WatchSkipper(listOf(sponsor)) { it.first }; skipper.at(10_100, 0)
        assertNull(skipper.at(41_000, 5_000)); assertNull("What was skipped is said for four seconds", skipper.skipped)
        assertNull(skipper.at(12_000, 6_000)); assertEquals(sponsor, skipper.offered); assertEquals(40_000L, skipper.take())
    }
    @Test fun alwaysSkipsEveryTimeUntilUndone() {
        val skipper = WatchSkipper(listOf(sponsor)) { PartWay.Always }
        assertEquals(40_000L, skipper.at(11_000, 0)); skipper.at(41_000, 100); assertEquals(40_000L, skipper.at(11_000, 200)); skipper.undo(); assertNull(skipper.at(11_000, 300))
    }
    @Test fun aPartIsCountedOnce() {
        val counted = ArrayList<String>(); val skipper = WatchSkipper(listOf(sponsor, best), passed = { counted += it.id }) { if (it == PartKind.Best) PartWay.Button else PartWay.Always }
        skipper.at(200, 0); skipper.take(); skipper.at(11_000, 100); skipper.at(41_000, 200); skipper.at(11_000, 300); assertEquals(listOf("a"), counted)
    }
    @Test fun viewersTitlesCountUnlessVotedDown() {
        fun title(more: String) = readTitle(Json.parseToJsonElement("""{"dQw4w9WgXcQ":{"titles":[{"title":">NASA found a >iPhone case",$more}]},"other":{"titles":[]}}"""), "dQw4w9WgXcQ")
        assertEquals("NASA found a iPhone case", title(""""original":false,"votes":0,"locked":false""")); assertEquals("", title(""""original":true,"votes":5,"locked":false""")); assertEquals("", title(""""original":false,"votes":-1,"locked":false""")); assertEquals("NASA found a iPhone case", title(""""original":false,"votes":-1,"locked":true"""))
        assertEquals("", readTitle(Json.parseToJsonElement("{}"), "dQw4w9WgXcQ"))
    }
    @Test fun aButtonIsOfferedForFourSeconds() {
        val skipper = WatchSkipper(listOf(intro)) { it.first }
        assertNull(skipper.at(60_000, 0)); assertEquals(intro, skipper.offered); skipper.at(63_000, 3_900); assertEquals(intro, skipper.offered); skipper.at(64_100, 4_100); assertNull(skipper.offered)
        skipper.at(80_000, 9_000); skipper.at(61_000, 9_500); assertEquals("Coming back offers it again", intro, skipper.offered)
    }
    @Test fun theBestMomentIsOfferedAtTheBeginning() {
        val skipper = WatchSkipper(listOf(best)) { PartWay.Always }
        assertNull("It never goes there by itself", skipper.at(200, 0)); assertEquals(best, skipper.offered); assertEquals(90_000L, skipper.take()); skipper.at(90_000, 500); assertNull(skipper.offered)
    }
    @Test fun leftAloneShowsNothingAndTheBarOnlyShows() {
        val alone = WatchSkipper(listOf(sponsor)) { PartWay.Leave }; assertNull(alone.at(11_000, 0)); assertNull(alone.offered); assertTrue(alone.marks.isEmpty())
        val bar = WatchSkipper(listOf(sponsor)) { PartWay.Bar }; assertNull(bar.at(11_000, 0)); assertNull(bar.offered); assertEquals(1, bar.marks.size)
    }

    @Test fun theVideoIsNeverNamedToSponsorBlockAndAFailureIsNoParts() = runBlocking {
        val asked = ArrayList<okhttp3.Request>(); var code = 200
        val client = OkHttpClient.Builder().addInterceptor { chain -> asked += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body((if (chain.request().url.encodedPath == "/votes") """{"dislikes":524370}""" else "[]").toResponseBody()).build() }.build()
        val extras = WatchExtras(client = client)
        assertTrue(extras.parts("dQw4w9WgXcQ")!!.isEmpty()); assertEquals("/api/skipSegments/" + prefixOf("dQw4w9WgXcQ"), asked.single().url.encodedPath); assertEquals(4, prefixOf("dQw4w9WgXcQ").length)
        assertFalse(asked.single().url.toString().contains("dQw4w9WgXcQ")); assertNull(asked.single().header("Cookie")); assertNull(asked.single().header("Authorization"))
        assertEquals(524_370L, extras.votes("dQw4w9WgXcQ")?.dislikes); code = 503; assertNull(extras.parts("dQw4w9WgXcQ")); assertNull(extras.votes("dQw4w9WgXcQ"))
        asked.clear(); extras.passed(sponsor); assertTrue("A part of the server's own is not told of", asked.isEmpty())
        extras.passed(sponsor.copy(id = "0123456789abcdef0123")); assertEquals("POST /api/viewedVideoSponsorTime?UUID=0123456789abcdef0123", asked.single().run { "$method ${url.encodedPath}?${url.encodedQuery}" })
    }

    @Test fun anAnswerOfAnotherShapeCountsAsNone() = runBlocking { for (body in listOf("[]", "{}", "[1]", "7", """{"dislikes":{},"dQw4w9WgXcQ":[]}""")) {
        val extras = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body(body.toResponseBody()).build() }.build())
        assertNull(body, extras.votes("dQw4w9WgXcQ")); assertTrue(body, extras.parts("dQw4w9WgXcQ").orEmpty().isEmpty()); assertTrue(body, extras.title("dQw4w9WgXcQ").orEmpty().isEmpty()) } }
}
