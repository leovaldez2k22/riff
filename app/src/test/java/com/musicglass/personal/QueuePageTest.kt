package com.musicglass.personal

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The queue page of 0.46.0: what a finger and a keyboard do to a row, and what the page says. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp-xxhdpi")
class QueuePageTest {
    @get:Rule val compose = createComposeRule()

    private val asked = mutableListOf<String>()
    private var state by mutableStateOf(PlaybackUiState(title = "Song 0", mediaId = "yt:s0", queueTitle = "Night Radio", durationMs = 200_000, playing = true,
        queue = (0..8).map { QueueEntry("yt:s$it", "Song $it", "Artist $it", queueId = "q$it", durationMs = 200_000, automatic = it >= 6) }))
    private val playback = Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull(); "hashCode" -> System.identityHashCode(proxy); "toString" -> "queue fixture"
            "getState" -> state; "getPositionMs" -> 0L; "getBufferedMs" -> 0L
            else -> {
                asked += method.name + (args?.joinToString(",", "(", ")") ?: "()")
                if (method.name == "moveQueueItem") state = state.copy(queue = state.queue.toMutableList().apply { add(args!![1] as Int, removeAt(args[0] as Int)) })
                if (method.name == "removeQueueItem") state = state.copy(queue = state.queue.filterIndexed { i, _ -> i != args!![0] })
                null
            }
        }
    } as PlaybackGateway
    private val did get() = asked.filter { it != "loadMoreQueue()" && it != "readQueueMixes()" }

    private fun show() {
        val provider = YouTubeMusicProvider(ApplicationProvider.getApplicationContext()).also { it.close() }
        compose.setContent { MaterialTheme { InlineQueue(playback, provider, { asked += "close" }, {}, {}) } }
        compose.waitForIdle()
    }
    private fun row(title: String) = compose.onNode(hasText(title) and hasClickAction())
    /** The page never rests while a song is held, so the clock is moved by hand until it is let go. */
    private fun carry(node: () -> SemanticsNodeInteraction, byDp: Int, hold: Boolean = false, whileHeld: () -> Unit = {}) {
        val steps = 20
        compose.mainClock.autoAdvance = false
        node().performTouchInput { down(center) }
        if (hold) compose.mainClock.advanceTimeBy(700)
        repeat(steps) { node().performTouchInput { moveBy(Offset(0f, (byDp.dp / steps).toPx())) }; compose.mainClock.advanceTimeBy(32) }
        compose.mainClock.advanceTimeBy(300)
        whileHeld()
        node().performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test fun theNextSongIsLargestAndEverySongSaysWhenItStarts() {
        show()
        compose.onNodeWithText("From Night Radio").assertIsDisplayed()
        row("Song 1").assertTextContains("In 3 min", substring = true)
        val tops = (1..4).map { row("Song $it").fetchSemanticsNode().size.height }
        assertTrue("later songs take less room: $tops", tops[0] > tops[1] && tops[1] > tops[2] && tops[2] > tops[3])
        compose.onNodeWithTag("queue_ends_at", useUnmergedTree = true).assertTextEquals("Autoplay on")
    }

    @Test fun aRowPlaysWhenTappedAndTheCoverGoesBack() {
        show()
        row("Song 2").performClick()
        compose.onNodeWithTag("queue_artwork_back").performClick()
        assertEquals(listOf("seekQueueItem(2)", "close"), did)
    }

    @Test fun aLongSwipeRemovesAndAShortOneDoesNot() {
        show()
        row("Song 2").performTouchInput { down(center); repeat(10) { moveBy(Offset(-5.dp.toPx(), 0f)) }; up() }
        compose.waitForIdle(); assertEquals(emptyList<String>(), did)
        row("Song 2").performTouchInput { down(center); repeat(10) { moveBy(Offset(-12.dp.toPx(), 0f)) }; up() }
        compose.waitForIdle(); assertEquals(listOf("removeQueueItem(2)"), did)
    }

    @Test fun theKeyboardMovesAndRemoves() {
        show()
        row("Song 2").requestFocus()
        row("Song 2").performKeyInput { keyDown(Key.AltLeft); pressKey(Key.DirectionDown); keyUp(Key.AltLeft) }
        assertEquals(listOf("moveQueueItem(2,3)"), did)
        row("Song 4").requestFocus(); row("Song 4").performKeyInput { pressKey(Key.Delete) }
        assertEquals("removeQueueItem(4)", did.last())
    }

    @Test fun theHandleCarriesASongPastRowsOfAnotherSize() {
        show()
        carry({ compose.onNodeWithTag("queue_drag_1", useUnmergedTree = true) }, 290) { assertEquals("nothing is sent while it is held", emptyList<String>(), did) }
        assertEquals(1, did.size); assertTrue(did.toString(), "moveQueueItem(1,3)" == did[0])
        assertEquals("the player's order is the one on screen", "q1", state.queue[did[0].substringAfter(',').trimEnd(')').toInt()].queueId)
    }

    @Test fun holdingAnywherePicksASongUp() {
        show()
        carry({ row("Song 3") }, -160, hold = true)
        assertEquals(1, did.size); assertTrue(did.toString(), did[0].startsWith("moveQueueItem(3,"))
        assertNotEquals("the song playing stays first", "moveQueueItem(3,0)", did[0])
    }

    @Test fun theSongsAlreadyPlayedAreShownMovedAndRemoved() {
        state = state.copy(index = 3, title = "Song 3", mediaId = "yt:s3")
        show()
        compose.onNodeWithText("Song 1").assertDoesNotExist()
        compose.onNodeWithTag("queue_history").performClick()
        row("Song 1").assertTextContains("Played", substring = true)
        val actions = row("Song 1").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Move up", "Move down", "Remove from queue"), actions.map { it.label })
        compose.runOnIdle { actions[1].action() }
        compose.onNodeWithTag("queue_remove_0").performClick()
        assertEquals(listOf("moveQueueItem(1,2)", "removeQueueItem(0)"), did)
    }

    @Test fun autoplayHasItsHeadingAndNewOnes() {
        show()
        compose.onNodeWithTag("queue_list").performScrollToNode(hasText("Autoplay"))
        compose.onNodeWithTag("queue_refresh_suggestions").performClick()
        assertTrue(did.toString(), "refreshSuggestions()" in did)
    }

    @Test fun aShortQueueWhoseSongsWereSwappedAsksForMoreAgain() {
        state = state.copy(queue = state.queue.take(3))
        show()
        assertEquals(1, asked.count { it == "loadMoreQueue()" })
        state = state.copy(queue = state.queue.take(1) + (1..2).map { QueueEntry("yt:n$it", "New $it", "Artist", queueId = "n$it", automatic = true) })
        compose.waitForIdle()
        assertEquals(2, asked.count { it == "loadMoreQueue()" })
    }

    @Test fun theMixesStandUnderAutoplayAndOneIsChosen() {
        state = state.copy(queueMixes = listOf("All", "Familiar", "Discover"), queueMix = "All")
        show()
        compose.onNodeWithTag("queue_list").performScrollToNode(hasTestTag("queue_mixes"))
        compose.onNodeWithTag("queue_mix:All").assertIsSelected().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("queue_mix:Familiar").assertIsNotSelected().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("chooseQueueMix(Familiar)"), did)
        state = state.copy(queue = state.queue.take(3), queueMix = "Familiar"); compose.waitForIdle()
        compose.onNodeWithTag("queue_list").performScrollToNode(hasTestTag("queue_mixes"))
        compose.onNodeWithTag("queue_mix:Familiar").assertIsSelected()
    }

    @Test fun anAutoplaySongCarriedAmongTheUsersOwnBecomesTheirs() {
        state = state.copy(queue = state.queue.mapIndexed { i, e -> e.copy(automatic = i >= 3) })
        show()
        carry({ compose.onNodeWithTag("queue_drag_3", useUnmergedTree = true) }, -200)
        assertTrue(did.toString(), did.any { it.startsWith("moveQueueItem(3,") } && "chooseQueueItem(q3)" in did)
    }

    @Test fun theModesSayWhetherTheyAreOn() {
        state = state.copy(shuffle = true)
        show()
        assertEquals(androidx.compose.ui.state.ToggleableState.On, compose.onNodeWithContentDescription("Shuffle").fetchSemanticsNode().config[SemanticsProperties.ToggleableState])
        compose.onNodeWithTag("queue_reshuffle").performClick()
        assertEquals(listOf("reshuffleQueue()"), did)
    }

    @Test fun tappingBottomBarBackgroundDoesNotTriggerSongBehindIt() {
        show()
        compose.onNodeWithTag("queue_bottom_bar").performTouchInput { click(center) }
        compose.waitForIdle()
        assertTrue("Expected no seekQueueItem from bottom bar background tap, got: $did", did.none { it.startsWith("seekQueueItem") })
    }
}
