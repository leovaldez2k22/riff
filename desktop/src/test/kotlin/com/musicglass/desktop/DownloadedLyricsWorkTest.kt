package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** Fake encoded bytes and verifier isolate asset ownership; no codec or playback acceptance is claimed. */
class DownloadedLyricsWorkTest {
    private class Source(private val answer:suspend(LyricsQuery)->LyricsSourceAnswer):LyricsSource {
        override val id="Better Lyrics";override val tier=3;override val checked=false
        override suspend fun find(query:LyricsQuery)=answer(query)
    }
    private fun answer(query:LyricsQuery)=LyricsSourceAnswer(LyricsCandidate("result",query.track.title,query.track.artist,query.track.durationMs,
        "<tt xmlns='http://www.w3.org/ns/ttml'><body><div><p begin='1s' end='4s'><span begin='1s' end='2s'>Saved </span><span begin='2s' end='4s'>words</span></p></div></body></tt>","ttml","Better Lyrics",""))
    private class Rig(val lookup:LyricsLookup):AutoCloseable {
        val root=kotlin.io.path.createTempDirectory("riff-download-lyric-assets-").toFile();val store=SqliteLibraryRepository(File(root,"db"));val repo=SyncedLyricsRepository(store)
        val owner=CoroutineScope(SupervisorJob()+Dispatchers.IO);val bytes="fake encoded bytes for asset lifecycle only".toByteArray()
        var work:DownloadedLyricsWork?=null
        val downloads=DesktopDownloads(store,File(root,"downloads"),{object:CachedByteSource(10000){
            override fun length()=bytes.size.toLong()
            override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int):Int{if(position>=bytes.size)return -1;val n=minOf(count,bytes.size-position.toInt());System.arraycopy(bytes,position.toInt(),target,offset,n);return n}
            override fun close(){}
        }},verify={},completed={_,_->work?.completed()})
        val track=TrackRecord(Scopes.GUEST,"youtube:abcdefghijk","Recording","Performer",durationMs=10000,sourceKind="youtube")
        fun song(track:TrackRecord)=EmptyDesktopTrack.copy(scope=track.scope,id=track.id,title=track.title,artist=track.artist,album=track.album,durationMs=track.durationMs)
        fun start(){work=DownloadedLyricsWork(store,repo,lookup,{block->owner.launch(block=block)},::song,{downloads.exportSource(it)},limitMs=10000)}
        fun await(what:String,condition:()->Boolean){val end=System.nanoTime()+10_000_000_000L;while(!condition()){check(System.nanoTime()<end){"Timed out $what"};Thread.sleep(5)}}
        init{start()}
        override fun close(){work?.close();downloads.close();owner.cancel();(lookup as? AutoCloseable)?.close();store.close();root.deleteRecursively()}
    }
    @Test fun actualDownloadCompletionRetainsLyricsWithoutPlaybackAndAudioRemainsIndependent(){
        val calls=AtomicInteger();DesktopLyricsLookup(listOf(Source{calls.incrementAndGet();answer(it)}),staggerMs=0).let{lookup->Rig(lookup).use{r->
            r.downloads.request(r.track);r.await("saved lyric asset"){r.repo.downloaded(r.song(r.track))!=null}
            assertEquals(1,calls.get());assertEquals(DownloadState.Complete,r.downloads.repository.get(r.track.scope,r.track.id)!!.state)
            val file=File(r.downloads.playbackSource(r.track.scope,r.track.id)!!);assertContentEquals(r.bytes,file.readBytes())
            LyricsCacheRepository(r.store).clearNetwork(r.track.scope);assertTrue(r.repo.cached(r.song(r.track))!!.downloaded)
        }}
    }
    @Test fun failedAssetDoesNotFailAudioAndCanRetryAfterTheAssetOwnerRestarts(){
        val fail=AtomicBoolean(true);val calls=AtomicInteger()
        DesktopLyricsLookup(listOf(Source{calls.incrementAndGet();if(fail.get())throw IOException("Fake offline");answer(it)}),staggerMs=0).let{lookup->Rig(lookup).use{r->
            r.downloads.request(r.track);r.await("first failed asset attempt"){calls.get()==1};r.work!!.close()
            assertEquals(DownloadState.Complete,r.downloads.repository.get(r.track.scope,r.track.id)!!.state);assertNotNull(r.downloads.playbackSource(r.track.scope,r.track.id));assertNull(r.repo.downloaded(r.song(r.track)))
            fail.set(false);r.start();r.await("asset retry after restart"){r.repo.downloaded(r.song(r.track))!=null};assertEquals(2,calls.get())
        }}
    }
    @Test fun removalDuringLookupRejectsLateLyricsAndReleasesTheAudioLease(){
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        DesktopLyricsLookup(listOf(Source{entered.complete(Unit);release.await();answer(it)}),staggerMs=0).let{lookup->Rig(lookup).use{r->
            r.downloads.request(r.track);runBlocking{withTimeout(10000){entered.await()}}
            val file=File(r.downloads.playbackSource(r.track.scope,r.track.id)!!)
            r.downloads.remove(r.track.scope,r.track.id);release.complete(Unit)
            r.await("lease released and removal committed"){r.downloads.repository.get(r.track.scope,r.track.id)==null}
            assertFalse(file.exists());assertNull(r.repo.cached(r.song(r.track)))
        }}
    }
    @Test fun aBlockedLyricLookupDoesNotBlockTheNextAudioDownloadOrRunAnotherLookupInParallel(){
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val active=AtomicInteger();val maximum=AtomicInteger();val seen=CopyOnWriteArrayList<String>()
        DesktopLyricsLookup(listOf(Source{query->
            val count=active.incrementAndGet();maximum.updateAndGet{maxOf(it,count)}
            try{seen+=query.track.mediaId;if(seen.size==1){entered.complete(Unit);release.await()};answer(query)}finally{active.decrementAndGet()}
        }),staggerMs=0).let{lookup->Rig(lookup).use{r->
            try{
                r.downloads.request(r.track);runBlocking{withTimeout(10000){entered.await()}}
                val second=r.track.copy(id="youtube:bcdefghijkl");r.downloads.request(second)
                r.await("second audio completes independently"){r.downloads.repository.get(second.scope,second.id)?.state==DownloadState.Complete}
                assertEquals(1,seen.size);assertNotNull(r.downloads.playbackSource(second.scope,second.id))
                release.complete(Unit);r.await("both lyric assets"){r.repo.downloaded(r.song(r.track))!=null&&r.repo.downloaded(r.song(second))!=null}
                assertEquals(1,maximum.get());assertEquals(2,seen.size)
            }finally{release.complete(Unit)}
        }}
    }
    @Test fun closingTheAssetOwnerCancelsTheProviderAndReleasesItsLeaseBeforeTheStoreCloses(){
        val entered=CompletableDeferred<Unit>();val cancelled=AtomicBoolean()
        DesktopLyricsLookup(listOf(Source{entered.complete(Unit);try{awaitCancellation()}finally{cancelled.set(true)}}),staggerMs=0).let{lookup->Rig(lookup).use{r->
            r.downloads.request(r.track);runBlocking{withTimeout(10000){entered.await()}}
            r.work!!.close();assertTrue(cancelled.get());assertNull(r.repo.downloaded(r.song(r.track)))
            val file=File(r.downloads.playbackSource(r.track.scope,r.track.id)!!)
            r.downloads.remove(r.track.scope,r.track.id)
            r.await("closed worker released its lease"){r.downloads.repository.get(r.track.scope,r.track.id)==null}
            assertFalse(file.exists())
        }}
    }
    @Test fun startupScanDoesNotEnrichPrivateIncompleteLiveOrEpisodeRows(){
        val seen=CopyOnWriteArrayList<String>()
        DesktopLyricsLookup(listOf(Source{seen+=it.track.mediaId;answer(it)}),staggerMs=0).let{lookup->Rig(lookup).use{r->
            r.work!!.close()
            val privateTrack=r.track.copy(scope="account_"+"a".repeat(64),id="youtube:private-id0")
            val live=r.track.copy(id="youtube:live-song00",isLive=true)
            val episode=r.track.copy(id="youtube:episode0000",isEpisode=true)
            val paused=r.track.copy(id="youtube:paused00000")
            for(track in listOf(privateTrack,live,episode,paused)){
                r.store.upsert(track)
                java.sql.DriverManager.getConnection("jdbc:sqlite:"+File(r.store.directory,"library.sqlite").absolutePath).use{connection->
                    connection.prepareStatement("INSERT INTO download_job VALUES(?,?,?,10,10,?,NULL,0)").use{statement->
                        statement.setString(1,track.scope);statement.setString(2,track.id)
                        statement.setString(3,if(track==paused)"Paused"else"Complete");statement.setString(4,"a".repeat(64));statement.executeUpdate()
                    }
                }
            }
            r.start();r.downloads.request(r.track)
            r.await("eligible public asset"){r.repo.downloaded(r.song(r.track))!=null}
            r.work!!.close();assertEquals(listOf(r.track.id),seen.toList())
        }}
    }
    @Test fun startupDoesNotHashAnExistingAudioAssetAgainWhenItsLyricsAreAlreadySaved(){
        DesktopLyricsLookup(listOf(Source{answer(it)}),staggerMs=0).let{lookup->Rig(lookup).use{r->
            r.downloads.request(r.track);r.await("first saved lyric asset"){r.repo.downloaded(r.song(r.track))!=null};r.work!!.close()
            val leases=AtomicInteger()
            r.work=DownloadedLyricsWork(r.store,r.repo,lookup,{block->r.owner.launch(block=block)},r::song,{leases.incrementAndGet();r.downloads.exportSource(it)},limitMs=10000)
            val second=r.track.copy(id="youtube:bcdefghijkl");r.downloads.request(second)
            r.await("new asset after startup scan"){r.repo.downloaded(r.song(second))!=null};r.work!!.close()
            assertEquals(1,leases.get())
        }}
    }
}
