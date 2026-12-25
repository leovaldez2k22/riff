package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.LocalOtherSide
import com.musicglass.personal.OtherSide
import com.musicglass.personal.R
import com.musicglass.personal.string
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Between Listen and Watch: what a tap and a hold do, and the one note about it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SideSwitchTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val choices = WatchChoices(context)

    @Test fun aTapAsksAndAHoldGoesUntilOneTapIsChosenAndThenTheOtherWayRound() {
        val did = mutableListOf<String>(); var once = false
        val other = OtherSide({ did += "asked" }, { cross -> did += "swift"; cross() }, { once }) { did += "crossed" }
        other.tap(); other.hold(); assertEquals(listOf("asked", "crossed"), did); assertEquals(string(R.string.side_hold_straight), other.holdWords()); did.clear()
        once = true; val left = other.after { did += "paused" }; left.tap(); left.hold(); assertEquals("What is to be done before leaving is done on either way", listOf("swift", "paused", "crossed", "asked"), did); assertEquals(string(R.string.side_hold_choose), left.holdWords())
    }
    @Test fun oneTapIsOffAtFirst() = assertFalse(choices.on(WatchSwitch.OneTap))
    @Test fun theNoteComesAfterTheSecondUseAndOnlyOnce() {
        assertFalse(oneTapNoteDue(context, choices)); countChooser(context); assertFalse(oneTapNoteDue(context, choices)); countChooser(context); assertTrue(oneTapNoteDue(context, choices))
        choices.set(WatchSwitch.OneTap, true); assertFalse("Who has it needs no note", oneTapNoteDue(context, choices)); choices.set(WatchSwitch.OneTap, false)
        choices.set(WatchPick.Show, 1); assertFalse("With one side there is nothing to switch", oneTapNoteDue(context, choices)); choices.set(WatchPick.Show, 0)
        oneTapNoteSaid(context); repeat(3) { countChooser(context) }; assertFalse(oneTapNoteDue(context, choices))
    }
    private fun there(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun show() = compose.setContent { WatchSides({ val other = LocalOtherSide.current; Box(Modifier.fillMaxSize().testTag("listens")) { if (other != null) WatchRound(WatchSigns.Swap, "Go", "go", onHold = { other.hold() }, holdWords = other.holdWords()) { other.tap() } } }) { Box(Modifier.fillMaxSize().testTag("watches")) } }
    @Test fun withOneTapThereIsNoChooserAndTheOtherSideStands() {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putBoolean("side_asked", true).putString("side", "Listen").commit(); choices.set(WatchSwitch.OneTap, true)
        show(); compose.waitForIdle(); val icon = compose.onNodeWithTag("go"); assertEquals(string(R.string.side_hold_choose), icon.fetchSemanticsNode().config.getOrNull(SemanticsActions.OnLongClick)?.label)
        icon.performSemanticsAction(SemanticsActions.OnClick); compose.waitUntil(5_000) { there("watches") }; assertFalse(there("side_chooser")); compose.waitUntil(5_000) { !there("listens") }; assertEquals(AppSide.Watch, savedSide(context)); assertFalse(there("side_note"))
    }
    @Test fun theNoteIsShownOnceAndTurnsItOn() {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putBoolean("side_asked", true).putString("side", "Listen").putInt("chooser_used", 2).commit()
        show(); compose.waitUntil(5_000) { there("side_note") }; assertFalse("It counts as said once it is on the screen", oneTapNoteDue(context, choices))
        compose.onNodeWithTag("side_note_yes").performSemanticsAction(SemanticsActions.OnClick); compose.waitUntil(5_000) { !there("side_note") }; assertTrue(WatchChoices(context).on(WatchSwitch.OneTap))
    }
}
