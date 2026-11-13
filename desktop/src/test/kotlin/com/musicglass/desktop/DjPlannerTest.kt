package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import org.junit.Test
import kotlin.test.*
class DjPlannerTest {
 private val entries=listOf("past","now","fast","unknown","slow","pin").map{QueueEntry(it,FixtureTracks.all.first())}
 @Test fun appliesOnlyUpcomingAsOneIdentityPermutation(){
  val ids=entries.map{it.queueId};val target=listOf("slow","unknown","fast","pin")
  val result=djApplyQueue(entries,4,"now",4,"now",ids,target,setOf("pin"))!!
  assertEquals(listOf("past","now")+target,result.map{it.queueId});assertSame(entries[0],result[0]);assertSame(entries[1],result[1])
  assertEquals(AudioPlan.Patch(result.map{it.queueId},"now"),planAudio(QueueView.of(entries,"now"),QueueView.of(result,"now"),false))
 }
 @Test fun rejectsChangedRevisionCurrentIdentityPinsAndInvalidPermutation(){
  val ids=entries.map{it.queueId};val target=listOf("slow","unknown","fast","pin")
  assertNull(djApplyQueue(entries,5,"now",4,"now",ids,target,setOf("pin")))
  assertNull(djApplyQueue(entries,4,"fast",4,"now",ids,target,setOf("pin")))
  assertNull(djApplyQueue(entries,4,"now",4,"now",ids,target,setOf("slow")))
  assertNull(djApplyQueue(entries,4,"now",4,"now",ids,listOf("slow","unknown","fast","fast"),emptySet()))
 }
 @Test fun unknownTempoStaysButUnknownKeyCanMoveAsAndroidShips(){
  val slots=listOf(DjSlot("fast",DjFacts(140.0,null)),DjSlot("unknown",null),DjSlot("slow",DjFacts(100.0,null)),DjSlot("pin",DjFacts(90.0,null),true))
  assertEquals(listOf("slow","unknown","fast","pin"),djOrder(slots,null,DjMode.BuildUp))
 }
 @Test fun invalidTemposCannotHangTheQueue(){
  for(bpm in listOf(0.0,-1.0,Double.NaN,Double.POSITIVE_INFINITY)){
   assertFailsWith<IllegalArgumentException>{foldedBpm(bpm)}
   assertFalse(DjSlot("bad",DjFacts(bpm,null)).movable)
  }
 }
 @Test fun djModeRoundTripsAndInvalidOrMissingModesDefault(){
  for(mode in DjMode.entries)assertEquals(mode,DesktopSettings.fromJson(DesktopSettings(djMode=mode).toJson()).djMode)
  assertEquals(DjMode.Steady,DesktopSettings.fromJson(kotlinx.serialization.json.Json.parseToJsonElement("{\"djMode\":\"future\"}").let{it as kotlinx.serialization.json.JsonObject}).djMode)
 }
}
