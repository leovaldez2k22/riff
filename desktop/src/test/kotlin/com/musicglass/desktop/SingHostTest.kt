package com.musicglass.desktop

import java.io.File
import java.util.concurrent.*
import java.util.concurrent.atomic.*
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class SingHostTest {
 @get:Rule val folder=TemporaryFolder()
 @Volatile private var lastHost:DesktopHost?=null
 /** Liveness bounds, not speed checks: 25 November 2026, 8 s and 5 s ran out on a loaded lane machine. */
 private fun waitFor(condition:()->Boolean){val until=System.nanoTime()+30_000_000_000L;while(!condition()){check(System.nanoTime()<until){"Sing host did not settle: ${lastHost?.snapshot?.sing}"};Thread.sleep(5)}}
 private fun host(directory:File,source:(SongItem)->SingInput?,model:()->SingInference={object:SingInference{override fun mask(magnitudes:FloatArray)=FloatArray(magnitudes.size){1f};override fun close(){}}},selected:SongItem?=null):DesktopHost{
  val song=selected?:FixtureTracks.all.first().copy(id="youtube:sing0000001",sourcePath="youtube:sing0000001",scope="guest",durationMs=5000)
  val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},singFixtureDecoder(),analysisDirectory=File(directory,"automix"),routeMonitorFactory=OutputRouteMonitorFactory{_,_,_,_->AutoCloseable{}})})
  return DesktopHost(bridge,directory,java.util.concurrent.Executor{it.run()},HostSnapshot(currentTrack=song,currentEntryId="entry",queueEntries=listOf(QueueEntry("entry",song))),describeSource={key,_->DurableAudioSource.Provider(key)},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=false,lyricsLookup=LocalOnlyTestLyricsLookup,singModelFactory={model()},singDecoder=PcmDecoderFactory{object:PcmDecoder{
   override val durationMs=1000L;var at=0
   override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames,48000-at);repeat(n*2){target[it]=.1f};at+=n;return n};override fun seek(frame:Long):Long{at=frame.toInt();return frame};override fun close(){}
  }},singSource=source,singPollMs=20,
   // The controller's rules are tested here, not scheduling: at the lowest priority a loaded machine starved the job.
   singWorkPriority=Thread.NORM_PRIORITY).also{lastHost=it}
 }
 @Test fun actualHostPreparesReadyCacheAppliesPolicyAndClearsAllVisibleOwners(){
  val directory=folder.newFolder();val source=folder.newFile().apply{writeText("complete-fake-encoded-song")};val active=AtomicInteger()
  host(directory,{active.incrementAndGet();SingInput(source){active.decrementAndGet()}}).use{h->
   h.dispatch(DesktopCommand.OpenSing);waitFor{h.snapshot.sing.status==SingSongStatus.CanPrepare}
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Enabled(true)));assertTrue(h.snapshot.singEnabled)
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Prepare));waitFor{h.snapshot.sing.status==SingSongStatus.Ready};assertTrue(h.snapshot.sing.bytes>0);waitFor{active.get()==0}
   val key=h.snapshot.sing.key;assertTrue(singStoreFor(File(directory,"sing/instrumentals"),key).has(singStoreId(key)))
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Clear));waitFor{!h.snapshot.sing.clearing&&h.snapshot.sing.status==SingSongStatus.CanPrepare};assertFalse(singStoreFor(File(directory,"sing/instrumentals"),key).has(singStoreId(key)))
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Close));waitFor{active.get()==0};assertFalse(h.snapshot.sing.open)
  }
  assertTrue(DesktopSettings.fromJson(kotlinx.serialization.json.Json.parseToJsonElement(File(directory,SettingsStore.FILE_NAME).readText()) as kotlinx.serialization.json.JsonObject).singEnabled)
 }
 @Test fun cacheHitBeforeQueuedPreparationReleasesTheUnusedInputWithoutOpeningTheModel(){
  val directory=folder.newFolder();val source=folder.newFile().apply{writeText("fake")};val active=AtomicInteger();val models=AtomicInteger()
  host(directory,{active.incrementAndGet();SingInput(source){active.decrementAndGet()}},{models.incrementAndGet();error("A cache hit must not load the model")}).use{h->
   h.dispatch(DesktopCommand.OpenSing);waitFor{h.snapshot.sing.status==SingSongStatus.CanPrepare};val key=h.snapshot.sing.key
   assertTrue(singStoreFor(File(directory,"sing/instrumentals"),key).put(singStoreId(key),48000,2,"a".repeat(64)){it.write(ByteArray(48000*4));48000L})
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Prepare));waitFor{h.snapshot.sing.status==SingSongStatus.Ready&&active.get()==0};assertEquals(0,models.get())
  }
 }
 @Test fun anUnplayedLocalFileIsHashedBeforePreparationAndItsCacheCanBeCleared(){
  val directory=folder.newFolder();val source=folder.newFile().apply{writeText("fake local song bytes")};val song=FixtureTracks.all.first().copy(id="local-unplayed",sourcePath=source.path,scope="local",durationMs=1000)
  assertNull(singReference(song))
  host(directory,{SingInput(source)},selected=song).use{h->
   h.dispatch(DesktopCommand.OpenSing);waitFor{h.snapshot.sing.status==SingSongStatus.CanPrepare};val key=h.snapshot.sing.key
   assertEquals(key,singReference(song,h.snapshot.sourceDescriptors));assertIs<DurableAudioSource.Local>(h.snapshot.sourceDescriptors[audioSourceKey(song)])
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Prepare));waitFor{h.snapshot.sing.status==SingSongStatus.Ready}
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Clear));waitFor{!h.snapshot.sing.clearing&&h.snapshot.sing.status==SingSongStatus.CanPrepare};assertFalse(singStoreFor(File(directory,"sing/instrumentals"),key).has(singStoreId(key)))
  }
 }
 @Test fun cachedStreamLoadingPollsOnlyWhileThePanelIsOpenAndReleasesLateLeases(){
  val directory=folder.newFolder();val source=folder.newFile().apply{writeText("complete-fake-encoded-song")};val complete=AtomicBoolean();val calls=AtomicInteger();val active=AtomicInteger()
  host(directory,{calls.incrementAndGet();if(complete.get()){active.incrementAndGet();SingInput(source){active.decrementAndGet()}}else null}).use{h->
   h.dispatch(DesktopCommand.OpenSing);waitFor{calls.get()>=2};assertEquals(SingSongStatus.Loading,h.snapshot.sing.status)
   complete.set(true);waitFor{h.snapshot.sing.status==SingSongStatus.CanPrepare};h.dispatch(DesktopCommand.Sing(SingPanelAction.Close));waitFor{active.get()==0};val n=calls.get();Thread.sleep(100);assertEquals(n,calls.get())
  }
 }
 @Test fun closingDuringSourceAcquisitionDropsTheLateResultAndReleasesItsLease(){
  val entered=CountDownLatch(1);val release=CountDownLatch(1);val released=CountDownLatch(1);val source=folder.newFile().apply{writeText("fake")}
  host(folder.newFolder(),{entered.countDown();release.await();SingInput(source){released.countDown()}}).use{h->
   try{h.dispatch(DesktopCommand.OpenSing);assertTrue(entered.await(30,TimeUnit.SECONDS),"the model was not reached: ${lastHost?.snapshot?.sing}");h.dispatch(DesktopCommand.Sing(SingPanelAction.Close));release.countDown();assertTrue(released.await(30,TimeUnit.SECONDS));assertFalse(h.snapshot.sing.open)}finally{release.countDown()}
  }
 }
 @Test fun queuedPreparationCancellationReleasesItsAlreadyAcquiredInput(){
  val source=folder.newFile().apply{writeText("fake")};val active=AtomicInteger();val entered=CountDownLatch(1);val release=CountDownLatch(1)
  host(folder.newFolder(),{active.incrementAndGet();SingInput(source){active.decrementAndGet()}},{object:SingInference{
   override fun mask(magnitudes:FloatArray):FloatArray{entered.countDown();while(release.count>0)try{release.await()}catch(_:InterruptedException){};return FloatArray(magnitudes.size){1f}}
   override fun close(){}
  }}).use{h->
   try{
    h.dispatch(DesktopCommand.OpenSing);waitFor{h.snapshot.sing.status==SingSongStatus.CanPrepare};h.dispatch(DesktopCommand.Sing(SingPanelAction.Prepare));assertTrue(entered.await(30,TimeUnit.SECONDS),"the model was not reached: ${lastHost?.snapshot?.sing}")
    h.dispatch(DesktopCommand.Sing(SingPanelAction.Stop));waitFor{h.snapshot.sing.status==SingSongStatus.CanPrepare&&active.get()>=2};h.dispatch(DesktopCommand.Sing(SingPanelAction.Prepare))
    h.dispatch(DesktopCommand.Sing(SingPanelAction.Stop));h.dispatch(DesktopCommand.Sing(SingPanelAction.Close));waitFor{active.get()==1}
    release.countDown();waitFor{active.get()==0}
   }finally{release.countDown()}
  }
 }
 @Test fun ownerChangeCancelsPreparationAndRejectsOldPanelActions(){
  val entered=CountDownLatch(1);val source=folder.newFile().apply{writeText("fake")};val closed=CountDownLatch(1)
  host(folder.newFolder(),{SingInput(source)}, {object:SingInference{override fun mask(magnitudes:FloatArray):FloatArray{entered.countDown();try{CountDownLatch(1).await()}catch(_:InterruptedException){};return FloatArray(magnitudes.size){1f}};override fun close(){closed.countDown()}}}).use{h->
   val old=h.accounts.token.value;h.dispatch(DesktopCommand.OpenSing);waitFor{h.snapshot.sing.status==SingSongStatus.CanPrepare};val key=h.snapshot.sing.key;h.dispatch(DesktopCommand.Sing(SingPanelAction.Prepare));assertTrue(entered.await(30,TimeUnit.SECONDS),"the model was not reached: ${lastHost?.snapshot?.sing}")
   runBlocking{h.accounts.transitionVerified("UC"+"A".repeat(22))};waitFor{!h.snapshot.sing.open};assertTrue(closed.await(30,TimeUnit.SECONDS))
   h.dispatch(DesktopCommand.Sing(SingPanelAction.Enabled(true),old,key));assertFalse(h.snapshot.singEnabled)
  }
 }
}
