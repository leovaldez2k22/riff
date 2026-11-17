package com.musicglass.desktop

import kotlin.test.*
import org.junit.Test
import java.io.File
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import javax.imageio.ImageIO

class PaletteParityTest {
    @Test fun tenSharedImagesMatchAndroidDominantColorExactly() {
        val source=File("../app/src/main/java/com/musicglass/personal/ArtworkPalette.kt").readText().replace("\r\n","\n").substringAfter("internal fun dominantArtworkRgb")
        val reference=File("src/test/kotlin/com/musicglass/desktop/reference/AndroidArtworkPalette.kt").readText().replace("\r\n","\n").substringAfter("internal fun dominantArtworkRgb")
        assertEquals(source,reference)
        repeat(10){seed->
            val pixels=IntArray(128*128){index->0xff000000.toInt() or (((index*13+seed*31)%256) shl 16) or (((index/128*17+seed*29)%256) shl 8) or ((index*7+seed*43)%256)}
            assertEquals(com.musicglass.desktop.reference.dominantArtworkRgb(pixels),dominantArtworkRgb(pixels),"shared image $seed")
        }
        assertTrue(backdropIsWhite(List(36){0xffffffff.toInt()}));assertFalse(backdropIsWhite(List(36){0xff28d624.toInt()}))
        assertEquals(0f,backdropScrimAlpha(.2f));assertTrue(backdropScrimAlpha(1f)>.6f)
    }
    @Test fun normalTextContrastExceedsFourPointFiveOverBrightAndWhiteArtworkAtEveryQuality() {
        val prior=OffscreenGallery.output
        OffscreenGallery.output=File("../artifacts/desktop/phase5/contrast")
        try {for((cover,rgb) in listOf("white" to 0xffffffff.toInt(),"gold" to 0xffd5a548.toInt(),"green" to 0xff28d624.toInt(),"pink" to 0xffff99cc.toInt(),"dark" to 0xff151823.toInt()))for(quality in GlassQuality.entries) {
            val song=EmptyDesktopTrack.copy(id=cover,deckMesh=IntArray(36){rgb})
            val file=OffscreenGallery.renderScreen("$cover-${quality.name}",IntSize(320,160),1f) {
                CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(true,1f),LocalGlassStyle provides desktopGlassStyle(quality)) {
                    RiffShellSurface({song},quality){
                        Box(Modifier.padding(20.dp).size(140.dp,120.dp).riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)))
                        Box(Modifier.padding(start=180.dp,top=20.dp).size(120.dp,120.dp).background(Color.White.copy(alpha=.1f)))
                    }
                }
            }
            val image=ImageIO.read(file)
            for((surface,x) in listOf("main" to 10,"glass" to 90,"translucent card" to 230)) {
                val background=image.getRGB(x,80)
                for(foreground in listOf(RiffColors.muted,RiffColors.white,RiffColors.pink)) {
                    val a=backdropLight(foreground.toArgb()).toDouble();val b=backdropLight(background).toDouble()
                    val ratio=(maxOf(a,b)+.05)/(minOf(a,b)+.05)
                    assertTrue(ratio>=4.5,"$cover $quality $surface foreground=$foreground ratio=$ratio background=${background.toUInt().toString(16)}")
                }
            }
        }}finally {OffscreenGallery.output=prior}
    }
}
