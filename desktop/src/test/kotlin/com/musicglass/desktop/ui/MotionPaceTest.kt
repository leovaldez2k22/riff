package com.musicglass.desktop

import androidx.compose.animation.core.TweenSpec
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Recovery R4.23: the Quick pace scales the catalogue's durations. */
class MotionPaceTest {
    @Test fun quickMakesScreenAndPlayerPacesTheCatalogueValues() {
        val calm = MotionPolicy(reduced = false, scale = 1f)
        val calmScreen = GlassMotion.timed<Float>(GlassMotion.screenMs, calm) as TweenSpec
        assertEquals(420, calmScreen.durationMillis, "screenMs 420 at Calm")
        val calmOpen = GlassMotion.player<Float>(true, calm) as TweenSpec
        assertEquals(700, calmOpen.durationMillis, "playerOpenMs 700 at Calm")
        val calmClose = GlassMotion.player<Float>(false, calm) as TweenSpec
        assertEquals(600, calmClose.durationMillis, "playerCloseMs 600 at Calm")

        val quick = MotionPolicy(reduced = false, scale = .7f)
        val screen = GlassMotion.timed<Float>(GlassMotion.screenMs, quick) as TweenSpec
        assertEquals(294, screen.durationMillis, "screenMs 420 at Quick")
        val open = GlassMotion.player<Float>(true, quick) as TweenSpec
        assertEquals(490, open.durationMillis, "playerOpenMs 700 at Quick")
        val reduced = GlassMotion.timed<Float>(GlassMotion.screenMs, MotionPolicy(true, 1f))
        assertTrue(reduced !is TweenSpec, "reduced snaps instead of tweening")
    }
}
