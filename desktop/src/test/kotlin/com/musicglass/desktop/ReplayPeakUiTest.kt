package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

class ReplayPeakUiTest {
    @Test fun thePillAndMarkAppearOnlyAfterTheFiveSecondLookupAndClickJumps()=withOffscreenUi {ui->
        ReplayRig().use {r->
            val commands=mutableListOf<DesktopCommand>()
            val scene=ImageComposeScene(800,240,Density(1f),ui){RiffTheme(true){
                val snapshot by r.host.state.collectAsState();val target=snapshot.replayTarget()
                PlayerTimeline(rememberPlaybackPosition(r.host.clock),r.song.durationMs,{},target?.positionMs,target?.let{{commands+=DesktopCommand.JumpToReplayPeak(it)}})
            }}
            var frame=0L
            suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000L).close();delay(10)}}
            fun nodes():List<SemanticsNode>{
                fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
                return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
            }
            try{
                frames();r.feed(4000);frames();assertEquals(0,r.asked.get());assertTrue(nodes().none{it.config.getOrNull(SemanticsProperties.TestTag)=="replay_peak_mark"})
                r.feed(5000);r.await{r.host.snapshot.replayTarget()!=null};frames()
                assertTrue("Most replayed · 1:00" in scene.renderedText());assertEquals(1,nodes().count{it.config.getOrNull(SemanticsProperties.TestTag)=="replay_peak_mark"})
                val pill=nodes().first{it.config.getOrNull(SemanticsProperties.TestTag)=="replay_peak"}
                scene.sendPointerEvent(PointerEventType.Press,pill.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,pill.boundsInRoot.center,buttons=PointerButtons())
                frames();assertEquals(DesktopCommand.JumpToReplayPeak(r.host.snapshot.replayTarget()!!),commands.single())
                r.feed(0,entry="local",track=r.song.copy(id="local:next"));r.await{r.host.snapshot.replayTarget()==null};frames()
                assertFalse(scene.renderedText().any{it.startsWith("Most replayed")});assertTrue(nodes().none{it.config.getOrNull(SemanticsProperties.TestTag)=="replay_peak_mark"})
            }finally{scene.close()}
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun fullPlayerKeepsBothTimeLabelsAndPeakVisibleAtNarrowAndWideSizes()=withOffscreenUi {ui->
        for(size in listOf(androidx.compose.ui.unit.IntSize(800,600),androidx.compose.ui.unit.IntSize(1280,800))){
            val song=FixtureTracks.all.first().copy(id="youtube:Ab-_12345cd",durationMs=200000)
            val target=ReplayPeakState("entry",song.scope,song.id,60000)
            val scene=ImageComposeScene(size.width,size.height,Density(1f),ui){RiffTheme(true){NowPlayingStage(NowPlayingState(song,null,null,false,false,false,"entry",null,null,0,false,target),remember{mutableStateOf(30000L)},{})}}
            fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            try{repeat(10){Snapshot.sendApplyNotifications();scene.render(it*16000000L).close();delay(10)}
                val nodes=scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
                for(text in listOf("0:30","3:20","Most replayed · 1:00")){
                    val node=nodes.first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{line->line.text==text}}
                    assertTrue(node.boundsInRoot.height>=10f,"$text must remain visible at $size: ${node.boundsInRoot}")
                    assertTrue(node.boundsInRoot.bottom<=size.height)
                }
            }finally{scene.close()}
        }
    }
}
