package com.musicglass.desktop

import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage

/** Rasterizes the same bounded QR matrix shown in the page; no text, URL or account identity is added. */
internal fun blendQrImage(text:String):BufferedImage {
    val matrix=blendMatrix(text)
    val scale=(768/matrix.width).coerceAtLeast(1)
    val image=BufferedImage(matrix.width*scale,matrix.height*scale,BufferedImage.TYPE_INT_RGB)
    for(y in 0 until image.height)for(x in 0 until image.width)
        image.setRGB(x,y,if(matrix[x/scale,y/scale])0xff000000.toInt()else 0xffffffff.toInt())
    return image
}
internal fun copyBlendCodeImage(text:String):Boolean=runCatching {
    val image=blendQrImage(text)
    val transferable=object:Transferable {
        override fun getTransferDataFlavors()=arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(flavor:DataFlavor)=flavor==DataFlavor.imageFlavor
        override fun getTransferData(flavor:DataFlavor):Any {
            if(!isDataFlavorSupported(flavor))throw UnsupportedFlavorException(flavor)
            return image
        }
    }
    java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable,null)
    true
}.getOrDefault(false)
