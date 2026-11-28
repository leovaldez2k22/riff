package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Test
import kotlin.test.*
class TransitionMixerPolicyTest {
 private fun run(duration:Long=20000,remaining:Long=2300,hints:TransitionHints=TransitionHints(),nextHints:TransitionHints=TransitionHints(),repeat:RepeatMode=RepeatMode.Off,sleep:SleepPlan=SleepPlan(),test:(DesktopDualDeckMixer,CopyOnWriteArrayList<AudioEvent.ClockAnchor>)->Unit){
  val root=kotlin.io.path.createTempDirectory("riff-transition-policy-").toFile();val anchors=CopyOnWriteArrayList<AudioEvent.ClockAnchor>()
  try{DesktopDualDeckMixer({TestPcmOutput()},PcmDecoderFactory{object:PcmDecoder{
   override val durationMs=duration;var at=0L;override val sourceKind="file"
   override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames.toLong(),duration*48-at).coerceAtLeast(0).toInt();repeat(n*2){target[it]=.2f};at+=n;return n}
   override fun seek(frame:Long):Long{at=frame;return frame};override fun close(){}
  }},onClockAnchor={anchors+=it},analysisDirectory=root).use{m->
   m.prepareSource("out","out",hints=hints);m.prepareSource("in","in",hints=nextHints);m.loadQueue(listOf("out","in"),startPositionMs=duration-remaining,crossfade=true,repeat=repeat);m.configureSleep(sleep);m.setPlaying(true);test(m,anchors)
  }}finally{root.deleteRecursively()}
 }
 private fun await(condition:()->Boolean){val end=System.nanoTime()+15000000000L;while(!condition()){check(System.nanoTime()<end){"Transition policy did not settle"};Thread.sleep(5)}}
 @Test fun repeatOneShortLateAndEverySleepModeNeverBlend(){
  fun noBlend(m:DesktopDualDeckMixer,a:CopyOnWriteArrayList<AudioEvent.ClockAnchor>){await{a.any{(it.presentation?.cycle?:0)>0}||!m.isPlaying()};m.setPlaying(false);assertTrue(a.none{it.secondaryEntryId!=null})}
  run(repeat=RepeatMode.One,test=::noBlend);run(duration=13000,test=::noBlend);run(remaining=500,test=::noBlend)
  for(s in listOf(SleepPlan(SleepMode.Deadline,deadlineMs=System.currentTimeMillis()+3600000),SleepPlan(SleepMode.Tracks,songsLeft=2),SleepPlan(SleepMode.Queue)))run(sleep=s,test=::noBlend)
 }
 @Test fun liveVideoEpisodeAndUnsupportedOnEitherSideNeverBlend(){
  for(h in listOf(TransitionHints(isLive=true),TransitionHints(isVideo=true),TransitionHints(isMusic=false),TransitionHints(supportedSource=false)))for(first in listOf(true,false)){
   run(hints=if(first)h else TransitionHints(),nextHints=if(first)TransitionHints()else h){m,a->await{a.any{it.currentEntryId=="in"}};m.setPlaying(false);assertTrue(a.none{it.secondaryEntryId!=null})}
  }
 }
 @Test fun anEligiblePairStillBlendsAndSleepCancelsItsOwnedLevelsWithoutAnEpochReset(){
  run{m,a->await{a.any{it.secondaryEntryId=="in"}};val epoch=m.getTimelineEpoch();assertTrue(m.diagnostics().getValue("blendStarted").jsonPrimitive.boolean);m.configureSleep(SleepPlan(SleepMode.Deadline,deadlineMs=System.currentTimeMillis()+3600000));assertFalse(m.diagnostics().getValue("blendStarted").jsonPrimitive.boolean);assertEquals(epoch,m.getTimelineEpoch());assertEquals("SLEEP_ACTIVE",m.diagnostics().getValue("blendReason").jsonPrimitive.content);await{a.any{it.currentEntryId=="in"}};m.setPlaying(false)}
 }
 @Test fun startedPlanKeepsItsLengthAcrossModeChanges(){
  run{m,a->await{a.any{it.secondaryEntryId=="in"}};m.configureBlend(BlendMode.Automix,9000,true);assertEquals("crossfade",m.diagnostics().getValue("blendMode").jsonPrimitive.content);assertEquals(2000,m.diagnostics().getValue("blendLengthMs").jsonPrimitive.int);await{a.any{it.currentEntryId=="in"}};m.setPlaying(false);assertEquals(9000,m.diagnostics().getValue("blendLengthMs").jsonPrimitive.int);assertEquals("automix",m.diagnostics().getValue("blendMode").jsonPrimitive.content)}
 }
 @Test fun lateIneligibleSourceFactsCancelSmoothlyButRetainTheOrdinaryNextEntry(){
  run{m,a->await{a.any{it.secondaryEntryId=="in"}};val epoch=m.getTimelineEpoch()
   m.prepareSource("in","in",hints=TransitionHints(isVideo=true))
   assertFalse(m.diagnostics().getValue("blendStarted").jsonPrimitive.boolean);assertEquals("SOURCE_INELIGIBLE",m.diagnostics().getValue("blendReason").jsonPrimitive.content)
   await{a.any{it.currentEntryId=="in"}};assertEquals(epoch,m.getTimelineEpoch());m.setPlaying(false)
  }
 }

}
