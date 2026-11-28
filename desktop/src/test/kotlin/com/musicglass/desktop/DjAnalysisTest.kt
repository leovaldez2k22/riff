package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import kotlinx.coroutines.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.*
import kotlin.test.*
class DjAnalysisTest {
 private suspend fun waitFor(check:()->Boolean){withTimeout(20000){while(!check())delay(10)}}
 @Test fun playbackStartingMidWindowPausesThenResumesAndStoresOneLocalRecord():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-pause-").toFile();val file=File(dir,"local.wav").apply{writeText("fixture")}
  val playing=AtomicBoolean();val reads=AtomicInteger();val held=AtomicBoolean();val closed=AtomicBoolean();val frames=AtomicLong();val seek=AtomicLong();val opened=AtomicInteger()
  val song=FixtureTracks.all.first().copy(id="local:1",sourcePath=file.path)
  try{DesktopDjAnalysis(File(dir,"dj"),{DjAudio(file)},{true},{playing.get()},PcmDecoderFactory{
   opened.incrementAndGet();object:PcmDecoder {
    override val durationMs=100000L
    override fun seek(frame:Long):Long{seek.set(frame);return frame}
    override fun read(target:FloatArray,framesRequested:Int):Int{target.fill(.01f);frames.addAndGet(framesRequested.toLong());if(reads.incrementAndGet()==3)playing.set(true);return framesRequested}
    override fun close(){closed.set(true)}
   }
  },{128.0}).use{analysis->
   val work=launch{analysis.analyse(listOf(song,song)){if(it.held)held.set(true)}}
   waitFor{held.get()};val count=reads.get();delay(150);assertEquals(count,reads.get());assertFalse(work.isCompleted)
   playing.set(false);work.join()
   assertEquals(40000L*48,seek.get());assertEquals(30000L*48,frames.get());assertTrue(closed.get());assertEquals(1,opened.get())
   assertEquals(128.0,analysis.facts(song)!!.bpm);assertEquals(0,analysis.analysable(listOf(song)))
   analysis.analyse(listOf(song)){};assertEquals(1,opened.get())
   file.appendText("changed");assertNull(analysis.facts(song))
  }}finally{dir.deleteRecursively()}
 }
 @Test fun cancellationWhileHeldReleasesTheDownloadLeaseAndClosesDecoder():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-cancel-").toFile();val file=File(dir,"audio").apply{writeText("fixture")};val playing=AtomicBoolean();val held=AtomicBoolean();val released=AtomicBoolean();val closed=AtomicBoolean()
  try{DesktopDjAnalysis(File(dir,"dj"),{DjAudio(file){released.set(true)}},{true},{playing.get()},PcmDecoderFactory{object:PcmDecoder{
   override val durationMs=100000L;override fun seek(frame:Long)=frame
   override fun read(target:FloatArray,frames:Int):Int{target.fill(.01f);playing.set(true);return frames}
   override fun close(){closed.set(true)}
  }}).use{analysis->val work=launch{analysis.analyse(listOf(FixtureTracks.all.first())){if(it.held)held.set(true)}};waitFor{held.get()};work.cancelAndJoin();assertTrue(released.get());assertTrue(closed.get())}}finally{dir.deleteRecursively()}
 }
 @Test fun streamsEpisodesMissingFilesAndUrlsAreNeverLocalSources(){
  val song=FixtureTracks.all.first()
  for(path in listOf("youtube:abcdefghijk","https://example.invalid/music","file:/missing-audio.wav"))assertNull(djLocalFile(song.copy(sourcePath=path)))
  assertNull(djLocalFile(song.copy(isEpisode=true)));assertNull(djLocalFile(song.copy(isLive=true)))
 }
 @Test fun confidentContentBoundBeatsAreReusedWithoutMutatingTheEnvelope(){
  val dir=kotlin.io.path.createTempDirectory("dj-tempo-").toFile()
  try{val key="abc:runtime:windows-f32-s16-v1:tail";val store=AnalysisStore(dir,version=ANALYSIS_VERSION_MODEL)
   store.write(key,TrackEnvelope(0,floatArrayOf(-10f),floatArrayOf(-20f),10000,BeatGrid(124.0,longArrayOf(500,1000),longArrayOf(500),.9f,.8f)))
   val bytes=dir.listFiles()!!.single{it.extension=="env"}.readBytes();assertEquals(124.0,cachedDjTempo(dir,"abc"));assertNull(cachedDjTempo(dir,"other"));assertContentEquals(bytes,dir.listFiles()!!.single{it.extension=="env"}.readBytes())
  }finally{dir.deleteRecursively()}
 }
}
