package com.musicglass.personal.watch

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The AI's overview, and what is asked and sent with codes Riff puts together itself. Nothing here reaches YouTube. */
@OptIn(ExperimentalCoroutinesApi::class) class WatchAskTest {
    private val long = "It is about bees, and how they find their way home. ".repeat(3).trim()

    /** Made by another program after the same description; YouTube answered the first of them on 24 December 2026. */
    @Test fun theCodesAreAsYouTubeReadsThem() {
        assertEquals("kta-ngtBEglQQXlvdWNoYXQaNGtnb2tDQUVTQzJGc1NGODNYMFJGWHkxckdoTlRkVzF0WVhKcGVtVWdkR2hsSUhacFpHVnY%3D", askToken("alH_7_DE_-k", "Summarize the video"))
        assertEquals("Q2lrcUp3b1lWVU5oWW1Oa1pXWm5hR2xxYTJ4dGJtOXdjWEp6ZEhWMkVndGhiRWhmTjE5RVJWOHRheEFCR0FRJTNE", chatParams("UCabcdefghijklmnopqrstuv", "alH_7_DE_-k"))
    }
    @Test fun anAnswerIsReadFromWhereYouTubePutsIt() {
        val root = Json.parseToJsonElement("""{"onResponseReceivedCommand":{"listMutationCommand":{"operations":{"operations":[{"insertItemSectionContent":{"contents":[{"youChatItemViewModel":{"text":{"content":"One."}}},{"youChatItemViewModel":{"text":{"content":"Two."}}}]}}]}}}}""")
        assertEquals("One.\n\nTwo.", readAnswer(root)); assertEquals("", readAnswer(Json.parseToJsonElement("{}")))
    }
    @Test fun whatEveryoneSeesIsShownWithoutAsking() = runTest {
        var asks = 0; val ask = VideoAsk("v", "", this, { "Everyone's" }) { _, _ -> asks++; Result.success(long) }
        ask.look(); ask.look(); assertEquals("Everyone's", ask.summary); assertEquals(0, asks)
        var looks = 0; VideoAsk("v", "Given", this, { looks++; "Other" }) { _, _ -> Result.success(long) }.look(); VideoAsk("v", "", this, { looks++; "Other" }, null).look(); assertEquals("Neither one with a summary nor one without an account looks further", 0, looks)
    }
    @Test fun theOverviewIsAskedForOnceAndAgainOnlyAfterTrouble() = runTest {
        val questions = ArrayList<String>(); val answers = ArrayDeque(listOf(Result.success("Something went wrong."), Result.failure(IllegalStateException("No answer")), Result.success(long)))
        val ask = VideoAsk("v", "", this, { null }) { id, q -> questions += "$id:$q"; answers.removeFirst() }
        ask.sumUp("Sum"); ask.sumUp("Sum"); advanceUntilIdle(); assertEquals(listOf("v:Sum"), questions); assertEquals("An apology is no overview", "Something went wrong.", ask.overview?.trouble); assertNull(ask.overview?.answer)
        ask.sumUp("Sum"); advanceUntilIdle(); assertEquals("No answer", ask.overview?.trouble); ask.sumUp("Sum"); advanceUntilIdle(); assertEquals(long, ask.overview?.answer); ask.sumUp("Sum"); advanceUntilIdle(); assertEquals(3, questions.size)
    }
    @Test fun questionsAreAnsweredOneAfterTheOther() = runTest {
        val first = CompletableDeferred<Result<String>>(); val ask = VideoAsk("v", "", this, { null }) { _, q -> if (q == "Who?") first.await() else Result.failure(IllegalStateException("No")) }
        ask.put(" "); assertTrue(ask.asked.isEmpty()); ask.put("Who?"); advanceUntilIdle(); assertTrue(ask.busy); ask.put("Why?"); assertEquals("Waits for the first", 1, ask.asked.size)
        first.complete(Result.success("Bo.")); advanceUntilIdle(); assertFalse(ask.busy); assertEquals("Bo.", ask.asked.single().answer); ask.put("Why?"); advanceUntilIdle(); assertEquals(listOf("Bo.", null), ask.asked.map { it.answer }); assertEquals("No", ask.asked.last().trouble)
    }
}
