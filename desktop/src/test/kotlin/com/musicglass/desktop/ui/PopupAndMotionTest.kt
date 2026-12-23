@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.*

class PopupAndMotionTest {
    private fun frame(scene:ImageComposeScene,time:Long=0L):Int {
        Snapshot.sendApplyNotifications()
        return scene.render(time).use {image->image.encodeToData()!!.use {data->javax.imageio.ImageIO.read(data.bytes.inputStream()).getRGB(50,50)}}
    }
    private fun key(scene:ImageComposeScene,key:Key,shift:Boolean=false) {
        scene.sendKeyEvent(KeyEvent(key=key,type=KeyEventType.KeyDown,isShiftPressed=shift))
    }
    @Test fun rightClickMenuHidesUnsupportedRowsAndDispatchesKeyboardSelection() {
        for(open in listOf("pointer","shift-f10","menu")) {
        val chosen=mutableListOf<String>()
        val scene=ImageComposeScene(400,300,Density(1f),Dispatchers.Unconfined) {
            RiffTheme(true) {RiffContextMenu(listOf(MenuAction("a","First"){chosen+="a"},MenuAction("hidden","Unsupported",enabled=false){chosen+="bad"},MenuAction("b","Last"){chosen+="b"})) {Box(Modifier.size(200.dp,150.dp).riffClickable{})}}
        }
        try {
            repeat(4){frame(scene,it*16_000_000L)}
            if(open=="pointer") {
                scene.sendPointerEvent(PointerEventType.Press,Offset(40f,40f),buttons=PointerButtons(isSecondaryPressed=true))
                scene.sendPointerEvent(PointerEventType.Release,Offset(40f,40f),buttons=PointerButtons())
            }else {
                key(scene,Key.Tab)
                repeat(3){frame(scene,70_000_000L+it*5_000_000L)}
                key(scene,if(open=="menu")Key.Menu else Key.F10,shift=open=="shift-f10")
            }
            repeat(4){frame(scene,100_000_000L+it*16_000_000L)}
            key(scene,Key.DirectionDown);key(scene,Key.Enter)
            assertEquals(listOf("b"),chosen,open)
        }finally {scene.close()}
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    /** Lag audit, 27 November 2026: a closed lazy menu builds nothing, however often its state changes. */
    @Test fun lazyMenuBuildsActionsOnlyWhileOpen() {
        var builds=0
        val chosen=mutableListOf<String>()
        val tick=mutableStateOf(0)
        val scene=ImageComposeScene(400,300,Density(1f),Dispatchers.Unconfined) {
            RiffTheme(true) {RiffLazyContextMenu(actions={builds++;tick.value;listOf(MenuAction("a","First"){chosen+="a"},MenuAction("b","Last"){chosen+="b"})}) {Box(Modifier.size(200.dp,150.dp).riffClickable{})}}
        }
        try {
            repeat(4){frame(scene,it*16_000_000L)}
            repeat(10){tick.value++;frame(scene,70_000_000L+it*16_000_000L)}
            assertEquals(0,builds,"a closed menu must not build its actions")
            scene.sendPointerEvent(PointerEventType.Press,Offset(40f,40f),buttons=PointerButtons(isSecondaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,Offset(40f,40f),buttons=PointerButtons())
            repeat(4){frame(scene,300_000_000L+it*16_000_000L)}
            assertTrue(builds>0,"an open menu builds its actions")
            key(scene,Key.DirectionDown);key(scene,Key.Enter)
            assertEquals(listOf("b"),chosen)
            repeat(4){frame(scene,400_000_000L+it*16_000_000L)}
            Thread.sleep(900)
            repeat(4){frame(scene,2_000_000_000L+it*16_000_000L)}
            val afterClose=builds
            repeat(10){tick.value++;frame(scene,3_000_000_000L+it*16_000_000L)}
            assertEquals(afterClose,builds,"a menu that has folded away builds nothing again")
        }finally {scene.close()}
    }
    @Test fun tooltipAppearsOnlyAfterHoverDelayWithoutAWindow() {
        val scene=ImageComposeScene(400,300,Density(1f),Dispatchers.Unconfined) {
            RiffTheme(true){Box(Modifier.fillMaxSize().background(Color.Black)){RiffTooltip("Tooltip label"){Box(Modifier.size(100.dp,40.dp).background(Color.Red))}}}
        }
        fun pixels(time:Long):ByteArray {Snapshot.sendApplyNotifications();return scene.render(time).use{it.encodeToData()!!.use{it.bytes}}}
        try {
            repeat(4){frame(scene,it*16_000_000L)}
            scene.sendPointerEvent(PointerEventType.Move,Offset(20f,20f))
            val early=pixels(100_000_000L);Thread.sleep(650)
            repeat(4){frame(scene,800_000_000L+it*16_000_000L)}
            assertFalse(early.contentEquals(pixels(900_000_000L)),"Tooltip must render after the 500ms hover delay")
        }finally {scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun captionCloseClickKeepsNativeMaximizeHitRegion() {
        val actions=mutableListOf<CaptionAction>();var maximize=java.awt.Rectangle()
        val scene=ImageComposeScene(900,100,Density(1f),Dispatchers.Unconfined) {RiffTheme(true){TitleBar(TitleBarState(mini=false,maximized=false),{actions+=it},onMaximizeBounds={maximize=it})}}
        try {
            repeat(4){frame(scene,it*16_000_000L)}
            assertEquals(46,maximize.width);assertEquals(RiffDesktop.captionRowHeight.value.toInt(),maximize.height)
            scene.sendPointerEvent(PointerEventType.Press,Offset(880f,20f),buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,Offset(880f,20f),buttons=PointerButtons())
            assertEquals(listOf(CaptionAction.Close),actions)
        }finally{scene.close()}
    }
    @Test fun routeTransitionRendersIntermediateAndFinalFramesForBothMotionPolicies() {
        for(reduced in listOf(false,true)) {
            val entry=mutableStateOf(NavEntry(WorkspaceRoute.Home,RouteArgs(),"home"))
            val scene=ImageComposeScene(120,100,Density(1f),Dispatchers.Unconfined) {
                RiffTheme(reduced){RouteHost(entry.value){shown->Box(Modifier.fillMaxSize().background(if(shown.route==WorkspaceRoute.Home)Color.Red else Color.Blue))}}
            }
            try {
                repeat(4){frame(scene,it*16_000_000L)}
                entry.value=NavEntry(WorkspaceRoute.Settings,RouteArgs(),"settings")
                // A frame every 16 ms, as a window has; the page is built on the second one and fades from the third.
                var middle=0;for(i in 0..12){val shown=frame(scene,(100+i*16)*1_000_000L);assertNotEquals(0,shown,"a blank frame at ${i*16} ms");if(i==5)middle=shown}
                val last=frame(scene,1_000_000_000L)
                assertEquals(0xff0000ff.toInt(),last)
                // R4.5: reduced motion has no transition at all, so there is no special middle frame.
                if(reduced)assertEquals(last,middle,"reduced motion swaps at once") else assertNotEquals(last,middle,"the transition is visible mid-way")
            }finally{scene.close()}
        }
    }
}
