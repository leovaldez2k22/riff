package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.*
import kotlin.test.*

/** Android's five source-choice cases, plus timeout, preference and authority regressions. Fakes only. */
class LyricsSourceChoiceTest {
    private class Rig(limit:Long=1500):AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-source-choice-").toFile()
        val store=SqliteLibraryRepository(File(root,"data"));val repository=SyncedLyricsRepository(store)
        val song=FixtureTracks.all.first().copy(id="youtube:abcdefghijk",title="Delicate",artist="Taylor Swift",album="reputation",durationMs=20000,scope=Scopes.LOCAL,sourcePath=null)
        val asked=CopyOnWriteArrayList<String>()
        val answers=ConcurrentHashMap<String,suspend (LyricsQuery)->LyricsSourceAnswer>()
        val sources=LYRICS_SOURCE_NAMES.map {name->object:LyricsSource {
            override val id=name;override val tier=when(name){"Lyrics.ovh"->0;"LRCLIB","YouTube Music","Better Lyrics · Kugou"->2;else->3}
            override val checked=name !in LYRICS_UNCHECKED_SOURCES
            override suspend fun find(query:LyricsQuery):LyricsSourceAnswer {asked+=name;return answers[name]?.invoke(query)?:LyricsSourceAnswer()}
        }}
        val lookup=DesktopLyricsLookup(sources,providerLimitMs=limit,staggerMs=10)
        val host=DesktopHost(testAudioBridge(root),root,initialState=HostSnapshot(queueEntries=listOf(QueueEntry("q",song)),currentEntryId="q",currentTrack=song),describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()},lyricsLookup=lookup)
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        init {idle();context.enqueue {context.lyricsRepository=repository};idle();answers["Better Lyrics"]={answer("Better Lyrics",word=true)}}
        fun answer(name:String,word:Boolean=false)=LyricsSourceAnswer(LyricsCandidate(name,song.title,song.artist,song.durationMs,
            if(word)"""<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="2s" end="4s"><span begin="2s" end="3s">Morning</span> <span begin="3s" end="4s">path</span></p></div></body></tt>""" else "Morning path, plain",
            if(word)"ttml"else "txt",name,"https://lrclib.net"))
        fun idle(){host.awaitIdle().get(20,TimeUnit.SECONDS)}
        fun await(what:String,test:()->Boolean){val end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!test()){check(System.nanoTime()<end){"Timed out $what: ${host.snapshot.lyricsState}"};Thread.sleep(5)}}
        fun settle(){idle();await("source load"){context.lyricsJob?.isCompleted==true};idle()}
        fun start(){host.dispatch(DesktopCommand.LoadLyrics);settle();assertEquals("Better Lyrics",loaded().document.source);asked.clear()}
        fun choose(source:String?){host.dispatch(DesktopCommand.ChooseLyricsSource(source,song.id,song.scope));settle()}
        fun loaded()=assertIs<LyricsLoadState.Loaded>(host.snapshot.lyricsState)
        fun payload()=LyricsCacheRepository(store).get(song.scope,song.id)!!.payload
        override fun close(){host.close();lookup.close();store.close();root.deleteRecursively()}
    }
    @Test fun aChosenPlainSourceIsAskedAloneAndShownOverSavedWordTiming()=Rig().use {r->
        r.answers["LRCLIB"]={r.answer("LRCLIB")};r.start();val automatic=r.payload()
        r.choose("LRCLIB");assertEquals(listOf("LRCLIB"),r.asked.toList());assertEquals("LRCLIB",r.loaded().document.source)
        assertFalse(r.loaded().document.timed);assertTrue(r.loaded().transient);assertEquals("LRCLIB",r.host.snapshot.lyricsSelection.source)
        assertEquals(automatic,r.payload());val selected=r.loaded()
        r.host.dispatch(lyricsPreferenceCommand(r.song,selected,500,LyricsRomanMode.Both));r.idle()
        assertEquals(500,r.loaded().offsetMs);assertEquals(automatic,r.payload())
        r.choose("LRCLIB");assertEquals(500,r.loaded().offsetMs);assertEquals(automatic,r.payload())
        r.asked.clear();r.choose(null);assertEquals("Better Lyrics",r.loaded().document.source);assertFalse(r.loaded().transient);assertEquals(DESKTOP_LYRICS_OFFSET_MS,r.loaded().offsetMs)
        assertTrue(r.asked.isEmpty());assertNull(r.host.snapshot.lyricsSelection.source)
    }
    @Test fun aMissFallsBackToAutomaticAndIsNotOfferedAgain()=Rig().use {r->
        r.start();r.choose("Lyrics.ovh");val selection=r.host.snapshot.lyricsSelection
        assertEquals(listOf("Lyrics.ovh"),r.asked.toList());assertEquals("Better Lyrics",r.loaded().document.source)
        assertEquals(LyricsFallback.Miss,selection.fallback);assertEquals(setOf("Lyrics.ovh"),selection.missed);assertNull(selection.source)
        val item=lyricsSourceMenu(r.song,selection){}.single{it.label=="Lyrics.ovh"};assertFalse(item.enabled);assertEquals("No match",item.shortcut)
    }
    @Test fun noConnectionIsTemporaryAndStillShowsLyrics()=Rig().use {r->
        r.start();r.answers["LRCLIB"]={throw IOException("offline")};r.choose("LRCLIB")
        assertEquals(LyricsFallback.Unreachable,r.host.snapshot.lyricsSelection.fallback);assertTrue(r.host.snapshot.lyricsSelection.missed.isEmpty())
        assertEquals("Better Lyrics",r.loaded().document.source);assertEquals(listOf("LRCLIB"),r.asked.toList())
    }
    @Test fun aQuickSecondChoiceWinsOverTheFirst() {
        val entered=CountDownLatch(1);val release=CountDownLatch(1);val returned=CountDownLatch(1)
        try {Rig().use {r->r.start();val automatic=r.payload()
            r.answers["Better Lyrics"]={entered.countDown();release.await(10,TimeUnit.SECONDS);returned.countDown();r.answer("Better Lyrics",true)}
            r.answers["LRCLIB"]={r.answer("LRCLIB")}
            r.host.dispatch(DesktopCommand.ChooseLyricsSource("Better Lyrics",r.song.id,r.song.scope));assertTrue(entered.await(10,TimeUnit.SECONDS))
            assertEquals("Better Lyrics",r.loaded().document.source);assertTrue(r.host.snapshot.lyricsSelection.loading)
            val first=checkNotNull(r.context.lyricsJob)
            r.choose("LRCLIB");release.countDown();assertTrue(returned.await(10,TimeUnit.SECONDS));runBlocking {first.join()};r.idle()
            assertEquals("LRCLIB",r.loaded().document.source);assertEquals("LRCLIB",r.host.snapshot.lyricsSelection.source);assertEquals(automatic,r.payload())
        }} finally {release.countDown()}
    }
    @Test fun thePickerOffersYouTubeMusicOnlyForItsSongs()=Rig().use {r->
        assertTrue("YouTube Music" in lyricsSourceChoices(r.song));assertFalse("YouTube Music" in lyricsSourceChoices(r.song.copy(id="local:1")))
        assertEquals("Better Lyrics",lyricsSourceChoices(r.song).first())
    }
    @Test fun aTimeoutFallsBackWithoutMarkingTheSourceMissing()=Rig(80).use {r->
        r.start();r.answers["LRCLIB"]={delay(10000);r.answer("LRCLIB")};r.choose("LRCLIB")
        assertEquals(LyricsFallback.Unreachable,r.host.snapshot.lyricsSelection.fallback);assertTrue(r.host.snapshot.lyricsSelection.missed.isEmpty())
        assertEquals("Better Lyrics",r.loaded().document.source)
    }
    @Test fun aNewTrackDropsTheChoiceAndMissesAndStaleMenuActionsAreIgnored()=Rig().use {r->
        r.start();r.choose("Lyrics.ovh")
        val other=r.song.copy(id="local:other");r.repository.accept(other,"Other cached words","txt","LRCLIB","https://lrclib.net")
        r.context.enqueue {r.context.mutableState.value=r.context.snapshot.copy(currentTrack=other,queueEntries=listOf(QueueEntry("other",other)),currentEntryId="other")};r.idle()
        r.host.dispatch(DesktopCommand.LoadLyrics);r.settle()
        assertEquals(LyricsSourceSelection(),r.host.snapshot.lyricsSelection)
        val before=r.host.snapshot.lyricsState;r.host.dispatch(DesktopCommand.ChooseLyricsSource("LRCLIB",r.song.id,r.song.scope));r.idle();assertEquals(before,r.host.snapshot.lyricsState)
    }
    @Test fun returningToASongRestoresItsInMemorySourceWithoutARequest()=Rig().use {r->
        r.answers["LRCLIB"]={r.answer("LRCLIB")};r.start();r.choose("LRCLIB")
        val other=r.song.copy(id="local:other");r.repository.accept(other,"Other words","txt","LRCLIB","https://lrclib.net")
        r.context.enqueue {r.context.mutableState.value=r.context.snapshot.copy(currentTrack=other,queueEntries=listOf(QueueEntry("other",other)),currentEntryId="other")};r.idle()
        r.host.dispatch(DesktopCommand.LoadLyrics);r.settle();assertNull(r.host.snapshot.lyricsSelection.source)
        r.asked.clear();r.context.enqueue {r.context.mutableState.value=r.context.snapshot.copy(currentTrack=r.song,queueEntries=listOf(QueueEntry("q",r.song)),currentEntryId="q")};r.idle()
        r.host.dispatch(DesktopCommand.LoadLyrics);r.settle();assertEquals("LRCLIB",r.loaded().document.source);assertTrue(r.loaded().transient);assertTrue(r.asked.isEmpty())
        assertEquals("LRCLIB",r.host.snapshot.lyricsSelection.source)
    }
    @Test fun noOtherSourceIsAskedUntilTheChosenSourceConfirmsItsMiss()=Rig().use {r->
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        r.answers["LRCLIB"]={entered.complete(Unit);release.await();LyricsSourceAnswer()}
        r.host.dispatch(DesktopCommand.ChooseLyricsSource("LRCLIB",r.song.id,r.song.scope))
        runBlocking {withTimeout(10000){entered.await()}}
        assertEquals(listOf("LRCLIB"),r.asked.toList());assertNull(LyricsCacheRepository(r.store).get(r.song.scope,r.song.id))
        release.complete(Unit);r.settle();assertEquals("Better Lyrics",r.loaded().document.source)
        assertEquals("LRCLIB",r.asked.first());assertTrue("Better Lyrics" in r.asked)
        assertEquals(LyricsFallback.Miss,r.host.snapshot.lyricsSelection.fallback)
    }
    @Test fun pickingATiedManualRecordingDoesNotWriteTheAutomaticCache()=Rig().use {r->
        r.start();val automatic=r.payload()
        val first=r.answer("LRCLIB").candidate!!.copy(id="a",raw="Candidate A")
        val second=first.copy(id="b",raw="Candidate B")
        r.answers["LRCLIB"]={LyricsSourceAnswer(ambiguous=listOf(first,second))};r.choose("LRCLIB")
        assertIs<LyricsLoadState.Ambiguous>(r.host.snapshot.lyricsState)
        r.host.dispatch(DesktopCommand.SelectLyricsCandidate("b"));r.settle()
        assertEquals("Candidate B",r.loaded().document.lines.single().text);assertTrue(r.loaded().transient);assertEquals(automatic,r.payload())
    }
    @Test fun returningToAnUnfinishedChoiceAsksThatSourceAgain()=Rig().use {r->
        r.start();val calls=java.util.concurrent.atomic.AtomicInteger();val entered=CompletableDeferred<Unit>()
        r.answers["LRCLIB"]={if(calls.incrementAndGet()==1){entered.complete(Unit);awaitCancellation()}else r.answer("LRCLIB")}
        r.host.dispatch(DesktopCommand.ChooseLyricsSource("LRCLIB",r.song.id,r.song.scope));runBlocking{withTimeout(10000){entered.await()}}
        val other=r.song.copy(id="local:other");r.repository.accept(other,"Other words","txt","LRCLIB","https://lrclib.net")
        r.context.enqueue {r.context.mutableState.value=r.context.snapshot.copy(currentTrack=other,queueEntries=listOf(QueueEntry("other",other)),currentEntryId="other")};r.idle()
        r.host.dispatch(DesktopCommand.LoadLyrics);r.settle()
        r.context.enqueue {r.context.mutableState.value=r.context.snapshot.copy(currentTrack=r.song,queueEntries=listOf(QueueEntry("q",r.song)),currentEntryId="q")};r.idle()
        r.host.dispatch(DesktopCommand.LoadLyrics);r.settle();assertEquals(2,calls.get());assertEquals("LRCLIB",r.loaded().document.source);assertTrue(r.loaded().transient)
    }
    @Test fun theEightSongMemoryBoundIncludesTheActiveSong()=Rig().use {r->
        r.answers["LRCLIB"]={r.answer("LRCLIB")};r.start();r.choose("LRCLIB")
        repeat(8){index->
            val song=r.song.copy(id="local:choice-$index")
            r.context.enqueue {r.context.mutableState.value=r.context.snapshot.copy(currentTrack=song,queueEntries=listOf(QueueEntry("choice-$index",song)),currentEntryId="choice-$index")};r.idle()
            r.host.dispatch(DesktopCommand.ChooseLyricsSource("LRCLIB",song.id,song.scope));r.settle();assertTrue(r.loaded().transient)
        }
        r.context.enqueue {r.context.mutableState.value=r.context.snapshot.copy(currentTrack=r.song,queueEntries=listOf(QueueEntry("q",r.song)),currentEntryId="q")};r.idle()
        r.asked.clear();r.host.dispatch(DesktopCommand.LoadLyrics);r.settle()
        assertEquals("Better Lyrics",r.loaded().document.source);assertNull(r.host.snapshot.lyricsSelection.source);assertTrue(r.asked.isEmpty())
    }
    @Test fun anAccountChangeClearsTheInMemoryChoice()=Rig().use {r->
        r.answers["LRCLIB"]={r.answer("LRCLIB")};r.start();r.choose("LRCLIB")
        runBlocking {r.host.accounts.signOut()};r.await("authority change"){r.host.snapshot.lyricsSelection.source==null && r.host.snapshot.lyricsTrackId==null}
        assertEquals(LyricsSourceSelection(),r.host.snapshot.lyricsSelection)
    }
}
