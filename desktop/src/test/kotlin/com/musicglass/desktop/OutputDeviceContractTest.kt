package com.musicglass.desktop

import kotlinx.serialization.json.*
import org.junit.Test
import java.io.*
import java.util.concurrent.*
import java.util.concurrent.atomic.*
import kotlin.test.*

class OutputDeviceContractTest {
    private val endpoints=listOf(AudioEndpoint("{speakers}","Speakers",true),AudioEndpoint("{headphones}","耳机"))
    private fun roundTrip(command:AudioCommand):AudioCommand {
        val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),command)
        return AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))
    }
    private fun frame(id:String):ByteArray {
        val body=ByteArrayOutputStream();DataOutputStream(body).use{it.writeByte(0x19);it.writeLong(3);it.writeBoolean(true);it.writeUTF(id)}
        return ByteArrayOutputStream().also{out->DataOutputStream(out).apply{writeInt(body.size());write(body.toByteArray())}}.toByteArray()
    }
    @Test fun protocolRoundTripsDefaultExplicitUnicodeAndEnumeration(){
        for(command in listOf(AudioCommand.SetOutputDevice(1,null),AudioCommand.SetOutputDevice(2,"{headphones-耳机}"),AudioCommand.ListOutputDevices(3)))assertEquals(command,roundTrip(command))
    }
    @Test fun malformedIdsAreRejectedByBothWireDirections(){
        for(id in listOf("","  ","a\u0000b","x".repeat(4097),"耳".repeat(1366))){
            assertFails{roundTrip(AudioCommand.SetOutputDevice(1,id))}
            assertFails{AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(frame(id))))}
        }
        val bytes=frame("valid");assertFails{AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes.copyOf(bytes.size-1))))}
    }
    @Test fun endpointResponsesKeepUnicodeAndRejectAmbiguousOrUnboundedData(){
        assertEquals(endpoints,decodeAudioEndpoints(encodeAudioEndpoints(endpoints)))
        assertEquals(emptyList(),decodeAudioEndpoints(encodeAudioEndpoints(emptyList())))
        for(values in listOf(endpoints+endpoints.first(),endpoints.map{it.copy(isDefault=true)},listOf(AudioEndpoint("id","")),listOf(AudioEndpoint("id","x".repeat(1025))),List(129){AudioEndpoint("id$it","name")}))assertFails{encodeAudioEndpoints(values)}
        assertFails{encodeAudioEndpoints(List(128){AudioEndpoint("$it."+"x".repeat(4090),"Name")})}
        for(json in listOf("{\"endpoints\":[{\"id\":null,\"name\":\"Name\",\"default\":false}]}","{\"endpoints\":[{\"id\":1,\"name\":\"Name\",\"default\":false}]}","{}"))assertFails{decodeAudioEndpoints(json)}
    }
    @Test fun missingAndInvalidPreferencesFollowDefaultWhileTheOpaqueChoiceSurvives(){
        assertNull(DesktopSettings.fromJson(buildJsonObject{}).outputDeviceId)
        for(id in listOf("","a\u0000b","x".repeat(4097)))assertNull(DesktopSettings.fromJson(buildJsonObject{put("outputDeviceId",id)}).outputDeviceId)
        val choice=DesktopSettings(outputDeviceId="{headphones-耳机}");assertEquals(choice,DesktopSettings.fromJson(choice.toJson()))
    }
    @Test fun runtimeEnumeratesWithoutOpeningOutputAndOnlyOpensTheConfiguredEndpoint(){
        val opened=CopyOnWriteArrayList<String?>()
        val root=kotlin.io.path.createTempDirectory("riff-device-runtime-").toFile()
        try{DesktopAudioRuntime({},decoderFactory=TestDecoderFactory,analysisDirectory=File(root,"analysis"),endpointEnumerator={endpoints},deviceOutputFactory={id->opened+=id;TestPcmOutput()}).use{runtime->
            val list=runtime.execute(AudioCommand.ListOutputDevices(1));assertTrue(list.success);assertEquals(endpoints,decodeAudioEndpoints(checkNotNull(list.details)));assertTrue(opened.isEmpty())
            assertTrue(runtime.execute(AudioCommand.SetOutputDevice(2,"{headphones}")).success)
            assertTrue(runtime.execute(AudioCommand.LoadQueue(3,listOf(FixtureTracks.all.first().id))).success)
            assertTrue(opened.isEmpty(),"Loading a paused queue does not open a device")
            assertTrue(runtime.execute(AudioCommand.SetPlaying(4,true)).success);assertEquals(listOf("{headphones}"),opened.toList())
            assertTrue(runtime.execute(AudioCommand.SetOutputDevice(5,"{headphones}")).success)
            assertFalse(runtime.execute(AudioCommand.SetOutputDevice(6,null)).success,"A live endpoint must be checkpointed and restarted by the host")
            val facts=Json.parseToJsonElement(checkNotNull(runtime.execute(AudioCommand.QueryDiagnostics(7)).details)).jsonObject
            assertEquals("{headphones}",facts.getValue("outputDeviceId").jsonPrimitive.content)
        }}finally{root.deleteRecursively()}
    }
    private class HeldOutput:PcmOutput {
        override val sampleRate=48000;override val channels=2
        val submitted=AtomicLong();val presented=AtomicLong();val closed=AtomicBoolean();var failPause=false
        val failRender=AtomicBoolean()
        override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int{submitted.addAndGet(frames.toLong());return frames}
        override fun setPlaying(playing:Boolean){if(!playing&&failPause)throw AudioDeviceLostException(IOException("Endpoint removed"))}
        override fun reset(){submitted.set(0);presented.set(0)}
        override fun presentedFrames():Long{if(failRender.get())throw AudioDeviceLostException(IOException("Injected endpoint invalidation"));return presented.get()}
        override fun close(){closed.set(true)}
    }
    private class Rig(val root:File,private val enumerator:()->List<AudioEndpoint> = {emptyList()},var restartGate:CountDownLatch?=null,val unavailable:AtomicBoolean?=null):AutoCloseable {
        val sent=CopyOnWriteArrayList<AudioCommand>();val outputs=CopyOnWriteArrayList<HeldOutput>();val opened=CopyOnWriteArrayList<String?>()
        val runtimes=AtomicInteger();val restarting=CountDownLatch(1);val failNewRender=AtomicBoolean()
        val queue=FixtureTracks.all.take(2).mapIndexed{i,song->QueueEntry("q$i",song)}
        val bridge=DesktopAudioBridge(runtimeFactory={emit->
            if(runtimes.incrementAndGet()>1){restarting.countDown();restartGate?.await(10,TimeUnit.SECONDS)}
            DesktopAudioRuntime(emit,decoderFactory=TestDecoderFactory,analysisDirectory=File(root,"analysis"),endpointEnumerator=enumerator,routeMonitorFactory=IdleTestOutputMonitor,deviceOutputFactory={id->opened+=id;if(id=="missing"&&unavailable?.get()==true)throw AudioDeviceLostException(IOException("Endpoint removed"));HeldOutput().also{it.failRender.set(failNewRender.get());outputs+=it}})
        },onCommand={sent+=it})
        val host=DesktopHost(bridge,root,initialState=HostSnapshot(queueEntries=queue,currentEntryId="q0",currentTrack=queue[0].song,playbackPositionMs=12345),describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()})
        fun idle(){host.awaitIdle().get(25,TimeUnit.SECONDS)}
        fun await(what:String,condition:()->Boolean){val until=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!condition()){check(System.nanoTime()<until){"Timed out $what: ${host.snapshot}; commands=${sent.takeLast(8)}"};Thread.sleep(5)}}
        init{idle()}
        override fun close(){restartGate?.countDown();host.close()}
    }
    private fun withRig(enumerator:()->List<AudioEndpoint> = {endpoints},gate:CountDownLatch?=null,unavailable:AtomicBoolean?=null,test:(Rig)->Unit){
        val root=kotlin.io.path.createTempDirectory("riff-device-host-").toFile()
        try{Rig(root,enumerator,gate,unavailable).use(test)}finally{root.deleteRecursively()}
    }
    @Test fun playingSwitchRestartsAtTheHeardPositionAndConfiguresBeforeAnyReload(){withRig{rig->
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle()
        val before=rig.host.snapshot;val old=rig.outputs.single();rig.sent.clear()
        rig.host.dispatch(DesktopCommand.SetOutputDevice("{headphones}"));rig.idle()
        assertTrue(old.closed.get());assertEquals(listOf(null,"{headphones}"),rig.opened.toList())
        assertEquals(before.queueEntries,rig.host.snapshot.queueEntries);assertEquals(before.queueRevision,rig.host.snapshot.queueRevision)
        assertEquals(12345,rig.host.clock.value.positionMs);assertTrue(rig.host.snapshot.isPlaying)
        val commands=rig.sent.toList();val load=commands.indexOfFirst{it is AudioCommand.LoadQueue};val choice=commands.indexOfFirst{it is AudioCommand.SetOutputDevice}
        assertTrue(choice>=0&&choice<load);assertEquals(12345,assertIs<AudioCommand.LoadQueue>(commands[load]).startPositionMs)
        assertEquals("{headphones}",assertIs<SettingsLoad.Loaded>(SettingsStore(rig.root).load()).settings.outputDeviceId)
    }}
    @Test fun pausedSwitchStaysPausedAndFollowingDefaultIsAnExplicitChoice(){withRig{rig->
        rig.host.dispatch(DesktopCommand.SetOutputDevice("{headphones}"));rig.idle();assertTrue(rig.opened.isEmpty());assertFalse(rig.host.snapshot.playWhenReady)
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();rig.host.dispatch(DesktopCommand.SetPlaying(false));rig.idle()
        rig.host.dispatch(DesktopCommand.SetOutputDevice(null));rig.idle();assertTrue(rig.outputs.single().closed.get());assertEquals(1,rig.opened.size)
        assertNull(rig.host.snapshot.outputDeviceId);assertFalse(rig.host.snapshot.isPlaying);assertEquals(12345,rig.host.clock.value.positionMs)
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();assertEquals(listOf("{headphones}",null),rig.opened.toList())
    }}
    @Test fun pauseDuringADeviceChangeCancelsTheCapturedResumeIntent(){val gate=CountDownLatch(1);withRig(gate=gate){rig->
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();rig.host.dispatch(DesktopCommand.SetOutputDevice("{headphones}"))
        assertTrue(rig.restarting.await(10,TimeUnit.SECONDS));rig.host.dispatch(DesktopCommand.SetPlaying(false));gate.countDown();rig.idle()
        assertFalse(rig.host.snapshot.isPlaying);assertFalse(rig.host.snapshot.playWhenReady);assertEquals(listOf<String?>(null),rig.opened.toList())
    }}
    @Test fun playDuringAPausedDeviceChangeUsesTheNewerIntent(){val gate=CountDownLatch(1);withRig(gate=gate){rig->
        rig.host.dispatch(DesktopCommand.SetOutputDevice("{headphones}"));assertTrue(rig.restarting.await(10,TimeUnit.SECONDS))
        rig.host.dispatch(DesktopCommand.SetPlaying(true));gate.countDown();rig.idle()
        assertTrue(rig.host.snapshot.isPlaying);assertEquals(listOf("{headphones}"),rig.opened.toList())
    }}
    @Test fun anUnpluggedOldEndpointCannotPreventSelectingAWorkingOne(){withRig{rig->
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();rig.outputs.single().failPause=true
        rig.host.dispatch(DesktopCommand.SetOutputDevice("{headphones}"));rig.idle()
        assertTrue(rig.host.snapshot.isPlaying);assertEquals(listOf(null,"{headphones}"),rig.opened.toList());assertTrue(rig.outputs.first().closed.get())
        assertEquals(12345,rig.host.clock.value.positionMs)
    }}
    /** Owner, 20 November ("follow Windows"): an unavailable pick gives way to the Windows default, and a pause stays one. */
    @Test fun anUnavailableChoiceGivesWayToWindowsAndStaysPausedUntilPlay(){val unavailable=AtomicBoolean(true);withRig(unavailable=unavailable){rig->
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();rig.host.dispatch(DesktopCommand.SetOutputDevice("missing"));rig.idle()
        assertFalse(rig.host.snapshot.isPlaying);assertEquals(listOf(null,"missing"),rig.opened.toList())
        unavailable.set(false);rig.await("the pick to give way"){rig.host.snapshot.outputDeviceId==null};rig.idle()
        assertFalse(rig.host.snapshot.isPlaying,"no surprise resume after a failed choice")
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.await("Play"){rig.host.snapshot.isPlaying};rig.idle()
        assertEquals(null,rig.opened.last(),"it plays on the Windows default");assertEquals(12345,rig.host.clock.value.positionMs)
    }}
    @Test fun rapidChoicesFinishOnTheLatestEndpoint(){val gate=CountDownLatch(1);withRig(gate=gate){rig->
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();rig.host.dispatch(DesktopCommand.SetOutputDevice("first"))
        assertTrue(rig.restarting.await(10,TimeUnit.SECONDS));rig.host.dispatch(DesktopCommand.SetOutputDevice("last"));gate.countDown();rig.idle()
        assertEquals("last",rig.host.snapshot.outputDeviceId);assertTrue(rig.host.snapshot.isPlaying);assertEquals("last",rig.opened.last())
        assertEquals(12345,rig.host.clock.value.positionMs)
    }}
    @Test fun anExpiredSleepDeadlineDuringTheSwitchCannotResumePlayback(){val gate=CountDownLatch(1);withRig(gate=gate){rig->
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle()
        rig.host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline,deadlineMs=System.currentTimeMillis()+1000)));rig.idle()
        rig.host.dispatch(DesktopCommand.SetOutputDevice("{headphones}"));assertTrue(rig.restarting.await(10,TimeUnit.SECONDS))
        Thread.sleep(1100);gate.countDown();rig.idle()
        assertFalse(rig.host.snapshot.isPlaying);assertFalse(rig.host.snapshot.playWhenReady);assertEquals(1,rig.opened.size)
    }}
    @Test fun failedEnumerationCanBeRetriedAndNeverChangesPlayback(){var attempts=0;withRig(enumerator={if(attempts++==0)throw IOException("unavailable")else endpoints}){rig->
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle();val before=rig.host.clock.value
        rig.host.dispatch(DesktopCommand.RefreshOutputDevices);rig.idle();assertNotNull(rig.host.snapshot.outputDevices.error);assertTrue(rig.host.snapshot.isPlaying)
        rig.host.dispatch(DesktopCommand.RefreshOutputDevices);rig.idle();assertEquals(endpoints,rig.host.snapshot.outputDevices.endpoints);assertNull(rig.host.snapshot.outputDevices.error)
        assertEquals(before.positionMs,rig.host.clock.value.positionMs);assertEquals(1,rig.runtimes.get());assertEquals(1,rig.opened.size)
    }}
    private fun exhaustAutomaticRestarts(rig:Rig){
        repeat(4){failure->
            rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle()
            assertTrue(rig.host.snapshot.isPlaying,"Playback must start before endpoint fault $failure")
            val runtimes=rig.runtimes.get()
            rig.outputs.last().failRender.set(true)
            rig.await("endpoint fault $failure"){
                !rig.host.snapshot.isPlaying&&!rig.host.snapshot.playWhenReady&&
                    (failure==3||rig.runtimes.get()>runtimes)
            }
            rig.idle()
            assertFalse(rig.host.snapshot.isPlaying)
            assertEquals(if(failure<3)runtimes+1 else runtimes,rig.runtimes.get(),"Automatic recovery remains bounded")
        }
    }
    @Test fun manualPlayCanRecoverAfterTheAutomaticDeviceRestartBudgetIsExhausted(){withRig{rig->
        exhaustAutomaticRestarts(rig)
        val stoppedRuntimes=rig.runtimes.get()
        Thread.sleep(100);rig.idle()
        val heardPosition=rig.host.clock.value.positionMs
        assertEquals(stoppedRuntimes,rig.runtimes.get(),"Do not spin automatic retries after the budget is exhausted")
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle()
        assertTrue(rig.host.snapshot.isPlaying,"An explicit Play must recreate the failed engine instead of reporting Audio engine closed")
        assertEquals(stoppedRuntimes+1,rig.runtimes.get(),"Exactly one user-requested recovery")
        assertEquals(heardPosition,rig.host.clock.value.positionMs,"Preserve the last heard position")
    }}

    @Test fun pauseWhileManualRecoveryIsRestartingCancelsPlayback(){withRig{rig->
        exhaustAutomaticRestarts(rig)
        val stoppedRuntimes=rig.runtimes.get();val heardPosition=rig.host.clock.value.positionMs
        val gate=CountDownLatch(1);rig.restartGate=gate
        try{
            rig.host.dispatch(DesktopCommand.SetPlaying(true))
            rig.await("manual restart blocked"){rig.runtimes.get()==stoppedRuntimes+1}
            rig.host.dispatch(DesktopCommand.SetPlaying(false));gate.countDown();rig.idle()
            assertFalse(rig.host.snapshot.playWhenReady);assertFalse(rig.host.snapshot.isPlaying)
            assertEquals(stoppedRuntimes+1,rig.runtimes.get())
            assertEquals(heardPosition,rig.host.clock.value.positionMs)
        }finally{gate.countDown()}
    }}
    @Test fun aStillFailingEndpointGetsOnlyOneRecoveryPerExplicitPlay(){withRig{rig->
        exhaustAutomaticRestarts(rig)
        val stoppedRuntimes=rig.runtimes.get();rig.failNewRender.set(true)
        rig.host.dispatch(DesktopCommand.SetPlaying(true))
        rig.await("manual attempt fails paused"){rig.runtimes.get()==stoppedRuntimes+1&&!rig.host.snapshot.playWhenReady&&!rig.host.snapshot.isPlaying}
        rig.idle();Thread.sleep(100);rig.idle()
        assertEquals(stoppedRuntimes+1,rig.runtimes.get(),"Manual retry must not reset the automatic failure budget")
        rig.failNewRender.set(false)
        rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle()
        assertTrue(rig.host.snapshot.isPlaying);assertEquals(stoppedRuntimes+2,rig.runtimes.get())
    }}

}
