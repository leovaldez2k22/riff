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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The opening of Watch tells the mockup's story, once, and lets everybody past. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class PremiereTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    @Before fun fresh() { context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().commit() }

    /** The numbers were written by the approved mockup itself: camera, what it does to the picture, and all that flies. */
    @Test fun everyMomentIsTheMockups() { val now = Premiere.Moment(); val bits = Premiere.Bits()
        javaClass.getResource("/watch/premiere_story.txt")!!.readText().trim().lines().forEach { line -> val (time, seen, many, sums, says) = line.split("|").map { it.trim() }; val t = time.toFloat(); now.at(t, .45f); bits.at(now, t, .45f)
            val mine = now.eye.from.toList() + now.eye.turn.toList() + listOf(now.eye.far, now.zoom, now.smear[0], now.smear[1], now.flash, now.dark, now.split); seen.split(" ").map(String::toFloat).forEachIndexed { n, v -> assertEquals("$t: number $n", v, mine[n], .004f) }
            says.split(" ").forEach { val (name, v) = it.split("="); assertEquals("$t: $name", v.toFloat(), now.value(name), .004f) }
            assertEquals("$t: how many fly", many.toInt().toFloat(), bits.count.toFloat(), 3f); if (bits.count > 0) { val all = bits.count * 6; val s = FloatArray(4); for (n in 0 until all) { val at = n * Premiere.Bits.STRIDE; s[0] += bits.data[at]; s[1] += bits.data[at + 1]; s[2] += bits.data[at + 4]; s[3] += bits.data[at + 7] }
                sums.split(" ").map(String::toFloat).forEachIndexed { n, v -> assertEquals("$t: sum $n", v, s[n] / all, .03f) } } } }
    @Test fun everythingThatFliesFits() { val now = Premiere.Moment(); val bits = Premiere.Bits(); var most = 0; var t = 0f; while (t < Premiere.END + 1) { now.at(t, .45f); bits.at(now, t, .45f); most = maxOf(most, bits.count); t += .04f }; assertTrue("$most", most in 900 until Premiere.Bits.MOST) }

    @Test fun itIsDueOnceAndOnlyWhereItCanBeSeen() {
        assertTrue(premiereDue(context, upright = true, still = false)); assertFalse(premiereDue(context, upright = false, still = false)); assertFalse("Less motion was asked for", premiereDue(context, upright = true, still = true))
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putBoolean("premiere_seen", true).commit(); assertFalse(premiereDue(context, upright = true, still = false))
    }

    @Test fun watchOpensUnderItAndSkippingLeadsThere() {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putBoolean("side_asked", true).putString("side", "Watch").commit(); compose.mainClock.autoAdvance = false
        compose.setContent { WatchSides({ Box(Modifier.fillMaxSize().testTag("listen")) }) { Box(Modifier.fillMaxSize().testTag("page")) } }
        compose.mainClock.advanceTimeBy(300); assertEquals(1, compose.count("premiere")); assertEquals("Watch is there already", 1, compose.count("page")); compose.onNodeWithTag("premiere_skip").performClick(); compose.mainClock.advanceTimeBy(1_000)
        assertEquals("Nothing was drawn here, so it leaves at once", 0, compose.count("premiere")); assertFalse(premiereDue(context, upright = true, still = false))
    }

    @Test fun aPhoneThatCannotDrawItIsNotKeptWaiting() { var gone = false; val motion = PremiereMotion(); compose.mainClock.autoAdvance = false; compose.setContent { PremiereShow(false, motion) { gone = true } }
        compose.mainClock.advanceTimeBy(500); assertFalse(gone); compose.runOnUiThread { motion.dark = true }; compose.mainClock.advanceTimeBy(600); assertTrue(gone) }

    @Test fun theWordsComeOneAtATimeAndSkipGoesToTheHallFirst() { var gone = false; val motion = PremiereMotion(); compose.mainClock.autoAdvance = false; compose.setContent { PremiereShow(false, motion) { gone = true } }
        compose.runOnUiThread { motion.dark = false; motion.fresh = true; motion.at = Premiere.WHEN[0].first + .1f }; compose.mainClock.advanceTimeBy(100); assertEquals(1, compose.count("premiere_word")); assertEquals(0, compose.count("premiere_name"))
        compose.onNodeWithTag("premiere_skip").performClick(); compose.mainClock.advanceTimeBy(100); assertTrue(motion.at >= Premiere.BURST - .1f); assertFalse(gone); compose.mainClock.advanceTimeBy(1_000); assertEquals(1, compose.count("premiere_name"))
        compose.onNodeWithTag("premiere_skip").performClick(); compose.mainClock.advanceTimeBy(1_200); assertTrue(gone) }
}
