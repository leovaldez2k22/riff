package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Kept comments, busy chats, daily limits and recordings of live streams: the rules, without a screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchTalkToolsTest {
    private val store = WatchStore(ApplicationProvider.getApplicationContext<Context>(), null)
    @After fun shut() = store.close()
    private fun said(id: String, second: Int? = null, maker: Boolean = false, answered: Boolean = false) = WatchComment(id, "@a", "UC1", null, "Words $id", byCreator = maker, moment = second, makerSaid = answered)

    @Test fun aCommentIsKeptUntilNothingHoldsIt() {
        val one = SaidOne("c", WatchVideo("vvvvvvvvvvv", "Boats", "Channel"), "@a", "UC1", null, "Words", 5, kept = false, own = false)
        store.said("me", "c", one) { it.copy(kept = true) }; store.said("me", "c", one) { it.copy(own = true) }
        val now = store.saidOnes("me").single(); assertTrue(now.kept && now.own); assertEquals("Boats", now.video!!.title); assertTrue(store.saidOnes("you").isEmpty())
        store.said("me", "c", null) { it.copy(kept = false) }; assertTrue(store.saidOnes("me").single().own)
        store.said("me", "c", null) { it.copy(own = false) }; assertTrue(store.saidOnes("me").isEmpty())
        store.said("me", "x", null) { it.copy(kept = true) }; assertTrue(store.saidOnes("me").isEmpty())
    }

    @Test fun marksOnTheLineStandApart() {
        val marks = saidMarks(listOf(said("a", 60), said("b", 61), said("c", 600), said("d", null), said("e", 5_000), said("f", 0)), 1_200_000)
        assertEquals(listOf(60_000L, 600_000L), marks.map { it.startMs }); assertTrue(saidMarks(listOf(said("a", 1)), 0).isEmpty())
    }

    @Test fun whatTheCreatorSaidOrAnswered() = assertEquals(listOf(true, true, false), listOf(said("a", maker = true), said("b", answered = true), said("c")).map { it.fromMaker() })

    @Test fun theCreatorsAnswerIsRead() {
        fun thread(id: String, more: String) = """{"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentKey":"$id"}},"replies":{"commentRepliesRenderer":{$more}}}}"""
        fun words(id: String) = """{"payload":{"commentEntityPayload":{"key":"$id","properties":{"commentId":"$id","content":{"content":"Hi"}},"author":{"displayName":"@x"},"toolbar":{}}}}"""
        val root = Json.parseToJsonElement("""{"contents":[${thread("a", "\"viewRepliesCreatorThumbnail\":{\"thumbnails\":[]}")},${thread("b", "")}],"frameworkUpdates":{"entityBatchUpdate":{"mutations":[${words("a")},${words("b")}]}}}""")
        assertEquals(listOf("a" to true, "b" to false), readComments(root).list.map { it.id to it.makerSaid })
    }

    private fun lines(vararg at: Long) = at.map { ReplayLine(it, ChatLine("l$it", "@a", null, null, emptyList())) }
    @Test fun howFastAChatWas() {
        assertEquals("All of the piece lies in the step", 8, paceOf(lines(1_000, 11_000, 21_000, 31_000), 1_000, 60_000))
        assertEquals("The piece reaches past it", 2, paceOf(lines(0, 30_000, 90_000, 200_000), 0, 60_000)); assertNull(paceOf(emptyList(), 0, 60_000)); assertEquals(0, paceOf(lines(500_000), 0, 60_000))
        val all = listOf(10, 10, 50, 11, 30, 9, 0).mapIndexed { i, pace -> BusySpot(i * 1_000L, 1_000, pace) }; assertEquals(listOf(50, 30), busiest(all).map { it.perMinute }); assertTrue(busiest(List(5) { BusySpot(it.toLong(), 1, 10) }).isEmpty())
    }
    @Test fun theWholeStreamIsLookedAlongAndSilenceEndsIt() = runBlocking {
        assertEquals(10, busyLooks(600_000).size); assertEquals(48, busyLooks(36_000_000).size); val asked = mutableListOf<Long>()
        val found = findBusy(600_000, restMs = 0) { at -> asked += at; ReplayPart(lines(at, at + 1_000)) }!!; assertEquals(10, found.size); assertEquals(busyLooks(600_000), asked)
        var tries = 0; assertNull(findBusy(600_000, restMs = 0) { tries++; null }); assertEquals(3, tries)
    }

    @Test fun aLimitCountsTheChannelOrItsGroup() {
        val group = Circle("g", "News", listOf(WatchChannel("UC1", "A"), WatchChannel("UC2", "B"))); val spent = mapOf("UC1" to 6 * 60_000L, "UC2" to 5 * 60_000L, SHORTS_SPENT to 60_000L)
        assertEquals("g", limitReached("UC1", listOf(DayLimit("UC1", "A", 10), DayLimit("g", "News", 10)), listOf(group), spent)?.of)
        assertNull(limitReached("UC3", listOf(DayLimit("g", "News", 10)), listOf(group), spent)); assertEquals(SHORTS_SPENT, limitReached(SHORTS_SPENT, listOf(DayLimit(SHORTS_SPENT, "Shorts", 1)), emptyList(), spent)?.of)
    }
    @Test fun timeIsAddedUpByDayAndChannel() { var day = 5L; val clock = SpentClock({ store.addSpent("me", it) }) { day }
        repeat(3) { clock.add("UC1", "A", 5_000) }; assertEquals(15_000L, clock.pending("UC1")); clock.add("UC2", "", 5_000); day = 6; clock.add("UC2", "B", 5_000); clock.flush(); assertEquals(0L, clock.pending("UC2"))
        assertEquals(setOf(SpentOn(5, "UC1", "A", 15_000), SpentOn(5, "UC2", "", 5_000), SpentOn(6, "UC2", "B", 5_000)), store.spent("me", 0).toSet()); assertEquals(1, store.spent("me", 6).size)
    }

    // ---- recordings

    private val master = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="far",NAME="x",URI="https://m.example/sound.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=300000,CODECS="avc1.42c00b,mp4a.40.5",RESOLUTION=256x144
https://m.example/144.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS="avc1.4d401f,mp4a.40.2",RESOLUTION=1280x720
https://m.example/720.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=9000000,CODECS="avc1.640028",RESOLUTION=1920x1080,AUDIO="far"
https://m.example/1080.m3u8
"""
    private fun pieces(from: Int, count: Int, over: Boolean = false) = "#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXT-X-MEDIA-SEQUENCE:$from\n" + (from until from + count).joinToString("") { "#EXTINF:5.0,\n$it.ts\n" } + if (over) "#EXT-X-ENDLIST\n" else ""
    @Test fun aRecordingTakesPictureAndSoundInOne() { fun of(high: Int) = tapeAddress("https://m.example/all.m3u8", master.toByteArray(), high)
        assertEquals("https://m.example/720.m3u8", of(1080)); assertEquals("https://m.example/144.m3u8", of(360)); assertEquals("The smallest where none is small enough", "https://m.example/144.m3u8", of(100))
        assertNull(tapeAddress("https://m.example/all.m3u8", master.lines().filterIndexed { i, _ -> i !in 2..5 }.joinToString("\n").toByteArray(), 1080)) }
    private fun recorded(lists: List<String>, broken: Set<String> = emptySet(), ends: (Int) -> Boolean = { false }, mostMs: Long = TAPE_MOST_MS): Pair<List<String>, Long> { var turn = 0; var long = 0L; var got = 0
        val all = runBlocking { tape("https://m.example/live.m3u8", { address -> if (address.endsWith("m3u8")) lists[minOf(turn++, lists.lastIndex)].let { if (it.isEmpty()) throw IOException("No") else it.toByteArray() } else address.substringAfterLast('/').let { if (it in broken) throw IOException("Gone") else it.toByteArray() }.also { got++ } }, { ends(got) }, mostMs, { long = it }) { }.toList() }
        return all.map { it.decodeToString() } to long }
    @Test fun everyPieceIsWrittenOnceAndInOrder() = assertEquals(listOf("12.ts", "13.ts", "14.ts", "15.ts", "16.ts") to 25_000L, recorded(listOf(pieces(10, 5), pieces(11, 5), "", pieces(12, 5, over = true))))
    @Test fun aLostPieceIsLeftOut() = assertEquals(listOf("12.ts", "14.ts"), recorded(listOf(pieces(10, 5, over = true)), broken = setOf("13.ts")).first)
    @Test fun itEndsWhenToldOrAfterItsTime() { assertEquals(listOf("12.ts", "13.ts"), recorded(listOf(pieces(10, 5)), ends = { it >= 2 }).first); assertEquals(3, recorded(listOf(pieces(10, 5), pieces(13, 5)), mostMs = 15_000).first.size) }
    @Test fun aStreamThatNeverAnswersIsATrouble() { assertThrows(IOException::class.java) { recorded(listOf("")) } }

    @Test fun theChatGoesAlongOnlyWithItsStream() { assertTrue(chatGoesAlong(true, "yt:a", "yt:a", true)); assertFalse(chatGoesAlong(true, "yt:a", "yt:b", true)); assertFalse(chatGoesAlong(true, "yt:a", "yt:a", false)); assertFalse(chatGoesAlong(false, "yt:a", "yt:a", true)); assertFalse(chatGoesAlong(true, null, null, true)) }
}
