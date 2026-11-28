package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class LyricsLifecycleTest {
    private class Rig:AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-lyric-lifecycle-").toFile()
        var now=100_000_000L
        var store=SqliteLibraryRepository(File(root,"db"))
        var repository=SyncedLyricsRepository(store,{now})
        val song=EmptyDesktopTrack.copy(id="youtube:abcdefghijk",scope=Scopes.GUEST,title="Recording",artist="Performer",album="Album",durationMs=10000)
        fun complete(song:SongItem=this.song){val downloads=DownloadRepository(store,{now});downloads.request(song.record());val job=downloads.get(song.scope,song.id)!!;downloads.change(job.copy(state=DownloadState.Complete,bytes=10,total=10,sha256="a".repeat(64)),setOf(job.state))}
        fun reopen(){store.close();store=SqliteLibraryRepository(File(root,"db"));repository=SyncedLyricsRepository(store,{now})}
        override fun close(){store.close();root.deleteRecursively()}
    }
    private class Source(override val id:String,override val tier:Int,private val answer:suspend()->LyricsSourceAnswer):LyricsSource {
        override val checked=id !in LYRICS_UNCHECKED_SOURCES
        override suspend fun find(query:LyricsQuery)=answer()
    }
    private val line="[00:01.00]Saved recording words\n[00:04.00]Another line"
    private val word="<tt xmlns='http://www.w3.org/ns/ttml'><body><div><p begin='1s' end='4s'><span begin='1s' end='2s'>Saved </span><span begin='2s' end='4s'>recording words</span></p></div></body></tt>"
    private fun candidate()=LyricsCandidate("word","Recording","Performer",10000,word,"ttml","Better Lyrics","")
    @Test fun downloadedWordsSurviveEvictionReopenAndThirtyDaysOffline():Unit=runBlocking{Rig().use{r->
        r.repository.accept(r.song,word,"ttml","Better Lyrics","");r.repository.preferences(r.song,450,false,LyricsRomanMode.Both)
        r.complete();LyricsCacheRepository(r.store).clearNetwork(r.song.scope);r.now+=30*86400_000L;r.reopen()
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source("Better Lyrics",3){calls.incrementAndGet();throw IOException("Offline")}),transportFactory={error("No HTTP owner should be opened")},staggerMs=0).use{lookup->
            val loaded=assertIs<LyricsLoadState.Loaded>(lookup.load(r.song,r.repository,false))
            assertTrue(loaded.downloaded);assertTrue(loaded.document.wordTimed);assertEquals(450L,loaded.offsetMs);assertEquals(LyricsRomanMode.Both,loaded.romanMode);assertEquals(0,calls.get())
        }
    }}
    @Test fun anOfflineLineIsShownThenUpgradedAndTheUpgradeBecomesTheOfflineCopy():Unit=runBlocking{Rig().use{r->
        r.repository.accept(r.song,line,"lrc","LRCLIB","");r.complete();val old=r.repository.cached(r.song)!!
        r.repository.preferences(r.song,350,false,LyricsRomanMode.Both);LyricsCacheRepository(r.store).clearNetwork(r.song.scope);r.now+=13*3600_000L
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source("Better Lyrics",3){calls.incrementAndGet();LyricsSourceAnswer(candidate())}),staggerMs=0).use{lookup->
            val states=lookup.observe(r.song,r.repository,false).toList().filterIsInstance<LyricsLoadState.Loaded>()
            assertEquals("LRCLIB",states.first().document.source);assertTrue(states.first().downloaded)
            assertTrue(states.last().document.wordTimed);assertEquals(1,calls.get());assertEquals(350L,states.last().offsetMs)
        }
        assertFailsWith<IllegalStateException>{r.repository.preferences(r.song,0,false,expectedDocumentId=old.documentId)}
        LyricsCacheRepository(r.store).clearNetwork(r.song.scope);r.reopen()
        val saved=r.repository.cached(r.song)!!;assertTrue(saved.downloaded);assertTrue(saved.document.wordTimed);assertEquals(LyricsRomanMode.Both,saved.romanMode)
    }}
    @Test fun failedOfflineUpgradePreservesWordsPreferencesAndTheTwelveHourMarker():Unit=runBlocking{Rig().use{r->
        r.repository.accept(r.song,line,"lrc","LRCLIB","");r.complete();r.repository.preferences(r.song,-250,true)
        LyricsCacheRepository(r.store).clearNetwork(r.song.scope);r.now+=13*3600_000L
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source("Better Lyrics",3){calls.incrementAndGet();throw IOException("Offline")}),staggerMs=0).use{lookup->
            val loaded=assertIs<LyricsLoadState.Loaded>(lookup.load(r.song,r.repository,false));assertTrue(loaded.downloaded);assertEquals(-250L,loaded.offsetMs);assertFalse(loaded.findingFiner)
        }
        assertEquals(1,calls.get());r.reopen();assertFalse(r.repository.refreshDue(r.song,r.repository.cached(r.song)!!.document))
        r.now+=12*3600_000L;assertTrue(r.repository.refreshDue(r.song,r.repository.cached(r.song)!!.document))
    }}
    @Test fun networkWordAndInstrumentalDocumentsExpireEvenAfterPreferenceAndRetryWrites():Unit=runBlocking{Rig().use{r->
        for(instrumental in listOf(false,true)){
            val song=r.song.copy(id=if(instrumental)"youtube:bcdefghijkl"else r.song.id)
            val loaded=assertIs<LyricsLoadState.Loaded>(r.repository.accept(song,if(instrumental)""else word,if(instrumental)"txt"else"ttml","LRCLIB","",instrumental))
            r.now+=6*86400_000L;r.repository.preferences(song,300,true);r.repository.markSearched(song)
            r.now+=2*86400_000L;assertTrue(r.repository.refreshDue(song,loaded.document));assertNull(r.repository.cached(song))
            val replacement=assertIs<LyricsLoadState.Loaded>(r.repository.accept(song,line,"lrc","LRCLIB",""));assertEquals(300L,replacement.offsetMs);assertTrue(replacement.romanized)
        }
    }}
    @Test fun changedRecordingMetadataAndMissCooldownCannotReuseAnotherIdentity():Unit=runBlocking{Rig().use{r->
        r.repository.accept(r.song,line,"lrc","LRCLIB","")
        val changed=r.song.copy(title="Different recording (Live)");assertNull(r.repository.cached(changed))
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source("Better Lyrics",3){calls.incrementAndGet();LyricsSourceAnswer()}),staggerMs=0,clock={0}).use{lookup->
            assertEquals(LyricsLoadState.NoLyrics,lookup.load(changed,r.repository,false));assertEquals(LyricsLoadState.NoLyrics,lookup.load(changed,r.repository,false));assertEquals(1,calls.get())
            lookup.load(changed.copy(artist="Other performer"),r.repository,false);assertEquals(2,calls.get())
        }
        assertNull(r.repository.cached(r.song.copy(scope="owner_one")))
    }}
    @Test fun manualSourceChoiceCannotOverwriteDownloadedAutomaticLyrics():Unit=runBlocking{Rig().use{r->
        r.complete();val automatic=assertIs<LyricsLoadState.Loaded>(r.repository.accept(r.song,line,"lrc","LRCLIB",""))
        DesktopLyricsLookup(listOf(Source("Better Lyrics",3){LyricsSourceAnswer(candidate())}),staggerMs=0).use{lookup->
            val selected=assertIs<LyricsLoadState.Loaded>(lookup.choose(r.song,r.repository,"Better Lyrics").last());assertTrue(selected.transient)
        }
        LyricsCacheRepository(r.store).clearNetwork(r.song.scope);r.reopen();assertEquals(automatic.documentId,r.repository.cached(r.song)!!.documentId)
    }}
    @Test fun aLateDownloadAssetCannotAttachToARemovedOrReplacedReceipt(){Rig().use{r->
        r.complete();val downloads=DownloadRepository(r.store);val job=downloads.get(r.song.scope,r.song.id)!!
        val restricted=r.repository.forDownload(job)
        downloads.change(job.copy(sha256="b".repeat(64)),setOf(DownloadState.Complete))
        assertIs<LyricsLoadState.Failed>(restricted.accept(r.song,word,"ttml","Better Lyrics",""));assertNull(r.repository.downloaded(r.song))
        val replacement=downloads.get(r.song.scope,r.song.id)!!;val second=r.repository.forDownload(replacement)
        downloads.change(replacement.copy(state=DownloadState.Removing),setOf(DownloadState.Complete));downloads.forget(r.song.scope,r.song.id)
        assertIs<LyricsLoadState.Failed>(second.accept(r.song,word,"ttml","Better Lyrics",""));assertNull(r.repository.cached(r.song))
    }}
    @Test fun legacyDocumentsRemainReadableAndFuturePayloadsCannotReplaceOfflineFallback(){Rig().use{r->
        r.complete();r.repository.accept(r.song,line,"lrc","LRCLIB","")
        val cache=LyricsCacheRepository(r.store);val saved=cache.get(r.song.scope,r.song.id)!!
        cache.put(r.song.scope,r.song.id,saved.payload.replace("\"v\":2","\"v\":999"),r.now,retainDownload=false)
        assertTrue(r.repository.cached(r.song)!!.downloaded)
        cache.put(r.song.scope,r.song.id,saved.payload.replace("\"v\":2","\"v\":1"),r.now,retainDownload=false)
        assertNotNull(r.repository.savedDocument(r.song,cache.get(r.song.scope,r.song.id)!!.payload))
        assertNull(r.repository.savedDocument(r.song,saved.payload.replace("\"v\":2","\"v\":999")))
    }}
    @Test fun aCachedWordUpgradeIsShownAfterOfflineLinesAndRetainedWithoutAnyProvider():Unit=runBlocking{Rig().use{r->
        r.repository.accept(r.song,line,"lrc","LRCLIB","");r.complete();r.repository.preferences(r.song,400,false,LyricsRomanMode.Both)
        val cache=LyricsCacheRepository(r.store);val original=cache.get(r.song.scope,r.song.id)!!
        val payload=JsonObject(Json.parseToJsonElement(original.payload).jsonObject.toMutableMap().apply{put("raw",JsonPrimitive(word));put("format",JsonPrimitive("ttml"));put("source",JsonPrimitive("Better Lyrics"))}).toString()
        cache.put(r.song.scope,r.song.id,payload,r.now,retainDownload=false)
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source("Better Lyrics",3){calls.incrementAndGet();throw IOException("No provider needed")}),staggerMs=0).use{lookup->
            val states=lookup.observe(r.song,r.repository,false).toList().filterIsInstance<LyricsLoadState.Loaded>()
            assertEquals("LRCLIB",states.first().document.source);assertEquals("Better Lyrics",states.last().document.source);assertTrue(states.last().document.wordTimed);assertEquals(0,calls.get())
        }
        cache.clearNetwork(r.song.scope);r.reopen();assertTrue(r.repository.downloaded(r.song)!!.document.wordTimed);assertEquals(400L,r.repository.cached(r.song)!!.offsetMs)
    }}
    @Test fun forceKeepsDownloadedWordTimingAsTheFloorAndCannotDowngradeIt():Unit=runBlocking{Rig().use{r->
        r.complete();val original=assertIs<LyricsLoadState.Loaded>(r.repository.accept(r.song,word,"ttml","Better Lyrics",""))
        LyricsCacheRepository(r.store).clearNetwork(r.song.scope)
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source("LRCLIB",2){calls.incrementAndGet();LyricsSourceAnswer(candidate().copy(raw=line,format="lrc",source="LRCLIB"))}),staggerMs=0).use{lookup->
            val shown=assertIs<LyricsLoadState.Loaded>(lookup.load(r.song,r.repository,true));assertTrue(shown.downloaded);assertEquals(original.documentId,shown.documentId);assertEquals(0,calls.get())
        }
        r.repository.accept(r.song,line,"lrc","LRCLIB","")
        assertEquals(original.documentId,r.repository.cached(r.song)!!.documentId);assertTrue(r.repository.downloaded(r.song)!!.document.wordTimed)
        val downloads=DownloadRepository(r.store);val complete=downloads.get(r.song.scope,r.song.id)!!
        downloads.change(complete,setOf(DownloadState.Complete))
        assertTrue(r.repository.downloaded(r.song)!!.document.wordTimed,"Reaffirming a receipt cannot replace its better saved document with a lower cache tier")
    }}
    @Test fun downloadedInstrumentalDoesNotExpireOrFetchAfterThirtyDays():Unit=runBlocking{Rig().use{r->
        r.complete();r.repository.accept(r.song,"","txt","LRCLIB","",instrumental=true)
        LyricsCacheRepository(r.store).clearNetwork(r.song.scope);r.now+=30*86400_000L;r.reopen()
        DesktopLyricsLookup(listOf(Source("Better Lyrics",3){error("Instrumental needs no provider")}),staggerMs=0).use{lookup->
            val shown=assertIs<LyricsLoadState.Loaded>(lookup.load(r.song,r.repository,false));assertTrue(shown.downloaded);assertTrue(shown.document.instrumental)
        }
    }}
    @Test fun cachedCheckedGuestVersionReplacesAnUncheckedOfflineCopyWithoutLosingPreferences():Unit=runBlocking{Rig().use{r->
        val song=r.song.copy(title="Recording (feat. Guest)");r.repository.accept(song,word,"ttml","Better Lyrics","");r.complete(song);r.repository.preferences(song,250,true)
        val cache=LyricsCacheRepository(r.store);val old=cache.get(song.scope,song.id)!!
        val payload=JsonObject(Json.parseToJsonElement(old.payload).jsonObject.toMutableMap().apply{put("raw",JsonPrimitive(line));put("format",JsonPrimitive("lrc"));put("source",JsonPrimitive("LRCLIB"))}).toString()
        cache.put(song.scope,song.id,payload,r.now,retainDownload=false)
        val shown=r.repository.cached(song)!!;assertEquals("LRCLIB",shown.document.source);assertTrue(shown.downloaded);assertEquals(250L,shown.offsetMs)
        cache.clearNetwork(song.scope);r.reopen();assertEquals("LRCLIB",r.repository.downloaded(song)!!.document.source)
    }}
    @Test fun negativeCooldownRetainsAtMostOneHundredRecordingIdentities():Unit=runBlocking{Rig().use{r->
        var clock=0L;val calls=AtomicInteger()
        DesktopLyricsLookup(listOf(Source("Better Lyrics",3){calls.incrementAndGet();LyricsSourceAnswer()}),staggerMs=0,clock={clock}).use{lookup->
            repeat(101){i->clock++;lookup.load(r.song.copy(id="missing-$i"),r.repository,false)}
            assertEquals(101,calls.get());clock++;lookup.load(r.song.copy(id="missing-0"),r.repository,false);assertEquals(102,calls.get())
        }
    }}

    @Test fun cacheForDifferentMetadataCannotBePinnedToANewDownloadReceipt(){Rig().use{r->
        r.repository.accept(r.song.copy(title="Different version"),line,"lrc","LRCLIB","")
        r.complete();assertNull(r.repository.downloaded(r.song));assertTrue(DownloadedLyricsRepository(r.store).snapshot(r.song.scope).rows.isEmpty())
        r.repository.accept(r.song,line,"lrc","LRCLIB","");assertNotNull(r.repository.downloaded(r.song));assertEquals(1,DownloadedLyricsRepository(r.store).snapshot(r.song.scope).rows.size)
    }}

    @Test fun aDocumentExpiredBeforeDownloadCompletionCannotBecomeAnOfflineAsset(){Rig().use{r->
        r.repository.accept(r.song,line,"lrc","LRCLIB","");r.repository.preferences(r.song,450,true)
        r.now+=8*86400_000L;r.complete()
        assertNull(r.repository.downloaded(r.song));assertTrue(DownloadedLyricsRepository(r.store).snapshot(r.song.scope).rows.isEmpty())
        assertNull(r.repository.cached(r.song));assertEquals(450L,LyricsCacheRepository(r.store).preferences(r.song.scope,r.song.id)!!.offsetMs)
    }}
    @Test fun forceKeepsAnUncheckedDownloadedWordVersionEvenAfterItsVerificationMarkerExpires():Unit=runBlocking{Rig().use{r->
        val song=r.song.copy(title="Recording (feat. Guest)")
        r.repository.accept(song,word,"ttml","Better Lyrics","");r.complete(song);r.now+=13*3600_000L
        val calls=AtomicInteger()
        DesktopLyricsLookup(listOf(Source("LRCLIB",2){calls.incrementAndGet();error("Force retains downloaded word lyrics")}),staggerMs=0).use{lookup->
            val shown=assertIs<LyricsLoadState.Loaded>(lookup.load(song,r.repository,true))
            assertTrue(shown.downloaded);assertTrue(shown.document.wordTimed);assertFalse(shown.findingFiner);assertEquals(0,calls.get())
        }
    }}
}
