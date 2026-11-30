package com.musicglass.desktop

import kotlin.test.*
import org.junit.Test

/** Keep the cover-loading budget while exercising Android parity on varied palettes. */
class ArtworkPaletteSpeedTest {
    @Test fun thePaletteMatchesAndroidOnEveryPictureWithinTheCoverBudget() {
        val random = java.util.Random(27)
        val pictures = buildList {
            add(IntArray(16384)) // all black: the fallback keeps every pixel
            add(IntArray(16384) { 0xffffff })
            add(IntArray(0))
            repeat(150) { add(IntArray(16384) { random.nextInt() and 0xffffff }) }
            // Gradients and few colours, closer to real covers.
            repeat(50) { val a = random.nextInt() and 0xffffff; val b = random.nextInt() and 0xffffff
                add(IntArray(16384) { i -> if ((i / 128 + random.nextInt(8)) < 64) a else b }) }
        }
        for ((i, picture) in pictures.withIndex()) assertEquals(com.musicglass.desktop.reference.dominantArtworkRgb(picture), dominantArtworkRgb(picture), "picture $i")
        val cover = pictures[10]
        repeat(5) { dominantArtworkRgb(cover) }
        val start = System.nanoTime(); repeat(20) { dominantArtworkRgb(cover) }
        val ms = (System.nanoTime() - start) / 20 / 1_000_000.0
        assertTrue(ms < 25.0, "one cover's colour took $ms ms")
    }
}
