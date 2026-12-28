package com.musicglass.personal

import android.graphics.Color as AndroidColor
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Pinch zoom (owner, 12 December 2026): the video surface is zoomed with its own view scale, inside a box the size of the
 * fit picture, as in NativeSongVideo. This checks on a device that the zoomed surface is shown past that box (cut only by
 * the screen), not cropped to it, which no JVM test can show. No playback, no sound.
 */
@RunWith(AndroidJUnit4::class)
class ZoomedSurfaceDeviceTest {
    @get:Rule val compose = createComposeRule()

    @android.annotation.SuppressLint("UnusedBoxWithConstraintsScope") // As the player lays it out.
    @Test fun aZoomedVideoSurfaceShowsPastItsFitBox() {
        val drawn = CountDownLatch(1)
        lateinit var surface: SurfaceView
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                BoxWithConstraints(Modifier.align(Alignment.Center).size(120.dp, 60.dp), contentAlignment = Alignment.Center) {
                    AndroidView(factory = { context ->
                        SurfaceView(context).also { view ->
                            surface = view
                            view.holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    holder.lockCanvas()?.let { it.drawColor(AndroidColor.RED); holder.unlockCanvasAndPost(it) }; drawn.countDown()
                                }
                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                                override fun surfaceDestroyed(holder: SurfaceHolder) {}
                            })
                        }
                    }, modifier = Modifier.requiredSize(120.dp, 60.dp))
                }
            }
        }
        assertTrue("the surface was drawn", drawn.await(10, TimeUnit.SECONDS))
        compose.runOnUiThread { surface.scaleX = 2f; surface.scaleY = 2f }
        compose.waitForIdle(); Thread.sleep(800)
        val shot = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        val cx = shot.width / 2; val cy = shot.height / 2
        fun red(x: Int, y: Int) = shot.getPixel(x, y).let { AndroidColor.red(it) > 200 && AndroidColor.green(it) < 60 }
        assertTrue("the middle is the surface", red(cx, cy))
        // 90 dp right of the middle is outside the 120 dp box but inside the surface scaled to 240 dp.
        val outside = cx + (90 * density).toInt()
        assertTrue("the zoomed surface shows past its fit box", red(outside, cy))
        // 140 dp right is past the scaled surface: still black.
        assertTrue("and stops where the zoomed surface ends", !red(cx + (140 * density).toInt(), cy))
    }
}
