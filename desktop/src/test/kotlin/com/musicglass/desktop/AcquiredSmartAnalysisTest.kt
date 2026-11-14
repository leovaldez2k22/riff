package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import com.musicglass.data.TrackRecord
import java.io.File
import java.util.concurrent.*
import java.util.concurrent.atomic.*
import org.junit.Test
import kotlin.test.*
class AcquiredSmartAnalysisTest {
 private fun decoder(duration:Long=120000,closed:AtomicInteger=AtomicInteger(),fail:Boolean=false)=object:PcmDecoder{
  override val durationMs=duration;var frame=0L
  override fun read(target:FloatArray,frames:Int):Int{if(fail)error("Decode refused");val n=minOf(frames.toLong(),duration*48-frame).coerceAtLeast(0).toInt();repeat(n*2){i->target[i]=if((frame+i/2)%48<24).2f else -.2f};frame+=n;return n}
  override fun seek(frame:Long):Long{this.frame=frame;return frame};override fun close(){closed.incrementAndGet()}
 }
 private fun await(what:String,condition:()->Boolean){val end=System.nanoTime()+20000000000L;while(!condition()){check(System.nanoTime()<end){what};Thread.sleep(5)}}
 private fun snapshot(head:Boolean):CachedTailByteSource{
  val total=4*1048576L;val tailStart=3*1048576L;val tail=ByteArray(1048576){7}
  return if(head)CachedTailByteSource.fromAcquiredHead(total,120000,ByteArray(CachedTailByteSource.headBytes(total,120000).toInt()){3},tailStart,tail)!! else CachedTailByteSource.fromAcquired(total,120000,ByteArray(262144){3},tailStart,tail)!!
 }
 @Test fun sparseHeadAndTailProducePlansWithoutACompleteFileOrModelInSmart(){
  val root=kotlin.io.path.createTempDirectory("riff-sparse-smart-").toFile();val models=AtomicInteger();val closed=AtomicInteger();val reads=AtomicInteger()
  val factory=PcmDecoderFactory{object:PcmDecoder by decoder(){override fun cachedTailSnapshot()=snapshot(false);override fun cachedHeadSnapshot()=snapshot(true)}}
  try{BufferedAudioDeck("out",factory).use{a->BufferedAudioDeck("in",factory).use{b->
   a.durationMs;b.durationMs
   DesktopAutomixAnalysis(root,PcmDecoderFactory{error("No complete file exists")},cachedDecoderFactory={bytes->reads.incrementAndGet();val got=ByteArray(1);bytes.readAt(0,got,0,1);bytes.readAt(bytes.length()-1,got,0,1);decoder(closed=closed)},modelFactory={models.incrementAndGet();error("Smart must not load the model")},decoderVersion={"test"},pollMs=10,waitMs=100).use{analysis->
    val result=CompletableFuture<AnalysedPair>();analysis.prepare(a,b,BlendMode.Smart){result.complete(it)}
    val pair=result.get(20,TimeUnit.SECONDS);assertEquals(93000,pair.outgoing.envelope.startMs);assertEquals(0,pair.incoming.envelope.startMs);assertNull(pair.incomingInput);assertEquals(BeatAnalysisKind.Light,pair.outgoing.kind);assertEquals(0,models.get());assertEquals(2,reads.get());assertEquals(2,closed.get())
    assertEquals(2,File(root,"envelopes").listFiles()!!.count{it.extension=="env"})
   }
  }}}finally{root.deleteRecursively()}
 }
 @Test fun aHoleCannotPublishASparsePlan(){
  val root=kotlin.io.path.createTempDirectory("riff-sparse-hole-").toFile();val callbacks=AtomicInteger();val opens=AtomicInteger()
  val factory=PcmDecoderFactory{object:PcmDecoder by decoder(){override fun cachedTailSnapshot()=snapshot(false);override fun cachedHeadSnapshot()=snapshot(true)}}
  try{BufferedAudioDeck("out",factory).use{a->BufferedAudioDeck("in",factory).use{b->a.durationMs;b.durationMs
   DesktopAutomixAnalysis(root,cachedDecoderFactory={bytes->opens.incrementAndGet();bytes.readAt(2*1048576L,ByteArray(1),0,1);decoder()},decoderVersion={"test"},pollMs=10,waitMs=100).use{owner->owner.prepare(a,b,BlendMode.Smart){callbacks.incrementAndGet()};await("hole failure"){owner.state is AutomixAnalysisState.Fallback};assertEquals(0,callbacks.get());assertEquals(1,opens.get())}
  }}}finally{root.deleteRecursively()}
 }
 @Test fun completedLocalPrimingUsesTheLongTailAndHeadAndReusesItsCache(){
  val root=kotlin.io.path.createTempDirectory("riff-prime-smart-").toFile();val source=File(root,"verified.audio").apply{writeText("owned input")};val opens=AtomicInteger();val leases=AtomicInteger()
  try{DesktopAutomixAnalysis(root,PcmDecoderFactory{opens.incrementAndGet();decoder()},decoderVersion={"test"}).use{owner->
   fun prime(){val done=CompletableFuture<Boolean>();assertTrue(owner.prime(BlendMode.Smart,input={leases.incrementAndGet();AnalysisFileLease.borrowed(source){leases.decrementAndGet()}},done={done.complete(it)}));assertTrue(done.get(20,TimeUnit.SECONDS));assertEquals(0,leases.get())}
   prime();val before=opens.get();prime();assertEquals(before+1,opens.get(),"Only the duration probe should reopen a cached input")
   val envelopes=File(root,"envelopes").listFiles()!!.filter{it.extension=="env"};assertEquals(2,envelopes.size)
  }}finally{root.deleteRecursively()}
 }
 @Test fun primingHonoursPowerSavingAndPlainModeAndNeverAcquiresAnUnneededLease(){
  val root=kotlin.io.path.createTempDirectory("riff-prime-policy-").toFile();val leases=AtomicInteger();var power=true;var policy=BlendMode.Smart to false
  try{DownloadAnalysis(root,{policy},{power}).use{owner->
   val track=TrackRecord("guest","youtube:fixture0001","Song",sourceKind="youtube")
   owner.completed(track){leases.incrementAndGet();error("Not allowed")};power=false;policy=BlendMode.Crossfade to false;owner.completed(track){leases.incrementAndGet();error("Not wanted")};assertEquals(0,leases.get())
  }}finally{root.deleteRecursively()}
 }
 @Test fun automixModelCacheSurvivesSmartAndLightFallbackIsNeverLabelledLearned(){
  val root=kotlin.io.path.createTempDirectory("riff-model-switch-").toFile()
  val file=File(root,"verified.audio").apply{writeText("owned input")};val calls=AtomicInteger()
  fun prime(owner:DesktopAutomixAnalysis,mode:BlendMode){val done=CompletableFuture<Boolean>();assertTrue(owner.prime(mode,input={AnalysisFileLease.borrowed(file)},done={done.complete(it)}));assertTrue(done.get(30,TimeUnit.SECONDS))}
  val model=BeatLogits{_,frames->calls.incrementAndGet();FloatArray(frames){if(it%25==12)8f else -8f} to FloatArray(frames){if(it%100==12)8f else -8f}}
  try{
   DesktopAutomixAnalysis(root,PcmDecoderFactory{decoder()},modelFactory={model},decoderVersion={"test"}).use{owner->prime(owner,BlendMode.Automix)}
   assertTrue(calls.get()>0)
   val files=File(root,"envelopes").listFiles()!!.filter{it.extension=="env"};assertEquals(2,files.size)
   val before=files.associate{it.name to it.readBytes()};val opened=AtomicInteger()
   DesktopAutomixAnalysis(root,PcmDecoderFactory{opened.incrementAndGet();decoder()},modelFactory={error("A cached Smart play must not open a model")},decoderVersion={"test"}).use{owner->prime(owner,BlendMode.Smart)}
   assertEquals(1,opened.get(),"Smart should only probe duration before reusing learned envelopes without beats")
   files.forEach{assertContentEquals(before.getValue(it.name),it.readBytes())}
   DesktopAutomixAnalysis(root,PcmDecoderFactory{decoder()},modelFactory={error("Model unavailable")},decoderVersion={"new-decoder"}).use{owner->prime(owner,BlendMode.Automix)}
   val versions=File(root,"envelopes").listFiles()!!.filter{it.extension=="env"}.map{java.io.DataInputStream(it.inputStream()).use{input->input.readInt();input.readInt()}}
   assertEquals(2,versions.count{it==ANALYSIS_VERSION_MODEL});assertEquals(2,versions.count{it==ANALYSIS_VERSION})
  }finally{root.deleteRecursively()}
 }
 @Test fun cancellationDuringDecodeReleasesItsLeaseAndCannotPublish(){
  val root=kotlin.io.path.createTempDirectory("riff-smart-cancel-").toFile();val file=File(root,"owned.audio").apply{writeText("owned")}
  val reading=CountDownLatch(1);val released=CountDownLatch(1);val done=CompletableFuture<Boolean>();val closed=AtomicInteger()
  try{DesktopAutomixAnalysis(root,PcmDecoderFactory{
   val actual=decoder(closed=closed)
   object:PcmDecoder by actual{override fun read(target:FloatArray,frames:Int):Int{reading.countDown();CountDownLatch(1).await();return 0}}
  },decoderVersion={"test"}).use{owner->
   assertTrue(owner.prime(BlendMode.Smart,input={AnalysisFileLease.borrowed(file){released.countDown()}},done={done.complete(it)}))
   assertTrue(reading.await(10,TimeUnit.SECONDS));owner.cancel()
   // prime is generation-fenced: allow its current blocking decoder to finish via owner shutdown.
  };assertTrue(released.await(5,TimeUnit.SECONDS));assertFalse(done.get(5,TimeUnit.SECONDS));assertTrue(closed.get()>=2)
   assertTrue(File(root,"envelopes").listFiles().orEmpty().none{it.extension=="env"})
  }finally{root.deleteRecursively()}
 }
 @Test fun changedAcquiredFileCannotPublishEvenWhenDecodeReturnsValidPcm(){
  val root=kotlin.io.path.createTempDirectory("riff-smart-changed-").toFile();val file=File(root,"owned.audio").apply{writeText("before")};val done=CompletableFuture<Boolean>();val opens=AtomicInteger()
  try{DesktopAutomixAnalysis(root,PcmDecoderFactory{
   val actual=decoder()
   if(opens.incrementAndGet()==1)actual else object:PcmDecoder by actual{var changed=false;override fun read(target:FloatArray,frames:Int):Int{if(!changed){changed=true;file.appendText("changed")};return actual.read(target,frames)}}
  },decoderVersion={"test"}).use{owner->assertTrue(owner.prime(BlendMode.Smart,input={AnalysisFileLease.borrowed(file)},done={done.complete(it)}));assertFalse(done.get(20,TimeUnit.SECONDS));assertTrue(File(root,"envelopes").listFiles().orEmpty().none{it.extension=="env"})}
  }finally{root.deleteRecursively()}
 }

 @Test fun legacyModelLabelsAreNotTrustedAsVerifiedModelBeats(){
  val root=kotlin.io.path.createTempDirectory("riff-smart-kind-migration-").toFile();val source=File(root,"owned.audio").apply{writeText("owned input")};val opens=AtomicInteger()
  val hash=java.security.MessageDigest.getInstance("SHA-256").digest(source.readBytes()).joinToString(""){"%02x".format(it)}
  val key="$hash:test:windows-f32-s16-v1:tail"
  try{
   AnalysisStore(File(root,"envelopes"),version=ANALYSIS_VERSION_MODEL).write(key,TrackEnvelope(56000,FloatArray(640){-10f},FloatArray(640){-20f},120000,BeatGrid(120.0,longArrayOf(56500,57000),longArrayOf(56500),.9f,.8f)))
   DesktopAutomixAnalysis(root,PcmDecoderFactory{opens.incrementAndGet();decoder()},modelFactory={error("Model unavailable")},decoderVersion={"test"}).use{owner->
    val done=CompletableFuture<Boolean>();assertTrue(owner.prime(BlendMode.Automix,input={AnalysisFileLease.borrowed(source)},done={done.complete(it)}));assertTrue(done.get(20,TimeUnit.SECONDS));assertEquals(3,opens.get(),"Duration, tail and head must be decoded instead of trusting the older kind label")
   }
   val versions=File(root,"envelopes").listFiles()!!.filter{it.extension=="env"}.map{java.io.DataInputStream(it.inputStream()).use{input->input.readInt();input.readInt()}}
   assertEquals(1,versions.count{it==ANALYSIS_VERSION_MODEL});assertEquals(2,versions.count{it==ANALYSIS_VERSION})
  }finally{root.deleteRecursively()}
 }

}
