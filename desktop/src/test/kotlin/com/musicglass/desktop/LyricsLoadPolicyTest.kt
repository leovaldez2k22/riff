package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class LyricsLoadPolicyTest {
    private class Rig(lookup:LyricsLookup):AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-load-").toFile()
        val store=SqliteLibraryRepository(File(root,"data"))
        val repository=SyncedLyricsRepository(store)
        val song=FixtureTracks.all.first().copy(scope=Scopes.LOCAL)
        val host=DesktopHost(testAudioBridge(root),root,initialState=HostSnapshot(queueEntries=listOf(QueueEntry("q",song)),currentEntryId="q",currentTrack=song),
            describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()},lyricsLookup=lookup)
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        init{idle();context.enqueue{context.lyricsRepository=repository};idle()}
        fun idle(){host.awaitIdle().get(20,TimeUnit.SECONDS)}
        fun await(what:String,condition:()->Boolean){val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!condition()){check(System.nanoTime()<deadline){"Timed out $what: ${host.snapshot.lyricsState}"};Thread.sleep(5)}}
        override fun close(){host.close();store.close();root.deleteRecursively()}
    }
    @Test fun openingRetainsEveryTerminalResultAndOnlyRetryForcesLookup(){
        val document=LyricsDocument("fixture","",listOf(LyricLine(0,2000,"A line",knownEnd=true)))
        val candidate=LyricsCandidate("candidate","Song","Artist",1000,"[00:00.00]A line","lrc","fixture","")
        for(result in listOf(LyricsLoadState.Loaded(document),LyricsLoadState.NoLyrics,LyricsLoadState.Failed("temporary"),LyricsLoadState.Ambiguous(listOf(candidate)))){
            val forces=CopyOnWriteArrayList<Boolean>()
            Rig(LyricsLookup{_,_,force->forces+=force;result}).use{rig->
                rig.host.dispatch(DesktopCommand.LoadLyrics);rig.await("first terminal result"){rig.host.snapshot.lyricsState==result};rig.idle()
                repeat(3){rig.host.dispatch(DesktopCommand.LoadLyrics)};rig.idle();assertEquals(listOf(false),forces.toList())
                rig.host.dispatch(DesktopCommand.RetryLyrics);rig.await("explicit retry"){forces.size==2&&rig.host.snapshot.lyricsState==result};rig.idle()
                assertEquals(listOf(false,true),forces.toList())
            }
        }
    }
    @Test fun theSameIdInAnotherScopeCannotReuseThePreviousResult(){
        val seen=CopyOnWriteArrayList<String>()
        Rig(LyricsLookup{song,_,_->seen+=song.scope;LyricsLoadState.Loaded(LyricsDocument(song.scope,"",listOf(LyricLine(-1,-1,"Text"))))}).use{rig->
            rig.host.dispatch(DesktopCommand.LoadLyrics);rig.await("local result"){rig.host.snapshot.lyricsTrackScope==Scopes.LOCAL&&rig.host.snapshot.lyricsState is LyricsLoadState.Loaded}
            rig.context.enqueue{val song=rig.song.copy(scope=Scopes.GUEST);rig.context.mutableState.value=rig.context.snapshot.copy(currentTrack=song,queueEntries=listOf(QueueEntry("q",song)))};rig.idle()
            rig.host.dispatch(DesktopCommand.LoadLyrics);rig.await("guest result"){rig.host.snapshot.lyricsTrackScope==Scopes.GUEST&&(rig.host.snapshot.lyricsState as? LyricsLoadState.Loaded)?.document?.source==Scopes.GUEST}
            assertEquals(listOf(Scopes.LOCAL,Scopes.GUEST),seen.toList())
        }
    }
    @Test fun aSupersededResultCannotReplaceANewerExplicitRetry(){
        val entered=CountDownLatch(1);val release=CountDownLatch(1);val returned=CountDownLatch(1);val calls=AtomicInteger()
        try{Rig(LyricsLookup{_,_,_->
            val index=calls.incrementAndGet()
            if(index==1){entered.countDown();release.await(10,TimeUnit.SECONDS);returned.countDown()}
            LyricsLoadState.Loaded(LyricsDocument("answer-$index","",listOf(LyricLine(-1,-1,"Answer $index"))))
        }).use{rig->
            rig.host.dispatch(DesktopCommand.LoadLyrics);assertTrue(entered.await(10,TimeUnit.SECONDS));rig.idle();val first=checkNotNull(rig.context.lyricsJob)
            rig.host.dispatch(DesktopCommand.RetryLyrics);rig.await("newer answer"){(rig.host.snapshot.lyricsState as? LyricsLoadState.Loaded)?.document?.source=="answer-2"}
            release.countDown();assertTrue(returned.await(10,TimeUnit.SECONDS));runBlocking{first.join()};rig.idle()
            assertEquals("answer-2",assertIs<LyricsLoadState.Loaded>(rig.host.snapshot.lyricsState).document.source)
        }}finally{release.countDown()}
    }
    @Test fun forcedRepositoryReadBypassesSavedNetworkTextButKeepsLocalSidecarsAndPreferences()=runBlocking {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-force-").toFile()
        try{SqliteLibraryRepository(File(root,"data")).use{store->
            val repository=SyncedLyricsRepository(store);val song=FixtureTracks.all.first().copy(scope=Scopes.LOCAL,sourcePath=File(root,"recording.mp3").path)
            assertIs<LyricsLoadState.Loaded>(repository.accept(song,"[00:00.00]Saved line","lrc","LRCLIB","https://lrclib.net"))
            repository.preferences(song,350,false)
            assertTrue(assertIs<LyricsLoadState.Loaded>(repository.load(song)).cached)
            assertEquals(LyricsLoadState.NoLyrics,repository.load(song,allowCached=false))
            File(root,"recording.lrc").writeText("[00:00.00]Local line")
            val local=assertIs<LyricsLoadState.Loaded>(repository.load(song,allowCached=false))
            assertEquals("Local LRC",local.document.source);assertEquals("Local line",local.document.lines.single().text);assertEquals(350,local.offsetMs)
        }}finally{root.deleteRecursively()}
    }
    @Test fun aCandidateFromThePreviousScopeCannotBeSavedForTheNewScope(){
        val candidate=LyricsCandidate("old","Song","Artist",200000,"[00:00.00]Old words","lrc","LRCLIB","https://lrclib.net")
        Rig(LyricsLookup{_,_,_->LyricsLoadState.Ambiguous(listOf(candidate))}).use{rig->
            rig.host.dispatch(DesktopCommand.LoadLyrics);rig.await("ambiguous local lyrics"){rig.host.snapshot.lyricsState is LyricsLoadState.Ambiguous}
            rig.context.enqueue{val song=rig.song.copy(scope=Scopes.GUEST);rig.context.mutableState.value=rig.context.snapshot.copy(currentTrack=song,queueEntries=listOf(QueueEntry("q",song)))};rig.idle()
            rig.host.dispatch(DesktopCommand.SelectLyricsCandidate("old"));rig.idle()
            assertNull(rig.repository.cached(rig.song.copy(scope=Scopes.GUEST)));assertTrue(rig.host.snapshot.notificationMessage?.contains("no longer current")==true)
        }
    }
    @Test fun refreshLeadMatchesAndroidAndCannotBeNonFinite(){
        assertEquals(66,lyricDisplayLeadMs(30f));assertEquals(33,lyricDisplayLeadMs(60f));assertEquals(16,lyricDisplayLeadMs(120f));assertEquals(13,lyricDisplayLeadMs(144f))
        assertEquals(66,lyricDisplayLeadMs(0f));assertEquals(13,lyricDisplayLeadMs(1000f));assertEquals(33,lyricDisplayLeadMs(Float.NaN))
    }
}
