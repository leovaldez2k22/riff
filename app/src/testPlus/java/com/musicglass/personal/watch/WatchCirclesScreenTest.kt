package com.musicglass.personal.watch

import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Groups, notes, Homes, focus, and searches that are kept, by the way a finger takes to them. */
class WatchCirclesScreenTest : WatchOnScreen() {
    private val one = "UC" + "a".repeat(22); private val two = "UC" + "b".repeat(22)
    private fun follows() { for ((i, id) in listOf(one, two).withIndex()) store.follow(scope, WatchChannel(id, "Channel $i"), 10L + i) }
    private fun hold(tag: String) { waitFor(tag); compose.onAllNodes(some(tag)).onFirst().performTouchInput { longClick() }; compose.waitForIdle() }
    private fun write(tag: String, words: String) { waitFor("${tag}_field"); compose.onNodeWithTag("${tag}_field").performTextReplacement(words); tap("${tag}_save") }
    private fun things(kind: ThingKind) = store.things(scope, kind)
    private fun until(what: () -> Boolean) = compose.waitUntil(10_000) { what() }

    @Test fun aHeldChannelIsPinnedNotedAndPutIntoAGroupWithAFeed() { show(); follows(); tap("watch_tab:Subs"); hold("watch_sub:$one"); tap("watch_channel_menu_pin"); until { things(ThingKind.Pin).size == 1 }
        hold("watch_sub:$one"); tap("watch_channel_menu_note"); write("watch_note_edit", "good on boats"); until { things(ThingKind.Note).size == 1 }
        hold("watch_sub:$one"); tap("watch_channel_menu_groups"); tap("watch_group_new"); write("watch_group_name", "Boats"); until { store.circles(scope).singleOrNull()?.channels?.map { it.id } == listOf(one) }
        val group = store.circles(scope).single(); val before = world!!.calls.size; tap("watch_subs_group:${group.id}"); until { world!!.calls.size > before }; waitFor("watch_card:*") }

    @Test fun everythingInSubscriptionsIsCalledWatchedAndBack() { show(); follows(); tap("watch_tab:Subs"); waitFor("watch_card:*"); compose.onNodeWithTag("watch_subs_only").performScrollToNode(some("watch_subs_narrow")); tap("watch_subs_narrow"); tap("watch_seen_all"); until { store.calledSeen(scope).isNotEmpty() }
        tap("watch_subs_narrow"); tap("watch_seen_undo"); until { store.calledSeen(scope).isEmpty() } }

    @Test fun focusEmptiesHomeUntilItIsEnded() { show(prefs = { putLong("focus_until", Long.MAX_VALUE) }); waitFor("watch_focus_card"); assertEquals(0, count("watch_card:*")); assertEquals(0, count("watch_tab:Shorts")); tap("watch_focus_end"); waitFor("watch_card:*"); assertEquals(1, count("watch_tab:Shorts")) }

    @Test fun aHomeOfOnesOwnIsDescribedAndChosen() { show(); waitFor("watch_card:*"); tap("watch_home_explore"); compose.onNodeWithTag("watch_explore").performScrollToNode(some("watch_explore_homes")); tap("watch_explore_homes"); tap("watch_home_new"); write("watch_home_name", "Evening"); write("watch_home_words", "trains, boats"); until { store.profiles(scope).size == 1 }
        back(); waitFor("watch_homes"); waitFor("watch_card:*"); assertTrue(world!!.calls.any { it.endpoint == "search" && it.field("query").orEmpty().contains("trains") }) }

    @Test fun aVideoSaysWhyItIsThere() { show(); hold("watch_card:*"); scrollTap("watch_menu_why"); waitFor("watch_why_reason") }

    @Test fun aSearchIsKeptAndShown() { show(); tap("watch_tab:Search"); waitFor("watch_field"); compose.onNodeWithTag("watch_field").performTextInput("old maps"); compose.onNodeWithTag("watch_field").performImeAction(); waitFor("watch_search_more"); tap("watch_search_more"); tap("watch_search_keep"); until { store.searches(scope).singleOrNull()?.words == "old maps" }
        tap("watch_field_clear"); waitFor("watch_kept_search:old maps"); tap("watch_kept_search_drop:old maps"); until { store.searches(scope).isEmpty() } }

    @Test fun popularVideosAreAskedForInTheChosenCountry() { show(prefs = { putString("country", "NO") }); waitFor("watch_card:*"); tap("watch_home_explore"); compose.onNodeWithTag("watch_explore").performScrollToNode(some("watch_explore_popular")); tap("watch_explore_popular"); waitFor("watch_popular_country"); until { world!!.calls.any { it.endpoint == "search" && it.body.toString().contains("\"gl\":\"NO\"") } } }
}
