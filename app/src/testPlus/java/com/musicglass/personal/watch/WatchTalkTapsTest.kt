package com.musicglass.personal.watch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Two taps like a comment, three open its replies, and one does what it always did. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
class WatchTalkTapsTest {
    @get:Rule val compose = createComposeRule()
    private val heard = ArrayList<String>()

    private fun show() = compose.setContent { LazyColumn(Modifier.size(300.dp)) {
        item { Box(Modifier.size(300.dp).combinedClickable(onLongClick = { heard += "long" }) { heard += "one" }.countsTaps(Unit, { heard += "two" }, { heard += "only two" }) { heard += "three" }.testTag("row")) {
            Box(Modifier.size(60.dp).clickable { heard += "link" }) } }
        item { Box(Modifier.size(900.dp)) } } }
    /** What was heard besides single taps, once nothing more can come. */
    private fun after(touch: TouchInjectionScope.() -> Unit): List<String> { heard.clear(); compose.onNodeWithTag("row").performTouchInput(touch); compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle(); return heard.filter { it != "one" } }
    private fun TouchInjectionScope.taps(vararg waits: Long) { click(); waits.forEach { advanceEventTime(it); click() } }

    @Test fun twoTapsAreToldAtOnceAndAgainWhenNoThirdCame() {
        show(); assertEquals(listOf("two", "only two"), after { taps(100) }); assertEquals("Each is a tap all the same", 2, heard.count { it == "one" })
    }
    @Test fun threeTapsAreNotTwo() { show(); assertEquals(listOf("two", "three"), after { taps(100, 100) }) }
    @Test fun aFourthTapBeginsAnew() { show(); assertEquals(listOf("two", "three"), after { taps(100, 100, 100) }); assertEquals(listOf("two", "three", "two", "only two"), after { taps(100, 100, 100, 100) }) }
    @Test fun slowTapsAreSingleOnes() { show(); assertEquals(emptyList<String>(), after { taps(600, 600) }); assertEquals(3, heard.size) }
    @Test fun aLinkKeepsItsTaps() { show(); assertEquals(listOf("link", "link"), after { click(Offset(5f, 5f)); advanceEventTime(100); click(Offset(5f, 5f)) }) }
    @Test fun aHeldFingerIsNoTap() { show(); assertEquals(listOf("long"), after { click(); advanceEventTime(100); down(center); advanceEventTime(900); up() }) }
    @Test fun scrollingAfterTwoTapsStillLikes() { show(); assertEquals(listOf("two", "only two"), after { taps(100); advanceEventTime(100); down(center); repeat(10) { moveBy(Offset(0f, -12f)) }; up() }) }

    @Test fun speedsStandInTwoRowsWhileTheyFit() {
        assertEquals("A phone 360 dp wide", 7, inRow(320f, 40f, 4f, 14)); assertEquals("Never fewer rows", 7, inRow(900f, 40f, 4f, 14)); assertEquals("An odd one more above", 7, inRow(900f, 40f, 4f, 13))
        assertEquals("Large letters", 5, inRow(320f, 60f, 4f, 14)); assertEquals(1, inRow(30f, 60f, 4f, 14))
    }
}
