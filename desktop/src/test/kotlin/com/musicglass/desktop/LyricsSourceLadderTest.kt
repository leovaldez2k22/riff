package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

class LyricsSourceLadderTest {
    private class Source(override val id:String,override val tier:Int,private val answer:suspend(LyricsQuery)->LyricsSourceAnswer):LyricsSource {
        override val checked=id !in LYRICS_UNCHECKED_SOURCES
        override suspend fun find(query:LyricsQuery)=answer(query)
    }
    private class Rig:AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-lyrics-ladder-").toFile();val store=SqliteLibraryRepository(File(root,"data"));val now=AtomicLong(100_000_000)
        val repository=SyncedLyricsRepository(store,now::get)
        val song=FixtureTracks.all.first().copy(title="Song",artist="Artist",album="Album",durationMs=200000,scope=Scopes.LOCAL)
        override fun close(){store.close();root.deleteRecursively()}
    }
    private fun candidate(source:String,words:String="the coast of italy lemons in the sun",word:Boolean=false)=LyricsCandidate(source,"Song","Artist",200000,
        if(word)"<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div><p begin=\"0s\" end=\"3s\"><span begin=\"0s\" end=\"3s\">$words</span></p></div></body></tt>"else "[00:00.00]$words",if(word)"ttml"else "lrc",source,"https://example.test")
    private fun answer(source:String,words:String="the coast of italy lemons in the sun",word:Boolean=false)=LyricsSourceAnswer(candidate(source,words,word))
    @Test fun aFastLineIsShownBeforeTheSlowWordUpgrade()=runBlocking {Rig().use{rig->
        val release=CompletableDeferred<Unit>();val line=CompletableDeferred<Unit>();val states=CopyOnWriteArrayList<LyricsLoadState>()
        val sources=listOf(Source("Better Lyrics",3){release.await();answer("Better Lyrics",word=true)},Source("LRCLIB",2){answer("LRCLIB")})
        DesktopLyricsLookup(sources,staggerMs=0).use{lookup->
            val job=launch{lookup.observe(rig.song,rig.repository,false).collect{states+=it;if((it as? LyricsLoadState.Loaded)?.document?.source=="LRCLIB")line.complete(Unit)}}
            withTimeout(10000){line.await()};assertTrue(job.isActive);assertEquals(2,assertIs<LyricsLoadState.Loaded>(states.first()).document.quality)
            release.complete(Unit);withTimeout(10000){job.join()}
            val last=assertIs<LyricsLoadState.Loaded>(states.last());assertEquals("Better Lyrics",last.document.source);assertEquals(3,last.document.quality);assertFalse(last.findingFiner)
        }
    }}
    @Test fun higherTimingAlwaysWinsEvenAfterTheRankWindow()=runBlocking{Rig().use{rig->
        val clock=AtomicLong();val release=CompletableDeferred<Unit>();val first=CompletableDeferred<Unit>();val states=CopyOnWriteArrayList<LyricsLoadState>()
        val sources=listOf(Source("Better Lyrics",3){release.await();answer("Better Lyrics",word=true)},Source("LRCLIB",2){answer("LRCLIB")})
        DesktopLyricsLookup(sources,staggerMs=0,swapWindowMs=20,clock=clock::get).use{lookup->
            val job=launch{lookup.observe(rig.song,rig.repository,false).collect{states+=it;if((it as? LyricsLoadState.Loaded)?.document?.source=="LRCLIB")first.complete(Unit)}}
            withTimeout(10000){first.await()};clock.set(10000);release.complete(Unit);withTimeout(10000){job.join()}
            assertEquals(3,assertIs<LyricsLoadState.Loaded>(states.last()).document.quality)
        }
    }}
    @Test fun aLateSameTierRankChangeIsRejected()=runBlocking{Rig().use{rig->
        val clock=AtomicLong();val release=CompletableDeferred<Unit>();val first=CompletableDeferred<Unit>();val states=CopyOnWriteArrayList<LyricsLoadState>()
        val sources=listOf(Source("Better Lyrics",3){release.await();answer("Better Lyrics")},Source(LRC_RED_SOURCE,3){answer(LRC_RED_SOURCE)})
        DesktopLyricsLookup(sources,staggerMs=0,swapWindowMs=20,clock=clock::get).use{lookup->
            val job=launch{lookup.observe(rig.song,rig.repository,false).collect{states+=it;if((it as? LyricsLoadState.Loaded)?.document?.source==LRC_RED_SOURCE)first.complete(Unit)}}
            withTimeout(10000){first.await()};clock.set(10000);release.complete(Unit);withTimeout(10000){job.join()}
            assertEquals(LRC_RED_SOURCE,assertIs<LyricsLoadState.Loaded>(states.last()).document.source)
        }
    }}
    @Test fun aGuestTitleLetsLateCheckedWordsReplaceUncheckedWordTiming()=runBlocking{Rig().use{rig->
        val release=CompletableDeferred<Unit>();val first=CompletableDeferred<Unit>();val states=CopyOnWriteArrayList<LyricsLoadState>();val clock=AtomicLong()
        val sources=listOf(Source("Better Lyrics",3){answer("Better Lyrics",word=true)},Source("LRCLIB",2){release.await();answer("LRCLIB","fall in love burn old city down tonight")})
        DesktopLyricsLookup(sources,staggerMs=0,clock=clock::get).use{lookup->
            val job=launch{lookup.observe(rig.song.copy(title="Song (feat. Guest)"),rig.repository,false).collect{states+=it;if((it as? LyricsLoadState.Loaded)?.document?.wordTimed==true)first.complete(Unit)}}
            withTimeout(10000){first.await()};clock.set(10000);release.complete(Unit);withTimeout(10000){job.join()}
            val last=assertIs<LyricsLoadState.Loaded>(states.last());assertEquals("LRCLIB",last.document.source);assertEquals(2,last.document.quality)
        }
    }}
    @Test fun aCheckedGuestAnswerCannotBeReplacedByDifferentUncheckedWords()=runBlocking{Rig().use{rig->
        val release=CompletableDeferred<Unit>();val first=CompletableDeferred<Unit>();val states=CopyOnWriteArrayList<LyricsLoadState>()
        val sources=listOf(Source("Better Lyrics",3){release.await();answer("Better Lyrics",word=true)},Source("LRCLIB",2){answer("LRCLIB","fall in love burn old city down tonight")})
        DesktopLyricsLookup(sources,staggerMs=0).use{lookup->
            val job=launch{lookup.observe(rig.song.copy(title="Song (feat. Guest)"),rig.repository,false).collect{states+=it;if((it as? LyricsLoadState.Loaded)?.document?.source=="LRCLIB")first.complete(Unit)}}
            withTimeout(10000){first.await()};release.complete(Unit);withTimeout(10000){job.join()}
            assertEquals("LRCLIB",assertIs<LyricsLoadState.Loaded>(states.last()).document.source)
        }
    }}
    @Test fun timedOutWordSourcesGetExactlyOneRetry()=runBlocking{Rig().use{rig->
        val calls=AtomicInteger();val cancelled=AtomicInteger()
        val sources=listOf(Source("Better Lyrics",3){if(calls.incrementAndGet()==1){try{delay(10000)}finally{cancelled.incrementAndGet()}};answer("Better Lyrics",word=true)},Source("LRCLIB",2){answer("LRCLIB")})
        DesktopLyricsLookup(sources,providerLimitMs=100,staggerMs=0).use{lookup->
            val states=lookup.observe(rig.song,rig.repository,false).toList()
            assertEquals(2,calls.get());assertEquals(1,cancelled.get());assertEquals(3,assertIs<LyricsLoadState.Loaded>(states.last()).document.quality)
        }
    }}
    @Test fun plainTextIsOnlyAFallbackAndHasNoInventedTiming()=runBlocking{Rig().use{rig->
        val calls=AtomicInteger();val plain=Source("Lyrics.ovh",0){calls.incrementAndGet();LyricsSourceAnswer(candidate("Lyrics.ovh").copy(raw="Plain words",format="txt"))}
        DesktopLyricsLookup(listOf(Source("Better Lyrics",3){answer("Better Lyrics",word=true)},plain),staggerMs=0).use{assertIs<LyricsLoadState.Loaded>(it.load(rig.song,rig.repository,false));assertEquals(0,calls.get())}
        DesktopLyricsLookup(listOf(plain),staggerMs=0).use{val result=assertIs<LyricsLoadState.Loaded>(it.load(rig.song,rig.repository,true));assertFalse(result.document.timed);assertTrue(result.document.lines.all{line->line.startMs==-1L});assertEquals(1,calls.get())}
    }}
    @Test fun missesAndUnreachableSourcesAreDifferentAndSavedWordsSurviveAForcedFailure()=runBlocking{Rig().use{rig->
        val bad=Source("LRCLIB",2){throw IOException("offline")};val miss=Source("Lyrics.ovh",0){LyricsSourceAnswer()}
        DesktopLyricsLookup(listOf(bad),staggerMs=0).use{assertIs<LyricsLoadState.Failed>(it.load(rig.song,rig.repository,false))}
        DesktopLyricsLookup(listOf(bad,miss),staggerMs=0).use{assertEquals(LyricsLoadState.NoLyrics,it.load(rig.song,rig.repository,false))}
        val saved=candidate("LRCLIB");rig.repository.accept(rig.song,saved.raw,saved.format,saved.source,saved.url)
        DesktopLyricsLookup(listOf(bad),staggerMs=0).use{assertEquals("LRCLIB",assertIs<LyricsLoadState.Loaded>(it.load(rig.song,rig.repository,true)).document.source)}
    }}
    @Test fun cancellationStopsTheUnfinishedSourceAndDoesNotMarkAVerificationComplete()=runBlocking{Rig().use{rig->
        val started=CompletableDeferred<Unit>();val cancelled=CompletableDeferred<Unit>()
        val sources=listOf(Source("Better Lyrics",3){started.complete(Unit);try{awaitCancellation()}finally{cancelled.complete(Unit)}},Source("LRCLIB",2){started.await();answer("LRCLIB")})
        DesktopLyricsLookup(sources,staggerMs=0).use{lookup->lookup.observe(rig.song,rig.repository,false).take(1).toList();withTimeout(10000){cancelled.await()}}
        assertTrue(rig.repository.refreshDue(rig.song,checkNotNull(rig.repository.cached(rig.song)).document))
    }}
    @Test fun cachedUncheckedGuestWordsAreCheckedOnceInTwelveHoursAndKeepPreferences()=runBlocking{Rig().use{rig->
        val song=rig.song.copy(title="Song (feat. Guest)");val unchecked=candidate("Better Lyrics",word=true)
        rig.repository.accept(song,unchecked.raw,unchecked.format,unchecked.source,unchecked.url);rig.repository.preferences(song,350,true,LyricsRomanMode.Both)
        val calls=AtomicInteger();val checked=Source("LRCLIB",2){calls.incrementAndGet();answer("LRCLIB","fall in love burn old city down tonight")}
        DesktopLyricsLookup(listOf(checked),staggerMs=0).use{lookup->
            assertEquals("Better Lyrics",assertIs<LyricsLoadState.Loaded>(lookup.load(song,rig.repository,false)).document.source);assertEquals(0,calls.get())
            rig.now.addAndGet(12*3600_000L)
            val result=assertIs<LyricsLoadState.Loaded>(lookup.load(song,rig.repository,false));assertEquals("LRCLIB",result.document.source);assertEquals(350,result.offsetMs);assertEquals(LyricsRomanMode.Both,result.romanMode);assertEquals(1,calls.get())
            lookup.load(song,rig.repository,false);assertEquals(1,calls.get())
        }
    }}
    @Test fun missingPublicMetadataKeepsSavedWordsWithoutAnEndlessCheckingState()=runBlocking{Rig().use{rig->
        val song=rig.song.copy(artist="Unknown artist");val saved=candidate("LRCLIB")
        rig.repository.accept(song,saved.raw,saved.format,saved.source,saved.url);rig.now.addAndGet(12*3600_000L)
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source("LRCLIB",2){calls.incrementAndGet();answer("LRCLIB")}),staggerMs=0).use{lookup->
            for(force in listOf(false,true)){val result=assertIs<LyricsLoadState.Loaded>(lookup.load(song,rig.repository,force));assertFalse(result.findingFiner)}
            assertEquals(0,calls.get())
        }
    }}
    @Test fun oldQqCacheRowsLoseOnlyEarlyHeadingsOnRead(){Rig().use{rig->
        val song=rig.song.copy(title="Ribs",artist="Lorde")
        val payload="""{"v":1,"raw":"[00:00.00]Ribs - Lorde (洛德)\n[00:20.00]The drink\n[01:00.00]Ribs - Lorde","format":"lrc","source":"Better Lyrics · QQ","url":"https://betterlyrics.org","offset":250}"""
        LyricsCacheRepository(rig.store).put(song.scope,song.id,payload)
        val saved=checkNotNull(rig.repository.cached(song));assertEquals(listOf("The drink","Ribs - Lorde"),saved.document.lines.map{it.text});assertEquals(DESKTOP_LYRICS_OFFSET_MS,saved.offsetMs,"owner, 20 November: a cached offset was the old default; only a set timing counts")
    }}
}
