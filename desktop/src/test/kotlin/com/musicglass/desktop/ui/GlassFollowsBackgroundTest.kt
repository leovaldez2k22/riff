@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import java.awt.image.BufferedImage
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner, 10 December 2026: no glass on desktop. A floating surface (the rail, the player bar, pop-ups) is opaque, so the
 * page moving under it never shows through, and it takes a little of the playing cover's colour instead. A surface
 * inside a page is a see-through film, so the cover behind it still shows, without reading any backdrop.
 */
class GlassFollowsBackgroundTest {
    private fun song(argb: Int, key: String) = FixtureTracks.all.first().copy(artworkKey = key,
        deckMesh = deckMesh(IntArray(36) { argb }), dominantColor = Color(argb))

    private fun BufferedImage.mean(x0: Int, y0: Int, x1: Int, y1: Int): Triple<Int, Int, Int> {
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (x in x0 until x1) for (y in y0 until y1) { val p = getRGB(x, y); r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255; n++ }
        return Triple((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    @Test fun aFloatingSurfaceHidesThePageAndTakesTheCoversColour() {
        val blockX = mutableStateOf(0)
        val track = mutableStateOf(song(0xFF1E3CC8.toInt(), "blue"))
        var backdrop: RiffBackdrop? = null
        val scene = ImageComposeScene(400, 300, Density(1f), Dispatchers.Unconfined) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    RiffShellSurface({ track.value }, GlassQuality.Full, background = ShellBackground.Wash) {
                        val b = LocalRiffBackdrop.current!!; backdrop = b
                        CompositionLocalProvider(LocalSurfaceTint provides rememberSurfaceTint(track.value.dominantColor)) {
                            Box(Modifier.fillMaxSize().kyantPageSource(b)) {
                                Box(Modifier.offset(blockX.value.dp, 100.dp).size(120.dp).background(Color.White))
                            }
                            Box(Modifier.offset(220.dp, 100.dp).size(140.dp, 120.dp)
                                .riffGlass(RiffGlassRole.Chrome, readPage = true))
                        }
                    }
                }
            }
        }
        var t = 0L
        fun frame(): BufferedImage {
            var image: BufferedImage? = null
            repeat(40) {
                Snapshot.sendApplyNotifications()
                scene.render(t).use { image = javax.imageio.ImageIO.read(it.encodeToData()!!.use { d -> d.bytes }.inputStream()) }
                t += 16_666_667L
            }
            return image!!
        }
        try {
            val empty = frame()
            assertEquals(0, backdrop!!.pageReaders, "nothing reads the page")
            assertEquals(0, backdrop!!.kyantReaders, "nothing reads the window's background")
            val area = { img: BufferedImage -> img.mean(250, 130, 330, 190) }
            blockX.value = 230
            assertEquals(area(empty), area(frame()), "the page moving under an opaque surface never shows through")
            track.value = song(0xFFC83C1E.toInt(), "red")
            val red = area(frame())
            assertTrue(red.first > area(empty).first + 8, "a red cover warms the surface: ${area(empty)} -> $red")
        } finally { scene.close() }
    }
    @Test fun aSurfaceInsideAPageLetsTheCoverShowWithoutReadingIt() {
        val cover = mutableStateOf(Color(0xFFE8D020))
        var surfaces: SurfaceBackdrops? = null
        val scene = ImageComposeScene(300, 200, Density(1f), Dispatchers.Unconfined) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                        val s = rememberSurfaceBackdrops(1); surfaces = s
                        CompositionLocalProvider(LocalSurfaceBackdrops provides s) {
                            Box(Modifier.fillMaxSize()) {
                                Box(Modifier.fillMaxSize().kyantBackdropSource(s.parts[0]).background(cover.value))
                                Box(Modifier.offset(100.dp, 60.dp).size(80.dp).riffGlass(RiffGlassRole.Pill))
                            }
                        }
                    }
                }
            }
        }
        var t = 0L
        fun surface(): Triple<Int, Int, Int> {
            var image: BufferedImage? = null
            repeat(10) {
                Snapshot.sendApplyNotifications()
                scene.render(t).use { image = javax.imageio.ImageIO.read(it.encodeToData()!!.use { d -> d.bytes }.inputStream()) }
                t += 16_666_667L
            }
            return image!!.mean(125, 85, 155, 115)
        }
        try {
            val yellow = surface()
            assertEquals(0, surfaces!!.parts[0].kyantReaders, "nothing reads the cover's layer")
            cover.value = Color(0xFF2040E0)
            val blue = surface()
            assertTrue(blue.third > yellow.third + 30, "the cover still shows through the film: $yellow -> $blue")
        } finally { scene.close() }
    }
}
