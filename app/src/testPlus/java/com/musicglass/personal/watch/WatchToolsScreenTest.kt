package com.musicglass.personal.watch

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tools of a playing video, by the way a finger takes to them. */
class WatchToolsScreenTest : WatchOnScreen() {
    private fun tools() { scrollTap("watch_more_options"); scrollTap("watch_option_tools"); waitFor("watch_tool_mark") }
    private fun at(ms: Long) = compose.runOnIdle { player.at(ms) }

    @Test fun aMomentIsKeptWithANoteAndFoundAgainOnYou() { show(); openFirst(); at(61_000); tools(); scrollTap("watch_tool_mark"); waitFor("watch_mark_note_field"); compose.onNodeWithTag("watch_mark_note_field").performTextInput("the good part"); tap("watch_mark_note_save")
        compose.waitUntil(5_000) { store.things(scope, ThingKind.Mark).size == 1 }; val kept = MomentMark.of(store.things(scope, ThingKind.Mark).single())!!; assertEquals("the good part", kept.note); assertEquals(61_000L, kept.atMs)
        tools(); scrollTap("watch_tool_marks"); tap("watch_mark_bin:*"); compose.waitUntil(5_000) { store.things(scope, ThingKind.Mark).isEmpty() } }

    @Test fun aPartGoesRoundOnceBothEndsAreSet() { show(); openFirst(); tools(); scrollTap("watch_tool_loop"); waitFor("watch_tool_bar"); at(10_000); tap("watch_loop_from"); at(20_000); tap("watch_loop_to"); waitFor("watch_loop_end"); compose.runOnIdle { assertEquals("It begins at once", 10_000L, player.seeks.last()) }
        at(20_050); compose.waitUntil(5_000) { player.seeks.count { it == 10_000L } > 1 }; tap("watch_loop_end"); gone("watch_loop_end") }

    @Test fun aChannelIsRememberedAndForgotten() { show(); openFirst(); tools(); scrollTap("watch_tool_channel"); tap("watch_channel_keeps"); compose.waitUntil(5_000) { store.things(scope, ThingKind.Manner).size == 1 }; waitFor("watch_channel_kept")
        tap("watch_channel_keeps"); compose.waitUntil(5_000) { store.things(scope, ThingKind.Manner).isEmpty() } }

    @Test fun itStopsAfterThisVideo() { show(); openFirst(); tools(); scrollTap("watch_tool_stop"); tap("watch_stop:1"); gone("watch_stop:1"); val first = player.played!!.videoId
        compose.runOnIdle { player.end() }; compose.mainClock.advanceTimeBy(8_000); compose.waitForIdle(); compose.runOnIdle { assertEquals("Nothing came after it", first, player.played!!.videoId) } }

    @Test fun thePictureIsTurnedAndSetBack() { show(); openFirst(); tools(); scrollTap("watch_tool_look"); tap("watch_look_mirror"); waitFor("watch_look_plain"); tap("watch_look_turn"); tap("watch_look_plain"); gone("watch_look_plain") }

    @Test fun aButtonUnderTheVideoCanBePutAway() { show(prefs = { putString("buttons_order", "Options,Mark,-Share") }); openFirst(); waitFor("watch_mark_now"); assertEquals(0, count("watch_share")); assertTrue(count("watch_more_options") == 1) }
}
