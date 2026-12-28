package com.musicglass.personal.watch

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.count
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The intro of Riff 1.0: a film seen once, that opens on the choice between the two sides. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class IntroTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val screens = listOf(16f / 9, 2f, 2.167f, 2.33f)
    @Before fun fresh() { context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().commit(); compose.mainClock.autoAdvance = false }

    @Test fun itEndsWhereTheChooserStands() = screens.forEach { tall -> val open = chooserPlaces(tall, 1f, 0f, null, 0f, 0f)
        listOf(Intro.LANDED - .0005f, Intro.LANDED, Intro.DONE).forEach { t -> val now = Intro.places(t, tall); assertArrayEquals(open.listen, now.listen, .01f); assertArrayEquals(open.watch, now.watch, .01f); assertEquals(open.shift, now.shift, .01f) } }
    @Test fun theFilmIsWholeUntilTheBladeHasRunAndThenLeavesTheScreen() = screens.forEach { tall -> assertEquals(0f, Intro.apart(Intro.PART, tall), 0f); var before = 0f; var t = Intro.PART
        while (t < Intro.LANDED) { val now = Intro.apart(t, tall); assertTrue("$t", now >= before); before = now; t += .02f }
        // The farthest corner of a half from the slant, in halves of the width.
        assertTrue(Intro.apart(Intro.LANDED, tall) > .33f + .944f * tall) }
    @Test fun oneWordAtATimeAndTheNameLast() { Intro.WHEN.zipWithNext { a, b -> assertTrue(a.second + Intro.WORD_GOES < b.first) }; assertTrue(Intro.WHEN.last().second < Intro.BURST); assertTrue(Intro.NAMED < Intro.CUT); assertEquals(0f, Intro.names(Intro.PART), 0f); assertEquals(1f, Intro.names(Intro.DONE), 0f) }
    @Test fun withoutAnIntroItIsTheChooserAlone() { val motion = ChooserMotion(); assertTrue(motion.intro >= Intro.DONE); assertEquals(1f, Intro.names(motion.intro), 0f); assertEquals(0f, Intro.flash(motion.intro), .001f) }
    @Test fun theFilmLeadsTheWordsOnlyWhileItRuns() { val motion = ChooserMotion(0f); assertNull(motion.told(5L)); motion.filmAt = 3_000_000; motion.filmShown = 1_000_000_000
        assertEquals(3.05f, motion.told(1_050_000_000)!!, .001f); assertNull("It stands still", motion.told(2_000_000_000)) }

    private fun sides() = compose.setContent { WatchSides({ Box(Modifier.fillMaxSize().testTag("listen")) }) { Box(Modifier.fillMaxSize().testTag("page")) } }
    @Test fun theFirstStartPlaysItOverTheChoiceAndSkipOpensTheChoice() { sides(); compose.mainClock.advanceTimeBy(300)
        assertEquals(1, compose.count("intro_film")); assertEquals("The choice stands behind it", 1, compose.count("side_chooser")); assertEquals("The app is put together later", 0, compose.count("listen")); compose.onNodeWithTag("intro_skip").performClick(); compose.mainClock.advanceTimeBy(2_500)
        assertEquals(0, compose.count("intro_film")); assertEquals(0, compose.count("intro_skip")); assertEquals(1, compose.count("choose_last")); assertEquals("Nor while the choice opens", 0, compose.count("listen")); compose.onNodeWithTag("choose_Watch").performClick(); compose.mainClock.advanceTimeBy(8_000)
        assertEquals(1, compose.count("page")); assertEquals("Watch has no opening of its own", 0, compose.count("intro_film")); assertFalse(asksFirst(context, WatchChoices(context))) }
    @Test fun theSideThatWasThereIsPutTogetherUnderTheChoice() { sides(); compose.mainClock.advanceTimeBy(300); compose.onNodeWithTag("intro_skip").performClick(); compose.mainClock.advanceTimeBy(2_500); assertEquals(0, compose.count("listen"))
        compose.onNodeWithTag("choose_Listen").performClick(); compose.mainClock.advanceTimeBy(700); assertEquals("It is there before the choice fades", 1, compose.count("listen")); assertEquals(1, compose.count("side_chooser")); compose.mainClock.advanceTimeBy(2_000)
        assertEquals(1, compose.count("listen")); assertEquals(0, compose.count("side_chooser")) }
    @Test fun whoHasSeenItGoesStraightToTheirSide() { context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putBoolean("side_asked", true).putString("side", "Watch").commit(); sides(); compose.mainClock.advanceTimeBy(300)
        assertEquals(0, compose.count("intro_film")); assertEquals(0, compose.count("side_chooser")); assertEquals(1, compose.count("page")) }

    private fun chooser(motion: ChooserMotion) = compose.setContent { SideChooser(null, false, false, motion, onChosen = { false }, last = true) {} }
    @Test fun aPhoneThatCannotPlayItIsAskedWithoutIt() { val motion = ChooserMotion(0f); chooser(motion); compose.mainClock.advanceTimeBy(500); assertTrue(motion.busy); compose.runOnUiThread { motion.filmless = true }; compose.mainClock.advanceTimeBy(2_500); assertFalse(motion.busy); assertTrue(motion.intro >= Intro.DONE) }
    @Test fun itsWordsComeInTheirTurnAndGoWithTheFilm() { val motion = ChooserMotion(0f); chooser(motion); compose.mainClock.advanceTimeBy(100); assertEquals("It waits for its first picture", 0f, motion.intro, 0f)
        compose.runOnUiThread { motion.filmed = true; motion.intro = Intro.WHEN[0].first + .1f }; compose.mainClock.advanceTimeBy(100); assertEquals(1, compose.count("intro_word")); assertEquals(0, compose.count("intro_name"))
        compose.runOnUiThread { motion.intro = Intro.NAMED + .1f }; compose.mainClock.advanceTimeBy(100); assertEquals(1, compose.count("intro_name")); assertTrue(motion.busy)
        compose.runOnUiThread { motion.intro = Intro.CUT }; compose.mainClock.advanceTimeBy(2_000); assertEquals(0, compose.count("intro_name")); assertFalse(motion.busy) }
}
