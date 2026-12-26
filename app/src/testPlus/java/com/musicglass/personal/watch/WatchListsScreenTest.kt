package com.musicglass.personal.watch

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Choosing several videos, the queue and smart playlists, on Watch's own pages. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-mdpi")
class WatchListsScreenTest : WatchOnScreen() {
    private fun hold(tag: String) { waitFor(tag); compose.onAllNodes(some(tag)).onFirst().performSemanticsAction(SemanticsActions.OnLongClick); compose.waitForIdle() }
    private fun until(what: () -> Boolean) = compose.waitUntil(10_000) { what() }
    private fun menu(tag: String) { waitFor(tag); compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }

    @Test fun severalVideosGoIntoANewPlaylist() {
        show(); hold("watch_card:*"); menu("watch_menu_pick"); waitFor("watch_picks"); assertEquals(0, count("watch_tab:*"))
        compose.onAllNodes(some("watch_card:*"))[1].performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle(); assertEquals(null, player.played)
        tap("watch_picks_save"); tap("watch_into_new"); waitFor("watch_list_name"); compose.onNodeWithTag("watch_list_name").performTextReplacement("Chosen"); tap("watch_create")
        until { store.lists(scope).singleOrNull { it.title == "Chosen" }?.let { store.inList(scope, it.id).size } == 2 }
        gone("watch_picks"); waitFor("watch_tab:*")
    }

    @Test fun backEndsChoosing() { show(); hold("watch_card:*"); menu("watch_menu_pick"); waitFor("watch_picks"); back(); gone("watch_picks") }

    @Test fun aQueueIsKeptAsItGrows() {
        show(); tap("watch_card:*"); until { player.played != null }; back(); gone("watch_about")
        compose.waitUntil(20_000) { count("watch_card:*") > 1 }; compose.onAllNodes(some("watch_card:*"))[1].performSemanticsAction(SemanticsActions.OnLongClick); compose.waitForIdle(); menu("watch_menu_queue")
        until { store.thing(scope, ThingKind.Queue, "now") != null }
        assertEquals(2, KeptLine.of(store.thing(scope, ThingKind.Queue, "now")!!.body)!!.videos.size)
    }

    @Test fun aSmartPlaylistIsMadeAndOpened() {
        show(); tap("watch_tab:You"); waitFor("watch_you"); compose.onNodeWithTag("watch_you").performScrollToNode(some("watch_open_smart")); tap("watch_open_smart"); tap("watch_smart_first")
        waitFor("watch_smart_name"); compose.onNodeWithTag("watch_smart_name").performTextReplacement("Past"); compose.onNodeWithTag("watch_smart_from:4").performScrollTo().performClick(); compose.onNodeWithTag("watch_smart_from:0").performScrollTo().performClick(); compose.waitForIdle()
        compose.onNodeWithTag("watch_smart_save").performScrollTo().performClick(); until { store.smarts(scope).singleOrNull()?.from == setOf(SmartFrom.Past) }
        tap("watch_smart:*"); waitFor("watch_smart_top"); assertTrue(count("watch_smart_edit") == 1)
    }
}
