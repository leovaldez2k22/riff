package com.musicglass.desktop

import androidx.compose.animation.core.TweenSpec
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Recovery R4.23: the Quick pace scales the catalogue's durations. */
class MotionPaceTest {
    @Test fun quickMakesScreenAndPlayerPacesTheCatalogueValues() {
        val quick = MotionPolicy(reduced = false, scale = .7f)
        val screen = GlassMotion.timed<Float>(GlassMotion.screenMs, quick) as TweenSpec
        assertEquals(294, screen.durationMillis, "screenMs 420 at Quick")
        val open = GlassMotion.player<Float>(true, quick) as TweenSpec
        assertEquals(490, open.durationMillis, "playerOpenMs 700 at Quick")
        val reduced = GlassMotion.timed<Float>(GlassMotion.screenMs, MotionPolicy(true, 1f))
        assertTrue(reduced !is TweenSpec, "reduced snaps instead of tweening")
    }
}
