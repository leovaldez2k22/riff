package com.musicglass.desktop

import kotlin.test.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class SessionArtworkTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun exportsStayLocalBoundedAndDoNotFetchProviderUrls()=runBlocking {
        val cache=folder.newFolder("cache");val repo=ArtworkRepository(cache,folder.newFolder("incoming"))
        val keys=mutableListOf<String>()
        repeat(6) {index ->
            val image=BufferedImage(8,8,BufferedImage.TYPE_INT_RGB)
            image.setRGB(0,0,index*100000)
            val bytes=ByteArrayOutputStream().also {ImageIO.write(image,"png",it)}.toByteArray()
            val cached=repo.ingest(bytes);keys.add(cached.key)
            val exported=assertNotNull(repo.exportForSession(cached.key))
            assertTrue(exported.canonicalPath.startsWith(File(cache,"media-session").canonicalPath+File.separator))
            assertTrue(exported.name.endsWith(".png"))
            val decoded=assertNotNull(ImageIO.read(exported))
            assertEquals(cached.width,decoded.width);assertEquals(cached.height,decoded.height)
            assertTrue(exported.length() in 1..16L*1024*1024)
        }
        assertEquals(4,File(cache,"media-session").listFiles()!!.size)
        assertEquals(0L,repo.networkFetches.get())
        assertFailsWith<IllegalArgumentException>{repo.exportForSession("../outside")}
        assertNull(repo.exportForSession("f".repeat(64)))
    }
}
