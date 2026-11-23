package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner, 13 Nov: the bottom tabs' pill behaves as Kyant's LiquidBottomTabs does. */
class KyantTabMotionTest {
    // A 1000 px wide bar: four tabs of 200 px, Search's centre at 920 px; 160 px tall; pill 10 px inside.
    private fun motion(selected: Int = 0, reduced: Boolean = false) = KyantTabMotion().apply {
        layout(200f, 1000f, 160f, 920f, 160f, 10f, 10f, selected, reduced)
    }
    private fun KyantTabMotion.run(seconds: Float) { var t = 0f; while (t < seconds) { step(1f / 120f); t += 1f / 120f } }

    @Test fun touchingThePillPressesItAtOnceAndTouchingElsewhereDoesNot() {
        val m = motion()
        assertFalse("Library is not the pill", m.down(700f))
        m.run(.2f); assertEquals(0f, m.frame().press, .001f)
        assertTrue(m.down(100f))
        m.run(.1f)
        assertTrue("most of the way in a tenth of a second (Kyant's critically damped 1000 spring)", m.frame().press > .8f)
        m.run(.1f)
        val f = m.frame()
        assertEquals(1f, f.press, .02f)
        assertTrue("it grows toward 78/56 on its jelly springs", f.scaleX > 1.2f && f.scaleY > 1.2f)
        assertEquals("the glow comes up while held", 1f, f.glow, .3f)
    }

    @Test fun draggingMovesItATabPerTabWidthAndLettingGoPicksTheNearest() {
        val m = motion()
        m.down(100f); m.run(.05f)
        for (x in 110..340 step 10) { m.move(x.toFloat()); m.step(1f / 120f) }
        val moving = m.frame()
        assertTrue("it follows the finger", moving.centerX > 250f)
        assertTrue("the bar is nudged the way it is dragged", moving.panelShift > 0f)
        assertEquals("over Podcasts", 1, m.hovered())
        assertEquals(1, m.up())
        m.run(.02f)
        assertTrue("still pressed until it is nearly home", m.frame().press > .5f)
        m.run(.8f)
        val home = m.frame()
        assertEquals(300f, home.centerX, 1f)
        assertEquals("then it lets go", 0f, home.press, .01f)
        assertEquals(1f, home.scaleX, .01f); assertEquals(1f, home.scaleY, .01f)
        assertEquals("the bar comes back", 0f, home.panelShift, .1f)
        assertFalse(m.moving)
    }

    @Test fun aTappedTabMakesThePillPopGlideAndSettle() {
        val m = motion()
        m.select(3)
        m.step(1f / 120f); m.step(1f / 120f)
        assertTrue("it pops as it sets off", m.frame().press > 0f)
        var peak = 0f
        repeat(120) { m.step(1f / 120f); peak = maxOf(peak, m.frame().press) }
        assertTrue("pressed on the way", peak > .5f)
        val f = m.frame()
        assertEquals(700f, f.centerX, 1f); assertEquals(0f, f.press, .01f)
    }

    @Test fun searchIsTheFifthStop() {
        val m = motion()
        m.select(4); m.run(1f)
        assertEquals(920f, m.frame().centerX, 1f)
        assertEquals("the Search pill is the button's size less the inset", 140f, m.frame().width, .5f)
    }

    @Test fun speedStretchesItTheWayKyantsDoes() {
        val m = motion()
        m.down(100f); m.run(.1f)
        var widest = 0f
        for (x in 100..700 step 40) { m.move(x.toFloat()); m.step(1f / 120f); widest = maxOf(widest, m.frame().scaleX / m.frame().scaleY) }
        assertTrue("moving right it widens and flattens", widest > 1.02f)
    }

    @Test fun reducedMotionHoldsStill() {
        val m = motion(reduced = true)
        assertFalse(m.down(100f))
        m.select(2); m.step(1f / 60f)
        val f = m.frame()
        assertEquals(500f, f.centerX, .01f); assertEquals(0f, f.press, 0f)
        assertFalse(m.moving)
    }
}
