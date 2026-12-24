package com.musicglass.personal.watch

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live chat, from an answer in the shape YouTube sent on 23 December 2026, with made-up people. */
class WatchChatTest {
    private val answer = Json.parseToJsonElement(checkNotNull(javaClass.getResource("/watch/chat.json")).readText())
    private fun line(id: String, author: String = "UC$id") = ChatLine(id, "@$id", author, null, listOf(ChatPiece(id)))

    @Test fun linesKeepWhoWroteThemAndTheChannelsOwnPictures() {
        val part = checkNotNull(readChat(answer)); assertEquals(listOf("one", "two", "four"), part.lines.map { it.id })
        val bo = part.lines[1]; assertTrue(bo.member); assertEquals(listOf(null, "https://yt3.ggpht.com/wave=w48", null), bo.pieces.map { it.picture }); assertEquals("nice :wave:🎉", bo.words)
        assertEquals("€5.00", part.lines[2].paid); assertTrue(part.lines[2].moderator); assertTrue(checkNotNull(part.pinned).owner)
        assertEquals("NEXT", part.next); assertEquals(6_000L, part.waitMs); assertEquals(listOf("TOP", "ALL"), part.sorts.map { it.token }); assertNull(readChat(Json.parseToJsonElement("{}")))
    }
    @Test fun aLineComesOnceAndGoesWhenItIsTakenBack() {
        val feed = ChatFeed("t") { error("not asked") }; feed.take(ChatPart(listOf(line("a"), line("b"), line("c", "UCbad")), emptySet(), "n", 0)); feed.take(ChatPart(listOf(line("b"), line("d")), setOf("a", "UCbad"), "n", 0))
        assertEquals(listOf("b", "d"), feed.lines.map { it.id }); feed.take(ChatPart(List(400) { line("x$it") }, emptySet(), "n", 0)); assertEquals(300, feed.lines.size); assertEquals("x399", feed.lines.last().id)
    }
    @Test fun itWaitsAsLongAsItIsToldAndEndsWithTheChat() = runTest {
        val asked = ArrayList<String>(); val feed = ChatFeed("t0") { asked += it; Result.success(ChatPart(listOf(line(it)), emptySet(), if (it == "t2") null else "t${it.drop(1).toInt() + 1}", 5_000)) }
        launch { feed.follow() }; advanceTimeBy(4_900); assertEquals(listOf("t0"), asked); advanceTimeBy(5_000); assertEquals(listOf("t0", "t1"), asked); advanceTimeBy(5_000); assertEquals(3, asked.size); assertTrue(feed.over)
    }
    @Test fun allMessagesAreAskedForWhenThatWasChosen() = runTest {
        val asked = ArrayList<String>(); val sorts = listOf(WatchTopic("Top chat", "top", true), WatchTopic("Live chat", "all"))
        val feed = ChatFeed("t", all = true) { asked += it; Result.success(ChatPart(listOf(line(it)), emptySet(), if (it == "all") null else "n", 1_000, sorts)) }
        val job = launch { feed.follow() }; advanceTimeBy(3_000); assertEquals("all", feed.from); assertEquals(listOf("t", "all"), asked); assertEquals("all", feed.lines.last().id); job.cancel()
    }
    @Test fun oneCanWriteThoughYouTubeDoesNotSayHowUnlessItSaysNo() {
        val feed = ChatFeed("t", own = "OWN") { error("not asked") }; assertEquals("OWN", feed.write); feed.take(ChatPart(emptyList(), emptySet(), "n", 0)); assertEquals("OWN", feed.write)
        feed.take(ChatPart(emptyList(), emptySet(), "n", 0, shut = "Members only")); assertEquals("Members only", feed.shut); feed.take(ChatPart(emptyList(), emptySet(), "n", 0, write = "THEIRS")); assertEquals("THEIRS", feed.write); assertEquals("", feed.shut)
        val no = checkNotNull(readChat(Json.parseToJsonElement("""{"continuationContents":{"liveChatContinuation":{"actionPanel":{"liveChatRestrictedParticipationRenderer":{"message":{"runs":[{"text":"Subscribers-only mode"}]}}}}}}"""))); assertEquals("Subscribers-only mode", no.shut); assertNull(no.write)
    }
}
