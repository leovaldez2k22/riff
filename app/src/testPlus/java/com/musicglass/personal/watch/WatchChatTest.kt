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
        val part = checkNotNull(readChat(answer)); assertEquals(listOf("one", "two", "four"), part.lines.filter { it.kind != ChatKind.Notice }.map { it.id }); assertEquals("what YouTube says to everyone", 1, part.lines.count { it.kind == ChatKind.Notice })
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
    private fun chat(vararg actions: String) = checkNotNull(readChat(Json.parseToJsonElement("""{"continuationContents":{"liveChatContinuation":{"actions":[${actions.joinToString(",")}]}}}""")))
    private fun added(kind: String, inside: String) = """{"addChatItemAction":{"item":{"$kind":{"id":"$kind","authorName":{"simpleText":"@ann"},"authorExternalChannelId":"UCann"$inside}}}}"""
    @Test fun membershipsGiftsAndStickersAreCardsOfTheirOwn() {
        val part = chat(added("liveChatMembershipItemRenderer", ""","headerSubtext":{"simpleText":"Welcome to the club"}"""),
            """{"addChatItemAction":{"item":{"liveChatSponsorshipsGiftPurchaseAnnouncementRenderer":{"id":"gifts","authorExternalChannelId":"UCbo","header":{"liveChatSponsorshipsHeaderRenderer":{"authorName":{"simpleText":"@bo"},"primaryText":{"runs":[{"text":"Sent 5 gift memberships"}]}}}}}}}""",
            added("liveChatSponsorshipsGiftRedemptionAnnouncementRenderer", ""","message":{"runs":[{"text":"received a gift membership by "},{"text":"@bo"}]}"""),
            added("liveChatPaidStickerRenderer", ""","purchaseAmountText":{"simpleText":"A${'$'}1.99"},"sticker":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/hi","width":72,"height":72}]},"moneyChipBackgroundColor":4278237396"""))
        assertEquals(listOf(ChatKind.Member, ChatKind.Gives, ChatKind.Given, ChatKind.Paid), part.lines.map { it.kind }); assertEquals("Welcome to the club", part.lines[0].said); assertEquals("@bo", part.lines[1].author); assertEquals("Sent 5 gift memberships", part.lines[1].said)
        assertEquals("received a gift membership by @bo", part.lines[2].words); assertEquals("A${'$'}1.99", part.lines[3].paid); assertEquals("https://lh3.googleusercontent.com/hi", part.lines[3].sticker); assertEquals(4278237396L.toInt(), part.lines[3].tint)
    }
    @Test fun whatIsPinnedGoesWhenItIsUnpinnedAndSoDoesEveryoneWhoWasSentAway() {
        val pin = """{"addBannerToLiveChatCommand":{"bannerRenderer":{"liveChatBannerRenderer":{"header":{"liveChatBannerHeaderRenderer":{"text":{"simpleText":"Pinned by @ann"}}},"contents":{"liveChatTextMessageRenderer":{"id":"pin","authorName":{"simpleText":"@ann"},"message":{"runs":[{"text":"Hello"}]}}}}}}}"""
        val feed = ChatFeed("t") { error("not asked") }; feed.take(chat(pin, added("liveChatTextMessageRenderer", ""","message":{"runs":[{"text":"Hi"}]}"""))); assertEquals("Hello", feed.pinned?.words); assertEquals("Pinned by @ann", feed.pinned?.said); assertEquals(1, feed.lines.size)
        feed.take(chat("""{"removeChatItemByAuthorAction":{"externalChannelId":"UCann"}}""")); assertTrue(feed.lines.isEmpty()); assertEquals("Hello", feed.pinned?.words); feed.take(chat("""{"removeBannerForLiveChatCommand":{"targetActionId":"x"}}""")); assertNull(feed.pinned)
    }
    @Test fun theNumberOfViewersMovesAndAFailureKeepsTheLastOne() = runTest {
        val asked = ArrayList<String?>(); val feed = ChatFeed("t") { error("not asked") }
        val job = launch { feed.counts { asked += it; if (asked.size == 2) Result.failure(IllegalStateException("gone")) else Result.success(Viewers("${asked.size} watching now", "N${asked.size}", 5_000)) } }
        advanceTimeBy(1_000); assertEquals("1 watching now", feed.watching); advanceTimeBy(5_000); assertEquals("1 watching now", feed.watching); assertEquals("N1", asked[1]); advanceTimeBy(60_000); assertTrue(asked.size > 2); assertTrue(feed.watching != "1 watching now"); job.cancel()
    }
}
