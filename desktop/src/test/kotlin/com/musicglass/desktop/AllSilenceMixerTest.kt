package com.musicglass.desktop

import java.io.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*
import com.musicglass.desktop.automix.TransitionHints

/** Real mixer and hardware-time accounting, using generated PCM and a partial-write memory sink only. */
class AllSilenceMixerTest {
 private class Sink: PcmOutput {
  override val sampleRate=48000;override val channels=2
  val frames=AtomicLong();@Volatile var presented=0L;@Volatile var active=false;@Volatile var presentationLimit=Long.MAX_VALUE
  val pcm=FloatArray(48000*30*2)
  override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int{Thread.yield();val n=minOf(frames,271);val at=this.frames.get().toInt();samples.copyInto(pcm,at*2,offsetFrames*2,(offsetFrames+n)*2);this.frames.addAndGet(n.toLong());if(active)presented=minOf(this.frames.get(),presentationLimit);return n}
  override fun setPlaying(playing:Boolean){active=playing;if(playing)presented=minOf(frames.get(),presentationLimit)}
  override fun presentedFrames()=presented
  override fun reset(){frames.set(0);presented=0}
  override fun close(){}
 }
 private class Rig(val enabled:Boolean=true,val duration:Long=3000,val rate:Float=1f,val blend:Boolean=false,val mute:Boolean=false,val level:(Long)->Float={ms->if(ms in 1000 until 2000)0f else .2f}):AutoCloseable{
  val root=kotlin.io.path.createTempDirectory("riff-all-silence-").toFile();val sink=Sink()
  val anchors=CopyOnWriteArrayList<AudioEvent.ClockAnchor>();val faults=CopyOnWriteArrayList<AudioEvent.Fault>()
  val decoder=PcmDecoderFactory{source->object:PcmDecoder{
   override val durationMs=duration;override val sourceKind="file";private var at=0L
   override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames.toLong(),duration*48-at).coerceAtLeast(0).toInt();repeat(n){i->val v=if(source=="in").3f else level((at+i)/48);target[i*2]=v;target[i*2+1]=v};at+=n;return n}
   override fun seek(frame:Long):Long{at=frame;return frame};override fun close(){}
  }}
  val mixer=DesktopDualDeckMixer({sink},decoder,onClockAnchor={anchors+=it},onFault={faults+=it},analysisDirectory=root,tempo={source,speed->SkippingTempo(source,speed)})
  init{mixer.configureSkipAllSilence(enabled);mixer.volume=if(mute)0f else 1f;mixer.prepareSource("out","out",rate,hints=TransitionHints(classical=true));mixer.prepareSource("in","in",rate);mixer.crossfadeDurationMs=1000;mixer.loadQueue(if(blend)listOf("out","in")else listOf("out"),crossfade=blend)}
  fun await(what:String,condition:()->Boolean){val deadline=System.nanoTime()+20_000_000_000L;while(!condition()){check(System.nanoTime()<deadline){"$what timed out: ${mixer.diagnostics()} $faults"};Thread.sleep(3)}}
  fun play(){mixer.setPlaying(true)}
  fun finish(){await("fully presented EOF"){!mixer.isPlaying()&&anchors.lastOrNull()?.let{it.contentPositionMs==duration&&it.currentEntryId==(if(blend)"in"else"out")}==true};assertTrue(faults.isEmpty(),faults.toString())}
  override fun close(){try{mixer.close()}finally{root.deleteRecursively()}}
 }
 @Test fun disabledPathIsBitExactAndEnabledInteriorSkipKeepsContentDurationAndEpoch(){
  Rig(false).use{r->r.play();val epoch=r.mixer.getTimelineEpoch();r.finish();assertEquals(144000,r.sink.frames.get());val expected=FloatArray(144000*2){i->if(i/2/48 in 1000 until 2000)0f else .2f};FloatDesktopDsp().apply{volume=1f}.process(expected,144000);assertContentEquals(expected,r.sink.pcm.copyOf(expected.size));assertEquals(epoch,r.anchors.last().timelineEpoch)}
  Rig().use{r->r.play();val epoch=r.mixer.getTimelineEpoch();r.finish();assertEquals(109440,r.sink.frames.get());assertEquals(3000,r.anchors.last().contentPositionMs);assertEquals(3000,r.mixer.getDurationMs());assertTrue(r.anchors.all{it.timelineEpoch==epoch});assertEquals(109440,r.anchors.last().samplesRendered);assertTrue(r.anchors.zipWithNext().all{it.second.contentPositionMs>=it.first.contentPositionMs})}
 }
 @Test fun masterMuteDoesNotTurnMusicIntoSkippableSilence(){Rig(mute=true,level={.2f}).use{r->r.play();r.finish();assertEquals(144000,r.sink.frames.get());assertTrue(r.sink.pcm.sliceArray(480 until 144000*2).all{it==0f})}}
 @Test fun seekDiscardsPendingOldAudioAndStartsAtTheRequestedOriginalPosition(){
  Rig(duration=10000).use{r->r.sink.presentationLimit=0;r.play();r.await("first output"){r.sink.frames.get()>10000};r.mixer.setPlaying(false);val epoch=r.mixer.getTimelineEpoch();r.mixer.seek(8500,epoch);assertEquals(8500,r.mixer.getCurrentPositionMs());r.sink.presentationLimit=Long.MAX_VALUE;r.play();r.finish();assertEquals(72000,r.sink.frames.get());assertEquals(10000,r.anchors.last().contentPositionMs);assertTrue(r.anchors.last().timelineEpoch>epoch)}
 }
 @Test fun speedMapsRetainedOutputToOriginalTimeWithoutCountingSkippedFrames(){
  Rig(rate=2f).use{r->r.play();r.finish();assertEquals(56640,r.sink.frames.get());assertEquals(3000,r.anchors.last().contentPositionMs);assertEquals(2f,r.anchors.last().playbackRate)}
 }
 @Test fun incomingSoundIsNeverDroppedWhenOutgoingIsQuietDuringABlend(){
  Rig(blend=true,duration=14000,level={ms->if(ms>=13000)0f else .2f}).use{r->r.play();r.finish();assertTrue(r.anchors.any{it.presentation?.entryId=="in"});assertEquals("in",r.anchors.last().currentEntryId);assertEquals(14000,r.anchors.last().contentPositionMs);assertTrue(r.sink.pcm.take(r.sink.frames.get().toInt()*2).any{it>.25f});assertTrue(r.anchors.filter{it.presentation?.entryId=="in"}.map{it.presentation!!.startedAtFrame}.distinct().size==1)}
 }
 @Test fun repeatAndTrackSleepRetainOccurrenceBoundariesOnAllQuietSongs(){
  Rig(duration=2000,level={0f}).use{r->r.mixer.setRepeatMode(RepeatMode.One);r.mixer.configureSleep(SleepPlan(SleepMode.Tracks,songsLeft=2));r.play();r.finish();assertTrue(r.anchors.any{(it.presentation?.cycle?:0)>0});assertEquals(2000,r.anchors.last().contentPositionMs);assertEquals(46080,r.sink.frames.get())}
 }
 @Test fun policyToggleDoesNotSeekOrRestartTheOutputAndFlushesPendingFrames(){
  Rig(duration=10000).use{r->r.sink.presentationLimit=0;r.play();r.await("rendered"){r.sink.frames.get()>10000};r.mixer.setPlaying(false);val before=r.mixer.getCurrentPositionMs();val epoch=r.mixer.getTimelineEpoch();val frames=r.sink.frames.get();r.mixer.configureSkipAllSilence(false);r.mixer.configureSkipAllSilence(true);assertEquals(epoch,r.mixer.getTimelineEpoch());assertEquals(before,r.mixer.getCurrentPositionMs());assertTrue(r.sink.frames.get()>=frames);r.sink.presentationLimit=Long.MAX_VALUE;r.play();r.finish();assertEquals(10000,r.anchors.last().contentPositionMs)}
 }
 @Test fun disablingWithARealPendingQuietTailDrainsItExactlyOnce(){
  Rig(duration=10000,level={0f}).use{r->
   r.sink.presentationLimit=0;r.play();r.await("quiet output"){r.sink.frames.get()>5000};r.mixer.setPlaying(false)
   val pending=r.mixer.diagnostics().getValue("allSilencePendingFrames").jsonPrimitive.int
   assertTrue(pending>=2400);val before=r.sink.frames.get();val epoch=r.mixer.getTimelineEpoch();val retained=2400+((pending-2400)*.2f).toInt()
   r.mixer.configureSkipAllSilence(false);assertEquals(before+retained,r.sink.frames.get())
   r.mixer.configureSkipAllSilence(false);assertEquals(before+retained,r.sink.frames.get());assertEquals(epoch,r.mixer.getTimelineEpoch())
   r.sink.presentationLimit=Long.MAX_VALUE;r.play();r.finish();assertEquals(10000,r.anchors.last().contentPositionMs)
  }
 }
 @Test fun newWireCommandRoundTripsAndPreviousWorkerIsRejected(){
  val cmd=AudioCommand.SetSkipAllSilence(77,true);val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),cmd);assertEquals(cmd,AudioIpcTransport.readCommand(DataInputStream(bytes.toByteArray().inputStream())))
  val root=kotlin.io.path.createTempDirectory("riff-all-silence-wire").toFile()
  try{DesktopAudioRuntime({}, {TestPcmOutput()},TestDecoderFactory,analysisDirectory=root).use{r->assertFalse(r.execute(AudioCommand.Handshake(1,"riff-audio/2.22",0)).success);assertTrue(r.execute(cmd).success)}}finally{root.deleteRecursively()}
 }
}
