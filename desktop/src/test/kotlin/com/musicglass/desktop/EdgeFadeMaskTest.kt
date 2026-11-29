package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Bitmap
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R1.9: the stage edge fade lowers the content's alpha so the backdrop shows through. It used to paint black
 * over the content, which left dark bands over the ambient backdrop. Content and backdrop share one colour here, so any
 * darkening at the edges can only come from the fade painting a colour of its own. Offscreen, no window.
 */
class EdgeFadeMaskTest {
    @Test fun playerArtworkBlendsIntoTheSameBackdropOnBothSidesOfTheSplit() = withOffscreenUi { ui ->
        val strength = mutableFloatStateOf(0f)
        val scene = ImageComposeScene(300, 100, Density(1f), ui) {
            Box(Modifier.fillMaxSize().background(Color.Blue)) {
                Box(Modifier.size(240.dp, 100.dp).playerArtworkEdgeFade { strength.floatValue }.background(Color.Red))
            }
        }
        try {
            fun edgeAt(amount: Float, timeNanos: Long): Int {
                strength.floatValue = amount
                Snapshot.sendApplyNotifications()
                return scene.render(timeNanos).use { image ->
                    Bitmap.makeFromImage(image).use { it.getColor(239, 50) }
                }
            }
            assertEquals(0xFFFF0000.toInt(), edgeAt(0f, 0L), "the flying cover has an opaque edge")
            val half = edgeAt(.5f, 16_000_000L)
            assertTrue(((half ushr 16) and 0xff) in 115..140 && (half and 0xff) in 115..140, "the edge fades halfway")
            strength.floatValue = 1f
            Snapshot.sendApplyNotifications()
            scene.render(32_000_000L).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    assertEquals(0xFFFF0000.toInt(), bitmap.getColor(150, 50), "the cover starts sharp")
                    val middle = bitmap.getColor(204, 50)
                    assertTrue(((middle ushr 16) and 0xff) in 115..140, "cover is visible halfway through")
                    assertTrue((middle and 0xff) in 115..140, "backdrop is also visible halfway through")
                    val backdrop = bitmap.getColor(240, 50)
                    assertEquals(0xFF0000FF.toInt(), backdrop, "the backdrop stays opaque")
                    assertEquals(backdrop, bitmap.getColor(239, 50), "no colour jump at the split")
                }
            }
        } finally {
            scene.close()
        }
    }

    @Test fun edgesRevealTheBackdropInsteadOfDarkeningIt() = withOffscreenUi { ui ->
        val backdrop = Color(0xFFFF5EAC)
        val scene = ImageComposeScene(200, 400, Density(1f), ui) {
            Box(Modifier.fillMaxSize().background(backdrop)) { Box(Modifier.fillMaxSize().riffEdgeFade().background(backdrop)) }
        }
        try {
            val image = scene.render(0)
            val bitmap = Bitmap.makeFromImage(image)
            for (y in listOf(0, 2, 200, 397, 399)) {
                val argb = bitmap.getColor(100, y)
                val r = (argb shr 16) and 0xff; val g = (argb shr 8) and 0xff; val b = argb and 0xff
                assertTrue(r >= 0xFC && g in 0x5B..0x61 && b in 0xA9..0xAF, "row $y should keep the backdrop colour, got #%06x".format(argb and 0xffffff))
            }
            image.close()
        } finally {
            scene.close()
        }
    }
}
