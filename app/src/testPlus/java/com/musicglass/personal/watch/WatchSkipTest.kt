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
        assertTrue(extras.parts("dQw4w9WgXcQ").isEmpty()); assertEquals("/api/skipSegments/" + prefixOf("dQw4w9WgXcQ"), asked.single().url.encodedPath); assertEquals(4, prefixOf("dQw4w9WgXcQ").length)
        assertFalse(asked.single().url.toString().contains("dQw4w9WgXcQ")); assertNull(asked.single().header("Cookie")); assertNull(asked.single().header("Authorization"))
        assertEquals(524_370L, extras.dislikes("dQw4w9WgXcQ")); code = 503; assertTrue(extras.parts("dQw4w9WgXcQ").isEmpty()); assertNull(extras.dislikes("dQw4w9WgXcQ"))
    }
}
