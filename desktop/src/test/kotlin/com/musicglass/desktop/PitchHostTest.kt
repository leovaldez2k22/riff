package com.musicglass.desktop
import kotlinx.coroutines.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import kotlin.test.*
class PitchHostTest {
 private suspend fun waitFor(check:()->Boolean){withTimeout(20000){while(!check())delay(10)}}
 @Test fun hostCarriesOnePairAcrossSpeedSeekSelectionAndResetsOnlyOnRestart():Unit=runBlocking {
  val dir=kotlin.io.path.createTempDirectory("riff-pitch-host-").toFile();val commands=CopyOnWriteArrayList<AudioCommand>()
  val songs=FixtureTracks.all.take(4).mapIndexed{i,s->s.copy(isEpisode=i==1,isLive=i==2)};val entries=songs.map{QueueEntry(song=it)}
  fun create():DesktopHost {
   val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory,tempo={d,r->SkippingTempo(d,r)},pitchProcessor={d,r,p->object:PcmDecoder by SkippingTempo(d,r){override val pitchSemitones=p}})},onCommand={commands+=it})
   return DesktopHost(directory=dir,audioBridge=bridge,executor=Executor{it.run()},audioExecutor=Executor{it.run()},enableDataLayer=false,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},describeSource={key,_->DurableAudioSource.Provider(key)},initialState=HostSnapshot(queueEntries=entries,currentEntryId=entries.first().queueId,currentTrack=songs.first()))
  }
  try{
   create().use{h->
    waitFor{h.snapshot.initialized&&!h.snapshot.busy};h.dispatch(DesktopCommand.SetPlaying(true));waitFor{h.snapshot.isPlaying&&!h.snapshot.busy}
    h.dispatch(DesktopCommand.SetPitch(3,entries.first().queueId));waitFor{h.snapshot.musicPitchSemitones==3&&commands.filterIsInstance<AudioCommand.SetEntryRate>().any{it.entryId==entries.first().queueId&&it.pitchSemitones==3}}
    h.dispatch(DesktopCommand.SetPlaybackSpeed(1.5f));waitFor{commands.filterIsInstance<AudioCommand.SetEntryRate>().any{it.entryId==entries.first().queueId&&it.rate==1.5f&&it.pitchSemitones==3}}
    h.dispatch(DesktopCommand.SeekTo(20000));waitFor{!h.snapshot.busy};assertEquals(3,h.snapshot.musicPitchSemitones)
    h.dispatch(DesktopCommand.NextTrack);waitFor{h.snapshot.currentTrack.isEpisode&&!h.snapshot.busy};h.dispatch(DesktopCommand.SetPitch(-2));h.awaitActor().get();assertEquals(3,h.snapshot.musicPitchSemitones);assertEquals(0,effectivePitchSteps(h.snapshot))
    h.dispatch(DesktopCommand.NextTrack);waitFor{h.snapshot.currentTrack.isLive&&!h.snapshot.busy};h.dispatch(DesktopCommand.SetPitch(-2));h.awaitActor().get();assertEquals(3,h.snapshot.musicPitchSemitones);assertEquals(0,effectivePitchSteps(h.snapshot))
    h.dispatch(DesktopCommand.PlayQueueEntry(entries.first().queueId,h.snapshot.queueRevision));waitFor{h.snapshot.currentEntryId==entries.first().queueId&&!h.snapshot.busy};assertEquals(3,effectivePitchSteps(h.snapshot))
    waitFor{commands.filterIsInstance<AudioCommand.PrepareSources>().flatMap{it.sources}.any{it.entryId==entries.last().queueId&&it.pitchSemitones==3}}
    val batches=commands.filterIsInstance<AudioCommand.PrepareSources>().flatMap{it.sources};val unsupported=entries.slice(1..2).map{it.queueId}.toSet();assertTrue(batches.filter{it.entryId in unsupported}.all{it.pitchSemitones==0})
    assertTrue(commands.filterIsInstance<AudioCommand.SetEntryRate>().any{it.entryId==entries.first().queueId&&it.rate==1.5f&&it.pitchSemitones==3})
    h.dispatch(DesktopCommand.SetPitch(6,"stale"));h.awaitActor().get();assertEquals(3,h.snapshot.musicPitchSemitones)
    h.dispatch(DesktopCommand.SetPitch(0));waitFor{h.snapshot.musicPitchSemitones==0};h.dispatch(DesktopCommand.SetPitch(-6));waitFor{h.snapshot.musicPitchSemitones== -6}
    h.dispatch(DesktopCommand.SetVolume(.6f));h.awaitActor().get()
   }
   create().use{h->waitFor{h.snapshot.initialized&&!h.snapshot.busy};assertEquals(0,h.snapshot.musicPitchSemitones)}
   val persisted=dir.walkTopDown().filter{it.isFile&&it.extension=="json"}.map{it.readText()}.joinToString();assertFalse(persisted.contains("musicPitchSemitones"));assertFalse(persisted.contains("pitchSemitones"))
  }finally{dir.deleteRecursively()}
 }
}
