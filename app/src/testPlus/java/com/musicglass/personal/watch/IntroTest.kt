package com.musicglass.personal.watch

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The intro ends as the chooser itself, and says one thing at a time. */
class IntroTest {
    private val screens = listOf(16f / 9, 2f, 2.167f, 2.33f)
    @Test fun itEndsWhereTheChooserStands() = screens.forEach { tall -> val open = chooserPlaces(tall, 1f, 0f, null, 0f, 0f)
        listOf(Intro.LANDED - .001f, Intro.LANDED, Intro.DONE).forEach { t -> val now = Intro.places(t, tall); assertArrayEquals(open.listen, now.listen, .01f); assertArrayEquals(open.watch, now.watch, .01f); assertEquals(open.shift, now.shift, .01f) } }
    @Test fun onePictureFillsTheScreenUntilTheHalvesPart() = screens.forEach { tall -> val reach = .33f + .944f * tall
        assertTrue(Intro.places(3f, tall).shift < -reach); assertTrue(Intro.places(11f, tall).shift > reach); assertTrue(Intro.places(Intro.TO_BOTH, tall).shift > reach) }
    @Test fun theMiddleIsTheSky() { assertTrue(Intro.inSky(6.5f)); assertTrue(!Intro.inSky(Intro.TO_SKY)); assertTrue(!Intro.inSky(Intro.TO_WATCH)) }
    @Test fun oneLineAtATime() { val seen = mutableListOf<IntroLine>(); var t = 0f
        while (t < Intro.DONE) { val now = IntroLine.entries.filter { t > it.from && t < it.to + .35f }; assertTrue("$now at $t", now.size <= 1); IntroLine.at(t)?.let { if (seen.lastOrNull() != it) seen += it }; t += .05f }
        assertEquals(IntroLine.entries.toList(), seen); assertNull(IntroLine.at(Intro.TO_BOTH + .5f)) }
    @Test fun theNamesComeLast() { assertEquals(0f, Intro.names(Intro.TO_BOTH), 0f); assertEquals(1f, Intro.names(Intro.DONE), 0f) }
    @Test fun theMeteorsFitAndAreGoneAtTheEnd() { val lights = MeteorLights(); var most = 0; var t = 0f
        while (t < Intro.DONE) { lights.clear(); Intro.lights(lights, t, false); most = maxOf(most, lights.count); if (t < 3.9f || t > 9.8f) assertEquals(0, lights.count); t += .05f }
        assertTrue("$most", most in 300 until MeteorLights.MOST) }
    @Test fun everyHitWakesThePlanetAndTheCameraNeverEntersIt() { val world = Intro.World(); var before = -1f
        for (s in listOf(.9f, 1.5f, 2.05f, 2.6f, 3.6f)) { world.at(Intro.TO_SKY + s); assertTrue("$s", world.awake > before); before = world.awake }; assertEquals(1f, before, .02f)
        var t = Intro.TO_SKY; while (t < Intro.TO_WATCH) { world.at(t); val c = world.planet; assertTrue("$t", c[0] * c[0] + c[1] * c[1] + c[2] * c[2] > 1.2f); t += .02f } }
    @Test fun aMoonIsHiddenOnlyBehindThePlanet() { val world = Intro.World(); world.at(Intro.TO_SKY + 2.5f); assertTrue(world.hides(0f, .2f, 1.5f)); assertTrue(!world.hides(0f, 0f, -1.5f)); assertTrue(!world.hides(1.5f, 0f, 0f)) }
    @Test fun withoutAnIntroItIsTheChooserAlone() { val motion = ChooserMotion(); assertTrue(motion.intro >= Intro.DONE); assertEquals(1f, Intro.names(motion.intro), 0f); assertEquals(0f, Intro.flash(motion.intro), .001f) }
}
