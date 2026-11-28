package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*
import java.nio.file.Files
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class PlayerDeckTest {
    private fun frames(scene:ImageComposeScene){repeat(5){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close()}}
    @Test fun actualDeckDragsInBothMotionModesAndRejectsMissingNeighbour() {
        for(reduced in listOf(false,true)) {
            var forward=0;var backward=0;val dragging=mutableListOf<Boolean>()
            val tracks=FixtureTracks.all
            val scene=ImageComposeScene(500,500,Density(1f),Dispatchers.Unconfined) {
                RiffTheme(reduced) {PlayerDeck(tracks[0],tracks[1],tracks[2],{forward++},{backward++},{0L},{},Modifier.fillMaxSize(),onDragging={dragging+=it})}
            }
            try {
                frames(scene)
                fun drag(from:Float,to:Float) {
                    scene.sendPointerEvent(PointerEventType.Press,Offset(from,250f),buttons=PointerButtons(isPrimaryPressed=true))
                    for(i in 1..8)scene.sendPointerEvent(PointerEventType.Move,Offset(from+(to-from)*i/8,250f),buttons=PointerButtons(isPrimaryPressed=true))
                    scene.sendPointerEvent(PointerEventType.Release,Offset(to,250f),buttons=PointerButtons())
                    frames(scene)
                }
                drag(300f,140f);assertEquals(1,forward,"reduced=$reduced")
                drag(180f,340f);assertEquals(1,backward,"reduced=$reduced")
                assertTrue(dragging.contains(true));assertEquals(false,dragging.last())
            }finally{scene.close()}
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun marqueeAndRequestPolicyFollowAccessibilityAndActualSize() {
        assertEquals(1024,artworkRequestPixels(720f));assertEquals(2048,artworkRequestPixels(3000f))
        assertTrue(playerTitleScrolls(false,1f,true,false,false))
        assertFalse(playerTitleScrolls(true,1f,true,false,false))
        assertFalse(playerTitleScrolls(false,1.5f,true,false,false))
        assertFalse(playerTitleScrolls(false,1f,true,true,false))
        assertFalse(playerTitleScrolls(false,1f,true,false,true))
    }
    @Test fun thumbnailCannotSatisfyHighResolutionArtworkRequest()=runBlocking {
        val root=Files.createTempDirectory("deck-art").toFile()
        try {
            val repo=ArtworkRepository(root.resolve("cache"),root.resolve("incoming"))
            val bytes=java.io.ByteArrayOutputStream().also{ImageIO.write(BufferedImage(1400,1400,BufferedImage.TYPE_INT_RGB),"png",it)}.toByteArray()
            val cached=repo.ingest(bytes)
            assertEquals(128,repo.bitmap(cached.key,128)?.width)
            assertNull(repo.cachedBitmap(cached.key,1024))
            assertEquals(1024,repo.bitmap(cached.key,1024)?.width)
            assertEquals(128,repo.cachedBitmap(cached.key,128)?.width)
        }finally{root.deleteRecursively()}
    }
}
