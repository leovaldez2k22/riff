package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.*

class StreamingSettingsTest {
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
