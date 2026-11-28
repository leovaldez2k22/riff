package com.musicglass.desktop

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.*
import java.util.concurrent.atomic.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

internal fun singFixtureDecoder(kind:String="file",channels:Int=2,analysis:File?=null,snapshot:((File)->Boolean)?=null)=PcmDecoderFactory{object:PcmDecoder{
 override val durationMs=120000L;override val sourceKind=kind;override val sourceChannelCount=channels;override val analysisFile=analysis
 var at=0L
 override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames.toLong(),durationMs*48-at).coerceAtLeast(0).toInt();repeat(n*2){target[it]=.1f};at+=n;return n}
 override fun seek(frame:Long):Long{at=frame;return frame}
 override fun cachedEncodedSnapshot(destination:File)=snapshot?.invoke(destination)?:false
 override fun close(){}
}}
class SingIntegrationTest {
 @get:Rule val folder=TemporaryFolder()
 private fun waitFor(condition:()->Boolean){val until=System.nanoTime()+7_000_000_000L;while(!condition()){check(System.nanoTime()<until){"Sing integration did not settle"};Thread.sleep(5)}}
 private fun rt(directory:File,decoder:PcmDecoderFactory=singFixtureDecoder(),output:()->PcmOutput={TestPcmOutput()},emit:(AudioEvent)->Unit={}):DesktopAudioRuntime=DesktopAudioRuntime(emit,output,decoder,analysisDirectory=File(directory,"automix"))
 private fun roundTrip(command:AudioCommand):AudioCommand{val out=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(out),command);return AudioIpcTransport.readCommand(DataInputStream(out.toByteArray().inputStream()))}
 private fun instrumental(root:File,ref:String){val store=singStoreFor(File(root,"sing/instrumentals"),ref);assertTrue(store.put(singStoreId(ref),48000,2,"a".repeat(64)){out->val block=ByteBuffer.allocate(48000*4).order(ByteOrder.LITTLE_ENDIAN);repeat(48000*2){block.putShort(13107.toShort())};repeat(30){out.write(block.array())};30*48000L})}
 @Test fun boundedSourceReferencesAndPolicyRoundTripWithoutReusingOldTags(){
  val ref="a".repeat(64)+"/"+"b".repeat(64)
  for(c in listOf(AudioCommand.SetSing(1,2,true),AudioCommand.AcquireSingSource(2,"entry",UUID.randomUUID().toString()),AudioCommand.PrepareSource(3,"entry","local",0,singReference=ref),AudioCommand.PrepareSources(4,listOf(PreparedSource("entry","local",singReference=ref)))))assertEquals(c,roundTrip(c))
  for(refBad in listOf("../bad",ref+"x","a".repeat(129)))assertFails{roundTrip(AudioCommand.PrepareSource(1,"e","x",0,singReference=refBad))}
  assertFails{roundTrip(AudioCommand.SetSing(1,0,true))};assertFails{roundTrip(AudioCommand.AcquireSingSource(1,"e","../bad"))}
  assertEquals(25,AudioProtocol.MINOR_VERSION)
 }
 @Test fun ownerAndLocalFingerprintChangeTheCacheReference(){
  val song=FixtureTracks.all.first().copy(id="youtube:sing0000001",scope="guest",sourcePath="youtube:sing0000001")
  assertNotEquals(singReference(song),singReference(song.copy(scope=musicScopeFor("private"))))
  val a=DurableAudioSource.Local("local",1,1,"a".repeat(64));val local=song.copy(id="local",sourcePath="local",scope="local")
  assertNotEquals(singReference(local,mapOf("local" to a)),singReference(local,mapOf("local" to a.copy(sha256="b".repeat(64)))))
  assertNull(singReference(song.copy(isEpisode=true)));assertNull(singReference(song.copy(isLive=true)))
 }
 @Test fun incompleteStreamExportsNothingAndNeverAcquiresMissingBytes(){
  val root=folder.newFolder();val whole=AtomicBoolean();val calls=AtomicInteger();val payload="complete-owned-encoded-recording".toByteArray()
  rt(root,singFixtureDecoder(kind="network",snapshot={destination->calls.incrementAndGet();if(whole.get()){destination.writeBytes(payload);true}else false})).use{runtime->
   assertTrue(runtime.execute(AudioCommand.PrepareSource(1,"e","injected-stream",0)).success);assertTrue(runtime.execute(AudioCommand.LoadQueue(2,listOf("e"))).success)
   val missing=SingTransfer(File(root,"sing/staging"),UUID.randomUUID().toString());assertEquals("loading",runtime.execute(AudioCommand.AcquireSingSource(3,"e",missing.token)).details);assertFalse(missing.file.exists())
   whole.set(true);val ready=SingTransfer(File(root,"sing/staging"),UUID.randomUUID().toString());assertEquals("ready",runtime.execute(AudioCommand.AcquireSingSource(4,"e",ready.token)).details);ready.input().use{assertContentEquals(payload,it.file.readBytes())}
   assertTrue(File(root,"sing/staging").listFiles().orEmpty().isEmpty());assertEquals(2,calls.get())
  }
 }
 @Test fun aPreparedIncomingDeckCanBeExportedWithoutChangingTheCurrentEntry(){
  val root=folder.newFolder();val encoded=folder.newFile().apply{writeText("fully acquired incoming song")};val anchors=CopyOnWriteArrayList<AudioEvent.ClockAnchor>()
  rt(root,singFixtureDecoder(analysis=encoded),emit={if(it is AudioEvent.ClockAnchor)anchors+=it}).use{r->
   r.execute(AudioCommand.PrepareSources(1,listOf(PreparedSource("first","one"),PreparedSource("incoming","two"))));r.execute(AudioCommand.LoadQueue(2,listOf("first","incoming")))
   val transfer=SingTransfer(File(root,"sing/staging"),UUID.randomUUID().toString())
   waitFor{r.execute(AudioCommand.AcquireSingSource(3,"incoming",transfer.token)).details=="ready"}
   transfer.input().use{assertContentEquals(encoded.readBytes(),it.file.readBytes())};assertTrue(anchors.all{it.currentEntryId=="first"});assertTrue(File(root,"sing/staging").listFiles().orEmpty().isEmpty())
  }
 }
 @Test fun cancelledTransferIsCleanedAndDoesNotStopTheAudioEngine(){
  val root=folder.newFolder();val entered=CountDownLatch(1);val release=CountDownLatch(1);val executor=Executors.newSingleThreadExecutor()
  rt(root,singFixtureDecoder(snapshot={destination->entered.countDown();release.await();destination.writeText("complete");true})).use{runtime->
   runtime.execute(AudioCommand.PrepareSource(1,"e","fake",0));runtime.execute(AudioCommand.LoadQueue(2,listOf("e")))
   val transfer=SingTransfer(File(root,"sing/staging"),UUID.randomUUID().toString());val result=executor.submit<AudioResult>{runtime.execute(AudioCommand.AcquireSingSource(3,"e",transfer.token))}
   try{assertTrue(entered.await(5,TimeUnit.SECONDS));transfer.release(false);release.countDown();assertFalse(result.get(5,TimeUnit.SECONDS).success);assertTrue(File(root,"sing/staging").listFiles().orEmpty().isEmpty());assertTrue(runtime.execute(AudioCommand.SetPlaying(4,true)).success);assertTrue(runtime.execute(AudioCommand.SetPlaying(5,false)).success)}finally{release.countDown();executor.shutdownNow()}
  }
 }
 @Test fun wrongEntryCannotExportAnotherSongsSource(){
  val calls=AtomicInteger();val root=folder.newFolder()
  rt(root,singFixtureDecoder(snapshot={calls.incrementAndGet();it.writeText("fake");true})).use{runtime->runtime.execute(AudioCommand.PrepareSource(1,"e","fake",0));runtime.execute(AudioCommand.LoadQueue(2,listOf("e")));assertEquals("loading",runtime.execute(AudioCommand.AcquireSingSource(3,"other",UUID.randomUUID().toString())).details);assertEquals(0,calls.get())}
 }
 @Test fun actualRuntimeSwitchesBothDirectionsWithoutChangingEpochAndIgnoresStalePolicy(){
  val root=folder.newFolder();val ref="a".repeat(64)+"/"+"b".repeat(64);instrumental(root,ref)
  val last=AtomicReference(0f);val count=AtomicLong();var started=false;var presented=0L
  val output=object:PcmOutput{override val sampleRate=48000;override val channels=2
   override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int{Thread.sleep(3);last.set(samples[offsetFrames*2]);val n=count.addAndGet(frames.toLong());if(started)presented=n;return frames}
   override fun setPlaying(playing:Boolean){started=playing;if(playing)presented=count.get()};override fun presentedFrames()=presented;override fun reset(){count.set(0);presented=0};override fun close(){}
  }
  val anchors=CopyOnWriteArrayList<AudioEvent.ClockAnchor>()
  rt(root,output={output},emit={if(it is AudioEvent.ClockAnchor)anchors+=it}).use{runtime->
   runtime.execute(AudioCommand.SetSing(1,1,false));runtime.execute(AudioCommand.PrepareSource(2,"e","fake",0,singReference=ref));runtime.execute(AudioCommand.LoadQueue(3,listOf("e")));assertTrue(runtime.execute(AudioCommand.SetPlaying(4,true)).success);val epoch=anchors.last().timelineEpoch
   assertTrue(runtime.execute(AudioCommand.SetSing(5,3,true)).success);waitFor{last.get()>.25f}
   runtime.execute(AudioCommand.SetSing(6,2,false));Thread.sleep(40);assertTrue(last.get()>.25f)
   runtime.execute(AudioCommand.SetSing(7,4,false));waitFor{last.get()<.15f};runtime.execute(AudioCommand.SetPlaying(8,false))
   assertTrue(anchors.all{it.timelineEpoch==epoch});assertTrue(anchors.zipWithNext().all{(a,b)->b.contentPositionMs>=a.contentPositionMs})
   assertTrue(anchors.zipWithNext().all{(a,b)->kotlin.math.abs((b.contentPositionMs-a.contentPositionMs)-(b.samplesRendered-a.samplesRendered)/48)<=22},"Switching drifted by more than one 1024-frame buffer")
  }
 }
 @Test fun episodeAndLiveRequestsCannotApplyAnInstrumentalEvenWithAReference(){
  val root=folder.newFolder();val ref="a".repeat(64)+"/"+"b".repeat(64);instrumental(root,ref)
  for(live in listOf(false,true)){
   val last=AtomicReference(0f);val count=AtomicLong();val output=object:PcmOutput{override val sampleRate=48000;override val channels=2;var played=false;var presented=0L
    override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int{Thread.sleep(2);last.set(samples[offsetFrames*2]);val n=count.addAndGet(frames.toLong());if(played)presented=n;return frames}
    override fun setPlaying(playing:Boolean){played=playing;if(playing)presented=count.get()};override fun presentedFrames()=presented;override fun reset(){};override fun close(){}
   }
   rt(root,singFixtureDecoder(kind=if(live)"live"else"file"),{output}).use{r->r.execute(AudioCommand.SetSing(1,1,true));r.execute(AudioCommand.PrepareSource(2,"e","fake",0,transitionHints=com.musicglass.desktop.automix.TransitionHints(isMusic=live),singReference=ref));r.execute(AudioCommand.LoadQueue(3,listOf("e")));r.execute(AudioCommand.SetPlaying(4,true));Thread.sleep(40);assertTrue(last.get()<.15f);r.execute(AudioCommand.SetPlaying(5,false))}
  }
 }
 @Test fun completionReturnsWhileAnInlineHostActorIsBlockedAndCloseRejectsItsLateAction(){
  val root=folder.newFolder();val ownerThread=Thread.currentThread();val hold=AtomicBoolean();val entered=CountDownLatch(1);val delivered=CountDownLatch(1);val actions=AtomicInteger()
  val executor=Executor{action->
   val watched=hold.get()&&Thread.currentThread()!==ownerThread
   if(watched)entered.countDown()
   try{action.run()}finally{if(watched)delivered.countDown()}
  }
  val context=HostContext(testAudioBridge(root),root,executor,audioExecutor=Executor{it.run()},enableDataLayer=false,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()})
  val completion=Executors.newSingleThreadExecutor()
  try{
   context.awaitIdle().get(10,TimeUnit.SECONDS)
   synchronized(context.guard){
    hold.set(true)
    val returned=completion.submit{context.sing.post{actions.incrementAndGet()}}
    returned.get(2,TimeUnit.SECONDS)
    assertTrue(entered.await(2,TimeUnit.SECONDS),"Completion never reached the held host actor")
    context.sing.close()
   }
   assertTrue(delivered.await(5,TimeUnit.SECONDS));assertEquals(0,actions.get(),"Closed Sing accepted a late completion")
  }finally{hold.set(false);completion.shutdownNow();context.close()}
 }

}
