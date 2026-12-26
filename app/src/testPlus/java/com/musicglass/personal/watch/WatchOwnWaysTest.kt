package com.musicglass.personal.watch

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.musicglass.personal.PlaybackStatus
import com.musicglass.personal.ProviderTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Watch did by itself until test build 17, and can be told not to do since then. */
class WatchOwnWaysTest : WatchOnScreen() {
    private fun off(vararg which: WatchSwitch): android.content.SharedPreferences.Editor.() -> Unit = { which.forEach { putBoolean(it.key, false) } }
    /** The first video opened, was watched to 2 minutes, and is opened once more; where it begins then. */
    private fun again(prefs: android.content.SharedPreferences.Editor.() -> Unit): Long {
        show(prefs = prefs); openFirst(); val id = player.played!!.videoId
        store.watched(scope, ProviderTrack(id, "Boats", "", null), 120_000, 600_000, System.currentTimeMillis())
        compose.runOnIdle { player.clearProviderPlayback(); player.played = null; player.from = -1 }
        back(); tap("watch_mini_close"); tap("watch_card:*"); compose.waitUntil(5_000) { player.played?.videoId == id }; return player.from
    }

    @Test fun aVideoGoesOnWhereItWasLeft() = assertEquals(120_000L, again {})
    @Test fun orBeginsAnew() = assertEquals(0L, again(off(WatchSwitch.PlaceKept)))

    @Test fun holdingItPlaysItFasterOnlyWhenThatIsWanted() {
        show(prefs = off(WatchSwitch.HoldsFast)); openFirst(); fun held(): Int { compose.onNodeWithTag("watch_picture").performTouchInput { down(androidx.compose.ui.geometry.Offset(width * .3f, height * .3f)) }; compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
            return count("watch_fast").also { compose.onNodeWithTag("watch_picture").performTouchInput { up() }; compose.waitForIdle() } }
        assertEquals(0, held()); compose.runOnUiThread { WatchChoices(context).set(WatchSwitch.HoldsFast, true) }; assertEquals(1, held())
    }

    @Test fun theNextVideoBeginsAtOnceWhenNothingIsToBeWaitedFor() {
        show(prefs = { putBoolean(WatchSwitch.Autoplay.key, true); putInt(WatchPick.NextWait.key, 0) }); openFirst(); waitFor("watch_dislikes"); val first = player.state.mediaId
        compose.runOnIdle { player.state = player.state.copy(playback = player.state.playback.copy(status = PlaybackStatus.Ended)) }
        compose.waitUntil(5_000) { compose.waitForIdle(); player.state.mediaId.isNotEmpty() && player.state.mediaId != first }; assertEquals(0, count("watch_coming"))
    }

    @Test fun theCurveAndTheWaysStartAsTheyWere() {
        val choices = WatchChoices(context); val details = WatchDetails(WatchVideo("aaaaaaaaaaa", "Boats"), null, heat = listOf(WatchHeat(0, 1_000, .5f)))
        assertEquals(listOf(.5f), choices.heatOf(details)); choices.set(WatchSwitch.MostSeen, false); assertTrue(choices.heatOf(details).isEmpty())
        assertFalse("A video plays on at volume 0", choices.on(WatchSwitch.MutePauses)); assertEquals(8, choices.pick(WatchPick.NextWait))
        listOf(WatchSwitch.BluetoothOn, WatchSwitch.PlaceKept, WatchSwitch.JumpsAhead, WatchSwitch.TurnOpens, WatchSwitch.HoldsFast, WatchSwitch.PostsAmong, WatchSwitch.FoundOnPhone).forEach { assertTrue(it.name, choices.on(it)) }
    }
}
