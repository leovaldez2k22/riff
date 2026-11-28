package com.musicglass.desktop
import org.junit.Test
import kotlin.test.*
import java.lang.management.ManagementFactory

class AllSilenceProcessorTest {
 private data class Result(val pcm:List<Float>,val positions:List<Long>,val skipped:Long)
 private fun process(frames:Int,chunk:Int=1024,value:(Int,Int)->Float):Result{
  val out=ArrayList<Float>();val positions=ArrayList<Long>()
  val processor=AllSilenceProcessor{pcm,offset,n,position->repeat(n){i->positions+=position+i;out+=pcm[(offset+i)*2];out+=pcm[(offset+i)*2+1]}}
  val pcm=FloatArray(2048);val quiet=BooleanArray(1024);var at=0
  while(at<frames){val n=minOf(chunk,frames-at);repeat(n){f->repeat(2){c->pcm[f*2+c]=value(at+f,c)};quiet[f]=kotlin.math.abs(pcm[f*2])<=1024f/32768&&kotlin.math.abs(pcm[f*2+1])<=1024f/32768};processor.queue(pcm,n,quiet);at+=n}
  processor.finish();return Result(out,positions,processor.skippedFrames)
 }
 @Test fun noiseAndShortPausesRemainExactlyUnchanged(){
  val frames=48000
  val result=process(frames){f,c->if(f in 10000..12000)0f else if(c==0).2f else -.3f}
  assertEquals(frames,result.positions.size);assertEquals(0,result.skipped)
  repeat(frames){f->assertEquals(if(f in 10000..12000)0f else .2f,result.pcm[f*2]);assertEquals(if(f in 10000..12000)0f else -.3f,result.pcm[f*2+1])}
 }
 @Test fun oneSecondOfSilenceRetainsBothEdgesAndTwentyPercentInside(){
  val result=process(144000){f,_->if(f in 48000 until 96000)0f else .2f}
  assertEquals(109440,result.positions.size);assertEquals(34560,result.skipped)
  assertEquals((0L until 48000).toList(),result.positions.take(48000));assertEquals((96000L until 144000).toList(),result.positions.takeLast(48000))
  assertTrue(48000L in result.positions);assertTrue(95999L in result.positions);assertTrue(result.positions.zipWithNext().all{it.second>it.first})
 }
 @Test fun longSilenceIsCappedAtTwoSecondsAndOneLoudChannelPreventsSkipping(){
  val silent=process(960000){_,_->0f};assertEquals(96000,silent.positions.size);assertEquals(864000,silent.skipped);assertEquals(959999,silent.positions.last())
  val stereo=process(48000){_,c->if(c==0)0f else -.04f};assertEquals(0,stereo.skipped);assertEquals(48000,stereo.positions.size)
 }
 @Test fun thresholdAndIntegerPercentageFadesMatchMedia3Defaults(){
  val result=process(4800){_,_->1024f/32768}
  assertEquals(4800,result.positions.size);assertEquals(0,result.skipped)
  assertEquals(1024f/32768,result.pcm.first());assertEquals(1024f/32768*.1f,result.pcm[2399*2]);assertEquals(1024f/32768*.1f,result.pcm[2400*2]);assertEquals(1024f/32768,result.pcm.last())
  assertEquals(0,process(9600){_,_->1025f/32768}.skipped)
 }
 @Test fun allQuietOutputIsInvariantAcrossInputPartitions(){
  val a=process(98765,1024){_,_->.001f};val b=process(98765,97){_,_->.001f}
  assertEquals(a,b)
 }
 @Test fun resetDropsOnlyUnpresentedOldTimelineAndFinishNeverDuplicates(){
  val positions=mutableListOf<Long>();val p=AllSilenceProcessor{_,_,n,at->repeat(n){positions+=at+it}}
  p.queue(FloatArray(2048),1024,BooleanArray(1024){true});assertEquals(1024,p.pendingFrames)
  p.reset(50000);p.queue(FloatArray(2048){.2f},1024,BooleanArray(1024));p.finish();p.finish()
  assertEquals((50000L until 51024).toList(),positions);assertEquals(0,p.pendingFrames)
 }
 @Test fun steadyNoiseAndQuietProcessingAllocateNoRenderObjects(){
  val bean=ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean;bean.isThreadAllocatedMemoryEnabled=true
  val p=AllSilenceProcessor{_,_,_,_->};val pcm=FloatArray(2048);val quiet=BooleanArray(1024)
  repeat(20000){quiet.fill(it%2==0);p.queue(pcm,1024,quiet)}
  val id=Thread.currentThread().threadId();val before=bean.getThreadAllocatedBytes(id)
  repeat(10000){quiet.fill(it%2==0);p.queue(pcm,1024,quiet)}
  assertEquals(0,bean.getThreadAllocatedBytes(id)-before)
 }
}
