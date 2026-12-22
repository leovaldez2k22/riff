package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.Test
import kotlin.test.*

internal class PlaylistImportRig(val root:File=kotlin.io.path.createTempDirectory("riff-import-host-").toFile(),val search:suspend(String)->List<SongItem> = {emptyList()}):AutoCloseable {
    val host=DesktopHost(testAudioBridge(root),root,enableDataLayer=true,searchProvider=search,lyricsLookup=LocalOnlyTestLyricsLookup)
    fun await(test:()->Boolean){val end=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);while(!test()){check(System.nanoTime()<end){"Import timeout: ${host.snapshot.playlistImport}"};Thread.sleep(10)};host.awaitIdle().get(20,TimeUnit.SECONDS)}
    init{await{host.snapshot.initialized}}
    val state get()=host.snapshot.playlistImport
    fun act(a:PlaylistImportAction){host.dispatch(DesktopCommand.PlaylistImport(a,state.id));host.awaitIdle().get(20,TimeUnit.SECONDS);await{!state.busy}}
    override fun close(){host.close()}
}
class PlaylistImportHostTest {
    @Test fun readMatchChooseSaveAndReopenKeepOnePlaylistWithRepeatedOccurrences() {
        val root=kotlin.io.path.createTempDirectory("riff-import-resume-").toFile()
        try {
            val file=File(root,"Mix.csv").apply{writeText("title,artist,link\nA,B,https://youtu.be/song0000001\nA,B,https://youtu.be/song0000001\n")}
            var id=""
            PlaylistImportRig(root).use {r->r.act(PlaylistImportAction.Read(file));id=r.state.id;r.act(PlaylistImportAction.Match());assertEquals(2,r.state.matches.size);assertEquals("",r.host.snapshot.searchQuery)}
            PlaylistImportRig(root).use {r->r.await{r.state.id==id};assertEquals(2,r.state.matches.size);r.act(PlaylistImportAction.Save("My mix"));assertTrue(r.state.saved);r.await{r.host.snapshot.libraryPlaylists.any{it.storageId==id}}
                val p=r.host.snapshot.libraryPlaylists.single{it.storageId==id};assertEquals("guest",p.scope);assertEquals(2,p.trackCount);assertEquals("My mix",p.name)
                assertEquals(playlistPresentationId("guest",id),p.id)
                r.host.dispatch(DesktopCommand.AddSelectionToPlaylist(p.id,listOf(EmptyDesktopTrack.copy(id="youtube:song0000002",scope="guest",title="B",available=true)),r.host.accounts.token.value));r.await{r.host.snapshot.libraryPlaylists.single{it.id==p.id}.trackCount==3L}
                r.host.dispatch(DesktopCommand.OpenPlaylistDetail(p.id));r.await{r.host.snapshot.libraryPlaylists.first{it.storageId==id}.entryIds.size==3}
                assertEquals(3,r.host.snapshot.libraryPlaylists.first{it.storageId==id}.entryIds.distinct().size)
            }
            SqliteLibraryRepository(File(root,"library")).use {db->assertEquals(1,PlaylistRepository(db).list("guest").size);assertNull(PlaylistImportRepository(db).draft("guest"))}
        }finally{root.deleteRecursively()}
    }
    @Test fun failedSearchCanBeRetriedAmbiguityChosenAndRowsLeftOut() {
        val root=kotlin.io.path.createTempDirectory("riff-import-choices-").toFile();var fail=true;val asked=mutableListOf<String>()
        try{PlaylistImportRig(root){q->synchronized(asked){asked+=q};if(fail)throw java.io.IOException("offline")
            // Two recordings of different lengths: a real choice (M8 joins two entries of the same recording).
            listOf("song0000001" to 200000L,"song0000002" to 260000L).map{(id,length)->EmptyDesktopTrack.copy(id="youtube:$id",title="First Light",artist="Band",durationMs=length)}
        }.use{r->val f=File(root,"mix.csv").apply{writeText("title,artist\nFirst Light,Band\nFirst Light,Band")};r.act(PlaylistImportAction.Read(f));r.act(PlaylistImportAction.Match());assertTrue(r.state.matches.all{it.failed});assertEquals(1,asked.size)
            fail=false;r.act(PlaylistImportAction.Match(true));assertTrue(r.state.matches.all{it.status==ImportStatus.Ambiguous});assertEquals(2,asked.size)
            r.act(PlaylistImportAction.Choose(1,0));r.act(PlaylistImportAction.Choose(2,1));assertNotNull(r.state.matches[1].chosen);r.act(PlaylistImportAction.Choose(2,null));assertNull(r.state.matches[1].chosen)
            r.act(PlaylistImportAction.Save("Chosen"));assertTrue(r.state.saved)
        }}finally{root.deleteRecursively()}
    }
    /** Desktop list M5: what was found is kept when the search is stopped or Riff closes, and it carries on from there. */
    @Test fun aStoppedMatchKeepsWhatItFoundAndCarriesOn() {
        val root=kotlin.io.path.createTempDirectory("riff-import-stop-").toFile();val asked=java.util.concurrent.CopyOnWriteArrayList<String>()
        val hold=java.util.concurrent.atomic.AtomicBoolean(true)
        val search:suspend(String)->List<SongItem> ={q->asked+=q;if(hold.get()&&asked.size>2)delay(60_000);listOf(EmptyDesktopTrack.copy(id="youtube:song000000${q.first().digitToInt()}",title=q.substringBefore(" Band"),artist="Band",durationMs=200000))}
        try{
            PlaylistImportRig(root,search).use{r->
                val f=File(root,"mix.csv").apply{writeText("title,artist\n"+(1..5).joinToString("\n"){"$it Song,Band"})}
                r.act(PlaylistImportAction.Read(f))
                r.host.dispatch(DesktopCommand.PlaylistImport(PlaylistImportAction.Match(),r.state.id));r.await{asked.size==3&&r.state.matches.size==2}
                assertTrue(r.state.busy);r.act(PlaylistImportAction.Stop)
                assertEquals(2,r.state.matches.size);assertEquals(3,r.state.unmatched)
            }
            hold.set(false);asked.clear()
            PlaylistImportRig(root,search).use{r->r.await{r.state.matches.size==2};assertEquals(3,r.state.unmatched)
                r.act(PlaylistImportAction.Match());assertEquals(5,r.state.matches.size);assertEquals(0,r.state.unmatched)
                assertEquals(3,asked.size,"only the songs not looked for yet are asked");assertTrue(r.state.matches.all{it.status==ImportStatus.Matched})
                assertEquals((1..5).toList(),r.state.matches.map{it.row.position})
            }
        }finally{root.deleteRecursively()}
    }
    /** Desktop list M4: a pick was shown as work, which took the list away and brought it back at the top. */
    @Test fun aPickNeverTakesTheListAwayAndQuickPicksAllCount() {
        val root=kotlin.io.path.createTempDirectory("riff-import-pick-").toFile()
        try{
            PlaylistImportRig(root){listOf("song0000001","song0000002").map{EmptyDesktopTrack.copy(id="youtube:$it",title="First Light",artist="Band",durationMs=200000)}}.use{r->
                val f=File(root,"mix.csv").apply{writeText("title,artist\nFirst Light,Band\nFirst Light,Band\nFirst Light,Band")}
                r.act(PlaylistImportAction.Read(f));r.act(PlaylistImportAction.Match())
                val busy=java.util.concurrent.atomic.AtomicBoolean();val scope=kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
                val watch=scope.launch{r.host.state.collect{if(it.playlistImport.busy)busy.set(true)}}
                (1..3).forEach{row->r.host.dispatch(DesktopCommand.PlaylistImport(PlaylistImportAction.Choose(row,1),r.state.id))}
                r.host.awaitIdle().get(20,TimeUnit.SECONDS);watch.cancel()
                assertFalse(busy.get(),"the list stays while a song is picked")
                assertTrue(r.state.matches.all{it.chosen?.videoId=="song0000002"},"every pick made in a row is kept")
            }
            PlaylistImportRig(root).use{r->r.await{r.state.matches.size==3};assertTrue(r.state.matches.all{it.chosen!=null},"the picks are there after a restart")}
        }finally{root.deleteRecursively()}
    }
    @Test fun staleCommandsAndCancelCannotSaveAnotherDraftAndDropUsesThePreview() {
        val root=kotlin.io.path.createTempDirectory("riff-import-cancel-").toFile()
        try{PlaylistImportRig(root).use{r->val f=File(root,"mix.csv").apply{writeText("title,link\nA,https://youtu.be/song0000001")}
            assertTrue(desktopDroppedFile(f) is DesktopCommand.PlaylistImport);assertTrue(desktopDroppedFile(File(root,"a.mp3")) is DesktopCommand.AddFileToQueue)
            r.host.dispatch(desktopDroppedFile(f));r.await{r.state.id.isNotBlank()&&!r.state.busy};assertEquals(WorkspaceRoute.ImportPlaylist,r.host.snapshot.currentRoute)
            r.host.dispatch(DesktopCommand.PlaylistImport(PlaylistImportAction.Match(),"old"));r.host.awaitIdle().get();assertTrue(r.state.matches.isEmpty())
            r.act(PlaylistImportAction.Cancel);assertTrue(r.state.id.isBlank())
        };SqliteLibraryRepository(File(root,"library")).use{assertNull(PlaylistImportRepository(it).draft("guest"));assertTrue(PlaylistRepository(it).list("guest").isEmpty())}}finally{root.deleteRecursively()}
    }
    @Test fun changingOwnerCancelsSearchAndRestoresOnlyThatOwnersDraft() {
        val root=kotlin.io.path.createTempDirectory("riff-import-owner-").toFile();val entered=java.util.concurrent.CountDownLatch(1)
        try {PlaylistImportRig(root){entered.countDown();kotlinx.coroutines.awaitCancellation()}.use{r->
            val f=File(root,"mix.csv").apply{writeText("title,artist\nA,B")};r.act(PlaylistImportAction.Read(f));val id=r.state.id
            r.host.dispatch(DesktopCommand.PlaylistImport(PlaylistImportAction.Match(),id));assertTrue(entered.await(10,TimeUnit.SECONDS))
            val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(r.host) as HostContext
            val token=kotlinx.coroutines.runBlocking{context.accounts.transitionVerified("UC"+"a".repeat(22))}
            r.await{r.state.owner==token.scope&&!r.state.busy};assertTrue(r.state.id.isBlank());assertTrue(r.host.snapshot.libraryPlaylists.none{it.scope=="guest"})
            kotlinx.coroutines.runBlocking{context.accounts.signOut()};r.await{r.state.owner=="guest"&&r.state.id==id};assertTrue(r.state.matches.isEmpty())
        }}finally{root.deleteRecursively()}
    }
    @Test fun m3uProbesReadableAudioAndRejectsDisguisedNonAudioBeforePreview() {
        val root=kotlin.io.path.createTempDirectory("riff-import-audio-").toFile()
        try {PlaylistImportRig(root).use{r->
            val bad=File(root,"not-a-song.mp3").apply{writeText("ordinary text")}
            val m3u=File(root,"mix.m3u").apply{writeText("#EXTM3U\n"+bad.name)}
            r.act(PlaylistImportAction.Read(m3u));assertTrue(r.state.id.isBlank());assertNotNull(r.state.message)
            val audio=File(root,"Band - Song.wav");val format=javax.sound.sampled.AudioFormat(48000f,16,2,true,false)
            javax.sound.sampled.AudioInputStream(java.io.ByteArrayInputStream(ByteArray(4800*4)),format,4800).use {javax.sound.sampled.AudioSystem.write(it,javax.sound.sampled.AudioFileFormat.Type.WAVE,audio)}
            m3u.writeText("#EXTM3U\n"+audio.name);r.act(PlaylistImportAction.Read(m3u));assertEquals(audio.canonicalPath,r.state.lists.single().rows.single().localPath)
            r.act(PlaylistImportAction.Match());assertNotNull(r.state.matches.single().chosen);r.act(PlaylistImportAction.Save("Local audio"));assertTrue(r.state.saved)
        }}finally{root.deleteRecursively()}
    }
    @Test fun aStaleOwnerViewCannotSaveOrEditAfterTheTokenChanges() {
        val root=kotlin.io.path.createTempDirectory("riff-import-stale-owner-").toFile()
        try{PlaylistImportRig(root).use{r->
            val f=File(root,"mix.csv").apply{writeText("title,link\nA,https://youtu.be/song0000001")};r.act(PlaylistImportAction.Read(f));r.act(PlaylistImportAction.Match());val old=r.state
            r.act(PlaylistImportAction.Save("Guest mix"));r.await{r.host.snapshot.libraryPlaylists.any{it.storageId==old.id}};val p=r.host.snapshot.libraryPlaylists.single{it.storageId==old.id}
            val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(r.host) as HostContext
            val token=kotlinx.coroutines.runBlocking{context.accounts.transitionVerified("UC"+"b".repeat(22))};r.await{r.state.owner==token.scope}
            val rejected=java.util.concurrent.atomic.AtomicBoolean()
            context.enqueue {
                // Simulate a queued click before the account observer has replaced the old view.
                context.mutableState.value=context.snapshot.copy(playlistImport=old,libraryPlaylists=listOf(p))
                rejected.set(runCatching{context.handle(DesktopCommand.RenamePlaylist(p.id,"Wrong owner"))}.isFailure)
                context.playlistImports.handle(PlaylistImportAction.Save("Wrong owner"),old.id)
            };r.host.awaitIdle().get(20,TimeUnit.SECONDS);r.await{r.state.owner==token.scope};assertTrue(rejected.get())
            assertEquals("Guest mix",context.library!!.playlists.list("guest").single().title);assertTrue(context.library!!.playlists.list(token.scope).isEmpty())
        }}finally{root.deleteRecursively()}
    }
}
