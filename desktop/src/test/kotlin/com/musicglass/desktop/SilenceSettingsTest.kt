package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.*

class SilenceSettingsTest {
    @Test fun actualPlaybackControlStartsOffAndDispatchesItsDurablePreference()=withOffscreenUi{ui->
        val sent=mutableListOf<DesktopCommand>()
        var state by mutableStateOf(DesktopSettings())
        val scene=ImageComposeScene(1200,1000,Density(1f),ui){RiffTheme(true){RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){SettingsStage(state,{command->
            sent+=command;if(command is DesktopCommand.SetSkipEndSilence)state=state.copy(skipEndSilence=command.enabled)
        })}}}
        var frame=0L
        suspend fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000).close();yield()}}
        fun nodes(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::nodes)
        fun click(text:String){
            val node=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.first{it.config.getOrNull(SemanticsProperties.Text)?.any{it.text==text}==true}
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())
        }
        try{
            frames();click("Playback");frames()
            val off="Skip silence at the end of songs: Off"
            assertTrue(scene.renderedText().contains(off));click(off);frames()
            assertEquals(DesktopCommand.SetSkipEndSilence(true),sent.last())
            assertTrue(scene.renderedText().contains("Skip silence at the end of songs: On"))
            val file=File("../artifacts/desktop/phase7-silence/settings-on.png").apply{parentFile.mkdirs()}
            scene.render(frame*16_000_000).use{image->image.encodeToData()!!.use{file.writeBytes(it.bytes)}}
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun hostToggleIsOneCommandWithoutLoadingOrMovingTheQueue(){
        val root=kotlin.io.path.createTempDirectory("riff-silence-host-").toFile()
        val sent=java.util.concurrent.CopyOnWriteArrayList<AudioCommand>()
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory,analysisDirectory=File(root,"analysis"))},onCommand={sent+=it})
        val entries=FixtureTracks.all.take(2).mapIndexed{i,song->QueueEntry("entry-$i",song)}
        try{DesktopHost(bridge,root,initialState=HostSnapshot(queueEntries=entries,currentEntryId=entries[0].queueId,currentTrack=entries[0].song,playbackPositionMs=1234),
            describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()}).use{host->
            host.awaitIdle().get(20,TimeUnit.SECONDS);val before=host.snapshot;sent.clear()
            host.dispatch(DesktopCommand.SetSkipEndSilence(true));host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals(1,sent.size);assertTrue(assertIs<AudioCommand.SetSkipEndSilence>(sent.single()).enabled)
            assertEquals(before.queueEntries,host.snapshot.queueEntries);assertEquals(before.queueRevision,host.snapshot.queueRevision)
            assertEquals(before.playbackPositionMs,host.snapshot.playbackPositionMs);assertEquals(before.playWhenReady,host.snapshot.playWhenReady)
            assertTrue(host.snapshot.skipEndSilence)
        }}finally{root.deleteRecursively()}
    }
}
