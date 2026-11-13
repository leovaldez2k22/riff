package com.musicglass.desktop
import java.io.*
import kotlin.test.*
class PitchContractTest {
 private fun roundTrip(command:AudioCommand):AudioCommand {val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),command);return AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))}
 @Test fun androidWholeSemitoneLabelsRatiosAndEligibility(){
  assertEquals(1f,pitchRatio(0));assertEquals(pitchRatio(6),pitchRatio(12));assertEquals(1.4142135f,pitchRatio(6),1e-5f);assertEquals(pitchRatio(6),pitchRatio(9))
  (-6..6).forEach{assertEquals(it,pitchSteps(pitchRatio(it)))};assertEquals(0,pitchSteps(0f));assertEquals("+2",pitchLabel(2));assertEquals("−3",pitchLabel(-3))
  val song=FixtureTracks.all.first();val state=HostSnapshot(musicPitchSemitones=3)
  assertNull(pitchUnavailable(song));assertEquals(3,effectivePitchSteps(state,song));assertEquals(0,effectivePitchSteps(state,song.copy(isEpisode=true)));assertEquals(0,effectivePitchSteps(state,song.copy(isLive=true)));assertEquals(0,effectivePitchSteps(state,song.copy(durationMs=14400001)))
  assertEquals(0,HostSnapshot().musicPitchSemitones)
 }
 @Test fun everyParameterFrameRoundTripsAndBothWireDirectionsRejectBadPitch(){
  for(pitch in -6..6){
   val source=PreparedSource("e","local.wav",0,1.5f,pitchSemitones=pitch)
   for(c in listOf(AudioCommand.PrepareSource(1,"e","local.wav",0,1.5f,pitchSemitones=pitch),AudioCommand.PrepareSources(2,listOf(source)),AudioCommand.SetEntryRate(3,"e",.75f,pitch)))assertEquals(c,roundTrip(c))
  }
  for(pitch in listOf(-7,7,Int.MIN_VALUE,Int.MAX_VALUE)){
   assertFailsWith<IllegalArgumentException>{roundTrip(AudioCommand.SetEntryRate(4,"e",1f,pitch))}
   assertFailsWith<IllegalArgumentException>{roundTrip(AudioCommand.PrepareSource(4,"e","x",0,pitchSemitones=pitch))}
   val payload=ByteArrayOutputStream();DataOutputStream(payload).use{it.writeByte(AudioIpcTransport.TAG_CMD_SET_ENTRY_RATE.toInt());it.writeLong(5);it.writeUTF("e");it.writeFloat(1f);it.writeInt(pitch)}
   val framed=ByteArrayOutputStream();DataOutputStream(framed).use{it.writeInt(payload.size());it.write(payload.toByteArray())}
   assertFailsWith<IllegalArgumentException>{AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(framed.toByteArray())))}
  }
  DesktopAudioRuntime({}, {TestPcmOutput()},TestDecoderFactory).use{assertFalse(it.execute(AudioCommand.Handshake(1,"riff-audio/2.18",0)).success)}
 }
 @Test fun workerRejectsEpisodeAndLivePitchEvenWhenAFrameRequestsIt(){
  for(live in listOf(false,true)){
   val opened=mutableListOf<Pair<Float,Int>>()
   DesktopAudioRuntime({}, {TestPcmOutput()},PcmDecoderFactory{key->val d=TestDecoderFactory.open(key);object:PcmDecoder by d{override val sourceKind=if(live)"live"else"file"}},pitchProcessor={d,r,p->opened+=r to p;d}).use{runtime->
    val source=PreparedSource("e",FixtureTracks.all.first().id,transitionHints=com.musicglass.desktop.automix.TransitionHints(isMusic=live),pitchSemitones=6)
    assertTrue(runtime.execute(AudioCommand.PrepareSources(1,listOf(source))).success);assertTrue(runtime.execute(AudioCommand.LoadQueue(2,listOf("e"))).success);assertTrue(opened.isEmpty())
   }
  }
 }
 @Test fun neutralBypassesProcessingAndUnsupportedKindsForceNormalPitch(){
  val source=TestDecoderFactory.open(FixtureTracks.all.first().id);val calls=mutableListOf<Pair<Float,Int>>()
  fun process(d:PcmDecoder,rate:Float,pitch:Int):PcmDecoder {calls+=rate to pitch;return d}
  source.use{
   assertSame(source,playbackDecoder(source,1f,0,true,::process));assertTrue(calls.isEmpty())
   assertSame(source,playbackDecoder(source,1f,6,false,::process));assertTrue(calls.isEmpty())
   val live=object:PcmDecoder by source {override val sourceKind="live"};assertSame(live,playbackDecoder(live,1f,6,true,::process));assertTrue(calls.isEmpty())
   playbackDecoder(source,1f,6,true,::process);assertEquals(listOf(1f to 6),calls)
   playbackDecoder(source,1.5f,-6,true,::process);assertEquals(1.5f to -6,calls.last())
  }
 }
}
