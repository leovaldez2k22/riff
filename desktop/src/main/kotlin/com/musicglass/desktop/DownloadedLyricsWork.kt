package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** One asset lookup at a time, owned by the library and independent of the audio download's completion. */
internal class DownloadedLyricsWork(
    private val store:SqliteLibraryRepository,
    private val repository:SyncedLyricsRepository,
    private val lookup:LyricsLookup,
    launch:(suspend CoroutineScope.()->Unit)->Job,
    private val song:(TrackRecord)->SongItem,
    private val lease:(SongItem)->AutoCloseable,
    private val limitMs:Long=50_000
):AutoCloseable {
    private val wake=Channel<Unit>(Channel.CONFLATED)
    init{require(limitMs in 1..50_000)}
    private val worker=launch {
        val attempted=mutableMapOf<Pair<String,String>,String>()
        wake.trySend(Unit)
        for(signal in wake){
            val jobs=DownloadRepository(store).list().filter{it.scope==Scopes.GUEST&&it.state==DownloadState.Complete&&it.sha256!=null}.take(1000)
            attempted.keys.retainAll(jobs.map{it.scope to it.trackId}.toSet())
            for(job in jobs){
                ensureActive()
                val key=job.scope to job.trackId;val sha=checkNotNull(job.sha256)
                if(attempted[key]==sha)continue
                val track=store.get(job.scope,job.trackId)?:continue
                if(track.sourceKind!="youtube"||track.isLive||track.isEpisode)continue
                // Night 27 November 2026: the lookup skips a song of length 0. Such a song is not marked tried, so it is
                // looked up once its download records the length.
                if(track.durationMs<=0L)continue
                attempted[key]=sha
                val item=song(track)
                if(repository.downloaded(item)!=null)continue
                try{
                    lease(item).use{
                        if(repository.downloaded(item)!=null)continue
                        withTimeoutOrNull(limitMs){lookup.observe(item,repository.forDownload(job),false).collect{ensureActive()}}
                    }
                }catch(cancel:CancellationException){throw cancel}
                catch(_:Exception){/* A lyric asset cannot downgrade or remove verified audio. Retry at the next app start. */}
            }
        }
    }
    fun completed(){if(worker.isActive)wake.trySend(Unit)}
    override fun close(){
        wake.close()
        val finished=java.util.concurrent.CompletableFuture<Unit>()
        worker.invokeOnCompletion{finished.complete(Unit)}
        worker.cancel()
        finished.get(5,java.util.concurrent.TimeUnit.SECONDS)
    }
}
