package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest

internal data class DesktopDownloadItem(val job:DownloadJob,val song:SongItem)
internal enum class DownloadCheckpoint { BEFORE_VERIFY_RECEIPT,AFTER_VERIFY_RECEIPT,AFTER_RENAME,AFTER_COMPLETE }
internal class DownloadFailure(val code:String):IOException(code)

/** Non-live YouTube Music tracks can be saved offline (including when browsed while signed in, via public downloadProvider). */
internal fun canDownloadSong(song:SongItem):Boolean =
    song.available && !song.isLive && song.playbackSource.startsWith("youtube:") &&
        (song.scope in setOf(Scopes.LOCAL, Scopes.GUEST) || song.scope.startsWith("account_"))

/** One bounded transfer at a time. Persistent intent, physical bytes and a verified commit are distinct. */
internal class DesktopDownloads(
    private val store:SqliteLibraryRepository,
    private val directory:File,
    private val openSource:suspend (String)->CachedByteSource,
    private val quotaBytes:Long=8L*1024*1024*1024,
    private val maximumTrackBytes:Long=128L*1024*1024,
    private val verify:(File)->Unit=::verifyDownloadedAudio,
    private val checkpoint:(DownloadCheckpoint)->Unit={},
    private val completed:(TrackRecord,()->DownloadExportLease)->Unit={_,_->},
    /** The playback route, for a song whose download route the provider refuses (HTTP 403) part-way. */
    private val openPlaybackSource:(suspend (String)->CachedByteSource)?=null
):AutoCloseable {
    // Owner pass, 27 November 2026: the download route's address was refused (403) after about 1 MB, every time, while
    // the same song played. Such a song is fetched again, from the start, through the playback route.
    private val playbackRoute=java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String,Boolean>())
    val repository=DownloadRepository(store)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val wake=Channel<Unit>(Channel.CONFLATED)
    private val guard=Any()
    private val locations=DownloadLocations(directory)
    val selectedFolder:String get()=locations.selectedFolder
    fun selectFolder(folder:File)=locations.select(folder)
    private val exportLeases=mutableMapOf<Pair<String,String>,Int>()
    private var active:Pair<Pair<String,String>,Job>?=null
    /**
     * HOST-06: the bytes every download's files occupy, measured once at [recover] and then kept current by the active
     * transfer and removals. The quota check used to stat every job's three files at each 1 MiB checkpoint.
     * Guarded by [guard].
     */
    private var storedBytesTotal=0L
    private val ownershipChannel:java.nio.channels.FileChannel
    private val ownership:java.nio.channels.FileLock
    private val worker:Job
    init {
        require(quotaBytes>0&&maximumTrackBytes>0&&maximumTrackBytes<=quotaBytes)
        check(directory.mkdirs()||directory.isDirectory)
        ownershipChannel=java.nio.channels.FileChannel.open(File(directory,"downloads.lock").toPath(),java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.WRITE)
        ownership=try{checkNotNull(ownershipChannel.tryLock()){"Download directory already has an active owner"}}catch(error:Throwable){ownershipChannel.close();throw error}
        worker=scope.launch {
            runInterruptible(Dispatchers.IO){recover()}
            while(isActive){
                cleanRemovals()
                val next=repository.list().firstOrNull{it.state==DownloadState.Queued}
                if(next==null){withTimeoutOrNull(30000){wake.receive()};continue}
                val task=scope.launch(start=CoroutineStart.LAZY){transfer(next)}
                synchronized(guard){active=(next.scope to next.trackId) to task;task.start()}
                task.join()
                synchronized(guard){if(active?.second===task)active=null}
            }
        }
    }
    @Volatile private var closing=false
    fun keyFor(song:SongItem):Pair<String,String>{
        require(canDownloadSong(song)){"Only public provider audio can be downloaded"}
        return Scopes.GUEST to song.id
    }
    fun request(song:SongItem){val key=keyFor(song);request(song.record().copy(scope=key.first))}
    fun playbackSourceFor(song:SongItem):String?=when{
        song.scope==Scopes.GUEST->playbackSource(song.scope,song.id)
        song.playbackSource.startsWith("youtube:")&&(song.scope==Scopes.LOCAL||song.scope.startsWith("account_"))->playbackSource(Scopes.GUEST,song.id)
        else->null
    }
    fun request(track:TrackRecord){if(repository.get(track.scope,track.id)==null){locations.retain(repository.list().map{it.scope to it.trackId}.toSet());locations.bind(track.scope,track.id)};repository.request(track);wake.trySend(Unit)}
    /** A selection: one save of the folder index and one of the library (K8). Returns how many were taken. */
    fun requestAll(songs:List<SongItem>):Int {
        val tracks=songs.mapNotNull{song->runCatching{val key=keyFor(song);song.record().copy(scope=key.first)}.getOrNull()}
        if(tracks.isEmpty())return 0
        val jobs=repository.list().mapTo(HashSet()){it.scope to it.trackId}
        val fresh=tracks.map{it.scope to it.id}.filter{it !in jobs}
        if(fresh.isNotEmpty()){locations.retain(jobs);locations.bindAll(fresh)}
        return repository.requestAll(tracks).also{wake.trySend(Unit)}
    }
    fun pause(scope:String,id:String)=synchronized(guard){
        val job=repository.get(scope,id)?:return@synchronized
        if(job.state in setOf(DownloadState.Queued,DownloadState.Resolving,DownloadState.Transferring,DownloadState.Verifying)){
            repository.change(job.copy(state=DownloadState.Paused),setOf(job.state))
            if(active?.first==(scope to id))active?.second?.cancel()
        }
        wake.trySend(Unit)
    }
    fun resume(scope:String,id:String)=synchronized(guard){
        val job=repository.get(scope,id)?:return@synchronized
        if(job.state in setOf(DownloadState.Paused,DownloadState.Failed))repository.change(job.copy(state=DownloadState.Queued,errorCode=null),setOf(job.state))
        wake.trySend(Unit)
    }
    fun removeAll()=synchronized(guard){
        repository.removeAll()
        active?.second?.cancel()
        wake.trySend(Unit)
        Unit
    }
    /** Many at once, in one save (feature 12). */
    fun removeMany(keys:List<Pair<String,String>>)=synchronized(guard){
        store.transaction(durable=true){keys.forEach{(scope,id)->repository.get(scope,id)?.let{job->repository.change(job.copy(state=DownloadState.Removing),setOf(job.state))}}}
        if(active?.first in keys)active?.second?.cancel()
        wake.trySend(Unit)
        Unit
    }
    fun remove(scope:String,id:String)=synchronized(guard){
        val job=repository.get(scope,id)?:return@synchronized
        repository.change(job.copy(state=DownloadState.Removing),setOf(job.state))
        if(active?.first==(scope to id))active?.second?.cancel()
        wake.trySend(Unit)
    }
    private fun file(job:DownloadJob,partial:Boolean):File=File(locations.folder(job.scope,job.trackId),SqliteLibraryRepository.digest(job.scope+"\u0000"+job.trackId)+if(partial)".part"else".media")
    /** Called off the controller/UI thread. Never return a filename as proof of completion. */
    fun playbackSource(scope:String,id:String):String? {
        val job=repository.get(scope,id)?:return null
        if(job.state!=DownloadState.Complete)return null
        val path=file(job,false)
        // Audit W7 (22 November 2026): a drive that is not connected is not a damaged file; the song stays downloaded.
        if(!storageReachable(job))throw DownloadFailure("STORAGE_UNAVAILABLE")
        if(!valid(path,job)){
            repository.change(job.copy(state=DownloadState.Failed,errorCode="INTEGRITY_FAILED"),setOf(DownloadState.Complete))
            throw DownloadFailure("INTEGRITY_FAILED")
        }
        return path.canonicalPath
    }
    fun exportSource(song:SongItem):DownloadExportLease=synchronized(guard){
        val key=keyFor(song);lease(key)
    }
    /** Holds the file of a song whose lyrics are being looked up; nothing reads its sound, so it is not read in full. */
    fun holdForLyrics(song:SongItem):DownloadExportLease=lease(keyFor(song),whole=false)
    private fun lease(key:Pair<String,String>,whole:Boolean=true):DownloadExportLease=synchronized(guard){
        val job=repository.get(key.first,key.second)
        check(job?.state==DownloadState.Complete){"Song is not downloaded"}
        val source=file(job,false);check(if(whole)valid(source,job)else soundAtStart(source,job)){"Download failed its integrity check"}
        exportLeases[key]=(exportLeases[key]?:0)+1
        DownloadExportLease(source){synchronized(guard){val n=(exportLeases[key]?:1)-1;if(n==0)exportLeases.remove(key)else exportLeases[key]=n};wake.trySend(Unit)}
    }
    /**
     * Night 27 November 2026: a song saved from a Home tile carries no length, and the lyric lookup skips a song whose
     * length is 0, so its download never kept lyrics. The stream knows the length; keep it on the record when it is missing.
     */
    private fun recordMissingLength(job:DownloadJob,durationMs:Long){
        if(durationMs<=0L)return
        runCatching{store.get(job.scope,job.trackId)?.takeIf{it.durationMs<=0L}?.let{store.upsert(it.copy(durationMs=durationMs))}}
    }
    private fun notifyCompleted(job:DownloadJob){store.get(job.scope,job.trackId)?.let{track->runCatching{completed(track){lease(job.scope to job.trackId)}}}}
    /** False while the job's download folder (an unplugged drive, say) cannot be reached. */
    private fun storageReachable(job:DownloadJob)=locations.folder(job.scope,job.trackId).isDirectory
    private fun valid(path:File,job:DownloadJob)=path.isFile&&!Files.isSymbolicLink(path.toPath())&&path.length()==job.bytes&&job.sha256!=null&&digest(path)==job.sha256
    /**
     * K1: at start a finished song is taken as good when its size is right and nothing has written to it since it was
     * checked; every song was read in full before, on every start. Playing or exporting it still checks the whole file.
     */
    private fun untouched(path:File,job:DownloadJob)=path.isFile&&!Files.isSymbolicLink(path.toPath())&&path.length()==job.bytes&&job.sha256!=null&&
        path.lastModified() in 1..job.updatedMs+UNTOUCHED_SLACK_MS
    private fun soundAtStart(path:File,job:DownloadJob)=untouched(path,job)||valid(path,job)
    private fun recover(){
        val jobs=repository.list()
        for(job in jobs)try{
            when(job.state){
                // Audit W7 (22 November 2026): with its folder unreachable a finished song is left as it is, not failed.
                DownloadState.Complete->if(!storageReachable(job))Unit
                    else if(!soundAtStart(file(job,false),job))repository.change(job.copy(state=DownloadState.Failed,errorCode="INTEGRITY_FAILED"),setOf(job.state))else notifyCompleted(job)
                // A song failed while its drive was away (or by the earlier rule) comes back once its checked file is there.
                DownloadState.Failed->if(job.sha256!=null&&job.errorCode in setOf("INTEGRITY_FAILED","STORAGE_UNAVAILABLE")&&storageReachable(job)&&valid(file(job,false),job)){
                    if(repository.change(job.copy(state=DownloadState.Complete,errorCode=null),setOf(job.state)))notifyCompleted(job)}
                DownloadState.Verifying->{
                    val committed=file(job,false);val partial=file(job,true)
                    if(job.sha256==null)repository.change(job.copy(state=DownloadState.Queued),setOf(job.state))
                    else if(valid(committed,job)){if(repository.change(job.copy(state=DownloadState.Complete,errorCode=null),setOf(job.state)))notifyCompleted(job)}
                    else if(valid(partial,job)){Files.move(partial.toPath(),committed.toPath(),ATOMIC_MOVE);if(repository.change(job.copy(state=DownloadState.Complete,errorCode=null),setOf(job.state)))notifyCompleted(job)}
                    else repository.change(job.copy(state=DownloadState.Failed,errorCode="INTEGRITY_FAILED"),setOf(job.state))
                }
                DownloadState.Resolving,DownloadState.Transferring->repository.change(job.copy(state=DownloadState.Queued),setOf(job.state))
                else->Unit
            }
        }catch(cancel:CancellationException){throw cancel}catch(error:Exception){if(Thread.currentThread().isInterrupted)throw error;repository.change(job.copy(state=DownloadState.Failed,errorCode="STORAGE_UNAVAILABLE"),setOf(job.state))}
        // HOST-06: one scan at start; the transfer loop then keeps this total current instead of rescanning.
        synchronized(guard){storedBytesTotal=jobs.sumOf(::fileBytes)}
    }
    private fun fileBytes(job:DownloadJob)=listOf(file(job,false),file(job,true),DesktopLoudnessReceipt.path(file(job,false))).sumOf{it.length()}
    private fun adjustStoredBytes(delta:Long){synchronized(guard){storedBytesTotal=(storedBytesTotal+delta).coerceAtLeast(0L)}}
    private fun cleanRemovals(){
        for(job in repository.list().filter{it.state==DownloadState.Removing})synchronized(guard){if(exportLeases.containsKey(job.scope to job.trackId))return@synchronized
        val before=fileBytes(job)
        try{
            Files.deleteIfExists(file(job,true).toPath());Files.deleteIfExists(file(job,false).toPath());Files.deleteIfExists(DesktopLoudnessReceipt.path(file(job,false)).toPath());repository.forget(job.scope,job.trackId)
        }catch(error:IOException){ /* Windows may keep an active decoder file locked; retain Removing and retry. */ }
        // HOST-06: only what actually left the disk leaves the running total (a locked file stays counted).
        storedBytesTotal=(storedBytesTotal+fileBytes(job)-before).coerceAtLeast(0L)
        }
    }
    private suspend fun transfer(original:DownloadJob){
        if(!repository.change(original.copy(state=DownloadState.Resolving,errorCode=null),setOf(DownloadState.Queued)))return
        try{locations.reroute(original.scope,original.trackId)}catch(_:Exception){}
        val partial=file(original,true)
        try {
            require(original.scope==Scopes.GUEST)
            val id=original.trackId.removePrefix("youtube:").removePrefix("yt:")
            require(id.matches(Regex("[A-Za-z0-9_-]{11}")))
            val final=file(original,false)
            val current=checkNotNull(repository.get(original.scope,original.trackId))
            if(current.sha256!=null&&valid(final,current)){
                repository.change(current.copy(state=DownloadState.Complete,errorCode=null),setOf(DownloadState.Resolving));return
            }
            if(final.exists()){val stale=final.length();Files.delete(final.toPath());adjustStoredBytes(-stale)}
            val source=if(openPlaybackSource!=null&&original.trackId in playbackRoute)openPlaybackSource.invoke(id)else openSource(id)
            val sourceLoudness=validLoudnessDb(source.loudnessDb)
            val sourceDurationMs=source.durationMs
            source.use { input->runInterruptible(Dispatchers.IO){
                val total=input.length()
                if(total>maximumTrackBytes)throw DownloadFailure("TRACK_TOO_LARGE")
                if(Files.isSymbolicLink(partial.toPath()))throw DownloadFailure("STORAGE_UNAVAILABLE")
                if(!repository.change(original.copy(state=DownloadState.Transferring,bytes=partial.length(),total=total,sha256=null,errorCode=null),setOf(DownloadState.Resolving)))return@runInterruptible
                RandomAccessFile(partial,"rw").use{output->
                    var position=0L;val existing=output.length();if(existing>maximumTrackBytes)throw DownloadFailure("TRACK_TOO_LARGE")
                    val received=ByteArray(32768);val previous=ByteArray(32768);var checkpointAt=0L
                    // Audit O2 (22 November 2026) / HOST-06: one transfer runs at a time, so the other downloads' share
                    // is fixed for its whole life. This file's growth is added to the running total as it is written.
                    val others=synchronized(guard){storedBytesTotal}-partial.length()
                    var lastStateAndSpaceCheckAt = -262_144L
                    while(true){
                        if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
                        val checkExternal = position - lastStateAndSpaceCheckAt >= 262_144L
                        if(checkExternal){
                            if(repository.get(original.scope,original.trackId)?.state!=DownloadState.Transferring)throw CancellationException("Download intent changed")
                            if(partial.parentFile.usableSpace < 32L*1024*1024 + 262_144L)throw DownloadFailure("STORAGE_LIMIT")
                            lastStateAndSpaceCheckAt = position
                        }
                        val count=input.readAt(position,received,0,received.size)
                        if(count<0)break
                        if(count==0||count>received.size)throw DownloadFailure("INCOMPLETE_SOURCE")
                        if(position+count>maximumTrackBytes)throw DownloadFailure("TRACK_TOO_LARGE")
                        val compare=minOf(count.toLong(),(existing-position).coerceAtLeast(0)).toInt()
                        if(compare>0){output.seek(position);output.readFully(previous,0,compare);for(i in 0 until compare)if(previous[i]!=received[i])throw DownloadFailure("REPRESENTATION_CHANGED")}
                        if(compare<count){
                            val added=count-compare
                            if(others+maxOf(existing,position+compare)+added>quotaBytes)throw DownloadFailure("STORAGE_LIMIT")
                            output.seek(position+compare);output.write(received,compare,added)
                            adjustStoredBytes(added.toLong())
                        }
                        position+=count
                        if(position-checkpointAt>=1048576){output.channel.force(true);repository.change(original.copy(state=DownloadState.Transferring,bytes=position,total=total),setOf(DownloadState.Transferring),durable=false);checkpointAt=position}
                    }
                    if(position<existing||(total>=0&&position!=total)||position==0L)throw DownloadFailure("INCOMPLETE_SOURCE")
                    output.setLength(position);output.channel.force(true)
                }
            } }
            currentCoroutineContext().ensureActive()
            if(!repository.change(original.copy(state=DownloadState.Verifying,bytes=partial.length(),total=partial.length()),setOf(DownloadState.Transferring)))return
            runInterruptible(Dispatchers.IO){verify(partial)}
            val bytes=partial.length();val sha=runInterruptible(Dispatchers.IO){digest(partial)}
            val receipt=original.copy(state=DownloadState.Verifying,bytes=bytes,total=bytes,sha256=sha,errorCode=null)
            checkpoint(DownloadCheckpoint.BEFORE_VERIFY_RECEIPT)
            synchronized(guard){
                if(!repository.change(receipt,setOf(DownloadState.Verifying)))return
                checkpoint(DownloadCheckpoint.AFTER_VERIFY_RECEIPT)
                val receiptBefore=DesktopLoudnessReceipt.path(final).length()
                DesktopLoudnessReceipt.write(final,sha,sourceLoudness)
                Files.move(partial.toPath(),final.toPath(),ATOMIC_MOVE)
                checkpoint(DownloadCheckpoint.AFTER_RENAME)
                check(repository.change(receipt.copy(state=DownloadState.Complete),setOf(DownloadState.Verifying)))
                checkpoint(DownloadCheckpoint.AFTER_COMPLETE)
                // HOST-06: the rename keeps the bytes; the loudness receipt is the only new file.
                storedBytesTotal=(storedBytesTotal+DesktopLoudnessReceipt.path(final).length()-receiptBefore).coerceAtLeast(0L)
            }
            recordMissingLength(original,sourceDurationMs)
            notifyCompleted(original)
        }catch(cancel:CancellationException){
            // A song stopped by the app closing waits its turn again next time; only the listener pauses one.
            val stopped=if(closing)DownloadState.Queued else DownloadState.Paused
            repository.get(original.scope,original.trackId)?.let{job->repository.change(job.copy(state=stopped),setOf(DownloadState.Resolving,DownloadState.Transferring))}
            throw cancel
        }catch(error:Exception){
            // Closing cuts the connection under the transfer, which then looks like a failed one.
            if(closing){repository.get(original.scope,original.trackId)?.let{job->repository.change(job.copy(state=DownloadState.Queued),setOf(DownloadState.Resolving,DownloadState.Transferring))};return}
            val code=(error as? DownloadFailure)?.code?:if(error is IOException)"TRANSFER_FAILED"else"DECODE_OR_STORAGE_FAILED"
            // Types and code locations only, never a message (it may hold a URL), as RIFF_AUDIO_FAILURE does.
            if(error !is DownloadFailure)System.err.println("RIFF_DOWNLOAD_FAILURE code=$code status=${Regex("""^Media range HTTP (\d{3})$""").find(error.message.orEmpty())?.groupValues?.get(1)?:"-"} chain=${generateSequence(error as Throwable){it.cause}.take(6).joinToString(" > "){it.javaClass.simpleName}} at="+
                error.stackTrace.take(14).joinToString(" < "){"${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"})
            if(code=="REPRESENTATION_CHANGED")try{val freed=partial.length();if(Files.deleteIfExists(partial.toPath()))adjustStoredBytes(-freed)}catch(_:IOException){}
            if(openPlaybackSource!=null&&error is IOException&&error.message=="Media range HTTP 403"&&playbackRoute.add(original.trackId)){
                try{val freed=partial.length();if(Files.deleteIfExists(partial.toPath()))adjustStoredBytes(-freed)}catch(_:IOException){}
                repository.get(original.scope,original.trackId)?.let{job->repository.change(job.copy(state=DownloadState.Queued,bytes=0,errorCode=null),setOf(DownloadState.Resolving,DownloadState.Transferring,DownloadState.Verifying))}
                wake.trySend(Unit);return
            }
            repository.get(original.scope,original.trackId)?.let{job->repository.change(job.copy(state=DownloadState.Failed,errorCode=code),setOf(DownloadState.Resolving,DownloadState.Transferring,DownloadState.Verifying))}
        }
    }
    override fun close(){
        closing=true
        scope.cancel();runBlocking{withTimeout(10000){worker.join();scope.coroutineContext[Job]?.children?.toList()?.joinAll()}};wake.close();ownership.release();ownershipChannel.close()
    }
    companion object {
        private fun digest(file:File):String {
            val hash=MessageDigest.getInstance("SHA-256")
            file.inputStream().use{input->val buffer=ByteArray(65536);while(true){if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException();val count=input.read(buffer);if(count<0)break;hash.update(buffer,0,count)}}
            return hash.digest().joinToString(""){"%02x".format(it)}
        }
    }
}
internal fun verifyDownloadedAudio(file:File){
    FfmpegPcmDecoder(file.path).use{decoder->
        val pcm=FloatArray(8192);var frames=0L
        while(true){
            if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
            val count=decoder.read(pcm,4096);if(count==0)break
            for(i in 0 until count*2)if(!pcm[i].isFinite())throw DownloadFailure("CORRUPT_AUDIO")
            frames+=count;if(frames>48000L*60*60*4)throw DownloadFailure("DURATION_LIMIT")
        }
        if(frames==0L)throw DownloadFailure("EMPTY_AUDIO")
    }
}

internal class DownloadExportLease(val file:File,private val release:()->Unit):AutoCloseable {
    private val closed=java.util.concurrent.atomic.AtomicBoolean()
    override fun close(){if(closed.compareAndSet(false,true))release()}
}
/** Clocks and drives round times; a file written this soon after its check is still the checked one. */
private const val UNTOUCHED_SLACK_MS=3_000L
