package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.*

class RiffInteractionTest {
    @Test fun hoverChangesPixelsWithoutRecomposingRowContent() {
        var compositions=0
        val scene=ImageComposeScene(200,100,Density(1f),Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(true,1f)) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    Box(Modifier.size(100.dp,40.dp).riffHover(HoverKind.Row)){SideEffect{compositions++}}
                }
            }
        }
        try {
            fun render(nanos:Long){Snapshot.sendApplyNotifications();scene.render(nanos).close()}
            scene.sendPointerEvent(PointerEventType.Move,Offset(-10f,-10f));repeat(4){render(it*16_000_000L)}
            val before=compositions
            scene.sendPointerEvent(PointerEventType.Move,Offset(20f,20f));repeat(6){render(100_000_000L+it*16_000_000L)}
            assertEquals(before,compositions)
            scene.render(220_000_000L).use {image->
                val bytes=image.encodeToData()!!.use{it.bytes};val bitmap=javax.imageio.ImageIO.read(bytes.inputStream())
                assertNotEquals(0xff000000.toInt(),bitmap.getRGB(20,20),"hover must actually draw")
            }
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun dividerConvertsPhysicalPixelsToDpAndClampsBothAnchors() {
        val drag=DividerDragState();drag.begin(224f)
        assertEquals(284f,drag.move(90f,1.5f,true,180f,320f))
        assertEquals(320f,drag.move(10000f,1.5f,true,180f,320f))
        drag.begin(360f);assertEquals(300f,drag.move(90f,1.5f,false,280f,480f))
    }
}
