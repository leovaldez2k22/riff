package com.musicglass.desktop
import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*
class BlendHostTest {
 private suspend fun waitFor(check:()->Boolean){withTimeout(20000){while(!check())delay(10)}}
 private fun host(dir:File,wait:Long=30000,lookup:suspend(String)->ProviderHomeCard?)=DesktopHost(directory=dir,audioBridge=testAudioBridge(dir,PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)}),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},blendLookup=lookup,blendWaitMs=wait)
 private fun act(host:DesktopHost,action:BlendAction)=host.dispatch(DesktopCommand.Blend(action))
 @Test fun ownCodeIsRecognizedAndAnImageSavesTheSameLocalMergedOrder():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("riff-blend-host-").toFile()
  try{seedBlendHistory(dir);val calls=java.util.concurrent.atomic.AtomicInteger()
   host(dir){id->calls.incrementAndGet();ProviderHomeCard("Friend $id","Friend artist",null,videoId=id)}.use{h->
    waitFor{h.snapshot.initialized&&h.snapshot.accountState==AccountState.SignedOut};act(h,BlendAction.Open);waitFor{h.snapshot.blend.phase==BlendPhase.Preview}
    val mine=h.snapshot.blend.mine.map{it.id};act(h,BlendAction.Read(BlendImage.Bitmap(blendTestImage(mine))))
    waitFor{h.snapshot.blend.phase==BlendPhase.Problem};assertTrue(h.snapshot.blend.message!!.contains("your own"));assertEquals(0,calls.get())
    val theirs=blendTestIds(8,100);act(h,BlendAction.Read(BlendImage.Bitmap(blendTestImage(theirs))))
    waitFor{h.snapshot.blend.phase==BlendPhase.Saved};val saved=h.snapshot.blend;assertEquals(16,saved.count);assertTrue(saved.name.startsWith("Blend · "))
    SqliteLibraryRepository(File(dir,"library")).use{store->
     val playlist=PlaylistRepository(store).entries(saved.owner,saved.playlist!!,5000)
     assertEquals(blendLists(mine,theirs).map{"youtube:${it.id}"},playlist.map{it.track.id});assertEquals(8,calls.get())
     assertNull(PlaylistRepository(store).list(saved.owner).single{it.id==saved.playlist}.remoteId)
    }
   }
  }finally{dir.deleteRecursively()}
 }
 @Test fun sixLookupsAtATimeTimeoutThenFillLabelsAndPlayTheCurrentSavedList():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("riff-blend-late-").toFile();val release=CompletableDeferred<Unit>();val active=java.util.concurrent.atomic.AtomicInteger();val peak=java.util.concurrent.atomic.AtomicInteger()
  try{seedBlendHistory(dir)
   host(dir,100){id->val n=active.incrementAndGet();peak.accumulateAndGet(n,::maxOf);try{release.await();ProviderHomeCard("Late $id","Friend",null,videoId=id)}finally{active.decrementAndGet()}}.use{h->
    waitFor{h.snapshot.initialized&&h.snapshot.accountState==AccountState.SignedOut};act(h,BlendAction.Open);waitFor{h.snapshot.blend.phase==BlendPhase.Preview}
    val theirs=blendTestIds(12,100);act(h,BlendAction.Read(BlendImage.Bitmap(blendTestImage(theirs))))
    waitFor{h.snapshot.blend.phase==BlendPhase.Saved};waitFor{peak.get()==6};assertTrue(peak.get()<=6);assertEquals(6,peak.get());val view=h.snapshot.blend
    release.complete(Unit)
    SqliteLibraryRepository(File(dir,"library")).use{store->
     waitFor{PlaylistRepository(store).entries(view.owner,view.playlist!!,5000).filter{it.track.id.removePrefix("youtube:") in theirs}.all{it.track.title.startsWith("Late ")}}
     val first=PlaylistRepository(store).entries(view.owner,view.playlist!!,5000).first().track
     store.upsert(first.copy(title="Edited after save"))
    }
    act(h,BlendAction.Play);waitFor{h.snapshot.queueEntries.any{it.song.title=="Edited after save"}}
   }
  }finally{release.complete(Unit);dir.deleteRecursively()}
 }
 @Test fun ownBlocksAreNotSharedAndFriendBlocksAreEnforcedWhenPlaying():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("riff-blend-block-").toFile()
  try{seedBlendHistory(dir,4);host(dir){error("no lookup for sparse history")}.use{h->waitFor{h.snapshot.initialized&&h.snapshot.accountState==AccountState.SignedOut};act(h,BlendAction.Open);waitFor{h.snapshot.blend.phase==BlendPhase.Preview};assertEquals(4,h.snapshot.blend.mine.size);act(h,BlendAction.ShowCode);assertEquals(BlendPhase.Preview,h.snapshot.blend.phase)}
   seedBlendHistory(dir,8);val banned=unpackVideoId(100)
   SqliteLibraryRepository(File(dir,"library")).use{NeverPlayRepository(it).add(Scopes.GUEST,NeverPlayEntry(banned,false));NeverPlayRepository(it).add(Scopes.GUEST,NeverPlayEntry(unpackVideoId(1),false))}
   val seen=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
   host(dir){id->seen.add(id);ProviderHomeCard("Friend $id","Friend",null,videoId=id)}.use{h->waitFor{h.snapshot.initialized&&h.snapshot.accountState==AccountState.SignedOut};act(h,BlendAction.Open);waitFor{h.snapshot.blend.phase==BlendPhase.Preview};act(h,BlendAction.Read(BlendImage.Bitmap(blendTestImage(blendTestIds(8,100)))));waitFor{h.snapshot.blend.phase==BlendPhase.Saved}
    assertTrue(banned in seen);assertTrue(h.snapshot.blend.mine.none{it.id==unpackVideoId(1)});val v=h.snapshot.blend;SqliteLibraryRepository(File(dir,"library")).use{store->assertTrue(PlaylistRepository(store).entries(v.owner,v.playlist!!,5000).any{it.track.id=="youtube:$banned"})};act(h,BlendAction.Play);waitFor{h.snapshot.queueEntries.size==14};assertTrue(h.snapshot.queueEntries.none{it.song.id=="youtube:$banned"})
   }
  }finally{dir.deleteRecursively()}
 }
 @Test fun changingOwnerCancelsLateLabelsAndDoesNotAdoptGuestTaste():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("riff-blend-owner-").toFile();val release=CompletableDeferred<Unit>()
  try{seedBlendHistory(dir);lateinit var runtime:DesktopAccountRuntime
   DesktopHost(directory=dir,audioBridge=testAudioBridge(dir),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},
    accountRuntimeFactory={d,a,scope->runtime=DesktopAccountRuntime(d,a,scope,FakeMusicBrowser(),FakeMusicVault(),acceptingMusicProbe);runtime},
    blendWaitMs=50,blendLookup={id->release.await();ProviderHomeCard("Old owner label","Friend",null,videoId=id)}).use{h->
     waitFor{h.snapshot.initialized&&h.snapshot.accountState==AccountState.SignedOut};act(h,BlendAction.Open);waitFor{h.snapshot.blend.phase==BlendPhase.Preview}
     val theirs=blendTestIds(8,100);act(h,BlendAction.Read(BlendImage.Bitmap(blendTestImage(theirs))));waitFor{h.snapshot.blend.phase==BlendPhase.Saved};val old=h.snapshot.blend
     assertTrue(runtime.sessions.accept(fakeMusicSession("blend-other")));waitFor{h.snapshot.accountToken?.scope==musicScopeFor("blend-other")&&h.snapshot.blend.phase==BlendPhase.Idle};release.complete(Unit);delay(150)
     act(h,BlendAction.Open);waitFor{h.snapshot.blend.phase==BlendPhase.Preview};assertTrue(h.snapshot.blend.mine.isEmpty())
     SqliteLibraryRepository(File(dir,"library")).use{store->assertTrue(PlaylistRepository(store).entries(old.owner,old.playlist!!,5000).filter{it.track.id.removePrefix("youtube:") in theirs}.all{it.track.title.isBlank()})}
   }
  }finally{release.complete(Unit);dir.deleteRecursively()}
 }

}
