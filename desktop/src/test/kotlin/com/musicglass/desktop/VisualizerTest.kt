package com.musicglass.desktop

import java.io.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*
import kotlin.test.*

class VisualizerTest {
 private fun waitFor(condition:()->Boolean){val deadline=System.nanoTime()+5_000_000_000L;while(!condition()){check(System.nanoTime()<deadline){"Visualizer did not settle"};Thread.sleep(5)}}
 @Test fun androidTapOnlyReadsAveragesAndReleasesItsRing(){
  val tap=DesktopVisualizerTap();val pcm=FloatArray(512*2){if(it%2==0).5f else -.25f};val before=pcm.copyOf();val out=FloatArray(256)
  tap.feed(pcm,0,512);assertFalse(tap.active);assertEquals(0,tap.latest(out))
  tap.start();tap.feed(pcm,0,512);assertContentEquals(before,pcm);assertEquals(512,tap.latest(out));assertTrue(out.all{it==.125f})
  val wrapped=FloatArray(6000){it.toFloat()};tap.feed(wrapped,0,3000);assertEquals(3512,tap.latest(out));assertEquals(5996.5f,out[out.lastIndex-1]);assertEquals(5998.5f,out.last())
  tap.stop();assertFalse(tap.active);assertEquals(0,tap.latest(out));tap.start();assertEquals(0,tap.latest(out))
 }
 @Test fun androidToneBandAndSilenceRules(){
  val bars=DesktopSpectrumBars();val tone=FloatArray(1024){(.8*sin(2*PI*1000*it/48000)).toFloat()};val levels=bars.compute(tone).copyOf();val peak=levels.indices.maxBy{levels[it]}
  val lo=40.0*400.0.pow(peak/24.0);val hi=40.0*400.0.pow((peak+1)/24.0)
  assertTrue(1000.0 in lo*.9..hi*1.1);assertTrue(levels[peak]>.8f);assertTrue(levels[0]<.3f);assertTrue(bars.compute(FloatArray(1024)).all{it==0f})
 }
 @Test fun activeTapAllocatesNothingAfterWarmup(){
  val tap=DesktopVisualizerTap();tap.start();val pcm=FloatArray(256){.1f}
  val bean=java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
  assertTrue(bean.isThreadAllocatedMemorySupported);bean.isThreadAllocatedMemoryEnabled=true
  repeat(50000){tap.feed(pcm,0,128)};val id=Thread.currentThread().threadId();val before=bean.getThreadAllocatedBytes(id)
  repeat(10000){tap.feed(pcm,0,128)};assertEquals(0,bean.getThreadAllocatedBytes(id)-before);tap.stop()
 }
 @Test fun hiddenStopsFramesFreesRingAndStaleGenerationCannotRestartIt(){
  val frames=CopyOnWriteArrayList<AudioEvent.VisualizerFrame>()
  DesktopVisualizer(frames::add).use{v->
   Thread.sleep(80);assertTrue(frames.isEmpty());assertFalse(v.tap.active)
   v.configure(AudioCommand.SetVisualizer(1,1,true));waitFor{frames.isNotEmpty()};v.configure(AudioCommand.SetVisualizer(2,2,false));val n=frames.size
   assertFalse(v.tap.active);v.configure(AudioCommand.SetVisualizer(3,1,true));Thread.sleep(100);assertEquals(n,frames.size);assertFalse(v.tap.active)
   assertTrue(frames.all{it.levels.size==24&&it.levels.all{it==0f}})
  }
 }
 @Test fun silentVisualizerPausesTimerAndResumesWhenNewAudioArrives(){
  val frames=CopyOnWriteArrayList<AudioEvent.VisualizerFrame>()
  DesktopVisualizer(frames::add).use{v->
   v.configure(AudioCommand.SetVisualizer(1,1,true))
   waitFor{frames.isNotEmpty()}
   Thread.sleep(160)
   val silentCount=frames.size
   assertEquals(1,silentCount,"silent visualizer emits one settled-zero frame then pauses its timer")
   v.tap.feed(FloatArray(4096){(.8*sin(2*PI*1000*(it/2)/48000)).toFloat()},0,2048)
   waitFor{frames.size>silentCount&&frames.last().levels.max()>.5f}
   v.configure(AudioCommand.SetVisualizer(2,2,false))
  }
 }
 @Test fun framesAreCappedAndFallWhenNoNewAudioComes(){
  val frames=CopyOnWriteArrayList<Pair<Long,AudioEvent.VisualizerFrame>>()
  DesktopVisualizer({frames+=System.nanoTime() to it}).use{v->
   v.configure(AudioCommand.SetVisualizer(1,1,true));v.tap.feed(FloatArray(4096){(.8*sin(2*PI*1000*(it/2)/48000)).toFloat()},0,2048)
   waitFor{frames.size>=5};v.configure(AudioCommand.SetVisualizer(2,2,false))
   val peaks=frames.map{it.second.levels.max()};assertTrue(peaks.first()>.8f);assertTrue(peaks.last()<peaks.first())
   assertTrue(frames.zipWithNext().all{(a,b)->b.first-a.first>=33_000_000L})
  }
 }
 @Test fun hiddenMinimizedAndReducedMotionNeverEnableTheTap(){
  for(shown in listOf(false,true))for(visible in listOf(false,true))for(reduced in listOf(false,true))assertEquals(shown&&visible&&!reduced,visualizerRuns(shown,visible,reduced))
  assertEquals(visualizerStill(),visualizerStill());assertEquals(24,visualizerStill().size)
 }
 @Test fun commandAndFixedSizeFrameRoundTripAndRejectBadValues(){
  val cmd=AudioCommand.SetVisualizer(1,2,true);val c=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(c),cmd);assertEquals(cmd,AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(c.toByteArray()))))
  val frame=AudioEvent.VisualizerFrame(1,3,2,List(24){it/24f});val b=ByteArrayOutputStream();AudioIpcTransport.writeEvent(DataOutputStream(b),frame);assertEquals(125,b.size());assertEquals(frame,AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(b.toByteArray()))))
  for(bad in listOf(frame.copy(levels=listOf(0f)),frame.copy(levels=List(24){Float.NaN}),frame.copy(generation=0)))assertFailsWith<IllegalArgumentException>{AudioIpcTransport.writeEvent(DataOutputStream(ByteArrayOutputStream()),bad)}
  val corrupt=b.toByteArray();java.nio.ByteBuffer.wrap(corrupt).putFloat(29,Float.NaN);assertFailsWith<IllegalArgumentException>{AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(corrupt)))}
 }
 @Test fun bridgeReplaysVisibilityAfterHandshakeAndRejectsLateFrames(){
  val commands=CopyOnWriteArrayList<AudioCommand>();var emit:((AudioEvent)->Unit)?=null
  DesktopAudioBridge(runtimeFactory={send->emit=send;DesktopAudioRuntime(send,{TestPcmOutput()},TestDecoderFactory)},onCommand={commands+=it}).use{bridge->
   bridge.setVisualizerEnabled(true);assertTrue(commands.isEmpty())
   assertTrue(bridge.sendCommand(AudioCommand.Handshake(bridge.nextId(),AudioProtocol.BUILD_ID,0)).success)
   waitFor{bridge.visualizer.value!=null};val old=checkNotNull(bridge.visualizer.value);assertTrue(commands.any{it is AudioCommand.SetVisualizer&&it.enabled})
   bridge.setVisualizerEnabled(false);assertNull(bridge.visualizer.value);emit!!(old);assertNull(bridge.visualizer.value)
   bridge.setVisualizerEnabled(true);emit!!(old);assertNull(bridge.visualizer.value);waitFor{bridge.visualizer.value?.generation!=old.generation&&bridge.visualizer.value!=null}
   bridge.setVisualizerEnabled(false)
  }
 }
 @Test fun actualMixerOutputIsBitIdenticalWithTapEnabled(){
  fun render(active:Boolean):FloatArray{
   val captured=CopyOnWriteArrayList<FloatArray>();val count=AtomicLong();val faults=CopyOnWriteArrayList<AudioEvent.Fault>()
   val output=object:PcmOutput{
    override val sampleRate=48000;override val channels=2
    @Volatile var started=false
    @Volatile var presented=0L
    override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int{val accepted=minOf(frames,257);captured+=samples.copyOfRange(offsetFrames*2,(offsetFrames+accepted)*2);val submitted=count.addAndGet(accepted.toLong());if(started)presented=submitted;return accepted}
    override fun presentedFrames()=presented;override fun setPlaying(playing:Boolean){started=playing;if(playing)presented=count.get()};override fun reset(){count.set(0);presented=0};override fun close(){}
   }
   val decoder=PcmDecoderFactory{object:PcmDecoder{
    override val durationMs=1000L;var at=0
    override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames,48000-at);for(i in 0 until n*2)target[i]=sin((at+i/2)*.1).toFloat()*.2f;at+=n;return n}
    override fun seek(frame:Long):Long{at=frame.toInt();return frame};override fun close(){}
   }}
   DesktopDualDeckMixer({output},decoder,onFault={faults+=it}).use{mixer->
    if(active)mixer.visualizerTap.start();mixer.volume=.7f;mixer.prepareSource("tone","test-only-tone");mixer.loadQueue(listOf("tone"));mixer.setPlaying(true);waitFor{count.get()>=48000};mixer.setPlaying(false);assertTrue(faults.isEmpty())
    if(active){
     val mono=FloatArray(1024);assertTrue(mixer.visualizerTap.latest(mono)>0)
     val actual=captured.flatMap{it.asList()}.takeLast(2048)
     assertContentEquals(FloatArray(1024){(actual[it*2]+actual[it*2+1])*.5f},mono)
    }
   }
   return captured.flatMap{it.asList()}.toFloatArray()
  }
  val off=render(false);val on=render(true);assertEquals(96000,off.size);assertContentEquals(off,on)
 }
}
