package com.musicglass.desktop

import com.google.zxing.RGBLuminanceSource
import java.awt.datatransfer.*
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

internal const val BLEND_IMAGE_BYTES=16L*1024*1024
internal const val BLEND_IMAGE_PIXELS=16L*1024*1024
internal sealed interface BlendImage {
    data class FileImage(val file:File):BlendImage
    data class Bitmap(val image:BufferedImage):BlendImage
}
private fun checkBlendDimensions(width:Int,height:Int){require(width in 1..8192&&height in 1..8192&&width.toLong()*height<=BLEND_IMAGE_PIXELS){"Code image is too large"}}
/** Header bounds are checked before allocating a decoded raster. Nothing is opened as a URL. */
internal fun readBlendImage(input:BlendImage):BlendRead {
    val image=when(input){
        is BlendImage.Bitmap->input.image.also{checkBlendDimensions(it.width,it.height)}
        is BlendImage.FileImage->{
            require(input.file.isFile&&input.file.length() in 1..BLEND_IMAGE_BYTES){"Code image is missing or too large"}
            ImageIO.createImageInputStream(input.file).use{stream->
                val readers=ImageIO.getImageReaders(stream);require(readers.hasNext()){"Not a supported code image"};val reader=readers.next()
                try{reader.input=stream;checkBlendDimensions(reader.getWidth(0),reader.getHeight(0));reader.read(0)}finally{reader.dispose()}
            }
        }
    }
    val pixels=image.getRGB(0,0,image.width,image.height,null,0,image.width)
    val text=readQr(RGBLuminanceSource(image.width,image.height,pixels))?:return BlendRead.Refused(BlendCodeProblem.NotABlend)
    return decodeBlend(text)
}
/** Only local image files or an already decoded bitmap; text/URLs and lazy image producers are never evaluated. */
internal fun blendTransferImage(data:Transferable):BlendImage? {
    if(data.isDataFlavorSupported(DataFlavor.javaFileListFlavor)){
        val files=data.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>?:return null
        return (files.singleOrNull() as? File)?.let(BlendImage::FileImage)
    }
    if(data.isDataFlavorSupported(DataFlavor.imageFlavor)){
        val bitmap=data.getTransferData(DataFlavor.imageFlavor) as? BufferedImage?:return null
        checkBlendDimensions(bitmap.width,bitmap.height);return BlendImage.Bitmap(bitmap)
    }
    return null
}
internal fun pasteBlendImage(dispatch:HostCommandSink){
    java.awt.EventQueue.invokeLater{
        val image=runCatching{java.awt.Toolkit.getDefaultToolkit().systemClipboard.getContents(null)?.let(::blendTransferImage)}.getOrNull()
        dispatch(DesktopCommand.Blend(if(image==null)BlendAction.ImageProblem else BlendAction.Read(image)))
    }
}
