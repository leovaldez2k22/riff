package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

class SeekLyricUiTest {
    @Test fun draggingTheSeekBarShowsTheLineAtTheThumbAndReleaseHidesIt()=withOffscreenUi {ui->
        var seeked:Long?=null
        val scene=ImageComposeScene(800,240,Density(1f),ui){RiffTheme(true){
            PlayerTimeline(remember{mutableStateOf(0L)},100_000,{seeked=it},
                seekLyric={ms->if(ms in 30_000..45_000)"Second line" else null})
        }}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{
            fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
        }
        fun tagged(tag:String)=nodes().filter{it.config.getOrNull(SemanticsProperties.TestTag)==tag}
        try{
            frames()
            assertTrue(tagged("seek_lyric").isEmpty(),"nothing is shown before the drag")
            val bar=nodes().first{it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)!=null}
            val start=Offset(bar.boundsInRoot.left+bar.boundsInRoot.width*0.30f,bar.boundsInRoot.center.y)
            scene.sendPointerEvent(PointerEventType.Press,start,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Move,Offset(start.x+60f,start.y),buttons=PointerButtons(isPrimaryPressed=true))
            frames()
            assertEquals(1,tagged("seek_lyric").size,"the drag shows one line")
            assertTrue(scene.renderedText().any{"Second line" in it},"the lyric at the drag position")
            scene.sendPointerEvent(PointerEventType.Release,Offset(start.x+60f,start.y),buttons=PointerButtons())
            // Feature 10: while the pointer stays on the line it still says what is there; off the line, nothing.
            scene.sendPointerEvent(PointerEventType.Move,Offset(start.x+60f,230f),buttons=PointerButtons())
            frames()
            assertTrue(tagged("seek_lyric").isEmpty(),"the label goes when the pointer leaves")
            assertTrue(seeked!=null,"the release seeks")
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
