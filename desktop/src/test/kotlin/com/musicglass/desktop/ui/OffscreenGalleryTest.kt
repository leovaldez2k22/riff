package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import org.junit.Test
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.*

class OffscreenGalleryTest {
    @Test fun rendersPhysicalPixelDimensionsWithoutCreatingAWindow() {
        val prior=OffscreenGallery.output
        val directory=Files.createTempDirectory("riff-gallery-test").toFile()
        try {
            OffscreenGallery.output=directory
            val file=OffscreenGallery.renderScreen("density",IntSize(80,60),1.5f){Box(Modifier.fillMaxSize().background(Color.Black))}
            val image=ImageIO.read(file);assertEquals(120,image.width);assertEquals(90,image.height)
            assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally {OffscreenGallery.output=prior;directory.deleteRecursively()}
    }
}
