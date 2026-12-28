package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.ProviderWorld
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages of the last group: the door, kids mode, statistics, data, the year and the settings that change them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-mdpi")
class WatchPrivateScreenTest : WatchOnScreen() {
    @After fun tidy() { Unlock.stands = null; KidsMode.end(context); WatchLock.forget(); AccessibilitySettings(context).updateReduceMotion(false); context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().commit() }
    /** Skies and lights that never stand still would keep a test waiting for ever. */
    private fun still() = AccessibilitySettings(context).apply { updateReduceMotion(true) }
    private fun toRow(list: String, tag: String) { waitFor(list); compose.onNodeWithTag(list).performScrollToNode(some(tag)) }
    /** A row that was just scrolled to may lie under the bar. */
    private fun press(tag: String) { compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle() }
    private fun group(name: String) { tap("watch_tab:You"); waitFor("watch_you"); tap("watch_open_settings"); toRow("watch_settings", "watch_group:$name"); press("watch_group:$name"); waitFor("watch_settings_page") }
    private fun row(tag: String) { toRow("watch_settings_page", tag); press(tag) }

    @Test fun theDoorOpensForTheFinger() { var asked = 0; var good = false; Unlock.stands = { asked++; it(good) }; WatchChoices(context).set(WatchPick.Lock, 1)
        compose.setContent { com.musicglass.personal.RiffTheme { WatchDoor { androidx.compose.material3.Text("inside", Modifier.testTag("inside")) } } }
        waitFor("watch_locked"); compose.waitUntil(5_000) { asked == 1 }; assertEquals(0, count("inside")); good = true; tap("watch_unlock"); waitFor("inside"); gone("watch_locked") }

    /** Set while the page stands open, it must close when the user comes back, without a new start of the app. */
    @Test fun aLockThatIsSetNowClosesTheNextTime() { var good = true; Unlock.stands = { it(good) }
        compose.setContent { com.musicglass.personal.RiffTheme { WatchDoor { androidx.compose.material3.Text("inside", Modifier.testTag("inside")) } } }; waitFor("inside")
        compose.runOnUiThread { WatchLock.opens(); WatchChoices(context).set(WatchPick.Lock, WatchLock.EACH_TIME); WatchLock.changed() }; compose.waitForIdle(); assertEquals(1, count("inside"))
        good = false; compose.runOnUiThread { WatchLock.left(); WatchLock.back(WatchLock.EACH_TIME) }; waitFor("watch_locked"); assertEquals(0, count("inside")) }
    @Test fun comingBackFromTheSmallWindowIsComingBack() { Unlock.stands = { it(false) }; WatchChoices(context).set(WatchPick.Lock, WatchLock.EACH_TIME); WatchLock.opens(); compose.setContent { WatchLockSeesSmallWindow() }; compose.waitForIdle()
        @Suppress("DEPRECATION") compose.runOnUiThread { compose.activity.onPictureInPictureModeChanged(true, compose.activity.resources.configuration) }; assertTrue("The video in the small window stays", WatchLock.opened)
        @Suppress("DEPRECATION") compose.runOnUiThread { compose.activity.onPictureInPictureModeChanged(false, compose.activity.resources.configuration) }; assertFalse(WatchLock.opened) }
    @Test fun kidsSeeOnlyWhatWasChosen() { val w = ProviderWorld(context, false).also { world = it }; w.route = { ProviderWorld.Reply(fixture("channel_videos")) }; store.kidPick(scope, KidPick("UCfxchannel", "Fixture", null), true, 1); KidsMode.begin(context); WatchChoices(context).set(WatchPick.KidsTime, 30)
        compose.setContent { KidsWatch(w.provider, player, still(), store) }
        waitFor("watch_kids_videos"); waitFor("watch_kids_video:*"); assertEquals(0, count("watch_tab:*")); assertEquals(1, count("watch_kids_left"))
        // Without a lock on the phone a sum stands in the way.
        tap("watch_kids_grown"); waitFor("watch_kids_sum"); assertTrue(KidsMode.on(context)) }
    @Test fun aGrownUpEndsIt() { val w = ProviderWorld(context, false).also { world = it }; w.route = { ProviderWorld.Reply(fixture("channel_videos")) }; Unlock.stands = { it(true) }; KidsMode.begin(context); compose.setContent { KidsWatch(w.provider, player, still(), store) }; tap("watch_kids_grown"); tap("watch_kids_end"); compose.waitUntil(5_000) { !KidsMode.on(context) } }

    @Test fun kidsModeIsSetUp() { show(); store.follow(scope, WatchChannel("UCfollowed", "Followed", null), 1); group("Kids"); row("watch_kids_choose"); tap("watch_kids_pick:UCfollowed"); compose.waitUntil(5_000) { store.kidPicks(scope).size == 1 } }
    @Test fun statisticsAndData() { show(); val today = LocalDate.now().toEpochDay(); store.addSpent(scope, SpentOn(today, "UCa", "Alpha", 3_600_000)); store.addSpent(scope, SpentOn(today, "topic:Gaming", "Gaming", 3_600_000)); store.addData(DATA_SCOPE, DataDay(today, 5_000_000, 1_000_000))
        group("Rest"); row("watch_set:stats"); waitFor("watch_stats_line:UCa"); tap("watch_stats_topics"); waitFor("watch_stats_line:topic:Gaming"); back(); waitFor("watch_settings_page"); back(); toRow("watch_settings", "watch_group:Playback"); press("watch_group:Playback"); waitFor("watch_settings_page"); row("watch_set:data_used"); waitFor("watch_data_today") }
    @Test fun theYearIsTold() { still(); show(); val today = LocalDate.now().toEpochDay(); store.addSpent(scope, SpentOn(today, "UCa", "Alpha", 3_600_000)); group("Rest"); row("watch_set:year"); waitFor("watch_year_story"); waitFor("watch_year_part:Whole") }
    @Test fun simpleModeTakesShortsAway() { show(); waitFor("watch_tab:Shorts"); group("Ease"); row("watch_set:simple"); gone("watch_tab:Shorts"); assertFalse(WatchChoices(context).on(WatchSwitch.ShowShorts)); assertEquals(1, count("watch_tab:You")) }
}
