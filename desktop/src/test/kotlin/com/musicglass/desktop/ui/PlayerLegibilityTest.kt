package com.musicglass.desktop.ui

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Rect
import com.musicglass.desktop.RiffImmersive
import com.musicglass.desktop.edgeLightness
import com.musicglass.desktop.scrimDarkening
import com.musicglass.desktop.scrimSpan
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner, 20 November: the player's words were unreadable over light covers. */
class PlayerLegibilityTest {
    private fun cover(left: Color, right: Color) = ImageBitmap(64, 64).also { image ->
        val canvas = Canvas(image)
        canvas.drawRect(Rect(0f, 0f, 48f, 64f), Paint().apply { color = left })
        canvas.drawRect(Rect(48f, 0f, 64f, 64f), Paint().apply { color = right })
    }

    @Test fun aLightEdgeDarkensHarderAndSooner() {
        val white = cover(Color.Black, Color.White).edgeLightness()
        val black = cover(Color.White, Color.Black).edgeLightness()
        assertEquals(1f, white, "the mirrored right quarter decides, not the rest of the cover")
        assertEquals(0f, black)
        assertEquals(RiffImmersive.backdropDarkening, scrimDarkening(black))
        assertTrue(scrimDarkening(white) > scrimDarkening(black) && scrimSpan(white) < scrimSpan(black))
        // White words over white darkened by the light scrim keep at least 4.5:1 contrast.
        val grey = 1f - scrimDarkening(white)
        val contrast = 1.05f / (grey * grey * 1f + .05f) // sRGB grey's luminance is about its value squared
        assertTrue(contrast >= 4.5f, "contrast $contrast")
    }
}
