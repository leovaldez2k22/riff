package com.musicglass.desktop
import org.junit.Test
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*
class RouteHostTest {
 private class Watch(val generation:Long,val send:(AudioEvent.OutputRoute)->Unit,val fail:(Throwable)->Unit):AutoCloseable {
  var sequence=0L;@Volatile var closed=false;var last:AudioEvent.OutputRoute?=null
  fun event(id:String="buds",up:Boolean=true,mute:Boolean=false,volume:Float=1f,call:Boolean=false){AudioEvent.OutputRoute(++sequence,0,generation,id,up,mute,volume,call).also{last=it;send(it)}}
  override fun close(){closed=true}
 }
 private suspend fun waitFor(check:()->Boolean){withTimeout(20000){while(!check())delay(10)}}
 private class PauseGate {val entered=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1);@Volatile var armed=false}
 private suspend fun rig(gate:PauseGate?=null,block:suspend(DesktopHost,CopyOnWriteArrayList<Watch>)->Unit){
  val dir=kotlin.io.path.createTempDirectory("riff-route-host-").toFile();val watches=CopyOnWriteArrayList<Watch>();val entries=FixtureTracks.all.take(3).map{QueueEntry(song=it)}
  val bridge=DesktopAudioBridge(runtimeFactory={send->DesktopAudioRuntime(send,{TestPcmOutput()},TestDecoderFactory,routeMonitorFactory=OutputRouteMonitorFactory{_,gen,emit,failed->Watch(gen,emit,failed).also{watches+=it}})},onCommand={command->if(gate?.armed==true&&command is AudioCommand.SetPlaying&&!command.isPlaying){gate.entered.countDown();check(gate.release.await(20,java.util.concurrent.TimeUnit.SECONDS))}})
  try{DesktopHost(directory=dir,audioBridge=bridge,executor=java.util.concurrent.Executor{it.run()},audioExecutor=if(gate==null)java.util.concurrent.Executor{it.run()}else java.util.concurrent.Executors.newSingleThreadExecutor{task->Thread(task,"RouteTestAudio").apply{isDaemon=true}},enableDataLayer=false,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},describeSource={key,_->DurableAudioSource.Provider(key)},initialState=HostSnapshot(queueEntries=entries,currentEntryId=entries.first().queueId,currentTrack=entries.first().song)).use{h->try{waitFor{h.snapshot.initialized};block(h,watches)}finally{gate?.release?.countDown()}}}finally{dir.deleteRecursively()}
 }
 @Test fun defaultsAreOffAndSameOutputResumesWhileDifferentOutputDoesNot():Unit=runBlocking{rig{h,watches->
  assertFalse(h.snapshot.resumeOutput);assertFalse(h.snapshot.pauseOnMute);assertTrue(watches.isEmpty())
  h.dispatch(DesktopCommand.SetRouteOptions(true,false));waitFor{watches.isNotEmpty()};val w=watches.last();w.event();waitFor{h.snapshot.outputRouteState==w.last}
  h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying};val before=h.snapshot.currentEntryId
  w.event(up=false);waitFor{!h.snapshot.playWhenReady&&!h.snapshot.isPlaying};w.event("other");waitFor{h.snapshot.outputRouteState==w.last};assertFalse(h.snapshot.playWhenReady)
  w.event();waitFor{h.snapshot.isPlaying};assertEquals(before,h.snapshot.currentEntryId)
 }}
 @Test fun muteAndZeroPauseUnmuteResumesOnlyOnceAndManualPauseCancels():Unit=runBlocking{rig{h,watches->
  h.dispatch(DesktopCommand.SetRouteOptions(false,true));waitFor{watches.isNotEmpty()};val w=watches.last();w.event();waitFor{h.snapshot.outputRouteState==w.last}
  h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying};w.event(volume=0f);waitFor{!h.snapshot.isPlaying};w.event();waitFor{h.snapshot.isPlaying}
  w.event(mute=true);waitFor{!h.snapshot.isPlaying};h.dispatch(DesktopCommand.SetPlaying(false));w.event();waitFor{h.snapshot.outputRouteState==w.last};assertFalse(h.snapshot.playWhenReady)
 }}
 @Test fun accountSwitchAndCommunicationsInterruptionsCancelResume():Unit=runBlocking{rig{h,watches->
  h.dispatch(DesktopCommand.SetRouteOptions(true,true));waitFor{watches.isNotEmpty()};val w=watches.last();w.event();waitFor{h.snapshot.outputRouteState==w.last}
  h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying};w.event(mute=true);waitFor{!h.snapshot.isPlaying}
  h.accounts.signOut();w.event();waitFor{h.snapshot.outputRouteState==w.last};assertFalse(h.snapshot.playWhenReady)
  h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying};w.event(mute=true);waitFor{!h.snapshot.isPlaying};w.event(mute=true,call=true);w.event();waitFor{h.snapshot.outputRouteState==w.last};assertFalse(h.snapshot.playWhenReady)
 }}
 @Test fun staleMonitorCallbacksAndDisabledSwitchesNeverResume():Unit=runBlocking{rig{h,watches->
  h.dispatch(DesktopCommand.SetRouteOptions(true,true));waitFor{watches.isNotEmpty()};val old=watches.last();old.event();delay(40)
  h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying};old.event(up=false);waitFor{!h.snapshot.isPlaying}
  h.dispatch(DesktopCommand.SetRouteOptions(false,false));waitFor{old.closed};old.event();delay(80);assertFalse(h.snapshot.playWhenReady)
  h.dispatch(DesktopCommand.SetRouteOptions(true,true));waitFor{watches.size==2};old.event(mute=true);old.event();delay(80);assertFalse(h.snapshot.playWhenReady)
 }}
 @Test fun monitorFailureIsVisibleAndCancelsAnArmedResume():Unit=runBlocking{rig{h,watches->
  h.dispatch(DesktopCommand.SetRouteOptions(true,true));waitFor{watches.isNotEmpty()};val w=watches.last();w.event();waitFor{h.snapshot.outputRouteState==w.last}
  h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying};w.event(mute=true);waitFor{!h.snapshot.isPlaying};w.fail(java.io.IOException("fixture"))
  waitFor{h.snapshot.notificationMessage?.contains("monitoring failed")==true};w.event();delay(80);assertFalse(h.snapshot.playWhenReady)
 }}
 @Test fun delayedPauseAcknowledgementsUseTheCurrentIntentForUnmuteAndDeviceLoss():Unit=runBlocking{
  for(scenario in listOf("unmute","manual")){
   val gate=PauseGate()
   rig(gate){h,watches->
    h.dispatch(DesktopCommand.SetRouteOptions(true,true));waitFor{watches.isNotEmpty()};val w=watches.last();w.event();waitFor{h.snapshot.outputRouteState==w.last}
    h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying&&!h.snapshot.busy};gate.armed=true
    if(scenario=="unmute")w.event(mute=true)else h.dispatch(DesktopCommand.SetPlaying(false))
    withContext(Dispatchers.IO){assertTrue(gate.entered.await(20,java.util.concurrent.TimeUnit.SECONDS))}
    assertFalse(h.snapshot.playWhenReady);assertTrue(h.snapshot.isPlaying,"the old worker acknowledgement is deliberately held")
    if(scenario=="unmute"){
     w.event();waitFor{h.snapshot.outputRouteState==w.last};assertTrue(h.snapshot.playWhenReady,"unmute must queue Play after the pending Pause")
     gate.release.countDown();waitFor{h.snapshot.isPlaying&&!h.snapshot.busy&&h.snapshot.playWhenReady}
    }else{
     w.event(up=false);waitFor{h.snapshot.outputRouteState==w.last};w.event();waitFor{h.snapshot.outputRouteState==w.last}
     gate.release.countDown();waitFor{!h.snapshot.isPlaying&&!h.snapshot.busy}
     w.event(volume=.7f);waitFor{h.snapshot.outputRouteState==w.last};assertFalse(h.snapshot.playWhenReady,"a manual Pause cannot arm reconnect from an old playing report")
    }
   }
  }
 }

}
