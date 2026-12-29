package com.musicglass.personal.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The meteor shower's timing and where its pieces are: both ends must be the pages themselves. */
class MeteorMathTest {
    private fun rest(p: MeteorPiece, high: Float) { val c = p.corners; for (n in 0 until 4) { assertEquals(1f, c[n * 4 + 3], .001f)
        assertEquals((p.left + p.width * (n % 2)) / 180f - 1, c[n * 4], .003f); assertEquals(1 - (p.top + p.height * (n / 2)) / high * 2, c[n * 4 + 1], .003f) } }

    @Test fun aReadyPageMeansNoWaitingAndItTakesItsLength() {
        assertEquals(MeteorMoment(.5f, 0f), meteorMoment(800f, 100f)); assertEquals(1f, meteorMoment(1_600f, 100f).t, 0f)
        assertEquals(MeteorMoment(1f, 0f), meteorMoment(5_000f, 640f))
    }
    @Test fun theSkyWaitsForASlowPageButNotForever() {
        assertEquals(.4f, meteorMoment(1_000f, null).t, .001f); assertTrue(meteorMoment(1_000f, null).held > .2f)
        val late = meteorMoment(1_000f, 900f); assertEquals((640 + 100) / 1600f, late.t, .001f)
        assertFalse(meteorReleased(1_000f, false, true)); assertTrue(meteorReleased(1_440f, false, true)); assertTrue(meteorReleased(0f, true, true))
        assertFalse("the old page still stands there", meteorReleased(5_000f, false, false)); assertTrue(meteorReleased(METEOR_LAST_MS, false, false)); assertEquals(1f, meteorMoment(METEOR_MOST_MS, 1_440f).t, .001f)
        var last = -1f; for (ms in 0..2_400 step 10) { val now = meteorMoment(ms.toFloat(), 1_200f).t; assertTrue(now >= last); last = now }
    }
    @Test fun thePageStandsWholeBeforeItIsHitAndIsGoneAfter() = listOf(false, true).forEach { back ->
        val high = 780f; val show = MeteorShow(back, high); val old = show.pieces()
        assertEquals(360f * high, old.sumOf { (it.width * it.height).toDouble() }.toFloat(), 1f)
        old.forEach { assertTrue(show.leave(it, 0f)); rest(it, high); assertEquals(0f, it.round, 0f); assertFalse(show.leave(it, .8f)) }
    }
    @Test fun theNewPageLandsExactlyInItsPlace() = listOf(false, true).forEach { back ->
        val show = MeteorShow(back, 800f); show.pieces().forEach { assertFalse(show.land(it, .34f)); assertTrue(show.land(it, .98f)); rest(it, 800f); assertEquals(1f, it.alpha, 0f) }
    }
    @Test fun theLightsNeverOutgrowTheirRoom() {
        val lights = MeteorLights(); val show = MeteorShow(false, 800f); val pieces = show.pieces(); var most = 0
        for (i in 0..100) { lights.clear(); show.lights(lights, MeteorMoment(i / 100f, if (i > 40) .2f else 0f), pieces, pieces); most = maxOf(most, lights.count) }
        assertTrue("$most", most in 200 until MeteorLights.MOST); lights.clear(); assertEquals(0, lights.count)
    }
    @Test fun everyPictureHasItsMomentAndTheyStandEvenly() {
        val pace = FramePace(); val step = FramePace.STEP_NS; val first = pace.next(0L); assertEquals(step, first)
        val moments = (1..20).map { n -> pace.next(first + (n - 1) * step + n % 3 * 2_000_000L) }; assertEquals("However long each took", (1..20).map { first + it * step }, moments); assertEquals(0, pace.missed)
        val late = pace.next(moments.last() + 3 * step); assertEquals("Still on the same beat", 0L, (late - first) % step); assertTrue(late > moments.last() + 3 * step); assertEquals(1, pace.missed)
        assertEquals("Not done far ahead", 0L, pace.rests(late)); assertTrue(pace.rests(late - 3 * step) > 0)
    }
    @Test fun aScreenIsCalmOnlyAfterSeveralPicturesInTime() {
        val calm = Calm(); var at = 1L; fun after(ms: Int): Boolean { at += ms * 1_000_000L; return calm.even(at) }
        assertEquals(false, calm.even(at)); assertEquals(List(5) { false } + true, List(6) { after(16) }); assertEquals("One long wait begins it anew", false, after(300)); assertEquals(false, after(8)); repeat(4) { after(8) }; assertEquals(true, after(8))
    }
    /** The owner's screen shows 120 a second and the crossing gave it 60, which looked like a stumble (29 December 2026). */
    @Test fun everyPictureOfTheScreenGetsOneOfItsOwn() {
        assertEquals(8_333_333L, FramePace.stepOf(120f)); assertEquals(16_666_666L, FramePace.stepOf(60f)); assertEquals(11_111_111L, FramePace.stepOf(90f)); assertEquals(13_888_888L, FramePace.stepOf(144f))
        val pace = FramePace(8_333_333L); val first = pace.next(0L); assertEquals(8_333_333L, pace.next(first - 4_000_000L) - first)
        pace.slower(); val second = first + 8_333_333L; assertEquals(16_666_666L, pace.next(second - 4_000_000L) - second); assertEquals(0, pace.missed)
    }
    /** A slow graphics chip draws the chooser coarser, never below what still looks right, and a fast one draws all of it. */
    @Test fun theChooserIsAsFineAsThePhoneCanDrawInTime() {
        assertEquals(1f, chooserFine(3_000_000f, 120f), 0f); assertEquals(.5f, chooserFine(16_666_667f, 120f), .01f); assertEquals(.71f, chooserFine(16_666_667f, 60f), .01f); assertEquals(.4f, chooserFine(90_000_000f, 120f), 0f)
    }
}
