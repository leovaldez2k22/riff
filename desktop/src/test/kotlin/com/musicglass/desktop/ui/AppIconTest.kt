package com.musicglass.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * PLAN.md Task 15.3: renders all 16 icon designs in Rose and Silver at 16, 32, and 256 px and
 * verifies non-empty distinct output and multi-size window icon generation.
 */
class AppIconTest {
    @Test
    fun allSixteenDesignsRenderCleanlyInRoseAndSilverAtAllRequiredSizes() {
        val presets = listOf(AccentPreset.Rose, AccentPreset.Silver)
        val sizes = listOf(16, 32, 256)
        val designDigests = mutableMapOf<IconDesign, Long>()

        for (design in IconDesign.entries) {
            for (preset in presets) {
                for (size in sizes) {
                    val img = AppIcon.renderImage(design, preset, size)
                    assertEquals(size, img.width)
                    assertEquals(size, img.height)
                    var opaquePixels = 0
                    var checksum = 1L
                    for (y in 0 until size step maxOf(1, size / 16)) {
                        for (x in 0 until size step maxOf(1, size / 16)) {
                            val argb = img.getRGB(x, y)
                            if ((argb ushr 24) > 200) opaquePixels++
                            checksum = checksum * 31L + argb.toLong()
                        }
                    }
                    assertTrue(opaquePixels > 0, "Expected opaque pixels for $design / $preset @ ${size}px")
                    if (preset == AccentPreset.Rose && size == 256) {
                        designDigests[design] = checksum
                    }
                }
            }
            val roseCenter = AppIcon.renderImage(design, AccentPreset.Rose, 64)
            val silverCenter = AppIcon.renderImage(design, AccentPreset.Silver, 64)
            assertNotEquals(
                pixelHash(roseCenter),
                pixelHash(silverCenter),
                "Rose and Silver renders should differ for $design",
            )
        }

        assertEquals(
            IconDesign.entries.size,
            designDigests.values.toSet().size,
            "All 16 icon designs should produce distinct 256px renders",
        )
    }

    @Test
    fun windowImagesProvidesStandardWindowsTaskbarSizes() {
        val images = AppIcon.windowImages(IconDesign.Duotone, AccentPreset.Indigo)
        assertEquals(listOf(16, 24, 32, 48, 64, 128, 256), images.map { it.width })
        assertEquals(images.map { it.width }, images.map { it.height })
    }

    @Test
    fun defaultWindowIconUsesMoreOfTheTileForTheRoseWaves() {
        val icon = AppIcon.renderImage(IconDesign.A, AccentPreset.Rose, 128)
        val rose = AccentPreset.Rose.icon.toInt()
        val ribbonColumns = (0 until icon.width).filter { x ->
            (0 until icon.height).any { y -> icon.getRGB(x, y) == rose }
        }
        assertTrue(ribbonColumns.last() - ribbonColumns.first() >= 95, "ribbons occupy at least three quarters of the tile")
    }

    private fun pixelHash(img: java.awt.image.BufferedImage): Long {
        var h = 7L
        for (y in 0 until img.height step 2) {
            for (x in 0 until img.width step 2) {
                h = h * 31L + img.getRGB(x, y).toLong()
            }
        }
        return h
    }
}
