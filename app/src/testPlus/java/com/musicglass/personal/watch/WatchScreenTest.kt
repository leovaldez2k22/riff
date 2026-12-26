package com.musicglass.personal.watch

import androidx.compose.ui.test.onNodeWithText
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.LocalAudioTrack
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.PlaybackUiState
import com.musicglass.personal.ProviderStream
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.ScriptedResolver
import com.musicglass.personal.fixtureStream
import com.musicglass.personal.screenGain
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.compose.ui.test.assertTextContains

/** Watch on a phone's screen, with recorded answers in place of YouTube and a player that only takes notes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    private val store by lazy { WatchStore(context, null) }
    private val player = NotedPlayer(); private var crossed = 0
    /** Stands in for the two outside services: no parts, and 1,234 dislikes. */
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
        .body((if (chain.request().url.encodedPath == "/votes") """{"dislikes":1234}""" else "[]").toResponseBody()).build() }.build())
    @After fun close() { world?.close(); store.close() }

    private fun fixture(name: String) = javaClass.getResource("/watch/$name.json")!!.readText()
    private fun show(topics: Boolean = true, signedIn: Boolean = false) {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().apply { if (topics) putStringSet("topics", setOf("Science", "Nature", "Space")) }.commit()
        val w = ProviderWorld(context, signedIn).also { world = it }
        w.route = { call -> when {
            call.endpoint == "search" -> ProviderWorld.Reply(fixture("search"))
            call.endpoint == "next" -> ProviderWorld.Reply(fixture(if (call.continuation == null) "next" else "comments"))
            call.endpoint == "browse" && call.field("browseId") == "FEplaylist_aggregation" -> ProviderWorld.Reply(fixture("playlists"))
            call.endpoint == "browse" && call.field("params") != null -> ProviderWorld.Reply(fixture("channel_videos"))
            call.endpoint == "browse" -> ProviderWorld.Reply(fixture("channel"))
            call.endpoint.startsWith("reel") -> ProviderWorld.Reply(fixture("reel"))
            "suggestqueries" in call.host -> ProviderWorld.Reply("""x(["s",[["sailing storm",0]]])""")
            else -> ProviderWorld.Reply("{}", 404) } }
        repeat(4) { (w.runtime.resolver as ScriptedResolver).enqueue().complete(Result.success(fixtureStream())) }
        compose.setContent { WatchScreen(w.provider, player, AccessibilitySettings(context), store, outside) { crossed++ } }
    }
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    /** A tag as it is, or with ":*" any that begins so. */
    private fun some(tag: String) = if (!tag.endsWith(":*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    private fun count(tag: String) = compose.onAllNodes(some(tag)).fetchSemanticsNodes().size
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }

    @Test fun someoneNewPicksThreeTopicsAndThenHasAHome() {
        show(topics = false); waitFor("watch_pick_done"); compose.onNodeWithTag("watch_pick_done").assertIsNotEnabled()
        listOf("Science", "Nature").forEach { compose.onNodeWithTag("watch_pick:$it").performClick() }; compose.onNodeWithTag("watch_pick_done").assertIsNotEnabled()
        compose.onNodeWithTag("watch_pick:Space").performClick(); compose.onNodeWithTag("watch_pick_done").assertIsEnabled().performClick()
        waitFor("watch_card:*"); assertEquals(0, count("watch_pick_done")); assertEquals(3, chosenTopics(context).size)
    }

    @Test fun aVideoOpensItsPageShrinksToTheBarAndCloses() {
        show(); waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick()
        waitFor("watch_video"); waitFor("watch_about"); compose.onNodeWithTag("watch_video").assertIsDisplayed(); assertTrue("What played is silent while the video is looked up", player.pauses > 0)
        compose.waitUntil(5_000) { player.played != null }; assertTrue("Listen's queue and history leave it alone", player.played!!.watch)
        waitFor("watch_follow"); compose.onNodeWithTag("watch_follow").performClick(); compose.waitUntil(5_000) { store.followed(world!!.provider.storageScopeKey()).size == 1 }
        waitFor("watch_comments"); compose.onNodeWithTag("watch_comments").performScrollTo().performClick(); waitFor("watch_talk"); back()
        compose.waitUntil(5_000) { count("watch_talk") == 0 }; compose.onNodeWithTag("watch_picture").performClick(); waitFor("watch_shrink"); compose.onNodeWithTag("watch_shrink").performClick()
        compose.waitUntil(5_000) { count("watch_video") == 0 }; compose.onNodeWithTag("watch_mini").assertIsDisplayed(); compose.onNodeWithTag("watch_mini_close").performClick()
        compose.waitUntil(5_000) { count("watch_mini") == 0 }; compose.runOnIdle { assertEquals("", player.state.mediaId) }
    }

    @Test fun theDescriptionComesUpAsASheetAndIsPulledDownByItsHeading() {
        show(); waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); waitFor("watch_comments")
        compose.onNodeWithTag("watch_about").performClick(); waitFor("watch_description_text"); compose.onNodeWithTag("watch_picture").assertIsDisplayed()
        compose.waitForIdle(); compose.onNodeWithTag("watch_description").performTouchInput { swipeDown(startY = 20f, endY = height * .8f) }; compose.waitUntil(5_000) { count("watch_description") == 0 }
        compose.onNodeWithTag("watch_about").performClick(); waitFor("watch_description"); back(); compose.waitUntil(5_000) { count("watch_description") == 0 }; compose.onNodeWithTag("watch_video").assertIsDisplayed()
    }

    @Test fun aTapPutsTheControlsOfAStoppedVideoAwayAndBringsThemBack() {
        show(); waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); waitFor("watch_picture"); compose.waitUntil(5_000) { player.played != null }
        compose.runOnIdle { player.state = player.state.copy(wantsPlayback = false) }; waitFor("watch_shrink"); compose.waitForIdle()
        compose.onNodeWithTag("watch_picture").performTouchInput { click(Offset(width * .5f, height * .15f)) }; compose.waitUntil(5_000) { count("watch_shrink") == 0 }
        compose.onNodeWithTag("watch_picture").performTouchInput { click(Offset(width * .5f, height * .15f)) }; waitFor("watch_shrink")
    }

    @Test fun aShortOpensAmongShortsAndBackLeadsToWhereItWas() {
        show(); waitFor("watch_tab:Search"); compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field"); compose.onNodeWithTag("watch_field").performTextInput("sailing storm"); compose.onNodeWithTag("watch_field").performImeAction()
        compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag("watch_search").performScrollToNode(SemanticsMatcher("a Short") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("watch_short:") == true }) }.isSuccess }
        compose.onAllNodes(some("watch_short:*")).onFirst().performClick(); waitFor("watch_short_page:*"); assertEquals("Not as a video on its own page", 0, count("watch_video")); compose.onNodeWithTag("watch_back").assertIsDisplayed()
        back(); compose.waitUntil(5_000) { count("watch_shorts") == 0 }; waitFor("watch_field")
    }

    @Test fun aClearedSearchLeavesNothingOfTheOldOne() {
        show(); waitFor("watch_tab:Search"); compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field"); compose.onNodeWithTag("watch_field").performTextInput("sailing storm"); compose.onNodeWithTag("watch_field").performImeAction()
        waitFor("watch_filter:*"); compose.onNodeWithTag("watch_field_clear").performClick(); waitFor("watch_recent"); assertEquals(0, count("watch_filter:*"))
        compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you"); compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_recent"); assertEquals("The old results do not come back", 0, count("watch_filter:*"))
    }

    @Test fun theThreeDotsUnfoldAFloatingMenu() {
        show(); waitFor("watch_dots:*"); compose.onAllNodes(some("watch_dots:*")).onFirst().performClick(); waitFor("player_action_menu"); compose.onNodeWithTag("watch_menu_share").assertIsDisplayed()
        compose.onNodeWithTag("watch_menu_hide").performClick(); compose.waitUntil(5_000) { count("player_action_menu") == 0 }
    }

    @Test fun everyTabOpensAndSearchFinds() {
        show(); waitFor("watch_card:*")
        compose.onNodeWithTag("watch_tab:Subs").performClick(); waitFor("watch_subs_title")
        compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you_title"); compose.onNodeWithTag("watch_open_history").performClick(); waitFor("watch_history"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you")
        compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field"); compose.onNodeWithTag("watch_field").performTextInput("sailing storm"); compose.onNodeWithTag("watch_field").performImeAction()
        waitFor("watch_filter:Videos"); compose.waitUntil(20_000) { count("watch_card:*") + count("watch_channel:*") > 0 }; assertEquals(listOf("sailing storm"), recentWords(context, settledWords(context, world!!.provider.storageScopeKey(), world!!.provider.sessionManager)))
        compose.onNodeWithTag("watch_tab:Shorts").performClick(); waitFor("watch_short_page:ToPuVvVi6Sg")
    }

    @Test fun aShortBeginsAgainWhenItEnds() {
        // The model waits on the phone's own clock, which stands still here unless it is moved; and changes are told only to the first test of a process unless they are sent.
        fun until(what: () -> Boolean) = compose.waitUntil(20_000) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); what() }
        // With the screen off the next Short plays instead; another test may have left it so.
        com.musicglass.personal.PlaybackModes.seen = true
        show(); waitFor("watch_tab:Shorts"); compose.onNodeWithTag("watch_tab:Shorts").performClick(); waitFor("watch_short_page:ToPuVvVi6Sg"); until { player.state.mediaId == "yt:ToPuVvVi6Sg" && player.state.repeat != 0 }
        compose.runOnIdle { player.state = player.state.copy(repeat = 0) }; until { player.state.repeat != 0 }
        compose.runOnIdle { player.sought = -1; player.resumes = 0; player.state = player.state.copy(playback = player.state.playback.copy(status = com.musicglass.personal.PlaybackStatus.Ended)) }
        until { player.resumes > 0 }; assertEquals(0L, player.sought)
    }
    @Test fun whoIsSignedInIsNeverToldOtherwise() {
        show(signedIn = true); waitFor("watch_tab:You"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you_name")
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(context.getString(com.musicglass.personal.R.string.watch_signed_out))).fetchSemanticsNodes().size)
    }
    @Test fun allPlaylistsStandOnTheFieldAndTheMiddleOneOpens() {
        show(signedIn = true); waitFor("watch_tab:You"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you")
        compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag("watch_you").performScrollToNode(hasTestTag("watch_you_playlists:all")) }.isSuccess }; compose.onNodeWithTag("watch_you_playlists:all").performClick()
        waitFor("drift_field"); compose.onNodeWithTag("watch_wall_name").assertIsDisplayed(); compose.onNodeWithTag("watch_wall_open").performClick(); waitFor("watch_playlist_page")
    }

    @Test fun inFullScreenAFingerSetsBrightnessLoudnessAndPlace() {
        show(); waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); waitFor("watch_picture"); compose.waitUntil(5_000) { player.played != null }
        compose.runOnIdle { player.state = player.state.copy(durationMs = 600_000) }; waitFor("watch_dislikes")
        compose.onNodeWithTag("watch_picture").performTouchInput { swipeUp() }; waitFor("fs_gesture_surface"); val picture = compose.onNodeWithTag("fs_gesture_surface")
        fun slide(x: Float, from: Float, to: Float, shows: String) { picture.performTouchInput { down(Offset(width * x, height * from)); repeat(10) { moveTo(Offset(width * x, height * (from + (to - from) * (it + 1) / 10))) } }; waitFor(shows); picture.performTouchInput { up() } }
        slide(.1f, .38f, .18f, "watch_brightness"); compose.runOnIdle { assertTrue(context.getSharedPreferences("watch", Context.MODE_PRIVATE).getFloat("brightness", -1f) > 0f) }
        slide(.1f, .2f, .95f, "watch_brightness"); compose.runOnIdle { assertEquals("Past the bottom it is the phone's own", -1f, context.getSharedPreferences("watch", Context.MODE_PRIVATE).getFloat("brightness", 0f)) }
        val sound = context.getSystemService(android.media.AudioManager::class.java); sound.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 7, 0)
        slide(.9f, .75f, .02f, "watch_volume"); compose.runOnIdle { assertEquals("The first slide stops at 100 %", 1f, screenGain.value); assertEquals(sound.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC), sound.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)) }; waitFor("watch_louder")
        slide(.9f, .75f, .02f, "watch_volume"); compose.runOnIdle { assertEquals(2f, screenGain.value) }
        picture.performTouchInput { down(Offset(width * .4f, height * .3f)); repeat(10) { moveBy(Offset(width * .02f, 0f)) } }; waitFor("watch_place"); picture.performTouchInput { up() }; compose.runOnIdle { assertEquals(36_000f, player.sought.toFloat(), 1_500f) }
        slide(.5f, .7f, .3f, "watch"); waitFor("watch_more_videos"); compose.onNodeWithTag("watch_more_close").performClick(); compose.waitUntil(5_000) { count("watch_more_videos") == 0 }
        slide(.5f, .2f, .8f, "watch"); compose.waitUntil(5_000) { count("fs_player") == 0 }
        compose.onNodeWithTag("watch_picture").performTouchInput { swipeDown() }; waitFor("watch_mini"); compose.onNodeWithTag("watch_mini_close").performClick(); compose.runOnIdle { assertEquals("A closed video takes its loudness with it", 1f, screenGain.value) }
    }

    @Test fun aClearedFieldWithWordsKeptTwiceDoesNotCrash() {
        show(); context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putString("searches", "Boats\nboats\n\nboats ").commit(); waitFor("watch_tab:Search"); compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field")
        compose.onNodeWithTag("watch_field").performTextInput("bo"); waitFor("watch_field_clear"); compose.onNodeWithTag("watch_field_clear").performClick(); waitFor("watch_recent"); assertEquals(listOf("Boats"), recentWords(context, settledWords(context, world!!.provider.storageScopeKey(), world!!.provider.sessionManager)))
    }
    @Test fun theYouPageHoldsTheLibraryAsYouTubeDoes() {
        show(signedIn = true); waitFor("watch_tab:You"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you_title"); val list = compose.onNodeWithTag("watch_you")
        compose.waitUntil(20_000) { runCatching { list.performScrollToNode(hasTestTag("watch_playlist:PLmade00")) }.isSuccess }; act("watch_list_dots:PLmade00"); waitFor("watch_list_next"); act("watch_list_last"); compose.waitUntil(5_000) { count("watch_list_next") == 0 }
        list.performScrollToNode(hasTestTag("watch_you_chips")); act("watch_you_only:kept"); compose.waitUntil(5_000) { count("watch_open_liked") == 0 }; act("watch_you_only:kept"); waitFor("watch_open_liked")
        act("watch_you_order"); waitFor("watch_you_order:Down"); act("watch_you_order:Down"); compose.waitUntil(5_000) { count("watch_you_order:Down") == 0 }
        act("watch_you_title"); waitFor("watch_you_switch")
    }
    @Test fun proposalsStandBelowTheListUnderAHeadingAndPlayByThemselves() {
        fun row(id: String, place: String = "") = """{"playlistVideoRenderer":{"videoId":"${id.repeat(11)}","title":{"runs":[{"text":"Row $id"}]},"lengthText":{"simpleText":"4:05"}$place}}"""
        fun own(id: String) = row(id, ""","setVideoId":"set-$id"""")
        show(signedIn = true); val w = world!!; val before = w.route; w.route = { call -> when {
            call.continuation == "aside" -> ProviderWorld.Reply("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[{"itemSectionRenderer":{"contents":[${row("b")},${row("c")}]}}]}}]}""")
            call.field("browseId")?.startsWith("VL") == true -> ProviderWorld.Reply("""{"metadata":{"playlistMetadataRenderer":{"title":"Boats"}},"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[{"playlistVideoListRenderer":{"contents":[${own("a")},${own("b")}]}}]}},{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"aside"}}}}]}}}""")
            else -> before(call) } }
        waitFor("watch_tab:You"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you"); compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag("watch_you").performScrollToNode(hasTestTag("watch_playlist:PLmade00")) }.isSuccess }
        act("watch_playlist:PLmade00"); waitFor("watch_playlist_page"); val page = compose.onNodeWithTag("watch_playlist_page")
        compose.waitUntil(20_000) { runCatching { page.performScrollToNode(hasTestTag("watch_proposed")) }.isSuccess }; compose.waitUntil(5_000) { runCatching { page.performScrollToNode(hasTestTag("watch_row:${"c".repeat(11)}")) }.isSuccess }
        fun top(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().single().positionInRoot.y
        val heading = top("watch_proposed")
        assertTrue("What is in the list stands above, once", top("watch_row:${"b".repeat(11)}") < heading); assertTrue(top("watch_row:${"c".repeat(11)}") > heading)
    }
    @Test fun withoutAnAccountTheButtonSignsInAtOnce() { show(); waitFor("watch_tab:You"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you_title")
        compose.onNodeWithTag("watch_you_title").assertTextContains(context.getString(com.musicglass.personal.R.string.watch_you_sign_in)); act("watch_you_title"); compose.waitForIdle(); assertEquals(0, count("watch_you_switch")) }
    @Test fun neitherSettingsPageLeadsToTheOtherSide() {
        show(); waitFor("watch_card:*"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you"); compose.onNodeWithTag("watch_open_settings").performClick(); waitFor("watch_settings"); assertEquals(0, count("settings_side*") + count("settings_side:*"))
    }

    private fun act(tag: String) = compose.onAllNodes(some(tag)).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    private fun openFirst() { waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); compose.waitUntil(5_000) { player.played != null } }
    @Test fun theAnswersToACommentOpenUnderItAndFold() {
        show(); openFirst(); waitFor("watch_comments"); compose.onNodeWithTag("watch_comments").performScrollTo().performClick(); waitFor("watch_replies:*"); assertEquals(0, count("watch_fold:*"))
        val before = world!!.route; world!!.route = { call -> if (call.endpoint == "next" && call.continuation != null) ProviderWorld.Reply(fixture(if (call.continuation == "tree-more1") "replies_more" else "replies_tree")) else before(call) }
        act("watch_replies:*"); val list = compose.onNodeWithTag("watch_talk_list"); compose.waitUntil(20_000) { runCatching { list.performScrollToNode(some("watch_fold:tree4")) }.isSuccess }; act("watch_fold:tree4"); waitFor("watch_folded:*"); act("watch_folded:*"); compose.waitUntil(5_000) { count("watch_folded:*") == 0 }
        list.performScrollToNode(some("watch_more_under:tree5")); act("watch_more_under:tree5"); compose.waitUntil(20_000) { runCatching { list.performScrollToNode(some("watch_comment:more7")) }.isSuccess }; assertEquals("All of them are there now", 0, count("watch_more_under:*"))
        list.performScrollToNode(some("watch_hide_replies:*")); act("watch_hide_replies:*"); compose.waitUntil(5_000) { count("watch_fold:*") == 0 }; assertEquals(1, count("watch_talk"))
    }
    @Test fun onesOwnCommentIsRewordedAndDeletedAfterAQuestion() {
        show(signedIn = true); val w = world!!; val before = w.route; val done = """{"actionResult":{"status":"STATUS_SUCCEEDED"},"actionResults":[{"status":"STATUS_SUCCEEDED"}]}"""
        w.route = { call -> when { call.endpoint == "next" && call.continuation != null -> ProviderWorld.Reply(OWN_COMMENT); call.endpoint.startsWith("comment/") -> ProviderWorld.Reply(done); else -> before(call) } }
        openFirst(); waitFor("watch_comments"); compose.onNodeWithTag("watch_comments").performScrollTo().performClick(); waitFor("watch_comment:c1")
        fun hold(row: String) { compose.onNodeWithTag("watch_comment:c1").performSemanticsAction(SemanticsActions.OnLongClick); waitFor(row); act(row) }
        hold("watch_written_edit"); waitFor("watch_write_nobody"); compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("watch_write_field") and androidx.compose.ui.test.hasText("Hi")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("watch_write_field").performTextInput(" there"); act("watch_write_send"); compose.waitUntil(5_000) { w.calls.any { it.endpoint == "comment/update_comment" && it.field("commentText") == "Hi there" } }
        compose.waitUntil(5_000) { count("watch_write_nobody") == 0 && compose.onAllNodes(androidx.compose.ui.test.hasText("Hi there")).fetchSemanticsNodes().isNotEmpty() }
        hold("watch_written_delete"); waitFor("watch_delete_comment"); assertTrue("Asked first", w.calls.none { it.endpoint == "comment/perform_comment_action" }); act("watch_delete_comment")
        compose.waitUntil(5_000) { count("watch_comment:c1") == 0 && w.calls.any { it.endpoint == "comment/perform_comment_action" } }
    }
    @Test fun twoTapsLikeACommentAndNeverTakeTheLikeBack() {
        show(signedIn = true); val w = world!!; val before = w.route; val likeable = OWN_COMMENT.replace("\"key\":\"f\",", "\"key\":\"f\",\"likeCommand\":{\"performCommentActionEndpoint\":{\"action\":\"up\"}},")
        w.route = { call -> when { call.endpoint == "next" && call.continuation != null -> ProviderWorld.Reply(likeable); call.endpoint.startsWith("comment/") -> ProviderWorld.Reply("""{"actionResults":[{"status":"STATUS_SUCCEEDED"}]}"""); else -> before(call) } }
        openFirst(); waitFor("watch_comments"); compose.onNodeWithTag("watch_comments").performScrollTo().performClick(); waitFor("watch_comment:c1"); compose.waitForIdle()
        fun likes() = w.calls.count { it.endpoint == "comment/perform_comment_action" }
        fun twice() { compose.onNodeWithTag("watch_comment:c1").performTouchInput { repeat(2) { click(Offset(width * .5f, 20f)); advanceEventTime(100) } }; compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }
        twice(); compose.waitUntil(5_000) { likes() == 1 }; twice(); assertEquals(1, likes())
    }
    @Test fun aVideoPutInTheQueueComesNext() {
        show(); openFirst(); waitFor("watch_about"); back(); waitFor("watch_mini"); val first = player.state.mediaId
        val second = compose.onAllNodes(some("watch_card:*")).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag].replace("watch_card:", "watch_dots:") }.first { it != "watch_dots:" + first.removePrefix("yt:") }
        act(second); waitFor("watch_menu_queue"); act("watch_menu_queue"); compose.onNodeWithTag("watch_mini").performClick(); waitFor("watch_line_card"); act("watch_line_card"); waitFor("watch_unqueue:*")
        act("watch_unqueue:*"); compose.waitUntil(5_000) { count("watch_line_card") == 0 }; assertEquals("What plays goes on", first, player.state.mediaId)
    }
    @Test fun aVideoWaitsWhileShortsAreLookedAt() {
        show(); openFirst(); waitFor("watch_about"); val first = player.state.mediaId; back(); waitFor("watch_mini"); compose.onNodeWithTag("watch_tab:Shorts").performClick()
        compose.waitUntil(20_000) { player.state.mediaId != first && player.state.mediaId.isNotEmpty() }; compose.waitUntil(5_000) { count("watch_mini") == 0 }
        compose.onNodeWithTag("watch_tab:Home").performClick(); waitFor("watch_mini"); compose.runOnIdle { assertEquals("", player.state.mediaId) }
        act("watch_mini_play"); compose.waitUntil(20_000) { player.state.mediaId == first }; assertEquals("It goes on in the bar", 0, count("watch_video"))
    }
    @Test fun onlyWhatTheVideoHasIsOfferedAsItsQuality() {
        show(); val w = world!!; val before = w.route; w.route = { call -> if (call.endpoint == "player") ProviderWorld.Reply("""{"streamingData":{"adaptiveFormats":[{"qualityLabel":"1080p60"},{"qualityLabel":"720p60"},{"qualityLabel":"360p"}]}}""") else before(call) }
        openFirst(); compose.onNodeWithTag("watch_picture").performTouchInput { click(Offset(width * .5f, height * .15f)) }; waitFor("watch_quality_pane"); act("watch_quality_pane"); waitFor("watch_quality:*")
        compose.waitUntil(5_000) { count("watch_quality:*") == 4 }; assertEquals(1, compose.onAllNodes(androidx.compose.ui.test.hasText("1080p60", substring = true)).fetchSemanticsNodes().size); assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText("2160p", substring = true)).fetchSemanticsNodes().size)
    }
    @Test fun theListeningControlsLieUnderThePicture() {
        show(); openFirst(); waitFor("watch_listening_open"); compose.onNodeWithTag("watch_listening_open").performScrollTo().performClick(); waitFor("watch_listening_play"); compose.onNodeWithTag("watch_picture").assertIsDisplayed()
        val was = player.state.wantsPlayback; act("watch_listening_play"); compose.runOnIdle { assertTrue(player.state.wantsPlayback != was) }; back(); compose.waitUntil(5_000) { count("watch_listening_play") == 0 }; assertEquals(1, count("watch_video"))
    }
    @Test fun theNextVideoIsToldBeforeItBeginsAndCanBeCalledOff() {
        show(); WatchChoices(context).set(WatchSwitch.Autoplay, true); waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); compose.waitUntil(5_000) { player.played != null }; waitFor("watch_dislikes"); val first = player.state.mediaId
        val seen = com.musicglass.personal.PlaybackModes.seen; com.musicglass.personal.PlaybackModes.seen = true
        try { compose.runOnIdle { player.state = player.state.copy(playback = player.state.playback.copy(status = com.musicglass.personal.PlaybackStatus.Ended)) }; waitFor("watch_coming")
            compose.onNodeWithTag("watch_coming_off").performClick(); compose.waitUntil(5_000) { count("watch_coming") == 0 }; compose.runOnIdle { assertEquals(first, player.state.mediaId) }
        } finally { com.musicglass.personal.PlaybackModes.seen = seen }
    }

    @Test fun aVideoThatIsOverOffersTheNextOneAndWaits() {
        show(); WatchChoices(context).set(WatchSwitch.Autoplay, false); openFirst(); waitFor("watch_dislikes"); val first = player.state.mediaId
        fun ends(now: com.musicglass.personal.PlaybackStatus) { compose.runOnIdle { player.state = player.state.copy(playback = player.state.playback.copy(status = now)) } }
        ends(com.musicglass.personal.PlaybackStatus.Ended); waitFor("watch_coming"); compose.onNodeWithText("Suggested video").assertIsDisplayed(); compose.mainClock.advanceTimeBy(60_000); compose.waitForIdle(); assertEquals("It waits", first, player.state.mediaId)
        act("watch_coming_away"); compose.waitUntil(5_000) { count("watch_coming") == 0 }; waitFor("watch_play"); assertEquals(first, player.state.mediaId)
        ends(com.musicglass.personal.PlaybackStatus.Playing); compose.waitForIdle(); ends(com.musicglass.personal.PlaybackStatus.Ended); waitFor("watch_coming_now"); act("watch_coming_now"); compose.waitUntil(5_000) { compose.waitForIdle(); player.state.mediaId != first }
    }
    @Test fun aVideoThatEndsBeforeItsSuggestionsCameStillOffersOne() {
        show(); WatchChoices(context).set(WatchSwitch.Autoplay, false); val w = world!!; val before = w.route; val hold = java.util.concurrent.CountDownLatch(1)
        w.route = { call -> if (call.endpoint == "next") hold.await(20, java.util.concurrent.TimeUnit.SECONDS); before(call) }
        try { openFirst(); compose.runOnIdle { player.state = player.state.copy(playback = player.state.playback.copy(status = com.musicglass.personal.PlaybackStatus.Ended)) }; compose.waitForIdle(); assertEquals(0, count("watch_coming")) } finally { hold.countDown() }
        waitFor("watch_coming_now")
    }
    @Test fun fullScreenOffersPlayingItAgainOnceTheVideoIsOver() {
        show(); WatchChoices(context).set(WatchSwitch.Autoplay, false); openFirst(); waitFor("watch_dislikes"); compose.onNodeWithTag("watch_picture").performTouchInput { swipeUp() }; waitFor("fs_gesture_surface"); compose.mainClock.advanceTimeBy(8_000)
        compose.runOnIdle { player.state = player.state.copy(playback = player.state.playback.copy(status = com.musicglass.personal.PlaybackStatus.Ended)) }; waitFor("watch_coming_away"); act("watch_coming_away")
        compose.waitUntil(5_000) { count("watch_coming") == 0 }; waitFor("fs_play"); compose.mainClock.advanceTimeBy(8_000); compose.waitForIdle(); assertEquals("The controls stay", 1, count("fs_play")); compose.onNodeWithTag("fs_play").assert(androidx.compose.ui.test.hasContentDescription(context.getString(com.musicglass.personal.R.string.watch_replay)))
    }
    @Test fun signedInAVideoIsLikedSavedAndCommentedOn() {
        show(signedIn = true); val w = world!!; val before = w.route
        w.route = { call -> when (call.endpoint) { "like/like" -> ProviderWorld.Reply("{}"); "browse/edit_playlist" -> ProviderWorld.Reply("""{"status":"STATUS_SUCCEEDED"}""")
            "playlist/get_add_to_playlist" -> ProviderWorld.Reply("""{"contents":[{"playlistAddToOptionRenderer":{"playlistId":"PL1","title":{"simpleText":"Trips"},"containsSelectedVideos":"NONE"}}]}"""); else -> before(call) } }
        compose.waitUntil(20_000) { count("watch_card:*") > 0 }; compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); waitFor("watch_likes"); compose.onNodeWithTag("watch_likes").performScrollTo().performClick()
        compose.waitUntil(5_000) { w.calls.any { it.endpoint == "like/like" } }; compose.onNodeWithTag("watch_save").performScrollTo().performClick(); waitFor("watch_save_in:PL1"); assertEquals("Watch later is always offered", 1, count("watch_save_in:WL"))
        compose.onNodeWithTag("watch_save_in:PL1").performClick(); compose.waitUntil(5_000) { w.calls.any { it.endpoint == "browse/edit_playlist" && it.field("playlistId") == "PL1" } }
    }
    @Test fun signedInTheAiIsAskedOnlyWhenOneTaps() {
        show(signedIn = true); val w = world!!; val before = w.route; val said = "It is about a storm at sea, and how two people sail through it with a broken mast. They reach land."
        w.route = { call -> if (call.endpoint == "get_panel") ProviderWorld.Reply("""{"onResponseReceivedCommand":{"contents":[{"youChatItemViewModel":{"text":{"content":"$said"}}}]}}""") else before(call) }
        waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); waitFor("watch_overview_open"); assertTrue(w.calls.none { it.endpoint == "get_panel" })
        compose.onNodeWithTag("watch_overview_open").performScrollTo().performClick(); waitFor("watch_summary"); assertEquals(0, count("watch_overview")); assertEquals(1, w.calls.count { it.endpoint == "get_panel" })
        waitFor("watch_ask_first:0"); compose.onNodeWithTag("watch_ask_first:0").performClick(); waitFor("watch_answer:0")
        compose.onNodeWithTag("watch_ask_write_field").performTextInput("Who sails?"); compose.onNodeWithTag("watch_ask_write_send").performClick(); waitFor("watch_answer:1"); assertEquals(3, w.calls.count { it.endpoint == "get_panel" })
    }
    @Test fun signedOutAListIsKeptOnThePhoneAndLikingAsksToSignIn() {
        show(); waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); waitFor("watch_likes"); compose.onNodeWithTag("watch_likes").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("Sign in to like videos")).fetchSemanticsNodes().isNotEmpty() }; assertTrue(world!!.calls.none { it.endpoint.startsWith("like/") })
        compose.onNodeWithTag("watch_save").performScrollTo().performClick(); waitFor("watch_save_in:WL"); compose.onNodeWithTag("watch_save_in:WL").performClick(); compose.waitUntil(5_000) { store.inList(world!!.provider.storageScopeKey(), LATER).size == 1 }
    }
    @Test fun settingsChangeWhatTheyName() {
        show(); waitFor("watch_card:*"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you"); compose.onNodeWithTag("watch_open_settings").performClick()
        waitFor("watch_group:Skipping"); compose.onNodeWithTag("watch_group:Skipping").performClick(); waitFor("watch_settings_page"); val list = compose.onNodeWithTag("watch_settings_page")
        list.performScrollToNode(hasTestTag("watch_part:sponsor")); list.performTouchInput { swipeUp(startY = height * .6f, endY = height * .4f) }; compose.onNodeWithTag("watch_part:sponsor").performClick(); waitFor("watch_way:Leave"); compose.onNodeWithTag("watch_way:Leave").performClick()
        compose.runOnIdle { assertEquals(PartWay.Leave, WatchChoices(context).way(PartKind.Sponsor)) }
        list.performScrollToNode(hasTestTag("watch_settings_title")); waitFor("watch_set_undo"); compose.onNodeWithTag("watch_set_undo").performClick(); compose.runOnIdle { assertEquals(PartKind.Sponsor.first, WatchChoices(context).way(PartKind.Sponsor)) }
        compose.onNodeWithTag("watch_back").performClick(); waitFor("settings_search"); compose.onNodeWithTag("settings_search").performTextInput("remove the tab"); waitFor("watch_found:shorts"); compose.onNodeWithTag("watch_found:shorts").performClick()
        waitFor("watch_set:shorts"); compose.onNodeWithTag("watch_set:shorts").performClick(); compose.waitUntil(5_000) { count("watch_tab:Shorts") == 0 }; assertEquals(1, count("watch_tab:Home"))
    }

    @Test fun theLookIsChosenInTheSettingsAndEveryNewPageOpens() {
        show(); waitFor("watch_card:*"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you"); compose.onNodeWithTag("watch_open_settings").performClick(); waitFor("watch_group:Look"); compose.onNodeWithTag("watch_group:Look").performClick(); waitFor("watch_settings_page")
        val list = compose.onNodeWithTag("watch_settings_page"); waitFor("watch_accent:gold"); compose.onNodeWithTag("watch_accent:gold").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(androidx.compose.ui.graphics.Color(com.musicglass.personal.AccentPreset.Gold.ui), WatchLook.accent); assertEquals(com.musicglass.personal.RiffPink, com.musicglass.personal.RiffAccent.ui) }
        compose.onNodeWithTag("watch_set:look_same").performScrollTo().performClick(); compose.runOnIdle { assertEquals(WatchLook.accent, com.musicglass.personal.RiffAccent.ui); com.musicglass.personal.Looks.resetWatch(context); com.musicglass.personal.Looks.keep(context, AppSide.Listen, com.musicglass.personal.SideLook()) }
        WatchMore.entries.filter { it.group == WatchGroup.Look }.forEach { list.performScrollToNode(hasTestTag("watch_set:${it.key}")) }
        list.performScrollToNode(hasTestTag("watch_back")); compose.onNodeWithTag("watch_back").performClick()
        for (group in listOf(WatchGroup.Sound, WatchGroup.Rest)) { waitFor("settings_search"); compose.onNodeWithTag("watch_settings").performScrollToNode(hasTestTag("watch_group:${group.name}")); compose.onNodeWithTag("watch_group:${group.name}").performClick(); waitFor("watch_settings_page")
            group.parts.flatMap { it.rows.toList() }.forEach { compose.onNodeWithTag("watch_settings_page").performScrollToNode(hasTestTag((if (it is WatchPick) "watch_pick:" else "watch_set:") + it.key)) }
            compose.onNodeWithTag("watch_settings_page").performScrollToNode(hasTestTag("watch_back")); compose.onNodeWithTag("watch_back").performClick() }
    }
    @Test fun theWayBackToListenIsOnHome() { show(); waitFor("watch_listen"); compose.onNodeWithTag("watch_listen").performClick(); compose.runOnIdle { assertEquals(1, crossed) } }
}

internal class NotedPlayer : PlaybackGateway {
    override var state by mutableStateOf(PlaybackUiState()); override val positionMs get() = place; var place by mutableStateOf(0L); val seeks = mutableListOf<Long>(); fun at(ms: Long) { place = ms }
    /** The video comes to its end. */
    fun end() { state = state.copy(playing = false, playback = state.playback.copy(status = com.musicglass.personal.PlaybackStatus.Ended)) }
    /** Where [played] was to begin. */
    var from = -1L
    var pauses = 0; var played: ProviderTrack? = null
    override fun toggle() { state = state.copy(playing = !state.playing, wantsPlayback = !state.wantsPlayback) } ; override fun setSleepTimer(minutes: Int) {} ; override fun pause() { pauses++; state = state.copy(playing = false, wantsPlayback = false) } ; var resumes = 0; override fun resume() { resumes++ } ; override fun next() {} ; override fun previous() {} ; override fun previousSong() {}
    var sought = 0L
    override fun seekTo(positionMs: Long) { sought = positionMs; seeks += positionMs; place = positionMs } ; override fun toggleShuffle() {} ; override fun cycleRepeat() { state = state.copy(repeat = when (state.repeat) { 0 -> 2; 2 -> 1; else -> 0 }) } ; override fun moveQueueItem(from: Int, to: Int) {} ; override fun seekQueueItem(index: Int) {}
    override fun enqueueProvider(track: ProviderTrack, stream: ProviderStream) {} ; override fun playSong(track: ProviderTrack) {} ; override fun restoreAudio(track: ProviderTrack, position: Long) {}
    override fun playAlbum(tracks: List<ProviderTrack>, index: Int) {} ; override fun playCollection(tracks: List<ProviderTrack>, index: Int, title: String, shuffle: Boolean) {} ; override fun stageLive(track: ProviderTrack) {}
    override fun replaceProvider(track: ProviderTrack, stream: ProviderStream, position: Long) {} ; override fun attachVideo(surface: android.view.SurfaceView?) {} ; override fun detachVideo(surface: android.view.SurfaceView) {}
    override fun removeQueueItem(index: Int) {} ; override fun dropTrack(videoId: String) {} ; override fun playProvider(track: ProviderTrack, stream: ProviderStream, startPositionMs: Long) { played = track; from = startPositionMs; state = PlaybackUiState(mediaId = "yt:${track.videoId}", title = track.title, artist = track.artist, watch = track.watch, playing = true, wantsPlayback = true, durationMs = 600_000) }
    override fun playLocal(track: LocalAudioTrack) {} ; override fun clearProviderPlayback() { state = PlaybackUiState() } ; override fun close() {}
}
