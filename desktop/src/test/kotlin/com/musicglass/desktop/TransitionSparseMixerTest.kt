package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicLong
import org.junit.Test
import kotlin.test.*
/** Actual analysed-plan installation/intro seek and stale-plan restoration, with a held memory sink. */
class TransitionSparseMixerTest {
 private class Held:PcmOutput{
  override val sampleRate=48000;override val channels=2
  val submitted=AtomicLong();val presented=AtomicLong()
  override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int{submitted.addAndGet(frames.toLong());return frames}
  override fun setPlaying(playing:Boolean){};override fun presentedFrames()=presented.get()
  override fun reset(){submitted.set(0);presented.set(0)};override fun close(){}
 }
 private fun snapshot(head:Boolean):CachedTailByteSource{
  val total=4*1048576L;val prefix=if(head)CachedTailByteSource.headBytes(total,120000).toInt()else 262144
  val bytes=ByteArray(prefix){1};val tail=ByteArray(1048576){2}
  return checkNotNull(if(head)CachedTailByteSource.fromAcquiredHead(total,120000,bytes,3*1048576L,tail)else CachedTailByteSource.fromAcquired(total,120000,bytes,3*1048576L,tail))
 }
 private fun await(what:String,condition:()->Boolean){val until=System.nanoTime()+15000000000L;while(!condition()){check(System.nanoTime()<until){what};Thread.sleep(5)}}
 private fun exercise(cancel:Boolean){
  val root=kotlin.io.path.createTempDirectory("riff-sparse-mixer-").toFile();val output=Held();val entered=CountDownLatch(1);val release=CountDownLatch(1);val restored=CountDownLatch(1)
  val anchors=CopyOnWriteArrayList<AudioEvent.ClockAnchor>();val faults=CopyOnWriteArrayList<AudioEvent.Fault>()
  val factory=PcmDecoderFactory{source->
   val original=SilenceFixtureDecoder(120000,{if(source=="in"&&it<2000)0f else .2f})
   object:PcmDecoder by original{
    override fun cachedHeadSnapshot()=snapshot(true);override fun cachedTailSnapshot()=snapshot(false)
    override fun seek(frame:Long):Long{if(source=="in"){if(frame>0){entered.countDown();check(release.await(10,TimeUnit.SECONDS))}else if(entered.count==0L)restored.countDown()};return original.seek(frame)}
   }
  }
  try{DesktopDualDeckMixer({output},factory,onClockAnchor={anchors+=it},onFault={faults+=it},analysisDirectory=root,
   blendAnalysisFactory={dir->DesktopAutomixAnalysis(dir,cachedDecoderFactory={bytes->SilenceFixtureDecoder(120000,{if(bytes.headWindowMs>0&&it<2000)0f else .2f})},decoderVersion={"test"},modelFactory={error("Smart must not open a model")},pollMs=10,waitMs=1000)}).use{m->
    m.configureBlend(BlendMode.Smart,2000,true);m.prepareSource("out","out");m.prepareSource("in","in");m.loadQueue(listOf("out","in"),startPositionMs=100000,crossfade=true);m.setPlaying(true)
    assertTrue(entered.await(15,TimeUnit.SECONDS),"Sparse plan did not request its analysed intro seek: ${m.diagnostics()}")
    assertTrue(anchors.none{it.secondaryEntryId!=null});val epoch=m.getTimelineEpoch()
    if(cancel)m.configureBlend(BlendMode.Crossfade,2000,true)
    release.countDown()
    if(cancel){assertTrue(restored.await(15,TimeUnit.SECONDS));await("stale seek restored"){m.diagnostics().let{it.getValue("blendReason").jsonPrimitive.content=="CROSSFADE"&&!it.getValue("blendSeekPending").jsonPrimitive.boolean}}}
    else await("sparse plan installed"){m.diagnostics().getValue("blendReason").jsonPrimitive.content=="ACQUIRED_CACHE_PLAN"}
    if(!cancel)assertTrue(m.diagnostics().getValue("blendIncomingStartMs").jsonPrimitive.long>0)
    val expectedIntro=if(cancel)0L else m.diagnostics().getValue("blendIncomingStartMs").jsonPrimitive.long
    val until=System.nanoTime()+15000000000L;var sampled=false
    while(anchors.none{it.currentEntryId=="in"}){
     check(System.nanoTime()<until){"Handoff: ${m.diagnostics()}"}
     output.presented.set(minOf(output.submitted.get(),output.presented.get()+4800))
     if(!sampled&&m.diagnostics().getValue("blendStarted").jsonPrimitive.boolean){
      m.setPlaying(false)
      // Production can be ahead of hardware presentation; sample only after incoming PCM is heard.
      val first=anchors.lastOrNull()?.takeIf{it.secondaryEntryId=="in"&&it.presentation?.entryId=="in"}
      if(first!=null){
       val presentation=checkNotNull(first.presentation)
       assertEquals(expectedIntro,first.secondaryPositionMs-(first.samplesRendered-presentation.startedAtFrame)/48,"Wrong incoming source-clock offset")
       sampled=true
      }
      m.setPlaying(true)
     }
     Thread.yield()
    }
    m.setPlaying(false);assertEquals(epoch,m.getTimelineEpoch());assertTrue(faults.isEmpty(),faults.toString())
    assertTrue(sampled,"No overlap was observed before handoff")
   }
  }finally{release.countDown();root.deleteRecursively()}
  assertFalse(NativeAudioState.loaded)
 }
 @Test fun sparseAnalysedIntroSeeksOffRenderAndInstallsBeforeTheFade(){exercise(false)}
 @Test fun aSupersededSparseSeekRestoresIncomingZeroBeforeOrdinaryPlayback(){exercise(true)}
 @Test fun aRetiredIncomingDeckRejectsAnAnalysisSeekImmediately(){
  val deck=BufferedAudioDeck("retired",PcmDecoderFactory{SilenceFixtureDecoder(120000,{.2f})})
  deck.durationMs;deck.close();assertTrue(deck.awaitTermination(10000))
  assertFailsWith<IllegalStateException>{deck.seekTo(96000)}
 }

 @Test fun automixBeatModelUnloadsAfterIdleCooldownAndReloadsOnDemand(){
  val root=kotlin.io.path.createTempDirectory("riff-automix-idle-").toFile()
  val created=java.util.concurrent.atomic.AtomicInteger()
  val closed=java.util.concurrent.atomic.AtomicInteger()
  try{
   DesktopAutomixAnalysis(
    directory=root,
    decoderFactory=PcmDecoderFactory{SilenceFixtureDecoder(60_000,{.2f})},
    decoderVersion={"idle-test"},
    modelFactory={
     created.incrementAndGet()
     object:BeatLogits,AutoCloseable{
      override fun run(spect:FloatArray,frames:Int)=FloatArray(frames) to FloatArray(frames)
      override fun close(){closed.incrementAndGet()}
     }
    },
    pollMs=10,
    waitMs=1000,
    idleUnloadMs=150,
   ).use{analysis->
    val firstFile=File(root,"a.wav").apply{writeBytes(ByteArray(32){1})}
    val secondFile=File(root,"b.wav").apply{writeBytes(ByteArray(32){2})}
    val done1=CountDownLatch(1)
    assertTrue(analysis.prime(BlendMode.Automix,tailOnly=true,input={AnalysisFileLease.borrowed(firstFile)},done={done1.countDown()}))
    assertTrue(done1.await(10,TimeUnit.SECONDS))
    assertEquals(1,created.get(),"first uncached Automix pass loads the beat model")
    await("beat model to unload after idle cooldown"){closed.get()==1&&!analysis.hasLoadedModel()}

    val done2=CountDownLatch(1)
    assertTrue(analysis.prime(BlendMode.Automix,tailOnly=true,input={AnalysisFileLease.borrowed(secondFile)},done={done2.countDown()}))
    assertTrue(done2.await(10,TimeUnit.SECONDS))
    assertEquals(2,created.get(),"a subsequent uncached pass lazily reloads the beat model")
    await("reloaded beat model to unload again after idle cooldown"){closed.get()==2&&!analysis.hasLoadedModel()}
   }
  }finally{root.deleteRecursively()}
 }

}
