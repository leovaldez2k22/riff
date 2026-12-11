package com.musicglass.desktop

import java.awt.Color
import java.awt.image.BufferedImage
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** The direct pixel read (11 December 2026 profile) gives exactly what `getRGB` gave, for every image kind a cover arrives as. */
class ArtworkPixelsTest {
    private fun painted(type: Int, w: Int = 37, h: Int = 23) = BufferedImage(w, h, type).also { image ->
        for (y in 0 until h) for (x in 0 until w) image.setRGB(x, y, Color((x * 7) % 256, (y * 11) % 256, (x * y) % 256).rgb)
    }
    private fun expected(image: BufferedImage) =
        image.getRGB(0, 0, image.width, image.height, null, 0, image.width).map { it or 0xff000000.toInt() }.toIntArray()

    @Test fun everyCoverKindReadsTheSameAsGetRgb() {
        for (type in listOf(BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_BGR)) {
            val image = painted(type)
            assertContentEquals(expected(image), image.opaquePixels(), "type $type")
        }
        val sub = painted(BufferedImage.TYPE_INT_RGB, 60, 40).getSubimage(5, 7, 30, 20)
        assertContentEquals(expected(sub), sub.opaquePixels(), "a subimage of an INT_RGB picture")
        val subBgr = painted(BufferedImage.TYPE_3BYTE_BGR, 60, 40).getSubimage(5, 7, 30, 20)
        assertContentEquals(expected(subBgr), subBgr.opaquePixels(), "a subimage of a JPEG-like picture")
    }

    @Test fun readingLeavesTheImageAloneUnlessOwned() {
        val image = painted(BufferedImage.TYPE_INT_RGB)
        val before = expected(image)
        image.opaquePixels()[0] = 0
        assertContentEquals(before, expected(image))
    }

    @Test fun trimmedPixelsMatchTheSubimageOfTheOldPath() {
        // A 4:3 thumbnail with black bars above and below a 16:9 picture.
        val image = BufferedImage(160, 120, BufferedImage.TYPE_3BYTE_BGR)
        val g = image.createGraphics(); g.color = Color.BLACK; g.fillRect(0, 0, 160, 120)
        g.color = Color(200, 120, 40); g.fillRect(0, 15, 160, 90); g.dispose()
        val trimmed = image.withoutLetterboxPixels()
        val old = image.withoutLetterbox()
        assertEquals(160 to 90, trimmed.width to trimmed.height)
        assertEquals(old.width to old.height, trimmed.width to trimmed.height)
        assertContentEquals(expected(old), trimmed.pixels)
    }
}
