package com.musicglass.desktop

import com.musicglass.desktop.automix.*
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.*
import java.net.URLClassLoader
import java.util.concurrent.*
import kotlin.test.*

class BlendConfigurationTest {
    private fun encode(command:AudioCommand)=ByteArrayOutputStream().also{AudioIpcTransport.writeCommand(DataOutputStream(it),command)}.toByteArray()
    private fun decode(bytes:ByteArray)=AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes)))
    @Test fun choicesAndBoundsSurviveTheActualWireFormat() {
        for(mode in BlendMode.entries)for(length in listOf(1000,2000,12000))for(enabled in listOf(false,true)) {
            val command=AudioCommand.SetBlend(7,mode,length,enabled)
            assertEquals(command,decode(encode(command)))
        }
        for(length in listOf(Int.MIN_VALUE,999,12001,Int.MAX_VALUE)) {
            assertFailsWith<IllegalArgumentException>{encode(AudioCommand.SetBlend(7,BlendMode.Smart,length))}
            val body=ByteArrayOutputStream().also{DataOutputStream(it).apply{writeByte(AudioIpcTransport.TAG_CMD_SET_BLEND.toInt());writeLong(7);writeUTF("smart");writeInt(length);writeBoolean(true)}}.toByteArray()
            val frame=ByteArrayOutputStream().also{DataOutputStream(it).apply{writeInt(body.size);write(body)}}.toByteArray()
            assertFailsWith<IllegalArgumentException>{decode(frame)}
        }
        val body=ByteArrayOutputStream().also{DataOutputStream(it).apply{writeByte(AudioIpcTransport.TAG_CMD_SET_BLEND.toInt());writeLong(7);writeUTF("unknown");writeInt(2000);writeBoolean(true)}}.toByteArray()
        val frame=ByteArrayOutputStream().also{DataOutputStream(it).apply{writeInt(body.size);write(body)}}.toByteArray()
        assertFailsWith<IOException>{decode(frame)}
    }
    @Test fun runtimeSelectsEveryModeWhileIdleWithoutInitializingNativeAudio() {
        val root=kotlin.io.path.createTempDirectory("riff-blend-runtime-").toFile()
        try {DesktopAudioRuntime({},{TestPcmOutput()},TestDecoderFactory,analysisDirectory=root).use{runtime->
            for(mode in BlendMode.entries) {
                assertTrue(runtime.execute(AudioCommand.SetBlend(1,mode,7000,true)).success)
                val result=runtime.execute(AudioCommand.QueryDiagnostics(2));assertTrue(result.success,result.error)
                val facts=Json.parseToJsonElement(assertNotNull(result.details)).jsonObject
                assertEquals(mode.wire,facts.getValue("blendMode").jsonPrimitive.content)
                assertEquals(7000,facts.getValue("blendLengthMs").jsonPrimitive.int)
                assertTrue(facts.getValue("blendEnabled").jsonPrimitive.boolean)
                assertFalse(facts.getValue("nativeBackendLoaded").jsonPrimitive.boolean)
            }
        }} finally {root.deleteRecursively()}
    }
    @Test fun hostChoiceIsOneCommandAndPreservesQueuePositionAndIntent() {
        val root=kotlin.io.path.createTempDirectory("riff-blend-host-").toFile()
        val sent=java.util.concurrent.CopyOnWriteArrayList<AudioCommand>()
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory,analysisDirectory=File(root,"analysis"))},onCommand={sent+=it})
        val entries=FixtureTracks.all.take(3).mapIndexed{index,song->QueueEntry("entry-$index",song)}
        try {DesktopHost(bridge,root,initialState=HostSnapshot(currentTrack=entries.first().song,currentEntryId=entries.first().queueId,queueEntries=entries,playbackPositionMs=1234),describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()}).use{host->
            host.awaitIdle().get(30,TimeUnit.SECONDS);val before=host.snapshot;sent.clear()
            host.dispatch(DesktopCommand.SetBlend(BlendMode.Smart,9000,true));host.awaitIdle().get(30,TimeUnit.SECONDS)
            assertEquals(1,sent.size);val command=assertIs<AudioCommand.SetBlend>(sent.single())
            assertEquals(BlendMode.Smart,command.mode);assertEquals(9000,command.durationMs);assertTrue(command.enabled)
            assertEquals(before.queueEntries,host.snapshot.queueEntries);assertEquals(before.queueRevision,host.snapshot.queueRevision)
            assertEquals(before.playbackPositionMs,host.snapshot.playbackPositionMs);assertEquals(before.playWhenReady,host.snapshot.playWhenReady)
            assertEquals(BlendMode.Smart,host.snapshot.blendMode);assertEquals(9000,host.snapshot.blendLengthMs)
        }} finally {root.deleteRecursively()}
    }
    @Test fun lateLyricsRefreshTheCurrentPairWithoutLoadingTheQueue() {
        val root=kotlin.io.path.createTempDirectory("riff-blend-hints-").toFile()
        val sent=java.util.concurrent.CopyOnWriteArrayList<AudioCommand>()
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory,analysisDirectory=File(root,"analysis"))},onCommand={sent+=it})
        val entries=FixtureTracks.all.take(3).mapIndexed{index,song->QueueEntry("entry-$index",song)}
        val context=HostContext(bridge,root,Executor{it.run()},HostSnapshot(currentTrack=entries.first().song,currentEntryId=entries.first().queueId,queueEntries=entries),{key,_->DurableAudioSource.Provider(key)},Executor{it.run()},false,searchProvider={emptyList()})
        try {
            context.awaitIdle().get(30,TimeUnit.SECONDS);sent.clear()
            context.enqueue {
                context.mutableState.value=context.snapshot.copy(lyricsTrackId=entries.first().song.id,lyricsTrackScope=entries.first().song.scope,lyricsState=LyricsLoadState.Loaded(LyricsDocument("fixture","",listOf(LyricLine(1000,3000,"Sung words",knownEnd=true)))))
                context.refreshTransitionHints()
            }
            context.awaitIdle().get(30,TimeUnit.SECONDS)
            assertEquals(1,sent.size);val batch=assertIs<AudioCommand.PrepareSources>(sent.single())
            assertEquals(entries.take(2).map{it.queueId},batch.sources.map{it.entryId})
            assertTrue(batch.sources.first().transitionHints.vocals.isNotEmpty());assertTrue(batch.sources.last().transitionHints.vocals.isEmpty())
        } finally {context.close();root.deleteRecursively()}
    }
    @Test fun invalidSavedChoicesFallBackIndependently() {
        val settings=DesktopSettings.fromJson(buildJsonObject{put("blendMode","invalid");put("blendLengthMs",999);put("crossfade",true)})
        assertEquals(BlendMode.Crossfade,settings.blendMode);assertEquals(2000,settings.blendLengthMs);assertTrue(settings.crossfadeEnabled)
    }
    @Test fun actualIdleWorkerAcknowledgesAutomixAndReportsItWithoutLoadingNativeAudio() {
        val root=kotlin.io.path.createTempDirectory("riff-blend-worker-").toFile()
        val urls=generateSequence(javaClass.classLoader){it.parent}.filterIsInstance<URLClassLoader>().flatMap{it.urLs.asSequence()}.map{File(it.toURI()).path}.toList()
        val classpath=(urls+System.getProperty("java.class.path").split(File.pathSeparator)).distinct().joinToString(File.pathSeparator)
        val process=ProcessBuilder(File(System.getProperty("java.home"),"bin/java.exe").path,"-Xmx256m","-Djava.awt.headless=true","-Driff.data.dir=${root.path}","-cp",classpath,AudioWorkerMain::class.java.name).redirectError(File(root,"worker.log")).start()
        val reader=Executors.newSingleThreadExecutor()
        try {
            val input=DataInputStream(BufferedInputStream(process.inputStream));val output=DataOutputStream(BufferedOutputStream(process.outputStream))
            fun request(command:AudioCommand):AudioResult {
                AudioIpcTransport.writeCommand(output,command);output.flush()
                return reader.submit(Callable {
                    var result:AudioResult?=null
                    while(result==null)when(val message=AudioIpcTransport.readMessage(input)) {
                        is AudioIpcTransport.IpcMessage.Result->if(message.result.requestId==command.requestId)result=message.result
                        is AudioIpcTransport.IpcMessage.Event->Unit
                    }
                    result
                }).get(30,TimeUnit.SECONDS)
            }
            assertTrue(request(AudioCommand.Handshake(1,AudioProtocol.BUILD_ID,99)).success)
            assertTrue(request(AudioCommand.SetBlend(2,BlendMode.Automix,6000,true)).success)
            assertTrue(request(AudioCommand.SetSkipEndSilence(5,true)).success)
            assertTrue(request(AudioCommand.SetStreamingPolicy(6,DesktopStreamingPolicy(StreamQuality.High,StreamQuality.Low,true,512L*1024*1024))).success)
            assertTrue(request(AudioCommand.SetOutputDevice(7,"stable-headphones")).success)
            val response=request(AudioCommand.QueryDiagnostics(3));assertTrue(response.success,response.error)
            val facts=Json.parseToJsonElement(assertNotNull(response.details)).jsonObject
            assertEquals("stable-headphones",facts.getValue("outputDeviceId").jsonPrimitive.content)
            assertEquals("high",facts.getValue("unmeteredQuality").jsonPrimitive.content);assertEquals("low",facts.getValue("meteredQuality").jsonPrimitive.content);assertEquals(512L*1024*1024,facts.getValue("streamCacheSizeBytes").jsonPrimitive.long)
            assertTrue(facts.getValue("skipEndSilence").jsonPrimitive.boolean)
            assertEquals("automix",facts.getValue("blendMode").jsonPrimitive.content)
            assertEquals(6000,facts.getValue("blendLengthMs").jsonPrimitive.int)
            assertFalse(facts.getValue("nativeBackendLoaded").jsonPrimitive.boolean)
            assertEquals(0,facts.getValue("nativeSinks").jsonPrimitive.int)
            assertTrue(request(AudioCommand.Shutdown(4)).success)
            assertTrue(process.waitFor(10,TimeUnit.SECONDS));assertEquals(0,process.exitValue())
        } finally {
            if(process.isAlive){process.destroy();if(!process.waitFor(3,TimeUnit.SECONDS))process.destroyForcibly().waitFor(3,TimeUnit.SECONDS)}
            reader.shutdownNow();reader.awaitTermination(3,TimeUnit.SECONDS);root.deleteRecursively()
        }
    }
}
