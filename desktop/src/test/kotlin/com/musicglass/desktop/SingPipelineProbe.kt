package com.musicglass.desktop

import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*
import kotlinx.serialization.json.*

/** Owner-selected real encoded audio + actual prepared model PCM; output remains in test memory. */
internal object SingPipelineProbe {
 private fun read(decoder:PcmDecoder,frames:Int):FloatArray{
  val out=FloatArray(frames*2);val block=FloatArray(8192);var at=0
  while(at<frames){val n=decoder.read(block,minOf(4096,frames-at));check(n>0);block.copyInto(out,at*2,0,n*2);at+=n}
  return out
 }
 @JvmStatic fun main(args:Array<String>){
  require(args.size==3);val input=File(args[0]);val benchmark=File(args[1]);val evidence=File(args[2]).apply{mkdirs()}
  val key="benchmark-"+singSha(input);val store=SingStore(File(benchmark,"instrumentals"),keepFree=0)
  var originalError=0f;var instrumentalError=0f
  val on=AtomicBoolean(false)
  SingPcmDecoder(FfmpegPcmDecoder(input.path),store,key,{on.get()}).use{sing->FfmpegPcmDecoder(input.path).use{original->
   check(sing.seek(48000)==48000L);check(original.seek(48000)==48000L)
   val first=read(sing,100);val expected=read(original,100);originalError=first.indices.maxOf{abs(first[it]-expected[it])}
   on.set(true);val filtered=read(sing,4096);read(original,4096)
   val kept=FloatArray(8192);store.open(key)!!.use{check(it.read(kept,48100,4096)==4096)}
   instrumentalError=(3000 until kept.size).maxOf{abs(filtered[it]-kept[it])}
   on.set(false);val back=read(sing,4096);val expectedBack=read(original,4096)
   originalError=maxOf(originalError,(3000 until back.size).maxOf{abs(back[it]-expectedBack[it])})
  }}
  check(originalError<=1e-6f&&instrumentalError<=1e-6f)
  val anchors=CopyOnWriteArrayList<AudioEvent.ClockAnchor>();val faults=CopyOnWriteArrayList<AudioEvent.Fault>()
  on.set(false)
  var drift=0L;var epoch=0L
  DesktopDualDeckMixer({TestPcmOutput()},PcmDecoderFactory{FfmpegPcmDecoder(it)},onClockAnchor={anchors+=it},onFault={faults+=it},analysisDirectory=File(evidence,"automix"),singDecoder={_,raw->SingPcmDecoder(raw,store,key,{on.get()})}).use{mixer->
   fun await(position:Long){val until=System.nanoTime()+20_000_000_000L;while((anchors.lastOrNull()?.contentPositionMs?:0)<position){check(faults.isEmpty()){faults.toString()};check(System.nanoTime()<until){"Memory-output pipeline did not reach $position ms"};Thread.sleep(5)}}
   mixer.volume=.5f;mixer.prepareSource("real-song",input.path,1.25f,com.musicglass.desktop.automix.TransitionHints(),2);mixer.loadQueue(listOf("real-song"));mixer.setPlaying(true);await(1000)
   epoch=mixer.getTimelineEpoch();on.set(true);await(4000);on.set(false);await(7000);mixer.setPlaying(false)
   check(faults.isEmpty());check(anchors.all{it.timelineEpoch==epoch})
   drift=anchors.zipWithNext().maxOfOrNull{(a,b)->abs((b.contentPositionMs-a.contentPositionMs)-((b.samplesRendered-a.samplesRendered)*1.25/48).toLong())}?:0
   check(drift<=28){"Content-clock drift exceeds one processed 1024-frame buffer: $drift ms"}
  }
  check(NativeAudio.handleCounts().contentEquals(longArrayOf(0,0)));check(NativeAudio.tempoHandleCount()==0);check(NativeAudio.audioThreadRegistrationCount()==0);check(java.awt.Window.getWindows().isEmpty())
  val report=buildJsonObject{put("scope","Actual owner-selected full encoded song and prepared model PCM; direct alignment and native speed/pitch mixer into test memory only; no sound/window/account");put("sourceSha256",singSha(input));put("originalMaxSampleError",originalError);put("instrumentalMaxSampleError",instrumentalError);put("rate",1.25);put("pitchSemitones",2);put("maxClockDriftMs",drift);put("timelineEpoch",epoch);put("anchors",anchors.size);put("nativeDecodersAfter",0);put("nativeSinksAfter",0);put("nativeTempoHandlesAfter",0);put("windows",0)}
  File(evidence,"pipeline.json").writeText(report.toString());println(report)
 }
}
