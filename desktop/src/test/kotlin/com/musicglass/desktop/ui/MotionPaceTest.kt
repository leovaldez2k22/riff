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
        assertEquals(220, calmScreen.durationMillis, "screenMs at Calm")
        val calmOpen = GlassMotion.player<Float>(true, calm) as TweenSpec
        assertEquals(380, calmOpen.durationMillis, "playerOpenMs at Calm")
        val calmClose = GlassMotion.player<Float>(false, calm) as TweenSpec
        assertEquals(280, calmClose.durationMillis, "playerCloseMs at Calm")

        val quick = MotionPolicy(reduced = false, scale = .7f)
        val screen = GlassMotion.timed<Float>(GlassMotion.screenMs, quick) as TweenSpec
        assertEquals(154, screen.durationMillis, "screenMs at Quick")
        val open = GlassMotion.player<Float>(true, quick) as TweenSpec
        assertEquals(266, open.durationMillis, "playerOpenMs at Quick")
        val reduced = GlassMotion.timed<Float>(GlassMotion.screenMs, MotionPolicy(true, 1f))
        assertTrue(reduced !is TweenSpec, "reduced snaps instead of tweening")
    }
}
