@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Wave B verification for 0.50.0 Track 3:
 * - UI-12/UI-17: one Library table whose rows have unique keys and animate between orders; duplicate provider ids never
 *   collide.
 * - UI-14: the artwork memory cache keeps canonical size buckets and answers a smaller request from a larger one.
 * - UI-15: opaque artwork conversion keeps exact pixels and rejects translucent input without an aliasing scratch.
 * - UI-19: Liked Music keeps one cap-sized bitmap and rasterizes off the event thread.
 * - Phase 1.6: the OS coordinator warms the next queue entry's cover without holding back the published snapshot.
 */
class WaveBListsAndArtworkTest {
    @get:Rule val temp = TemporaryFolder()

    private fun png(width:Int,height:Int,type:Int=BufferedImage.TYPE_INT_RGB,argb:(Int,Int)->Int):ByteArray {
        val image=BufferedImage(width,height,type)
        for(y in 0 until height)for(x in 0 until width)image.setRGB(x,y,argb(x,y))
        return ByteArrayOutputStream().also{ImageIO.write(image,"png",it)}.toByteArray()
    }

    @Test fun artworkCacheSnapsToBucketsAndReusesALargerBitmap()=runBlocking {
        val cache=temp.newFolder("buckets");val repo=ArtworkRepository(cache,temp.newFolder("buckets-incoming"))
        assertEquals(setOf(128,256,512),listOf(96,128,160,240,256,384,512).map(::artworkBucketPixels).toSet())
        assertEquals(1200,artworkBucketPixels(700));assertEquals(1200,artworkBucketPixels(2048))
        val key=repo.ingest(png(640,640){x,y->0xFF000000.toInt() or (x shl 8) or y}).key
        val small=repo.bitmap(key,96)!!
        assertSame(small,repo.bitmap(key,128)!!,"96 and 128 share the 128 bucket (one decode)")
        val card=repo.bitmap(key,160)!!
        assertSame(card,repo.bitmap(key,256)!!,"160 and 256 share the 256 bucket")
        val medium=repo.bitmap(key,320)!!
        assertSame(medium,repo.bitmap(key,512)!!,"320 and 512 share the 512 bucket")
        assertNotSame(small,card)
        assertNotSame(card,medium)
        assertEquals(3,repo.memoryEntries(key),"six requested sizes cost three entries")
        repo.bitmap(key,1200)
        assertEquals(4,repo.memoryEntries(key),"the fourth canonical bucket is the ceiling")
        // A cover decoded once at 512 answers a 96 or 240 request without decoding again.
        val other=repo.ingest(png(320,320){_,_->0xFF334455.toInt()}).key
        val big=repo.bitmap(other,512)!!
        assertSame(big,repo.cachedBitmap(other,96),"a larger cached bucket serves a smaller request")
        assertSame(big,repo.cachedBitmap(other,240),"a larger cached bucket serves a 240 request")
        assertEquals(1,repo.memoryEntries(other))
    }

    @Test fun artworkConversionKeepsExactOpaquePixelsAndRejectsTranslucency() {
        val red=opaqueArtworkBitmap(IntArray(64*64){0xFFCC2233.toInt()},64,64)
        val blue=opaqueArtworkBitmap(IntArray(64*64){0xFF2233CC.toInt()},64,64)
        val pixels=IntArray(64*64).also{red.readPixels(it)}
        assertEquals(0xFFCC2233.toInt(),pixels.first(),"the first bitmap keeps its pixels after the scratch is lent again")
        assertEquals(0xFFCC2233.toInt(),pixels.last())
        val bluePixels=IntArray(64*64).also{blue.readPixels(it)}
        assertEquals(0xFF2233CC.toInt(),bluePixels.first())
        assertFailsWith<IllegalArgumentException>{
            opaqueArtworkBitmap(intArrayOf(0x12345678),1,1)
        }
    }

    @Test fun ingestedRgbaCoversDecodeOpaque()=runBlocking {
        val cache=temp.newFolder("rgba");val repo=ArtworkRepository(cache,temp.newFolder("rgba-incoming"))
        // A translucent corner: the artwork path draws it over the fallback colour and hands Skia opaque pixels.
        val rgba=png(64,64,BufferedImage.TYPE_INT_ARGB){x,y->if(x<8&&y<8)0x40123456 else 0xFF778899.toInt()}
        val key=repo.ingest(rgba).key
        val image=repo.bitmap(key,128)!!
        val pixels=IntArray(image.width*image.height).also{image.readPixels(it)}
        assertTrue(pixels.all{it ushr 24==255},"no translucent pixel survives the artwork conversion")
    }

    @Test fun likedMusicKeepsOneCapSizedBitmapAndRasterizesOffTheEventThread()=runBlocking {
        val cap=likedMusicArt(512)
        assertEquals(512,cap.width)
        assertSame(cap,likedMusicArt(900),"a larger surface scales the one cap-sized bitmap")
        assertSame(cap,likedMusicArt(2048))
        val small=likedMusicArt(173)
        assertEquals(173,small.width)
        assertEquals(173,small.height)
        val onEdt=withContext(Dispatchers.Default){
            likedMusicArt(174)
            likedMusicRasterizedOnEdt
        }
        assertEquals(false,onEdt,"the cover is rasterized off the AWT event thread")
    }

    @Test fun theCoordinatorWarmsTheNextQueuesArtworkWithoutBlockingPublication()=runBlocking {
        val cache=temp.newFolder("os-art")
        val repo=ArtworkRepository(cache,temp.newFolder("os-incoming"))
        val firstKey=repo.ingest(png(64,64){_,_->0xFF112233.toInt()}).key
        val nextKey=repo.ingest(png(64,64){_,_->0xFF445566.toInt()}).key
        val first=FixtureTracks.cinnamonGirl.copy(id="one",title="One",artworkKey=firstKey,artworkUrl=null)
        val next=FixtureTracks.cinnamonGirl.copy(id="two",title="Two",artworkKey=nextKey,artworkUrl=null)
        val state=MutableStateFlow(HostSnapshot(currentEntryId="one",currentTrack=first,isPlaying=true,
            queueEntries=listOf(QueueEntry("one",first),QueueEntry("two",next))))
        val clock=MutableStateFlow(PlaybackClock(entryId="one",positionMs=0))
        val session=Session()
        val coordinator=DesktopOSCoordinator({},state,clock,session=session,tray=Tray(),power=Power(),shortcuts=Shortcuts(),
            artwork=repo,dispatcher=Dispatchers.Unconfined)
        try {
            // The snapshot goes out before any artwork work has finished.
            assertTrue(session.published.isNotEmpty(),"the current state is published at once")
            assertEquals("One",session.published.first().title)
            val export=File(File(cache,"media-session"),"$nextKey.png")
            withTimeout(10_000){
                while(repo.cachedBitmap(nextKey,512)==null||!export.isFile)delay(20)
            }
            assertTrue(export.isFile,"the next cover's session PNG is ready before it plays")
            assertEquals("One",session.published.first().title,"warm-up never replaced the published track")
        } finally { coordinator.close() }
    }

    private class Session:WindowsMediaSession {
        val events=MutableSharedFlow<MediaRequest>(extraBufferCapacity=8)
        override val requests=events
        override val capability=MutableStateFlow<MediaCapability>(MediaCapability.Unbound)
        val published=java.util.concurrent.CopyOnWriteArrayList<WindowsMediaSnapshot>()
        override fun bind(hwnd:Long) {}
        override fun publish(snapshot:WindowsMediaSnapshot) { published.add(snapshot) }
        override fun setArtwork(file:File?,generation:Long) {}
        override fun close() {}
    }
    private class Tray:TrayAdapter {
        var closed=false
        override fun initTray(title:String,listener:TrayListener) {}
        override fun updateTooltip(tooltip:String) {}
        override fun updatePlaybackStatus(status:OSPlaybackStatus) {}
        override fun isSupported()=true
        override fun removeTray() {}
        override fun close(){closed=true}
    }
    private class Power:PowerAdapter {
        override fun requestPlaybackExecution(enable:Boolean)=true
        override fun close() {}
    }
    private class Shortcuts:GlobalShortcutsAdapter {
        override fun registerShortcut(id:Int,name:String,modifiers:Int,keyCode:Int,action:()->Unit):ShortcutResult=
            ShortcutResult.Success(id,name)
        override fun unregisterShortcut(id:Int) {}
        override fun unregisterAll() {}
        override fun close() {}
    }
}
