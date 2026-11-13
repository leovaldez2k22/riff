package com.musicglass.desktop
import org.junit.Test
import kotlin.test.*
/** RouteResumeTest's Android rules, adapted to a single atomic Windows endpoint state. */
class RouteResumeTest {
 private fun value(id:String="buds",up:Boolean=true,mute:Boolean=false,volume:Float=1f,call:Boolean=false)=AudioEvent.OutputRoute(1,0,1,id,up,mute,volume,call)
 @Test fun theSameOutputBackInTimeResumesOnce(){
  val r=OutputResume();r.event(value(),0,true,true,false)
  assertEquals(RouteDecision.Pause,r.event(value(up=false),1000,true,true,false))
  assertEquals(RouteDecision.None,r.event(value("car"),60000,false,true,false))
  assertEquals(RouteDecision.Resume,r.event(value(),601000,false,true,false))
  assertEquals(RouteDecision.None,r.event(value(),602000,false,true,false))
 }
 @Test fun aLateReturnACallOrAnyOtherChangeEndsTheWait(){
  for(reason in listOf("late","call","manual")){
   val r=OutputResume();r.event(value(up=false),0,true,true,false)
   if(reason=="call")r.event(value(up=false,call=true),100,false,true,false)
   if(reason=="manual")r.cancel()
   assertEquals(RouteDecision.None,r.event(value(),if(reason=="late")OUTPUT_RESUME_WINDOW_MS+1 else 200,false,true,false))
  }
    val duringCall=OutputResume()
    assertEquals(RouteDecision.Pause,duringCall.event(value(mute=true,call=true),0,true,true,true))
    assertEquals(RouteDecision.None,duringCall.event(value(),1,false,true,true))
 }
@Test fun aPauseNotCausedByTheOutputLeavingIsNeverResumed(){
  val r=OutputResume();r.event(value(up=false),0,false,true,false)
  assertEquals(RouteDecision.None,r.event(value(),100,false,true,false))
 }
 @Test fun windowsIdsAreOpaqueAndIndependentOfFriendlyNames(){
  assertEquals("{耳机-endpoint}",checkedOutputDeviceId("{耳机-endpoint}"));assertFails{checkedOutputDeviceId("")}
  val r=OutputResume();r.event(value("stable"),0,true,true,false);r.event(value("stable",up=false),1,true,true,false)
  assertEquals(RouteDecision.None,r.event(value("different"),2,false,true,false));assertEquals(RouteDecision.Resume,r.event(value("stable"),3,false,true,false))
 }
 @Test fun muteOnlyPausesWhenEnabledAndPlaying(){
  for(muted in listOf(true,false)){
   val r=OutputResume();assertEquals(RouteDecision.Pause,r.event(value(mute=muted,volume=if(muted)1f else 0f),0,true,false,true))
  }
  assertEquals(RouteDecision.None,OutputResume().event(value(mute=true),0,true,false,false))
  assertEquals(RouteDecision.None,OutputResume().event(value(mute=true),0,false,false,true))
 }
 @Test fun unmutingPlaysOnlyWhatTheMutePausedWithNoTimeLimit(){
  val r=OutputResume();r.event(value(mute=true),0,true,false,true)
  assertEquals(RouteDecision.Resume,r.event(value(),OUTPUT_RESUME_WINDOW_MS*100,false,false,true))
  assertEquals(RouteDecision.None,r.event(value(),OUTPUT_RESUME_WINDOW_MS*101,false,false,true))
  r.event(value(mute=true),0,true,false,true);r.cancel();assertEquals(RouteDecision.None,r.event(value(),1,false,false,true))
  r.event(value(mute=true),0,true,false,true);r.reset();assertEquals(RouteDecision.None,r.event(value(),1,false,false,true))
 }
 @Test fun deviceFaultCanArmBeforeTheRemovalCallbackButManualAndCallCancelIt(){
  val r=OutputResume();r.event(value(),0,true,true,true);r.lost(10,true,true)
  assertEquals(RouteDecision.Resume,r.event(value(),100,false,true,true))
  r.lost(200,true,true);r.event(value(call=true),201,false,true,true)
  assertEquals(RouteDecision.None,r.event(value(),202,false,true,true))
 }
 @Test fun theTwoOutputSwitchesRemainIndependent(){
  for(resume in listOf(false,true))for(change in listOf("event","fault","target")){
   val r=OutputResume();r.event(value(mute=true),0,true,resume,true)
   when(change){
    "event"->r.event(value(up=false),1,false,resume,true)
    "fault"->r.lost(1,false,resume)
    "target"->r.event(value("other"),1,false,resume,true)
   }
   assertEquals(RouteDecision.None,r.event(value(),2,false,resume,true),"$change, reconnect=$resume")
  }
  for(mute in listOf(false,true)){
   val r=OutputResume();r.event(value(up=false),0,true,true,mute)
   assertEquals(if(mute)RouteDecision.None else RouteDecision.Resume,r.event(value(mute=true),1,false,true,mute))
   if(mute)assertEquals(RouteDecision.Resume,r.event(value(),2,false,true,true))
  }
 }

}
