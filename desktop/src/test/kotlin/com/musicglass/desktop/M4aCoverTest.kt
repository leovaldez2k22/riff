package com.musicglass.desktop
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import org.junit.Test
import kotlin.test.*
class M4aCoverTest {
 @Test fun validSmallCoversArePreservedAndLargeCoversAreResizedTo1200Pixels(){
    val dir=kotlin.io.path.createTempDirectory("riff-cover-").toFile()
    try{for(format in listOf("png","jpeg")){
        val small=java.io.File(dir,"small.$format");ImageIO.write(BufferedImage(24,16,BufferedImage.TYPE_INT_RGB),format,small)
        assertContentEquals(small.readBytes(),m4aCover(small))
    }
    val large=java.io.File(dir,"large.png");ImageIO.write(BufferedImage(2400,1600,BufferedImage.TYPE_INT_RGB),"png",large)
    val bytes=checkNotNull(m4aCover(large));val image=ImageIO.read(bytes.inputStream());assertTrue(image.width<=1200&&image.height<=1200);assertTrue(bytes.size<=Mp4Tags.MAX_COVER)
    assertNull(m4aCover(java.io.File(dir,"bad").apply{writeText("not an image")}));assertNull(m4aCover(null))
    }finally{dir.deleteRecursively()}
 }
}
