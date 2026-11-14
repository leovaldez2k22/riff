package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import kotlin.test.*
class TransitionSourceFactsTest {
 @Test fun providerSuppliedTrackNumberAndVideoFlagsSurviveStorageAndSession(){
  val root=kotlin.io.path.createTempDirectory("riff-transition-facts-").toFile()
  try{
   val json=Json.parseToJsonElement("""{"musicResponsiveListItemRenderer":{"videoId":"fixture0001","title":{"simpleText":"Song"},"index":{"simpleText":"4"},"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}}""")
   val song=parseCatalogCards(json,albumTracks=true).single().song()
   assertEquals(4,song.trackNumber);assertTrue(song.isVideo);assertEquals(song.copy(artworkUrl=null),songFromSession(song.toSessionJson()));assertNull(parseCatalogCards(json).single().trackNumber)
   SqliteLibraryRepository(root).use{db->db.upsert(song.copy(isLive=true).record());val row=db.get(song.scope,song.id)!!;assertEquals(4,row.trackNumber);assertTrue(row.isVideo);assertTrue(row.isLive);db.upsert(row.copy(trackNumber=null,isLive=false,isVideo=false));assertEquals(4,db.get(song.scope,song.id)!!.trackNumber)}
   SqliteLibraryRepository(root).use{db->assertEquals(4,db.get(song.scope,song.id)!!.trackNumber);assertEquals("ok",db.integrity())}
  }finally{root.deleteRecursively()}
 }
 @Test fun nativeProbeContractAcceptsOnlyReportedBoundedTrackNumbers(){
  val root=kotlin.io.path.createTempDirectory("riff-probe-facts-").toFile();val file=File(root,"actual-test-file").apply{writeText("test descriptor")}
  try{
   val factory=PcmDecoderFactory{object:PcmDecoder{override val trackNumber=7;override val durationMs=200000L;override fun read(target:FloatArray,frames:Int)=minOf(frames,1);override fun seek(frame:Long)=frame;override fun close(){}}}
   val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},factory,analysisDirectory=File(root,"analysis"))})
   bridge.use{assertEquals(7,DesktopMediaProbe(it).probe(file).trackNumber)}
  }finally{root.deleteRecursively()}
 }
 @Test fun productionHostSendsStoredAlbumNumbersAndEligibilityThroughTheWorkerBridge(){
  val root=kotlin.io.path.createTempDirectory("riff-host-source-facts-").toFile();val commands=java.util.concurrent.CopyOnWriteArrayList<AudioCommand>()
  val queue=FixtureTracks.all.take(2).mapIndexed{i,song->QueueEntry("q$i",song.copy(sourcePath=File(root,"$i.audio").absolutePath,album="Actual album",trackNumber=7+i,isLive=i==0,isVideo=i==1))}
  try{
   val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},PcmDecoderFactory{TestDecoderFactory.open("track-1")},analysisDirectory=File(root,"analysis"))},onCommand={commands+=it})
   DesktopHost(bridge,directory=root,initialState=HostSnapshot(queueEntries=queue,currentEntryId="q0",currentTrack=queue[0].song),enableDataLayer=false,lyricsLookup=LocalOnlyTestLyricsLookup,describeSource={key,_->DurableAudioSource.Provider(key)},searchProvider={emptyList()}).use{host->
    host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS);host.dispatch(DesktopCommand.SetPlaying(true));host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS)
    val until=System.nanoTime()+10000000000L
    while(commands.filterIsInstance<AudioCommand.PrepareSources>().none{it.sources.size==2}){check(System.nanoTime()<until);Thread.sleep(5)}
    val facts=commands.filterIsInstance<AudioCommand.PrepareSources>().last{it.sources.size==2}.sources.map{it.transitionHints}
    assertEquals(listOf(7,8),facts.map{it.trackNumber});assertTrue(facts[0].isLive);assertTrue(facts[1].isVideo);assertTrue(facts.all{it.supportedSource})
    assertTrue(com.musicglass.desktop.automix.albumInOrder(facts[0].album,facts[0].trackNumber,facts[1].album,facts[1].trackNumber))
   }
  }finally{root.deleteRecursively()}
 }

}
