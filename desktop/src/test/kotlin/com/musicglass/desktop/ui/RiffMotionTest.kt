package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.awt.image.BufferedImage
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Recovery R4.1: the motion helpers every later step reads, and the transitions they build. */
class RiffMotionTest {
    private val calm = MotionPolicy(reduced = false, scale = 1f)
    private val quick = MotionPolicy(reduced = false, scale = .7f)
    private val still = MotionPolicy(reduced = true, scale = 1f)

    @Test fun staggerWaitsAVisibleMomentBetweenSectionsAndCapsOut() {
        assertEquals(0L, stagger(0, calm))
        assertEquals(35L, stagger(1, calm))
        assertEquals(70L, stagger(2, calm))
        assertEquals(280L, stagger(20, calm), "a long list never waits more than 280 ms")
        assertEquals(24L, stagger(1, quick), "Quick is 70 % of the wait")
        assertEquals(196L, stagger(20, quick))
        assertEquals(0L, stagger(3, still), "reduced motion arrives at once")
    }

    @Test fun motionRampIsThePhonesSmoothstep() {
        assertEquals(0f, motionRamp(0f, 0f, 1f))
        assertEquals(0f, motionRamp(-1f, 0f, 1f))
        assertEquals(.5f, motionRamp(.5f, 0f, 1f), 1e-5f)
        assertEquals(1f, motionRamp(1f, 0f, 1f))
        assertEquals(1f, motionRamp(2f, 0f, 1f))
        assertEquals(0f, motionRamp(.1f, .2f, .8f), "before the window nothing has ramped")
        assertEquals(.15625f, motionRamp(.1f, 0f, .4f), 1e-6f)
    }

    @Test fun theThemePolicyCarriesTheUsersPace() {
        var scale = -1f
        var reduced = true
        val scene = ImageComposeScene(10, 10, Density(1f), Dispatchers.Unconfined) {
            RiffTheme(false, MotionPace.Quick) {
                scale = LocalMotionPolicy.current.scale
                reduced = LocalMotionPolicy.current.reduced
            }
        }
        try { scene.render(0L).close() } finally { scene.close() }
        assertEquals(.7f, scale, "Quick is 70 % of the calm pace")
        assertEquals(false, reduced)
    }

    /** The newest page's colour, found by scanning a rendered frame. */
    private fun blueBounds(frame: BufferedImage, blue: Int): Pair<Int, Int> {
        var first = -1
        var last = -1
        for (x in 0 until frame.width) {
            val rgb = frame.getRGB(x, frame.height / 2) and 0xffffff
            val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
            // The incoming page fades in over black, so it is blue-dominant before it is the exact blue.
            if (b > r + 8 && b > 12 && b > g) { if (first < 0) first = x; last = x }
        }
        return first to last
    }

    private fun renderTransition(policy: MotionPolicy, direction: Int, progress: Float, reduced: Boolean = false): BufferedImage {
        val blue = 0xFF234A75.toInt()
        val pink = 0xFF9B385A.toInt()
        val showed = mutableStateOf(false)
        val scene = ImageComposeScene(240, 120, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalMotionPolicy provides if (reduced) still else policy) {
                AnimatedContent(targetState = if (showed.value) 1 else 0,
                    transitionSpec = { RiffTransitions.page(direction, if (reduced) still else policy) }, label = "test") { page ->
                    Box(Modifier.fillMaxSize().background(if (page == 0) Color(pink) else Color(blue)))
                }
            }
        }
        try {
            var clock = 0L
            repeat(3) { Snapshot.sendApplyNotifications(); scene.render(clock).close(); clock += 16_000_000L }
            showed.value = true
            Snapshot.sendApplyNotifications()
            val targetMs = (GlassMotion.screenMs * policy.scale * progress).toLong()
            var elapsed = 0L
            while (elapsed < targetMs) { clock += 4_000_000L; scene.render(clock).close(); elapsed += 4 }
            val bytes = scene.render(clock).use { image -> image.encodeToData()!!.use { it.bytes } }
            return javax.imageio.ImageIO.read(bytes.inputStream())
        } finally { scene.close() }
    }

    @Test fun aDeeperPageSlidesInFromTheEndAndBackTheOtherWay() {
        val blue = 0xFF234A75.toInt()
        val quarter = renderTransition(calm, 1, .25f)
        val (first, last) = blueBounds(quarter, blue)
        assertNotNull(first.takeIf { it >= 0 }, "the new page is on screen a quarter of the way in")
        assertTrue(first > 0, "it arrives from the end, so its left edge has not reached the start: $first")

        val done = renderTransition(calm, 1, 1f)
        val (endFirst, endLast) = blueBounds(done, blue)
        assertEquals(0, endFirst, "arrived: the new page fills the frame")
        assertEquals(239, endLast)

        val back = renderTransition(calm, -1, .25f)
        val (backFirst, _) = blueBounds(back, blue)
        assertEquals(0, backFirst, "going back arrives from the start edge")
    }

    @Test fun reducedMotionHasNoTransition() {
        val frame = renderTransition(calm, 1, .05f, reduced = true)
        val (first, _) = blueBounds(frame, 0xFF234A75.toInt())
        assertEquals(0, first, "reduced motion swaps at once")
    }
}
