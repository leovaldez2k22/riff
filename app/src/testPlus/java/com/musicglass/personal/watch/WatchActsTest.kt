package com.musicglass.personal.watch

import kotlinx.coroutines.yield
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.MutationUnconfirmed
import com.musicglass.personal.ProviderWorld
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Watch changes at YouTube, against a made-up account and made-up answers. No test has a real one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchActsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun acts(signedIn: Boolean = true, route: (ProviderWorld.Call) -> ProviderWorld.Reply): WatchActs { val w = ProviderWorld(context, signedIn).also { world = it }; w.route = route; return WatchActs(w.provider.sessionManager) }
    private val last get() = world!!.calls.last()
    private val done = """{"status":"STATUS_SUCCEEDED","actionResult":{"status":"STATUS_SUCCEEDED"},"actionResults":[{"status":"STATUS_SUCCEEDED"}]}"""

    @Test fun everyChangeGoesToYouTubeInTheAccountsName() = runBlocking {
        val acts = acts { ProviderWorld.Reply(done) }
        assertTrue(acts.rate("dQw4w9WgXcQ", Rating.Up).isSuccess); assertEquals("like/like", last.endpoint); assertEquals("dQw4w9WgXcQ", last.body["target"]["videoId"].string); assertEquals("www.youtube.com", last.host)
        val sent = last.headers.associate { it.first.lowercase() to it.second }; assertTrue(sent["authorization"]!!.startsWith("SAPISIDHASH ")); assertEquals("https://www.youtube.com", sent["origin"]); assertFalse(sent["cookie"].isNullOrBlank())
        acts.rate("dQw4w9WgXcQ", Rating.Down); assertEquals("like/dislike", last.endpoint); acts.rate("dQw4w9WgXcQ", Rating.None); assertEquals("like/removelike", last.endpoint)
        acts.subscribe("UC1", true); assertEquals("subscription/subscribe", last.endpoint); assertEquals("UC1", last.body["channelIds"].list.single().string); acts.subscribe("UC1", false); assertEquals("subscription/unsubscribe", last.endpoint)
        acts.save("WL", "dQw4w9WgXcQ", true); assertEquals("ACTION_ADD_VIDEO", last.body["actions"].list.single()["action"].string); acts.save("WL", "dQw4w9WgXcQ", false); assertEquals("dQw4w9WgXcQ", last.body["actions"].list.single()["removedVideoId"].string)
        assertTrue(acts.act("likeit").isSuccess); assertEquals("likeit", last.body["actions"].list.single().string)
    }
    @Test fun signedOutNothingIsAskedAtAll() = runBlocking { val acts = acts(signedIn = false) { error("asked") }; assertTrue(acts.rate("dQw4w9WgXcQ", Rating.Up).isFailure); assertTrue(acts.comment("p", "Hello").isFailure); assertTrue(world!!.calls.isEmpty()) }
    @Test fun aRefusalAndNoAnswerAreToldApartAndNothingIsSentTwice() = runBlocking {
        var acts = acts { ProviderWorld.Reply("""{"actionResult":{"status":"STATUS_FAILED"}}""") }; val no = acts.comment("p", "Hello"); assertTrue(no.isFailure); assertFalse(no.exceptionOrNull() is MutationUnconfirmed); assertEquals(1, world!!.calls.size); world!!.close()
        acts = acts { ProviderWorld.Reply("", failure = IOException("gone")) }; assertTrue(acts.comment("p", "Hello").exceptionOrNull() is MutationUnconfirmed); assertEquals(1, world!!.calls.size)
    }
    @Test fun aFailureSpeaksOfYouTube() { assertEquals("YouTube did not answer", Result.failure<Unit>(IOException("YouTube Music did not answer")).onWatch().exceptionOrNull()!!.message); assertEquals(1, Result.success(1).onWatch().getOrThrow()) }
    @Test fun aNewListAndTheListsThatHoldAVideo() = runBlocking {
        val acts = acts { call -> ProviderWorld.Reply(if (call.endpoint == "playlist/create") """{"playlistId":"PL9"}""" else """{"contents":[{"addToPlaylistRenderer":{"playlists":[{"playlistAddToOptionRenderer":{"playlistId":"WL","title":{"simpleText":"Watch later"},"containsSelectedVideos":"NONE","privacy":"PRIVATE"}},{"playlistAddToOptionRenderer":{"playlistId":"PL1","title":{"simpleText":"Trips"},"containsSelectedVideos":"ALL","privacy":"PUBLIC"}}]}}]}""") }
        assertEquals("PL9", acts.makeList(" Boats ", "UNLISTED", "dQw4w9WgXcQ").getOrThrow()); assertEquals("Boats", last.field("title")); assertEquals("UNLISTED", last.field("privacyStatus"))
        assertEquals(listOf(SaveList("WL", "Watch later", false), SaveList("PL1", "Trips", holds = true, public = true)), acts.lists("dQw4w9WgXcQ").getOrThrow())
    }
    @Test fun aCommentBringsWhatIsNeededToLikeAndAnswerIt() {
        val page = readComments(Json.parseToJsonElement("""{"header":{"commentSimpleboxRenderer":{"submitButton":{"buttonRenderer":{"serviceEndpoint":{"createCommentEndpoint":{"createCommentParams":"write"}}}}}},
            "items":[{"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentKey":"k","toolbarStateKey":"s","toolbarSurfaceKey":"f"}}}}],
            "frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"commentEntityPayload":{"key":"k","properties":{"commentId":"c1","content":{"content":"Hi"}},"author":{"displayName":"@a"},"toolbar":{"likeCountNotliked":"4","likeCountLiked":"5"}}}},
            {"payload":{"engagementToolbarStateEntityPayload":{"key":"s","likeState":"TOOLBAR_LIKE_STATE_LIKED"}}},
            {"payload":{"engagementToolbarSurfaceEntityPayload":{"key":"f","likeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"up"}}},"unlikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"off"}}},"replyCommand":{"innertubeCommand":{"createCommentReplyDialogEndpoint":{"dialog":{"commentReplyDialogRenderer":{"replyButton":{"buttonRenderer":{"serviceEndpoint":{"createCommentReplyEndpoint":{"createReplyParams":"answer"}}}}}}}}}}}}]}}}"""))
        assertEquals("write", page.write); val one = page.list.single(); assertTrue(one.liked); assertEquals("5", one.likesOwn); assertEquals("up", one.likeAction); assertEquals("off", one.unlikeAction); assertEquals("answer", one.replyParams)
    }
    @Test fun onesOwnCommentIsChangedAndDeleted() = runBlocking {
        val one = readComments(Json.parseToJsonElement(OWN_COMMENT)).list.single(); assertTrue(one.own); assertEquals("change", one.editParams); assertEquals("gone", one.deleteAction); assertFalse(one.answer)
        val acts = acts { ProviderWorld.Reply(done) }; assertTrue(acts.reword(one, "Hello").isSuccess); assertEquals("comment/update_comment", last.endpoint); assertEquals("change", last.field("updateCommentParams")); assertEquals("Hello", last.field("commentText"))
        assertTrue(acts.reword(one.copy(answer = true), "Hey").isSuccess); assertEquals("comment/update_comment_reply", last.endpoint); assertEquals("change", last.field("updateReplyParams")); assertEquals("Hey", last.field("replyText")); assertTrue(acts.reword(one.copy(editParams = null), "x").isFailure); assertEquals(2, world!!.calls.size)
    }
    @Test fun longCountsAreShortened() { assertEquals("24M views", shortViews("24,244,160 views")); assertEquals("1.3M views", shortViews("1.3M views")); assertEquals("812 views", shortViews("812 views")); assertEquals("", shortViews("")) }
    @Test fun slowModeInTheChatIsSaid() = runBlocking {
        val acts = acts { ProviderWorld.Reply("""{"actions":[{"liveChatTextActionsErrorMessageRenderer":{"errorMessage":{"simpleText":"Wait 30 seconds"}}}]}""") }; assertTrue(acts.say("p", "Hi").isFailure); assertEquals("Hi", last.body["richMessage"]["textSegments"].list.single()["text"].string)
    }
    @Test fun historyIsToldOnlyToYouTube() = runBlocking {
        fun player(host: String) = """{"playbackTracking":{"videostatsPlaybackUrl":{"baseUrl":"https://$host/api/stats/playback?docid=a"},"videostatsWatchtimeUrl":{"baseUrl":"https://$host/api/stats/watchtime?docid=a"}}}"""
        var acts = acts { call -> ProviderWorld.Reply(if (call.endpoint == "player") player("s.youtube.com") else "") }; val ticket = acts.ticket("dQw4w9WgXcQ", 20_801).getOrThrow(); assertTrue(acts.begun(ticket, 10_000).isSuccess); assertEquals("www.youtube.com", last.host); assertEquals(ticket.mark, last.query["cpn"])
        assertTrue(acts.went(ticket, SeenPart(30_000, 90_000), 200_000, last = false).isSuccess); assertEquals("30.000", last.query["st"]); assertEquals("90.000", last.query["et"]); assertNull(last.query["final"]); assertTrue(last.endpoint.endsWith("watchtime")); world!!.close()
        acts = acts { ProviderWorld.Reply(player("youtube.com.example.org")) }; assertTrue(acts.ticket("dQw4w9WgXcQ", 20_801).isFailure); assertEquals(1, world!!.calls.size)
    }
    @Test fun whatYouTubeRefusesIsTakenBackOnTheScreen() { fun wait(what: () -> Boolean) { val end = System.nanoTime() + 5_000_000_000; while (!what() && System.nanoTime() < end) Thread.sleep(10); assertTrue(what()) }
        var answer = done; val said = java.util.concurrent.CopyOnWriteArrayList<String>(); val acts = acts { ProviderWorld.Reply(answer, if (answer == done) 200 else 500) }; val mine = WatchMine(acts, CoroutineScope(Dispatchers.Unconfined)) { said += it }
        val details = WatchDetails(WatchVideo("dQw4w9WgXcQ", "A"), null); mine.rate(details, Rating.Up); assertEquals(Rating.Up, mine.rating(details)); wait { world!!.calls.size == 1 }; Thread.sleep(200); answer = "no"; mine.rate(details, Rating.Down); wait { mine.rating(details) == Rating.Up }; wait { said.size == 1 }
        val channel = WatchChannel("UC1", "One", subscribed = true); mine.follow(channel, false); wait { mine.follows["UC1"] == true }; mine.save("WL", "a", true); wait { mine.saved["WL|a"] == false }
        val comment = WatchComment("c", "a", null, null, "Hi"); mine.like(comment); assertNull("Nothing to send for someone signed out", mine.liked["c"])
    }
    @Test fun theCardSaysHowToRefuseIt() {
        val page = readPage(Json.parseToJsonElement("""{"contents":[{"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"simpleText":"A"},"menu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"icon":{"iconType":"PLAYLIST_ADD"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"wrong"}}}},{"menuServiceItemRenderer":{"icon":{"iconType":"NOT_INTERESTED"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"no"}}}}]}}}},
            {"lockupViewModel":{"contentId":"aaaaaaaaaaa","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"B"},"menuButton":{"x":{"listItemViewModel":{"title":{"content":"Not interested"},"leadingImage":{"sources":[{"clientResource":{"imageName":"NOT_INTERESTED"}}]},"rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"feedbackEndpoint":{"feedbackToken":"no2"}}}}}}}}}}}}]}"""))
        assertEquals(listOf("no", "no2"), page.videos.map { it.refuse })
    }
    @Test fun thePhonesOwnListsHoldVideosAndGoAway() { val store = WatchStore(context, null); val a = WatchVideo("aaaaaaaaaaa", "A", "One", "UC1", seconds = 61); val b = WatchVideo("bbbbbbbbbbb", "B")
        store.save("me", LATER, a, true, 1); store.makeList("me", "phone:1", " Boats ", 2); store.save("me", "phone:1", a, true, 3); store.save("me", "phone:1", b, true, 4)
        assertEquals(listOf(b, a), store.inList("me", "phone:1")); assertEquals(listOf(a), store.inList("me", LATER)); assertEquals(emptyList<WatchVideo>(), store.inList("other", LATER))
        assertEquals(listOf(SaveList(LATER, "", false), SaveList("phone:1", "Boats", true)), store.savedIn("me", "bbbbbbbbbbb")); assertEquals("2 videos", store.lists("me").single().count)
        store.save("me", "phone:1", b, false, 5); store.dropList("me", "phone:1"); assertTrue(store.lists("me").isEmpty()); assertTrue(store.inList("me", "phone:1").isEmpty()); assertEquals(1, store.inList("me", LATER).size); store.close() }
    private fun poll(quiz: Boolean = false) = WatchPost("p1", "A maker", null, null, "Which?", poll = WatchPoll(listOf("a", "b").map { WatchChoice(it, null, false, "take-$it", "leave-$it", null, null, if (quiz) it == "a" else null, "") }, "9 votes", quiz, false))
    private fun WatchActs.votesOf(work: CoroutineScope, notes: MutableList<String> = ArrayList()) = WatchMine(this, work) { notes += it }
    @Test fun aVoteIsGivenMovedAndTakenBack() = runBlocking {
        val acts = acts { ProviderWorld.Reply(done) }; val post = poll(); lateinit var mine: WatchMine
        kotlinx.coroutines.coroutineScope { mine = acts.votesOf(this); mine.vote(post, 0); assertEquals("Shown at once", 0, mine.poll(post)!!.chosen) }; assertEquals("take-a", last.body["actions"].list.single().string)
        kotlinx.coroutines.coroutineScope { val again = acts.votesOf(this).also { it.votes += mine.votes }; again.vote(post, 1); assertEquals(1, again.poll(post)!!.chosen); again.vote(post, 1); assertEquals(-1, again.poll(post)!!.chosen) }
        assertEquals(listOf("take-a", "take-b", "leave-b"), world!!.calls.map { it.body["actions"].list.single().string }); assertTrue(world!!.calls.all { it.endpoint == "comment/perform_comment_action" })
    }
    @Test fun aVoteThatFailsIsTakenBackAndSaid() = runBlocking {
        val notes = ArrayList<String>(); val acts = acts { ProviderWorld.Reply("""{"actionResults":[{"status":"STATUS_FAILED"}]}""") }; lateinit var mine: WatchMine
        kotlinx.coroutines.coroutineScope { mine = acts.votesOf(this, notes); mine.vote(poll(), 1) }; assertEquals(-1, mine.poll(poll())!!.chosen); assertEquals(1, notes.size)
    }
    private fun likeable(id: String = "p1") = readPage(Json.parseToJsonElement(post(id))).items.single() as WatchPost
    private fun post(id: String, on: Boolean = false) = """{"backstagePostRenderer":{"postId":"$id","voteCount":{"simpleText":"41"},"actionButtons":{"commentActionButtonsRenderer":{"likeButton":{"toggleButtonRenderer":{"isToggled":$on,
        "defaultServiceEndpoint":{"performCommentActionEndpoint":{"action":"up"}},"toggledServiceEndpoint":{"performCommentActionEndpoint":{"action":"down"}}}},"replyButton":{"buttonRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"FEpost_detail","params":"PAGE"}}}}}}}}"""
    @Test fun aPostIsLikedAndTheLikeTakenBack() = runBlocking {
        val acts = acts { ProviderWorld.Reply(done) }; val post = likeable(); assertFalse(post.liked)
        kotlinx.coroutines.coroutineScope { val mine = acts.votesOf(this); mine.like(post); assertTrue("Shown at once", mine.likes(post)); mine.like(post); assertFalse(mine.likes(post)) }
        assertEquals(listOf("up", "down"), world!!.calls.map { it.body["actions"].list.single().string }); assertTrue((readPage(Json.parseToJsonElement(post("p2", on = true))).items.single() as WatchPost).liked)
    }
    @Test fun aPostThatCameWithoutItsLikeAsksItsOwnPage() = runBlocking {
        val acts = acts { call -> ProviderWorld.Reply(if (call.endpoint == "browse") post("p1") else done) }; val bare = likeable().copy(likeAction = null, unlikeAction = null)
        kotlinx.coroutines.coroutineScope { val mine = acts.votesOf(this); mine.like(bare) }; assertEquals(listOf("browse", "comment/perform_comment_action"), world!!.calls.map { it.endpoint }); assertEquals("PAGE", world!!.calls.first().field("params")); assertEquals("up", last.body["actions"].list.single().string)
        val notes = ArrayList<String>(); kotlinx.coroutines.coroutineScope { val mine = acts.votesOf(this, notes); val none = bare.copy(id = "p3", talkToken = null); mine.like(none); yield(); assertFalse(mine.likes(none)) }; assertEquals(1, notes.size)
    }
    @Test fun aQuizIsAnsweredOnce() = runBlocking {
        val acts = acts { ProviderWorld.Reply(done) }; kotlinx.coroutines.coroutineScope { val mine = acts.votesOf(this); mine.vote(poll(quiz = true), 1); mine.vote(poll(quiz = true), 0); assertEquals(1, mine.poll(poll(quiz = true))!!.chosen) }; assertEquals(1, world!!.calls.size)
    }
    @Test fun aSearchIsForgottenOnlyAtYouTube() = runBlocking {
        val acts = acts { ProviderWorld.Reply("") }; assertTrue(acts.forgetSearch("/complete/deleteitems?delq=sails").isSuccess); assertEquals("www.youtube.com", last.host); assertEquals("sails", last.query["delq"])
        assertTrue(acts.forgetSearch("https://youtube.com.example.org/complete/deleteitems?delq=sails").isFailure); assertTrue(acts.forgetSearch("http://www.youtube.com/x").isFailure); assertEquals(1, world!!.calls.size)
    }
}
/** A comment of the account itself, as YouTube is known to send it. Made up: nothing of a real account. */
internal const val OWN_COMMENT = """{"items":[{"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentKey":"k","toolbarStateKey":"s","toolbarSurfaceKey":"f"}}}}],
            "frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"commentEntityPayload":{"key":"k","properties":{"commentId":"c1","replyLevel":0,"content":{"content":"Hi"}},"author":{"displayName":"@me","isCurrentUser":true},"toolbar":{"likeCountNotliked":"4","likeCountLiked":"5"}}}},
            {"payload":{"engagementToolbarStateEntityPayload":{"key":"s","likeState":"TOOLBAR_LIKE_STATE_INDIFFERENT"}}},
            {"payload":{"engagementToolbarSurfaceEntityPayload":{"key":"f","menuCommand":{"innertubeCommand":{"menuEndpoint":{"menu":{"menuRenderer":{"items":[
                {"menuNavigationItemRenderer":{"icon":{"iconType":"EDIT"},"navigationEndpoint":{"updateCommentDialogEndpoint":{"dialog":{"commentDialogRenderer":{"submitButton":{"buttonRenderer":{"serviceEndpoint":{"updateCommentEndpoint":{"updateCommentParams":"change"}}}}}}}}}},
                {"menuNavigationItemRenderer":{"icon":{"iconType":"DELETE"},"navigationEndpoint":{"confirmDialogEndpoint":{"content":{"confirmDialogRenderer":{"confirmButton":{"buttonRenderer":{"serviceEndpoint":{"performCommentActionEndpoint":{"action":"gone"}}}}}}}}}}]}}}}}}}}]}}}"""
