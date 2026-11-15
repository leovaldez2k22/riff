package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import kotlinx.coroutines.*
import org.junit.Test
import java.io.File
import kotlin.test.*
class DjHostTest {
 private suspend fun waitFor(check:()->Boolean){withTimeout(20000){while(!check())delay(10)}}
 private fun act(host:DesktopHost,action:DjAction){host.dispatch(DesktopCommand.Dj(action))}
 private fun makeHost(dir:File,entries:List<QueueEntry>)=DesktopHost(directory=dir,audioBridge=testAudioBridge(dir),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=false,
  initialState=HostSnapshot(queueEntries=entries,currentEntryId=entries.first().queueId,currentTrack=entries.first().song),describeSource={key,_->DurableAudioSource.Provider(key)},lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)})
 private fun entries()=FixtureTracks.all.take(5).mapIndexed{i,s->QueueEntry("entry$i",s)}
 /** R3.15: a song the queue does not hold, so Add to queue adds it rather than moving a queued one. */
 private fun addedSong()=FixtureTracks.all.last().copy(id="dj-added",title="DJ Added")
 private fun seedAdded(dir:File){DjAnalysisStore(File(dir,"dj-analysis/analysis.tsv")).write("local:dj-added",DjRecord(125.0,1f,null,0.0,0.0,4L,10))}
 private fun seed(dir:File,entries:List<QueueEntry>){val store=DjAnalysisStore(File(dir,"dj-analysis/analysis.tsv"));entries.forEachIndexed{i,e->if(i!=2)store.write(e.song.scope+":"+e.song.id,DjRecord(listOf(120.0,145.0,0.0,100.0,125.0)[i],1f,null,0.0,0.0,i.toLong(),10))};seedAdded(dir)}
 @Test fun applyIsOneRevisionKeepsUnknownAndPinsAndUndoRestoresExactly():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-host-").toFile();val entries=entries();seed(dir,entries)
  try{makeHost(dir,entries).use{h->waitFor{h.snapshot.initialized};act(h,DjAction.Open);waitFor{h.snapshot.dj.preview!=null};act(h,DjAction.Mode(DjMode.BuildUp))
   val before=h.snapshot;assertEquals(entries[2].queueId,before.dj.order[1]);assertNotEquals(entries.drop(1).map{it.queueId},before.dj.order)
   act(h,DjAction.Apply);val after=h.snapshot;assertEquals(before.queueRevision+1,after.queueRevision);assertEquals(before.currentEntryId,after.currentEntryId);assertTrue(after.djUndoAvailable);assertFalse(after.dj.open);assertFalse(after.playWhenReady)
   act(h,DjAction.Undo);assertEquals(entries,h.snapshot.queueEntries);assertEquals(after.queueRevision+1,h.snapshot.queueRevision);assertFalse(h.snapshot.djUndoAvailable)
  }}finally{dir.deleteRecursively()}
 }
 @Test fun changedQueueIsRefusedAndFreshPreviewKeepsNewPlayNextOccurrencePinned():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-stale-").toFile();val entries=entries();seed(dir,entries)
  try{makeHost(dir,entries).use{h->waitFor{h.snapshot.initialized};act(h,DjAction.Open);waitFor{h.snapshot.dj.preview!=null};act(h,DjAction.Mode(DjMode.BuildUp))
   h.dispatch(DesktopCommand.AddTrackToQueue(addedSong()));val edited=h.snapshot;val added=edited.queueEntries[1].queueId
   act(h,DjAction.Apply);waitFor{h.snapshot.dj.preview?.revision==edited.queueRevision};assertEquals(edited.queueEntries,h.snapshot.queueEntries);assertEquals(edited.queueRevision,h.snapshot.queueRevision);assertTrue(h.snapshot.dj.message!!.contains("queue changed"));assertTrue(added in h.snapshot.dj.preview!!.pinned)
   assertEquals(added,h.snapshot.dj.order.first());act(h,DjAction.Apply)
   assertEquals(added,h.snapshot.queueEntries[1].queueId)
   act(h,DjAction.Undo);assertEquals(edited.queueEntries,h.snapshot.queueEntries)
  }}finally{dir.deleteRecursively()}
 }
 @Test fun undoKeepsNewPinsInPlace():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-undo-").toFile();val entries=entries();seed(dir,entries)
  try{makeHost(dir,entries).use{h->waitFor{h.snapshot.initialized};act(h,DjAction.Open);waitFor{h.snapshot.dj.preview!=null};act(h,DjAction.Mode(DjMode.BuildUp));act(h,DjAction.Apply)
   h.dispatch(DesktopCommand.AddTrackToQueue(addedSong()));val before=h.snapshot;val pin=before.queueEntries[1]
   act(h,DjAction.Undo);assertEquals(pin,h.snapshot.queueEntries[1]);assertEquals(entries,h.snapshot.queueEntries.filterNot{it.queueId==pin.queueId})
  }}finally{dir.deleteRecursively()}
 }
 @Test fun aNewCurrentEntryRefusesTheOldPreviewEvenWithoutAQueueEdit():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-current-").toFile();val entries=entries();seed(dir,entries)
  try{makeHost(dir,entries).use{h->waitFor{h.snapshot.initialized};act(h,DjAction.Open);waitFor{h.snapshot.dj.preview!=null};act(h,DjAction.Mode(DjMode.BuildUp))
   val revision=h.snapshot.queueRevision
   h.dispatch(DesktopCommand.PlayQueueEntry(entries[1].queueId,revision));waitFor{h.snapshot.currentEntryId==entries[1].queueId}
   val advanced=h.snapshot;act(h,DjAction.Apply);waitFor{h.snapshot.dj.preview?.current==entries[1].queueId}
   assertEquals(advanced.queueEntries,h.snapshot.queueEntries);assertEquals(advanced.queueRevision,h.snapshot.queueRevision);assertTrue(h.snapshot.dj.message!!.contains("queue changed"))
  }}finally{dir.deleteRecursively()}
 }
 @Test fun changedAuthorityRetiresThePreviewAndUndo():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-owner-").toFile();val entries=entries();seed(dir,entries)
  try{makeHost(dir,entries).use{h->waitFor{h.snapshot.initialized};act(h,DjAction.Open);waitFor{h.snapshot.dj.preview!=null};act(h,DjAction.Mode(DjMode.BuildUp));act(h,DjAction.Apply);assertTrue(h.snapshot.djUndoAvailable)
   val before=h.snapshot.queueEntries;h.accounts.signOut();act(h,DjAction.Undo)
   waitFor{!h.snapshot.djUndoAvailable&&!h.snapshot.dj.open};assertEquals(before,h.snapshot.queueEntries)
  }}finally{dir.deleteRecursively()}
 }

 @Test fun startingPlaybackThroughTheHostPausesAnalysisUntilTheHostIsPaused():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("dj-host-yield-").toFile();val file=File(dir,"local.wav").apply{writeText("fake decoder input")}
  val reads=java.util.concurrent.atomic.AtomicInteger();val entered=CompletableDeferred<Unit>();val release=java.util.concurrent.CountDownLatch(1)
  val songs=listOf(FixtureTracks.all.first(),FixtureTracks.all.last().copy(id="local:dj-yield",sourcePath=file.path))
  val entries=songs.map{QueueEntry(song=it)}
  val decoder=PcmDecoderFactory{object:PcmDecoder{
   override val durationMs=100000L;override fun seek(frame:Long)=frame
   override fun read(target:FloatArray,frames:Int):Int{target.fill(.01f);if(reads.incrementAndGet()==3){entered.complete(Unit);check(release.await(20,java.util.concurrent.TimeUnit.SECONDS))};return frames}
   override fun close(){}
  }}
  try{DesktopHost(directory=dir,audioBridge=testAudioBridge(dir,PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)}),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=false,
    initialState=HostSnapshot(queueEntries=entries,currentEntryId=entries.first().queueId,currentTrack=songs.first()),describeSource={key,_->DurableAudioSource.Provider(key)},lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},djDecoder=decoder).use{h->
   waitFor{h.snapshot.initialized};act(h,DjAction.Open);waitFor{h.snapshot.dj.analysable==1};act(h,DjAction.Analyse)
   withTimeout(20000){entered.await()};h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying};release.countDown()
   waitFor{h.snapshot.dj.progress?.held==true};val stopped=reads.get();delay(150);assertEquals(stopped,reads.get())
   h.dispatch(DesktopCommand.SetPlaying(false));waitFor{!h.snapshot.isPlaying};waitFor{h.snapshot.dj.progress==null&&h.snapshot.dj.message?.contains("complete")==true}
   assertTrue(reads.get()>stopped);assertEquals(0,h.snapshot.dj.analysable)
  }}finally{release.countDown();dir.deleteRecursively()}
 }

}
