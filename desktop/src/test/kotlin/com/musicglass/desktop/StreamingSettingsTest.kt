package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.*

class StreamingSettingsTest {
    @Test fun actualPlaybackButtonsDispatchNetworkQualityAndDataSaver()=withOffscreenUi{ui->
        var state by mutableStateOf(DesktopSettings());val sent=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(1200,1200,Density(1f),ui){RiffTheme(true){RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){SettingsStage(state,{command->
            sent+=command
            if(command is DesktopCommand.SetStreamingPolicy){val p=command.policy;state=state.copy(unmeteredQuality=p.unmeteredQuality,meteredQuality=p.meteredQuality,dataSaver=p.dataSaver,cacheSizeBytes=p.cacheSizeBytes)}
        })}}}
        var frame=0L
        suspend fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000).close();yield()}}
        fun nodes(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::nodes)
        fun click(text:String){val node=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.first{it.config.getOrNull(SemanticsProperties.Text)?.any{it.text==text}==true}
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())}
        fun clickTag(tag:String){val node=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}.first{it.config.getOrNull(SemanticsProperties.TestTag)==tag}
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())}
        try{
            frames();click("Playback");frames()
            clickTag("settings_unmetered_2");frames();clickTag("settings_unmetered_0");frames()
            clickTag("settings_metered_2");frames();click("Data saver");frames()
            // Owner, 19 November 2026: no cache-size slider; Task 13.7 (M1, 23 Nov) removed explanatory paragraphs.
            val last=assertIs<DesktopCommand.SetStreamingPolicy>(sent.last()).policy
            assertEquals(DesktopStreamingPolicy(StreamQuality.High,StreamQuality.Low,true,DesktopSettings().cacheSizeBytes),last)
            assertTrue(scene.renderedText().none{"Stream cache" in it})
            assertTrue(scene.renderedText().any{"Data saver" in it})
            val file=File("../artifacts/desktop/phase7-streaming/settings.png").apply{parentFile.mkdirs()}
            scene.render(frame*16_000_000).use{image->image.encodeToData()!!.use{file.writeBytes(it.bytes)}}
        }finally{
            // Apply lazy-content disposal on the scene's UI thread before closing its owner. Closing the owner
            // directly can race pending subcomposition/RectManager cleanup after the last policy update.
            // 25 November 2026: under a loaded lane Compose itself still lost a node in that cleanup ("LayoutNode ... not
            // found in RectList") after every check above had passed. Only that teardown error is tolerated.
            try { scene.setContent {}; frames() }
            catch (error: IllegalArgumentException) { if ("not found in RectList" !in error.message.orEmpty()) throw error }
            finally { scene.close() }
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun hostAppliesOnePolicyCommandWithoutResettingOrPausingTheOpenDeck(){
        val root=kotlin.io.path.createTempDirectory("riff-policy-host-").toFile();val sent=java.util.concurrent.CopyOnWriteArrayList<AudioCommand>();val output=TestPcmOutput()
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{output},TestDecoderFactory,analysisDirectory=File(root,"analysis"))},onCommand={sent+=it})
        val queue=FixtureTracks.all.take(2).mapIndexed{i,song->QueueEntry("q$i",song)}
        try{DesktopHost(bridge,root,initialState=HostSnapshot(queueEntries=queue,currentEntryId="q0",currentTrack=queue[0].song),describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()}).use{host->
            fun idle(){host.awaitIdle().get(20,TimeUnit.SECONDS)}
            idle();host.dispatch(DesktopCommand.SetPlaying(true));idle()
            val before=host.snapshot;val anchor=assertNotNull(bridge.clockAnchor.value);val resets=output.resetCount.get();val pauses=output.setPlayingCalls.count{!it};sent.clear()
            val policy=DesktopStreamingPolicy(StreamQuality.High,StreamQuality.Low,true,512L*1024*1024)
            host.dispatch(DesktopCommand.SetStreamingPolicy(policy));idle()
            assertEquals(1,sent.size);assertEquals(policy,assertIs<AudioCommand.SetStreamingPolicy>(sent.single()).policy)
            assertEquals(before.queueEntries,host.snapshot.queueEntries);assertEquals(before.queueRevision,host.snapshot.queueRevision)
            assertEquals(anchor.timelineEpoch,bridge.clockAnchor.value?.timelineEpoch);assertEquals(resets,output.resetCount.get());assertEquals(pauses,output.setPlayingCalls.count{!it})
            assertTrue(host.snapshot.isPlaying)
            val result=bridge.sendCommand(AudioCommand.QueryDiagnostics(bridge.nextId()));val facts=Json.parseToJsonElement(assertNotNull(result.details)).jsonObject
            assertEquals("high",facts.getValue("unmeteredQuality").jsonPrimitive.content);assertEquals("low",facts.getValue("meteredQuality").jsonPrimitive.content)
            assertTrue(facts.getValue("dataSaver").jsonPrimitive.boolean);assertEquals(512L*1024*1024,facts.getValue("streamCacheSizeBytes").jsonPrimitive.long)
        }}finally{root.deleteRecursively()}
    }
}
