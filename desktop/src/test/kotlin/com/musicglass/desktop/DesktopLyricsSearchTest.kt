package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class DesktopLyricsSearchTest {
    @Test fun savedOriginalWordsComeOnlyFromCompleteDownloadsAndRebuildAfterRemoval():Unit=runBlocking {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-complete-").toFile()
        try{SqliteLibraryRepository(root).use {store->
            val documents=SyncedLyricsRepository(store);val downloads=DownloadRepository(store)
            val song=EmptyDesktopTrack.copy(id="youtube:abcdefghijk",title="Unrelated title",artist="Someone",scope=Scopes.GUEST)
            store.upsert(TrackRecord(song.scope,song.id,song.title,song.artist,sourceKind="youtube"))
            documents.accept(song,"Under the copper moon\nwe were dancing slow","txt","fixture","")
            val source=DesktopLyricsSearch(store,documents)
            assertTrue(source.search(Scopes.GUEST,"moon we were").hits.isEmpty())
            downloads.request(store.get(song.scope,song.id)!!)
            val queued=downloads.get(song.scope,song.id)!!
            downloads.change(queued.copy(state=DownloadState.Complete,bytes=10,total=10,sha256="a".repeat(64)),setOf(queued.state))
            val result=source.search(Scopes.GUEST,"moon we were")
            assertEquals(song.id,result.hits.single().track.id);assertEquals(song.title,result.hits.single().track.title)
            assertEquals("Under the copper moon / we were dancing slow",result.hits.single().excerpt)
            assertTrue(source.search(Scopes.LOCAL,"moon we were").hits.isEmpty())
            assertEquals(1,source.search(Scopes.GUEST,"copper moon").hits.size)
            downloads.change(downloads.get(song.scope,song.id)!!.copy(state=DownloadState.Removing),setOf(DownloadState.Complete))
            assertTrue(source.search(Scopes.GUEST,"copper moon").hits.isEmpty())
            val fts=LyricsPhraseCandidates(store)
            val three=lyricsIndexSong(song,LyricsDocument("fixture","",listOf(LyricLine(0,1,"copper"),LyricLine(1,2,"moon"),LyricLine(2,3,"rising"))))!!
            fts.replace(Scopes.GUEST,sequenceOf(song.id to LyricsPhraseCandidates.songTokens(three.keys)))
            assertEquals(listOf(song.id),fts.candidates(Scopes.GUEST,lyricsSearchKey("copper moon rising")))
            assertTrue(lyricsSearchCandidates(fts,Scopes.GUEST,mapOf(song.id to three),"copper moon rising").isEmpty())
            source.invalidate()
        }}finally{root.deleteRecursively()}
    }
    @Test fun falsePositivePagesDoNotConsumeTheHitCapOrHideLaterMatches() {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-candidates-").toFile()
        try{SqliteLibraryRepository(root).use {store->
            fun song(id:String,lines:List<String>)=lyricsIndexSong(EmptyDesktopTrack.copy(id=id),LyricsDocument("fixture","",lines.map{LyricLine(0,1,it)}))!!
            val index=(0 until 150).map{song("false-$it",listOf("copper","moon","rising"))}+(0 until 60).map{song("true-$it",listOf("copper moon rising"))}
            val fts=LyricsPhraseCandidates(store);fts.replace(Scopes.GUEST,index.asSequence().map{it.track.id to LyricsPhraseCandidates.songTokens(it.keys)})
            assertEquals((0 until 50).map{"true-$it"},lyricsSearchCandidates(fts,Scopes.GUEST,index.associateBy{it.track.id},"copper moon rising").map{it.track.id})
        }}finally{root.deleteRecursively()}
    }
    @Test fun libraryShutdownCancelsLocalIndexWorkBeforeInvalidatingAndClosingSqlite() {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-owner-").toFile()
        val bridge=testAudioBridge(root)
        try {
            val library=DesktopLibraryController(root,bridge,{},{})
            val entered=java.util.concurrent.CountDownLatch(1);val released=java.util.concurrent.atomic.AtomicBoolean(false);var invalidated=false
            library.ownLyricsSearch(object:LyricsSearchSource {
                override val revisions=MutableStateFlow(0L)
                override suspend fun search(scope:String,query:String)=LyricsSearchResult(0,emptyList())
                override suspend fun invalidate(){assertTrue(released.get());assertEquals("ok",library.store.integrity());invalidated=true}
            })
            library.launchLyricsWork{try{entered.countDown();awaitCancellation()}finally{released.set(true)}}
            assertTrue(entered.await(10,TimeUnit.SECONDS));library.close()
            assertTrue(released.get());assertTrue(invalidated)
        }finally{bridge.close();root.deleteRecursively()}
    }
    private class Rig:AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-host-").toFile()
        val requests=AtomicInteger();val searches=java.util.concurrent.CopyOnWriteArrayList<Pair<String,String>>()
        val revision=MutableStateFlow(0L)
        val source=object:LyricsSearchSource {
            override val revisions=revision
            override suspend fun invalidate(){}
            override suspend fun search(scope:String,query:String):LyricsSearchResult {
                searches+=scope to query
                return LyricsSearchResult(revision.value,if(revision.value==0L)listOf(LyricsSearchHit(EmptyDesktopTrack.copy(id="saved-song",scope=scope),"Under the copper moon",0))else emptyList())
            }
        }
        val host=DesktopHost(testAudioBridge(root),root,enableDataLayer=false,searchProvider={requests.incrementAndGet();emptyList()},lyricsLookup=LyricsLookup{_,_,_->LyricsLoadState.Idle})
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        init {idle();context.enqueue{context.attachLyricsSearch(source)};idle()}
        fun idle(){host.awaitIdle().get(20,TimeUnit.SECONDS)}
        fun await(predicate:()->Boolean){val until=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!predicate()){check(System.nanoTime()<until){"Timeout: ${host.snapshot.searchStatus}"};Thread.sleep(5)};idle()}
        fun query(text:String){host.dispatch(DesktopCommand.SetSearchQuery(text));idle();await{context.searchJob?.isCompleted!=false}}
        override fun close(){host.close();root.deleteRecursively()}
    }
    @Test fun lyricsModeNeverCallsProviderSuggestionsOrHistoryAndLeavingDoesNotUploadPhrase()=Rig().use {r->
        r.host.dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics));r.idle()
        r.query("copper moon")
        assertEquals(1,r.host.snapshot.lyricsSearchHits.size)
        r.host.dispatch(DesktopCommand.SubmitSearch("https://youtu.be/abcdefghijk"));r.idle();r.await{r.context.searchJob?.isCompleted==true}
        r.host.dispatch(DesktopCommand.SetSearchSuggestions(true));r.idle();r.await{r.context.searchJob?.isCompleted==true}
        assertEquals(0,r.requests.get());assertFalse(r.context.publicCatalogProvider.isInitialized())
        assertTrue(r.host.snapshot.recentSearches.isEmpty());assertTrue(r.host.snapshot.suggestions.queries.isEmpty());assertTrue(r.host.snapshot.searchCards.isEmpty())
        assertFalse(r.root.walkTopDown().filter{it.extension=="json"}.any{it.readText().contains("copper moon")})
        r.host.dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog));r.idle();assertEquals("",r.host.snapshot.searchQuery);assertEquals(0,r.requests.get())
    }
    /** 28 December 2026: "All" emptied the field, though those words had been searched for before the lyrics tab was opened. */
    @Test fun leavingWithTheWordsSearchWasAskedKeepsThem()=Rig().use {r->
        r.context.providerCommands.kindLoader={_,_,_->emptyList<ProviderHomeCard>() to null}
        r.host.dispatch(DesktopCommand.SetSearchQuery("copper moon"));r.idle()
        r.host.dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics));r.idle();r.await{r.context.searchJob?.isCompleted!=false}
        r.host.dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog,"Songs"));r.idle()
        assertEquals("copper moon",r.host.snapshot.searchQuery);assertEquals("Songs",r.host.snapshot.searchKind.kind)
        r.host.dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics));r.idle();r.query("silver sun")
        r.host.dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog,"All"));r.idle()
        assertEquals("",r.host.snapshot.searchQuery,"words typed as lyrics stay on this PC");assertEquals("All",r.host.snapshot.searchKind.kind)
    }
    @Test fun revisionsAndOwnerChangeDiscardOldHitsAndShortQueriesDoNoIndexWork()=Rig().use {r->
        r.host.dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics));r.idle();r.query("the");assertTrue(r.searches.isEmpty())
        r.query("copper moon");assertEquals(1,r.host.snapshot.lyricsSearchHits.size)
        r.revision.value=1;r.await{r.host.snapshot.lyricsSearchHits.isEmpty() && r.host.snapshot.searchStatus=="No matching downloaded lyrics."}
        runBlocking{r.host.accounts.transitionVerified("UC"+"a".repeat(22))}
        r.await{r.host.snapshot.searchQuery.isEmpty()};assertTrue(r.host.snapshot.lyricsSearchHits.isEmpty())
        r.query("copper moon");assertEquals(com.musicglass.data.Scopes.GUEST,r.searches.last().first,"downloads are public, whichever account is signed in")
        runBlocking{r.host.accounts.signOut()};r.await{r.host.snapshot.searchQuery.isEmpty()};assertTrue(r.host.snapshot.lyricsSearchHits.isEmpty())
    }
}
