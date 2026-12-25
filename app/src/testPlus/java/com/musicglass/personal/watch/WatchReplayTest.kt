package com.musicglass.personal.watch

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chat of a stream that is over, in step with the video. The people and their words are made up. */
class WatchReplayTest {
    private fun line(second: Int) = ReplayLine(second * 1000L, ChatLine("m$second", "@ann", "UCann", null, listOf(ChatPiece("$second"))))
    private fun part(seconds: IntProgression, next: String? = "next") = ReplayPart(seconds.map(::line), next = next)

    @Test fun aPieceIsReadWithThePlaceOfEachMessage() {
        fun said(at: String, inside: String) = """{"replayChatItemAction":{"videoOffsetTimeMsec":"$at","actions":[$inside]}}"""
        fun text(id: String) = """{"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{"id":"$id","authorName":{"simpleText":"@ann"},"authorExternalChannelId":"UCann","message":{"runs":[{"text":"Hi"}]}}},"clientId":"x"}}"""
        val root = Json.parseToJsonElement("""{"continuationContents":{"liveChatContinuation":{"isReplay":true,
            "header":{"liveChatHeaderRenderer":{"viewSelector":{"sortFilterSubMenuRenderer":{"subMenuItems":[{"title":"Top chat replay","selected":true,"continuation":{"reloadContinuationData":{"continuation":"TOP"}}},{"title":"Live chat replay","selected":false,"continuation":{"reloadContinuationData":{"continuation":"ALL"}}}]}}}},
            "actions":[${said("0", text("a"))},${said("61500", text("b") + ",{\"addLiveChatTickerItemAction\":{}}")}],
            "continuations":[{"liveChatReplayContinuationData":{"timeUntilLastMessageMsec":5000,"continuation":"NEXT"}},{"playerSeekContinuationData":{"continuation":"SEEK"}}]}}}""")
        val read = checkNotNull(readReplay(root)); assertEquals(listOf("a" to 0L, "b" to 61_500L), read.lines.map { it.line.id to it.at }); assertEquals("NEXT", read.next); assertEquals(listOf("TOP", "ALL"), read.sorts.map { it.token }); assertTrue(read.sorts[0].selected)
        assertNull(readReplay(Json.parseToJsonElement("{}")))
    }
    @Test fun aPageSaysWhetherItsChatIsLiveOrAReplay() {
        fun page(replay: String) = Json.parseToJsonElement("""{"contents":{"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"Boats"}]},"dateText":{"simpleText":"Streamed live on Dec 1, 2026"}},"liveChatRenderer":{"continuations":[{"reloadContinuationData":{"continuation":"T"}}]$replay}}}""")
        checkNotNull(readDetails(page(""","isReplay":true"""), "dQw4w9WgXcQ")).let { assertNull(it.chat); assertEquals("T", it.replay) }; checkNotNull(readDetails(page(""), "dQw4w9WgXcQ")).let { assertEquals("T", it.chat); assertNull(it.replay) }
    }
    @Test fun onlyWhatHadBeenSaidByThenIsShown() {
        val tape = ReplayTape(); assertFalse(tape.covers(0)); tape.start(60_000, part(50..100 step 10))
        assertEquals(listOf("m50", "m60"), tape.at(65_000).map { it.id }); assertEquals(listOf("m50"), tape.at(59_999).map { it.id }); assertTrue(tape.covers(50_000)); assertFalse("before the piece", tape.covers(20_000)); assertFalse("far behind it", tape.covers(200_000))
        tape.add(part(100..130 step 10), 100_000); assertEquals("one that comes twice is there once", 9, tape.at(130_000).size)
    }
    @Test fun aJumpAsksAnewAndAPauseAsksNothing() = runBlocking {
        val asked = ArrayList<Pair<String, Long>>(); val feed = ReplayFeed("first") { token, at -> asked += token to at; val from = (at / 1000).toInt(); Result.success(part(from..from + 100 step 10, "after$from")) }
        assertTrue(feed.step(60_000)); assertEquals(listOf("first" to 60_000L), asked); assertEquals("m60", feed.shown.lines.last().id)
        repeat(5) { feed.step(60_000) }; assertEquals("the video stands", 1, asked.size); feed.step(95_000); assertEquals("m90", feed.shown.lines.last().id); assertEquals(1, asked.size)
        feed.step(145_000); assertEquals("the end of the piece is near", "after60", asked.last().first); assertEquals(2, asked.size)
        feed.step(3_600_000); assertEquals("far ahead it begins anew there", "first" to 3_600_000L, asked.last()); assertEquals(listOf("m3600"), feed.shown.lines.map { it.id })
        feed.step(10_000); assertEquals("and so it does further back", "first" to 10_000L, asked.last()); assertEquals(listOf("m10"), feed.shown.lines.map { it.id })
    }
    @Test fun nothingSaidYetIsNotTheSameAsNoAnswer() = runBlocking {
        val quiet = ReplayFeed("t") { _, _ -> Result.success(part(500..510 step 10, null)) }; quiet.step(1_000); assertTrue(quiet.shown.quiet); assertTrue(quiet.shown.lines.isEmpty()); assertTrue(quiet.shown.replay)
        val broken = ReplayFeed("t") { _, _ -> Result.failure(IOException("no")) }; assertFalse(broken.step(1_000)); assertEquals("no", broken.shown.failure?.message); assertFalse(broken.shown.quiet)
    }
    @Test fun allMessagesAreAskedForWhenThatWasChosen() = runBlocking {
        val asked = ArrayList<String>(); val sorts = listOf(WatchTopic("Top chat replay", "TOP", true), WatchTopic("Live chat replay", "ALL"))
        val feed = ReplayFeed("t", all = true) { token, _ -> asked += token; Result.success(part(0..10 step 10).copy(sorts = sorts)) }; repeat(2) { feed.step(5_000) }; assertEquals(listOf("t", "ALL"), asked); assertEquals("ALL", feed.shown.from)
    }
}
