package com.musicglass.personal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Owner, 25 December 2026: what comes, changes and goes on Listen's pages moves, and none of it under reduced motion. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LivelyTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun show(reduced: Boolean = false, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced, 1f)) { content() } }
        compose.mainClock.advanceTimeByFrame()
    }
    private fun redAcross(): Int { lateinit var drawn: Bitmap; val view = compose.activity.findViewById<View>(android.R.id.content)
        compose.runOnUiThread { drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
        return (0 until 100).count { val c = drawn.getPixel(it, 50); (c shr 16 and 255) > 200 && (c and 255) < 60 && (c ushr 24) > 200 } }
    private var on by mutableStateOf(false)
    private fun change(what: () -> Unit) { compose.runOnUiThread { what(); Snapshot.sendApplyNotifications() }; repeat(2) { compose.mainClock.advanceTimeByFrame() } }
    private fun turn() = change { on = true }

    @Test fun anIconThatBecomesAnotherSpringsToItsSize() {
        show { Box(Modifier.size(100.dp).popsWith(on).background(Color.Red)) }
        assertEquals("what a page opens with stands still", 100, redAcross())
        turn(); assertTrue("small at once: ${redAcross()}", redAcross() < 90)
        compose.mainClock.advanceTimeBy(2_000); assertEquals(100, redAcross())
    }
    @Test fun withReducedMotionTheIconIsOnlySwapped() {
        show(reduced = true) { Box(Modifier.size(100.dp).popsWith(on).background(Color.Red)) }
        turn(); assertEquals(100, redAcross())
    }

    @Test fun aPlaceClosesOnTheWordsItHad() {
        var words by mutableStateOf<String?>("Waiting for a connection")
        show { Column { Unfolding(words, Modifier.testTag("place")) { Text(it) }; Box(Modifier.size(10.dp).testTag("under")) } }
        val open = compose.onNodeWithTag("under").getUnclippedBoundsInRoot().top
        change { words = null }; compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithText("Waiting for a connection").assertExists()
        val half = compose.onNodeWithTag("under").getUnclippedBoundsInRoot().top
        assertTrue("$half between 0 and $open", half > 0.dp && half <= open)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodesWithText("Waiting for a connection").assertCountEquals(0)
        assertEquals(0.dp, compose.onNodeWithTag("under").getUnclippedBoundsInRoot().top)
    }
    @Test fun withReducedMotionThePlaceIsGoneAtOnce() {
        var words by mutableStateOf<String?>("Waiting")
        show(reduced = true) { Column { Unfolding(words) { Text(it) } } }
        change { words = null }; compose.mainClock.advanceTimeByFrame()
        compose.onAllNodesWithText("Waiting").assertCountEquals(0)
    }

    @Test fun aRowThatLeavesLetsTheOthersMoveUp() {
        var rows by mutableStateOf(listOf(1, 2, 3))
        show { LazyColumn { items(rows, key = { it }) { row -> Lively { Box(Modifier.height(50.dp).testTag("row$row")) } } } }
        change { rows = listOf(2, 3) }; compose.mainClock.advanceTimeBy(5_000)
        compose.onAllNodesWithTag("row1").assertCountEquals(0)
        assertEquals(0.dp, compose.onNodeWithTag("row2").getUnclippedBoundsInRoot().top)
    }

    @Test fun aNoticeComesStaysFourSecondsAndGoes() {
        val state = SnackbarHostState(); lateinit var scope: CoroutineScope
        show { scope = rememberCoroutineScope(); NoticeHost(state) { Text(it.visuals.message) } }
        compose.runOnUiThread { scope.launch { state.showSnackbar("Liked") } }
        compose.mainClock.advanceTimeBy(600); compose.onNodeWithText("Liked").assertExists()
        compose.mainClock.advanceTimeBy(3_000); compose.onNodeWithText("Liked").assertExists()
        compose.mainClock.advanceTimeBy(1_500); compose.onAllNodesWithText("Liked").assertCountEquals(0)
        compose.runOnIdle { assertEquals(null, state.currentSnackbarData) }
    }
}
