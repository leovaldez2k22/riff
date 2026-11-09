package com.musicglass.desktop

import com.musicglass.desktop.automix.TransitionHints
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** Actual mixer/worker configuration on generated test PCM and memory output; no Native audio acceptance. */
class SilenceMixerContractTest {
    private class Rig(val acquired:Boolean=true,val crossfade:Boolean=false,val repeat:RepeatMode=RepeatMode.Off,
        val hints:TransitionHints=TransitionHints(),val queueSize:Int=2,val seekMs:Long=5000,val hidden:Boolean=false,val quietStartMs:Long=7000,val enabled:Boolean=true):AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-silence-mixer-").toFile()
        val file=File(root,"acquired-test.media").apply{writeText("Owned synthetic decoder descriptor")}
        val anchors=CopyOnWriteArrayList<AudioEvent.ClockAnchor>()
        val faults=CopyOnWriteArrayList<AudioEvent.Fault>()
        val analysisOpens=AtomicInteger()
        private fun decoder(source:String):PcmDecoder {
            val analysis=File(source).isAbsolute
            if(analysis)analysisOpens.incrementAndGet()
            val outgoing=analysis||source=="out"
            return if(outgoing)SilenceFixtureDecoder(10000,{ms->if(ms<quietStartMs||(hidden&&ms in 9500L..9699L)).5f else 0f},analysisFile=file.takeIf{acquired})
                else SilenceFixtureDecoder(10000,{.5f})
        }
        val mixer=DesktopDualDeckMixer({TestPcmOutput()},PcmDecoderFactory(::decoder),onClockAnchor={anchors+=it},onFault={faults+=it},analysisDirectory=root)
        init{
            mixer.prepareSource("out","out",hints=hints)
            if(queueSize>1)mixer.prepareSource("in","in")
            mixer.configureSkipEndSilence(enabled)
            mixer.loadQueue(listOf("out","in").take(queueSize),startPositionMs=seekMs,crossfade=crossfade,repeat=repeat)
        }
        fun await(what:String,condition:()->Boolean){val end=System.nanoTime()+15_000_000_000;while(!condition()){
            check(System.nanoTime()<end){"Timed out: $what; diagnostics=${mixer.diagnostics()}, anchors=${anchors.takeLast(3)}, faults=$faults"};Thread.sleep(5)
        }}
        fun facts()=mixer.diagnostics()
        fun analysed(){await("acquired tail"){facts()["silenceAudibleEndMs"]?.jsonPrimitive?.longOrNull!=null}}
        fun playToIncoming():AudioEvent.ClockAnchor{
            mixer.setPlaying(true);await("incoming output"){anchors.any{it.currentEntryId=="in"}}
            assertTrue(faults.isEmpty(),faults.toString())
            return anchors.first{it.currentEntryId=="in"}
        }
        override fun close(){try{mixer.close()}finally{root.deleteRecursively()}}
    }
    @Test fun acquiredTailSkipsAtTheLastSoundPlusMarginWithoutCrossfade(){
        Rig().use{rig->rig.analysed();assertEquals(7300,rig.facts().getValue("silenceAudibleEndMs").jsonPrimitive.long)
            val next=rig.playToIncoming();assertEquals(2300,next.presentation?.startedAtFrame?.div(48))
            assertEquals(1,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)
            assertTrue(rig.facts().getValue("lastSilenceSkip").jsonPrimitive.content.contains("path=a"))
            assertTrue(rig.analysisOpens.get()>0)}
        assertFalse(NativeAudioState.loaded)
    }
    @Test fun plainFadeEndsAtTheAcquiredAudibleEndAndKeepsMetadataDuration(){
        Rig(crossfade=true).use{rig->rig.analysed();val next=rig.playToIncoming()
            val incoming=rig.anchors.first{it.presentation?.entryId=="in"}
            assertEquals(300,incoming.presentation?.startedAtFrame?.div(48))
            assertTrue(next.contentPositionMs>=2000,"$next")
            assertTrue(rig.facts().getValue("lastSilenceSkip").jsonPrimitive.content.contains("at=7300"))
            assertEquals(10000,rig.mixer.getDurationMs())}
    }
    @Test fun anUnacquiredStreamUsesTheLiveWatchWithoutOpeningAnAnalysisDecoder(){
        Rig(acquired=false,quietStartMs=8000).use{rig->val next=rig.playToIncoming()
            assertTrue(checkNotNull(next.presentation).startedAtFrame/48 in 4500..4550,"$next")
            assertEquals(0,rig.analysisOpens.get())
            assertTrue(rig.facts().getValue("lastSilenceSkip").jsonPrimitive.content.contains("path=b"))}
    }
    @Test fun aKnownHiddenTrackSuppressesTheLiveWatchAndKeepsItsLaterSound(){
        Rig(hidden=true).use{rig->rig.analysed();assertEquals(10000,rig.facts().getValue("silenceAudibleEndMs").jsonPrimitive.long)
            val next=rig.playToIncoming();assertTrue(next.samplesRendered/48>=5000,"$next")
            assertEquals(0,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)}
    }
    @Test fun seekingIntoTheQuietKeepsItForBothAcquiredAndLivePaths(){
        for(acquired in listOf(false,true))Rig(acquired=acquired,seekMs=8000).use{rig->
            if(acquired)rig.analysed()
            val next=rig.playToIncoming();assertTrue(next.samplesRendered/48>=2000,"$next")
            assertEquals(0,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)}
    }
    @Test fun classicalEpisodeRepeatOneLastItemAndSleepGuardsDoNotStartTailAnalysis(){
        for(hints in listOf(TransitionHints(classical=true),TransitionHints(isMusic=false)))Rig(hints=hints).use{rig->
            val next=rig.playToIncoming();assertTrue(next.samplesRendered/48>=5000)
            assertEquals(0,rig.analysisOpens.get());assertEquals(0,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)}
        Rig(repeat=RepeatMode.One).use{rig->
            rig.mixer.setPlaying(true);rig.await("repeat cycle"){rig.anchors.any{(it.presentation?.cycle?:0)>0}}
            assertEquals(0,rig.analysisOpens.get());assertEquals(0,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)}
        Rig(queueSize=1).use{rig->rig.mixer.setPlaying(true);rig.await("last item drained"){!rig.mixer.isPlaying()}
            assertEquals(0,rig.analysisOpens.get());assertEquals(0,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)}
        Rig().use{rig->rig.mixer.configureSleep(SleepPlan(SleepMode.Tracks,songsLeft=1));rig.mixer.setPlaying(true)
            rig.await("sleep song drained"){!rig.mixer.isPlaying()}
            assertEquals(0,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)}
    }
    @Test fun enablingDuringAStartedPlainBlendKeepsItsOriginalTiming(){
        Rig(crossfade=true,enabled=false).use{rig->
            rig.mixer.setPlaying(true)
            rig.await("original incoming start"){rig.anchors.any{it.presentation?.entryId=="in"}}
            val incoming=rig.anchors.first{it.presentation?.entryId=="in"}
            assertEquals(3000,incoming.presentation?.startedAtFrame?.div(48))
            assertTrue(rig.facts().getValue("blendStarted").jsonPrimitive.boolean)
            rig.mixer.configureSkipEndSilence(true)
            rig.await("original primary handoff"){rig.anchors.any{it.currentEntryId=="in"}}
            assertEquals(incoming.presentation?.startedAtFrame,rig.anchors.last().presentation?.startedAtFrame)
            assertEquals(0,rig.facts().getValue("silenceSkipCount").jsonPrimitive.long)
        }
    }
    @Test fun idleWireConfigurationReportsEnabledWithoutInitializingNativeAudio(){
        val command=AudioCommand.SetSkipEndSilence(77,true)
        val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),command)
        assertEquals(command,AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes.toByteArray()))))
        val root=kotlin.io.path.createTempDirectory("riff-silence-idle-").toFile()
        try{DesktopAudioRuntime({},{TestPcmOutput()},TestDecoderFactory,analysisDirectory=root).use{runtime->
            assertTrue(runtime.execute(command).success)
            val result=runtime.execute(AudioCommand.QueryDiagnostics(78));assertTrue(result.success)
            val facts=Json.parseToJsonElement(checkNotNull(result.details)).jsonObject
            assertTrue(facts.getValue("skipEndSilence").jsonPrimitive.boolean)
            assertFalse(facts.getValue("nativeBackendLoaded").jsonPrimitive.boolean)
            assertEquals(0,facts.getValue("nativeSinks").jsonPrimitive.int)
        }}finally{root.deleteRecursively()}
    }
}
