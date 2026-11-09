package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class LyricsFollowTest {
    private class Rig:AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-view-").toFile()
        val document=LyricsDocument("Fixture","",List(100){i->LyricLine(i*1000L,(i+1)*1000L,"Line $i",knownEnd=true)})
        val song=FixtureTracks.all.first()
        private val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{
            object:PcmOutput{
                override val sampleRate=48000;override val channels=2
                override fun write(samples:FloatArray,offsetFrames:Int,frames:Int)=frames
                override fun setPlaying(playing:Boolean){}
                override fun reset(){}
                override fun presentedFrames()=0L
                override fun close(){}
            }
        },TestDecoderFactory,analysisDirectory=File(root,"analysis"))})
        val host=DesktopHost(bridge,root,initialState=HostSnapshot(queueEntries=listOf(QueueEntry("q",song)),currentEntryId="q",currentTrack=song,playbackPositionMs=30000,
            lyricsState=LyricsLoadState.Loaded(document,offsetMs=200),lyricsTrackId=song.id,lyricsTrackScope=song.scope),describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()})
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        fun idle(){host.awaitIdle().get(20,TimeUnit.SECONDS)}
        init{idle()}
        override fun close(){host.close();root.deleteRecursively()}
    }
    private fun nodes(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::nodes)
    private fun textNodes(scene:ImageComposeScene)=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.filter{it.config.getOrNull(SemanticsProperties.Text)!=null}
    private fun text(node:SemanticsNode)=node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(""){it.text}
    private fun tap(scene:ImageComposeScene,node:SemanticsNode){
        scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
        scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())
    }
    @Test fun actualViewRequestsFramesOnlyWhileVisiblePlayingAndTimed()=withOffscreenUi{ui->for(surface in LyricsSurface.entries)Rig().use{rig->
        var visible by mutableStateOf(true);var frame=0L;val requests=AtomicInteger();val position=mutableLongStateOf(30000)
        val source=LyricsFrameSource{requests.incrementAndGet();ComposeLyricsFrameSource.nextFrameNanos()}
        val scene=ImageComposeScene(800,760,Density(1f),ui){CompositionLocalProvider(LocalDesktopHost provides rig.host,LocalLyricsVisible provides visible){RiffTheme(true){
            LyricsView(rig.song,position,{},source,surface)
        }}}
        suspend fun frames(count:Int=6){repeat(count){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_000_000).close()}}
        try{
            frames();assertEquals(0,requests.get(),"Paused lyrics must not request even one frame")
            rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();frames();assertTrue(requests.get()>0)
            visible=false;frames(2);val hidden=requests.get();frames();assertEquals(hidden,requests.get(),"A hidden view must cancel its frame wait")
            visible=true;frames();assertTrue(requests.get()>hidden)
            rig.host.dispatch(DesktopCommand.SetPlaying(false));rig.idle();frames(2);val paused=requests.get();frames();assertEquals(paused,requests.get())
            rig.context.enqueue{rig.context.mutableState.value=rig.context.snapshot.copy(lyricsState=LyricsLoadState.Loaded(LyricsDocument("Plain","",listOf(LyricLine(-1,-1,"Plain text")))))};rig.idle()
            rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();frames(2);val plain=requests.get();frames();assertEquals(plain,requests.get(),"Untimed text needs no lyric frame clock")
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }}
    @Test fun wheelScrollBreaksFollowWhilePressAndLineTapKeepOrRestoreIt()=withOffscreenUi{ui->Rig().use{rig->
        var frame=0L;val seeks=mutableListOf<Long>();val position=mutableLongStateOf(30000)
        val scene=ImageComposeScene(800,760,Density(1f),ui){CompositionLocalProvider(LocalDesktopHost provides rig.host){RiffTheme(true){
            val state by rig.host.state.collectAsState()
            LyricsView(state.currentTrack,position,{seeks+=it;rig.host.dispatch(DesktopCommand.SeekTo(it))})
        }}}
        suspend fun frames(count:Int=8){repeat(count){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_000_000).close()}}
        fun line(value:String)=textNodes(scene).first{text(it)==value}
        fun following()=scene.renderedText().none{it=="Resume follow"}
        try{
            frames();assertTrue(following(),"Initial automatic centering must not break follow")
            val active=line("Line 30")
            scene.sendPointerEvent(PointerEventType.Press,active.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));frames(2)
            assertTrue(following(),"A press alone is not a scroll")
            scene.sendPointerEvent(PointerEventType.Release,active.boundsInRoot.center,buttons=PointerButtons());rig.idle();frames()
            assertEquals(29800,seeks.last());assertTrue(following())
            scene.sendPointerEvent(PointerEventType.Scroll,Offset(400f,420f),scrollDelta=Offset(0f,5f));frames()
            assertFalse(following(),"A consumed wheel scroll must break follow")
            val target=textNodes(scene).first{text(it).startsWith("Line ")&&it.boundsInRoot.top>200f&&it.boundsInRoot.bottom<680f}
            val index=text(target).removePrefix("Line ").toInt();tap(scene,target);rig.idle();frames()
            assertEquals((index*1000L-200).coerceAtLeast(0),seeks.last());assertTrue(following(),"A line tap seeks and restores follow")
            scene.sendPointerEvent(PointerEventType.Scroll,Offset(400f,420f),scrollDelta=Offset(0f,5f));frames();assertFalse(following())
            tap(scene,line("Resume follow"));frames();assertTrue(following())
            scene.sendPointerEvent(PointerEventType.Press,Offset(796f,300f),buttons=PointerButtons(isPrimaryPressed=true));frames(2)
            scene.sendPointerEvent(PointerEventType.Move,Offset(796f,450f),buttons=PointerButtons(isPrimaryPressed=true));frames()
            scene.sendPointerEvent(PointerEventType.Release,Offset(796f,450f),buttons=PointerButtons());frames()
            assertFalse(following(),"Dragging the scrollbar is also a real user scroll")
            rig.context.enqueue{
                val next=rig.song.copy(id="next-track")
                rig.context.mutableState.value=rig.context.snapshot.copy(currentTrack=next,queueEntries=listOf(QueueEntry("q",next)),lyricsTrackId=next.id,lyricsTrackScope=next.scope)
            };rig.idle();frames();assertTrue(following(),"A new track starts following again")
            val file=File("../artifacts/desktop/phase8-follow/panel.png").apply{parentFile.mkdirs()}
            scene.render(++frame*16_000_000).use{image->image.encodeToData()!!.use{file.writeBytes(it.bytes)}}
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }}
    @Test fun pausedSeekCentersTheEarliestOverlappingLineWithoutBreakingFollow()=withOffscreenUi{ui->Rig().use{rig->
        var frame=0L;val position=mutableLongStateOf(30000)
        val overlapping=rig.document.copy(lines=rig.document.lines.mapIndexed{index,line->if(index==30)line.copy(endMs=35000)else line})
        rig.context.enqueue{rig.context.mutableState.value=rig.context.snapshot.copy(lyricsState=LyricsLoadState.Loaded(overlapping,offsetMs=200))};rig.idle()
        val scene=ImageComposeScene(800,760,Density(1f),ui){CompositionLocalProvider(LocalDesktopHost provides rig.host){RiffTheme(true){LyricsView(rig.song,position,{})}}}
        suspend fun frames(){repeat(10){Snapshot.sendApplyNotifications();yield();scene.render(++frame*16_000_000).close()}}
        try{
            frames();rig.host.dispatch(DesktopCommand.SeekTo(33000));rig.idle();position.longValue=33000;frames()
            val first=textNodes(scene).first{text(it)=="Line 30"}
            val list=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.first{it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!=null}
            val expected=list.boundsInRoot.top+list.boundsInRoot.height/3
            assertTrue(kotlin.math.abs(first.boundsInRoot.top-expected)<40,"Earliest overlapping line should sit one third down: ${first.boundsInRoot.top}, expected $expected")
            assertFalse(scene.renderedText().contains("Resume follow"))
        }finally{scene.close()}
    }}
}
