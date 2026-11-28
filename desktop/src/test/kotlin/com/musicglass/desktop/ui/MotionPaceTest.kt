package com.musicglass.desktop

import androidx.compose.animation.core.TweenSpec
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Recovery R4.23 + desktop 0.50.0 tightening: Calm vs Quick vs Reduced motion durations. */
class MotionPaceTest {
    @Test fun quickMakesScreenAndPlayerPacesTheCatalogueValues() {
        val calm = MotionPolicy(reduced = false, scale = 1f)
        val calmScreen = GlassMotion.timed<Float>(GlassMotion.screenMs, calm) as TweenSpec
        assertEquals(200, calmScreen.durationMillis, "screenMs 200 at Calm")
        val calmOpen = GlassMotion.player<Float>(true, calm) as TweenSpec
        assertEquals(300, calmOpen.durationMillis, "playerOpenMs 300 at Calm")
        val calmClose = GlassMotion.player<Float>(false, calm) as TweenSpec
        assertEquals(260, calmClose.durationMillis, "playerCloseMs 260 at Calm")

        val quick = MotionPolicy(reduced = false, scale = .7f)
        val screen = GlassMotion.timed<Float>(GlassMotion.screenMs, quick) as TweenSpec
        assertEquals(140, screen.durationMillis, "screenMs 200 at Quick")
        val open = GlassMotion.player<Float>(true, quick) as TweenSpec
        assertEquals(210, open.durationMillis, "playerOpenMs 300 at Quick")
        val reduced = GlassMotion.timed<Float>(GlassMotion.screenMs, MotionPolicy(true, 1f))
        assertTrue(reduced !is TweenSpec, "reduced snaps instead of tweening")
    }
}
