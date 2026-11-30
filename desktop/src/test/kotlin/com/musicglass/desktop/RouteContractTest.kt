package com.musicglass.desktop
import java.io.*
import org.junit.Test
import kotlin.test.*
class RouteContractTest {
 @Test fun policyAndEndpointEventsRoundTripWithVersionedBounds(){
  val command=AudioCommand.WatchOutput(3,7,true);val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),command)
  assertEquals(command,AudioIpcTransport.readCommand(DataInputStream(bytes.toByteArray().inputStream())))
  val event=AudioEvent.OutputRoute(1,0,7,"{headset-耳}",true,true,.01f,true);val out=ByteArrayOutputStream();AudioIpcTransport.writeEvent(DataOutputStream(out),event)
  assertEquals(event,AudioIpcTransport.readEvent(DataInputStream(out.toByteArray().inputStream())))
  assertEquals(25,AudioProtocol.MINOR_VERSION)
  for(bad in listOf(event.copy(endpointId=""),event.copy(generation=0),event.copy(volume=Float.NaN),event.copy(volume=2f),event.copy(sequenceNumber=0)))assertFails{AudioIpcTransport.writeEvent(DataOutputStream(ByteArrayOutputStream()),bad)}
  assertFails{AudioIpcTransport.writeCommand(DataOutputStream(ByteArrayOutputStream()),command.copy(generation=0))}
  val trailing=out.toByteArray()+1;java.nio.ByteBuffer.wrap(trailing).putInt(trailing.size-4);assertFails{AudioIpcTransport.readEvent(DataInputStream(trailing.inputStream()))}
 }
 @Test fun runtimeOwnsOneMonitorReconfiguresAndClosesItWithoutOpeningAudio(){
  val opened=mutableListOf<Pair<String?,Long>>();var closes=0;val events=mutableListOf<AudioEvent>()
  DesktopAudioRuntime({events+=it},outputFactory={error("No audio output may open")},routeMonitorFactory=OutputRouteMonitorFactory{id,gen,emit,_->opened+=id to gen;emit(AudioEvent.OutputRoute(1,0,gen,id?:"default-id",true,false,1f));AutoCloseable{closes++}}).use{r->
   assertTrue(r.execute(AudioCommand.WatchOutput(1,1,false)).success);assertTrue(opened.isEmpty())
   assertTrue(r.execute(AudioCommand.WatchOutput(2,2,true)).success);assertEquals(1,opened.size)
   assertTrue(r.execute(AudioCommand.WatchOutput(3,2,true)).success);assertEquals(1,opened.size)
   assertTrue(r.execute(AudioCommand.SetOutputDevice(4,"headset")).success);assertEquals("headset",opened.last().first);assertEquals(1,closes)
   assertTrue(r.execute(AudioCommand.WatchOutput(5,3,false)).success);assertEquals(2,closes)
   assertTrue(r.execute(AudioCommand.WatchOutput(6,2,true)).success);assertEquals(2,opened.size)
   assertTrue(r.execute(AudioCommand.WatchOutput(7,4,true)).success);assertEquals(3,opened.size)
  };assertEquals(3,events.size);assertEquals(3,closes)
 }
 /** Audit revision, 30 November 2026 (High): an unavailable monitor is reported, never a failed queue setup or device switch. */
 @Test fun aMonitorThatWillNotStartIsReportedAndQueueSetupAndDeviceSwitchingGoOn(){
  val events=mutableListOf<AudioEvent>();var opens=0
  DesktopAudioRuntime({events+=it},outputFactory={error("No audio output may open")},routeMonitorFactory=OutputRouteMonitorFactory{_,_,_,_->opens++;throw IllegalStateException("routeWatchOpen failed")}).use{r->
   assertTrue(r.execute(AudioCommand.WatchOutput(1,1,true)).success,"LoadQueue's WatchOutput still succeeds")
   val fault=events.filterIsInstance<AudioEvent.Fault>().single()
   assertEquals("OUTPUT_MONITOR_FAILED",fault.errorCode);assertEquals(1L,fault.sequenceNumber)
   assertTrue(r.execute(AudioCommand.SetOutputDevice(2,"headset")).success,"switching devices still succeeds")
   assertEquals(2,opens,"it tried again with the new device")
   assertTrue(r.execute(AudioCommand.WatchOutput(3,2,true)).success,"the host's next generation retries");assertEquals(3,opens)
  }
 }
 @Test fun aMonitorThatWillNotStopIsReportedAndReplaced(){
  val events=mutableListOf<AudioEvent>();var opens=0
  DesktopAudioRuntime({events+=it},outputFactory={error("No audio output may open")},routeMonitorFactory=OutputRouteMonitorFactory{_,_,_,_->opens++;AutoCloseable{error("Output monitor did not stop")}}).use{r->
   assertTrue(r.execute(AudioCommand.WatchOutput(1,1,true)).success)
   assertTrue(r.execute(AudioCommand.SetOutputDevice(2,"headset")).success);assertEquals(2,opens)
   assertEquals("OUTPUT_MONITOR_FAILED",events.filterIsInstance<AudioEvent.Fault>().single().errorCode)
  }
 }
 @Test fun injectedOutputsRequireInjectedMonitorsRatherThanTouchingHardware(){
  DesktopAudioRuntime({},outputFactory={error("No output")}).use{r->assertFalse(r.execute(AudioCommand.Handshake(9,"riff-audio/2.17",0)).success);assertTrue(r.execute(AudioCommand.Handshake(10,AudioProtocol.BUILD_ID,0)).success);assertFalse(r.execute(AudioCommand.WatchOutput(1,1,true)).success)}
 }
}
