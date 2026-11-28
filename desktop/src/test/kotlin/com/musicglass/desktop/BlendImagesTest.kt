package com.musicglass.desktop
import java.awt.image.BufferedImage
import java.awt.datatransfer.*
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*
import org.junit.Test
internal fun blendTestIds(n:Int,start:Long=1)=List(n){unpackVideoId(start+it)}
internal fun blendTestImage(ids:List<String>):BufferedImage {
 val m=blendMatrix(encodeBlend(ids));val scale=3;val image=BufferedImage(m.width*scale,m.height*scale,BufferedImage.TYPE_INT_RGB)
 for(y in 0 until image.height)for(x in 0 until image.width)image.setRGB(x,y,if(m[x/scale,y/scale])0xff000000.toInt()else 0xffffffff.toInt())
 return image
}
class BlendImagesTest {
 @Test fun anActualDroppedPngAndPastedBitmapDecodeTheSameCode(){
  val dir=kotlin.io.path.createTempDirectory("riff-qr-").toFile()
  try{val ids=blendTestIds(100);val image=blendTestImage(ids);val file=File(dir,"friend.png");ImageIO.write(image,"png",file)
   assertEquals(BlendRead.Songs(ids),readBlendImage(BlendImage.FileImage(file)))
   assertEquals(BlendRead.Songs(ids),readBlendImage(BlendImage.Bitmap(image)))
   assertIs<DesktopCommand.Blend>(desktopDroppedFile(file));assertIs<DesktopCommand.Blend>(desktopDroppedFile(File(dir,"other.txt"),true))
  }finally{dir.deleteRecursively()}
 }
 @Test fun malformedOversizedAndNonBlendImagesAreRefused(){
  val dir=kotlin.io.path.createTempDirectory("riff-qr-bad-").toFile()
  try{
   assertFails{readBlendImage(BlendImage.FileImage(File(dir,"bad.png").apply{writeText("https://example.invalid") }))}
   val large=File(dir,"large.png");java.io.RandomAccessFile(large,"rw").use{it.setLength(BLEND_IMAGE_BYTES+1)}
   assertFails{readBlendImage(BlendImage.FileImage(large))}
   val header=File(dir,"oversized.png");ImageIO.write(BufferedImage(1,1,BufferedImage.TYPE_INT_RGB),"png",header)
   val bytes=header.readBytes();val b=java.nio.ByteBuffer.wrap(bytes);b.putInt(16,9000);b.putInt(20,9000)
   val crc=java.util.zip.CRC32().apply{update(bytes,12,17)};b.putInt(29,crc.value.toInt());header.writeBytes(bytes)
   assertFailsWith<IllegalArgumentException>{readBlendImage(BlendImage.FileImage(header))}
   assertIs<BlendRead.Refused>(readBlendImage(BlendImage.Bitmap(BufferedImage(64,64,BufferedImage.TYPE_INT_RGB))))
  }finally{dir.deleteRecursively()}
 }
 @Test fun clipboardTextIsNeverFetchedOrOpened(){
  var reads=0;val data=object:Transferable {
   override fun getTransferDataFlavors()=arrayOf(DataFlavor.stringFlavor)
   override fun isDataFlavorSupported(f:DataFlavor)=f==DataFlavor.stringFlavor
   override fun getTransferData(f:DataFlavor):Any {reads++;return "https://example.invalid"}
  }
  assertNull(blendTransferImage(data));assertEquals(0,reads)
 }
 @Test fun unsignedFutureVersionsAreNamedAndOwnIdsSurviveUnchanged(){
  val ids=blendTestIds(5);val bytes=base45Decode(encodeBlend(ids))!!;bytes[2]=255.toByte()
  assertEquals(BlendRead.Refused(BlendCodeProblem.NewerVersion),decodeBlend(base45Encode(bytes)))
  assertEquals(BlendRead.Songs(ids),decodeBlend(encodeBlend(ids)))
 }
}
