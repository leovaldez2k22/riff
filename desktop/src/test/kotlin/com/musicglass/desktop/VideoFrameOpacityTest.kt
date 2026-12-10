package com.musicglass.desktop

import androidx.compose.ui.graphics.toPixelMap
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Owner's bug round, 10 December 2026 (RA2): a frame whose fourth bytes are 0 draws opaque, not added to what lies under it. */
class VideoFrameOpacityTest {
    @Test fun aFrameWithClearAlphaBytesIsOpaque() {
        // 2x1 BGRX: blue and red, alpha bytes 0 as Media Foundation leaves them.
        val pixels = byteArrayOf(255.toByte(), 0, 0, 0, 0, 0, 255.toByte(), 0)
        val image = assertNotNull(bgraToImageBitmap(pixels, 2, 1)).toPixelMap()
        assertEquals(1f, image[0, 0].alpha); assertEquals(1f, image[0, 0].blue)
        assertEquals(1f, image[1, 0].alpha); assertEquals(1f, image[1, 0].red)
    }
}
