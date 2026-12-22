package com.musicglass.desktop

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CompletableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow

/** The range source's block size; a loaded layer steps in these units. */
private const val RANGE_BLOCK_BYTES=262144L
/**
 * The largest stream Riff plays (owner, 27 November 2026): 2 GiB, so a ten-hour mix or a long podcast plays like any
 * song instead of failing at the old 128 MiB limit (about two hours of audio). Whole-file analysis snapshots keep their
 * own 128 MiB limit and are simply skipped above it.
 */
internal const val MAX_STREAM_BYTES=2L*1024*1024*1024
/** Blocks in the largest stream: [MAX_STREAM_BYTES] / 256 KiB. */
internal const val MAX_STREAM_BLOCKS=MAX_STREAM_BYTES/262144
/**
 * Startup speed plan Phase 4 (owner, 25 November 2026: Option A): the first block's bytes the source waits for before it
 * opens. FFmpeg needs only the container's opening bytes to start; it waits on the rest of the block as it reads.
 */
internal const val FIRST_BLOCK_READY_BYTES=32768
/** AUDIO-01: how long a read waits on the lease begun at open; the provider's own lookup has a 90 s deadline. */
private const val EAGER_LEASE_WAIT_MS=120_000L

/**
 * Startup speed plan Phase 1 (25 November 2026): one media client per process, so a song after the first reuses the
 * pooled connection instead of a new DNS, TCP and TLS handshake. It has no cookie handler: each request carries only
 * its own lease's headers, and signed media addresses carry no cookies, so no account state is shared through it.
 */
internal object DesktopMediaHttp {
    val client: HttpClient by lazy {
        HttpClient.newBuilder().version(HttpClient.Version.HTTP_2).connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()
    }
}

internal abstract class CachedByteSource(val durationMs: Long) : AutoCloseable {
    var loudnessDb:Double?=null;internal set
    /** Startup speed plan Phase 0: how this source opened; labels and numbers only. */
    var startupTiming:StartupTiming?=null;internal set
    abstract fun readAt(position: Long, target: ByteArray, offset: Int, count: Int): Int
    abstract fun length(): Long
    /** Copy only already-acquired complete bytes. This API must never fetch a missing range. */
    open fun cachedEncodedSnapshot(destination:File):Boolean=false
    open fun cachedTailSnapshot():CachedTailByteSource?=null
    open fun cachedHeadSnapshot():CachedTailByteSource?=null
    /** Bytes known present from the last read onward, for the seek bar's loaded layer; null when it cannot be known. */
    open fun loadedThroughByte():Long?=null
    /** The whole representation's length in bytes when it is known. */
    open fun byteLength():Long?=null
}

/**
 * Only validated complete ranges are exposed to AVIO. No missing range is read as sparse zeroes.
 *
 * With [loadWholeSong] (owner, 19 November 2026: the desktop loads the whole song, as the phone does), a background
 * thread fetches the missing blocks after the one being played, then any before it, until the song is all on disk. It
 * gives way to playback: while AVIO waits on a block (a seek, or the next block) and for [FILL_QUIET_MS] after, it
 * starts no request of its own. [aheadLimitMs] caps how far ahead it goes (Data saver: the phone's 60 seconds); null
 * means the whole song.
 */
internal class HttpRangeByteSource(
    /** Null for a song opened from disk (startup plan Phase 3): [address] uses [eagerLease] or asks [refreshLease] when it first needs the network. */
    @Volatile private var url: URI?, @Volatile private var headers: Map<String, String>, directory: File,
    durationMs: Long = 0,
    private val requestBudget: Duration = Duration.ofSeconds(25),
    private val client: HttpClient = DesktopMediaHttp.client,
    private val representationKey:String?=null,
    private val refreshLease:(()->MediaLease)?=null,
    private val cacheBudgetBytes:()->Long={256L*1024*1024},
    /** Owner, 19 November 2026: the free-space rule replaces the size budget when set (the phone's 2 GB). */
    private val cacheKeepFreeBytes:Long?=null,
    private val loadWholeSong:Boolean=false,
    private val aheadLimitMs:()->Long?={null},
    private val entryTag:CacheEntryTag?=null,
    private val playCounts:()->Map<Pair<String,String>,Int> = { emptyMap() },
    /**
     * AUDIO-01: a part-cached song starts its one lease lookup as it opens, so a missing block past block 0 does not
     * also wait for that lookup. It is in-memory only and is cancelled with the source; a failed or cancelled lookup
     * falls back to [refreshLease] as before. Null for a whole-cached song (offline playback keeps no network work).
     */
    private val eagerLease: CompletableFuture<MediaLease>?=null,
    /** Cancels the coroutine behind [eagerLease] too; the future alone cannot interrupt it. */
    private val cancelEagerLease:(()->Unit)?=null,
    /** The fill's wait after a failed request, longer with each one in a row; five times this once it has given up trying quickly. */
    private val fillBackoffMs:Long=FILL_BACKOFF_MS,
) : CachedByteSource(durationMs) {
    private val file: File
    private val channel: FileChannel
    private val complete=java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    var persistenceWarning:String?=null;private set
    private val persistent=representationKey?.let{try{PersistentAudioBlocks(File(directory,"verified-blocks"),it,budget=cacheBudgetBytes(),budgetProvider=cacheBudgetBytes,keepFreeBytes=cacheKeepFreeBytes,entryTag=entryTag,playCounts=playCounts)}catch(error:IOException){persistenceWarning="Persistent audio cache unavailable: ${error.javaClass.simpleName}";null}}
    @Volatile private var size = -1L
    /** Playback reads waiting on the network, and when the last one finished: the fill waits for both to clear. */
    @Volatile private var foregroundFetches = 0
    @Volatile private var lastForegroundNanos = 0L
    @Volatile private var fillRequest: java.util.concurrent.CompletableFuture<*>? = null
    private var filler: Thread? = null
    /** Audit W6 (22 November 2026): counts address renewals, so a fill stopped by an expired address can resume. */
    @Volatile private var renewals = 0
    /** Bytes the background fill fetched, for tests and diagnostics. */
    @Volatile var backgroundBytes = 0L; private set
    /** True once every block is on disk (whatever fetched it). */
    val fullyLoaded: Boolean get() = size > 0 && (0..((size - 1) / RANGE_BLOCK_BYTES)).all { it in complete }
    /** Where AVIO last read: the loaded layer's run of complete blocks starts here. */
    @Volatile private var lastRead = 0L
    @Volatile private var validator: String? = null
    @Volatile private var closed = false
    private var released = false
    /** Counted from two threads (block 0's receiver and the source's own fetches), so it is atomic. */
    private val networkCount = java.util.concurrent.atomic.AtomicLong()
    val networkBytes: Long get() = networkCount.get()
    var cacheHits = 0L; private set
    /**
     * Startup plan Phase 4: block 0 while it is still arriving. Its bytes land in the scratch file in order and [ready]
     * counts them; reads below [ready] are served at once and reads past it wait. The whole block is persisted only once
     * every byte has arrived. Null when block 0 came whole (from disk or the simple path) or once it is complete.
     */
    private class FirstBlock(val expected:Int,val body:java.io.InputStream) {
        @Volatile var ready=0
        @Volatile var progressNanos=System.nanoTime()
        @Volatile var failure:Throwable?=null
        fun cancel(){runCatching{body.close()}}
    }
    @Volatile private var firstBlock:FirstBlock?=null
    /**
     * Block 0's receiver never takes this source's lock: a read holds that lock while it fetches another block (a seek
     * during startup), and a receiver waiting on it stopped reading block 0, which held up the server's answer to the
     * read itself until the request budget ran out (25 November 2026, found under a loaded lane). It uses its own lock;
     * waiters check in short steps, so a wake between their check and their wait costs at most one step.
     */
    private val firstGuard=Object()
    private fun wake()=synchronized(firstGuard){(firstGuard as java.lang.Object).notifyAll()}
    private fun pause(ms:Long)=synchronized(firstGuard){(firstGuard as java.lang.Object).wait(ms.coerceIn(1,20))}
    init {
        url?.let { require(it.scheme in setOf("http", "https") && it.host != null && it.userInfo == null) }
            ?: require(refreshLease != null && representationKey != null) { "A source opened from disk needs a lease and a representation" }
        check(directory.mkdirs() || directory.isDirectory)
        file = File.createTempFile("riff-range-", ".media", AudioScratch.directory(directory))
        channel = FileChannel.open(file.toPath(), READ, WRITE)
        try { if (!streamFirstBlock()) fetch(0) } catch (t: Exception) { close(); throw t }
        if (loadWholeSong) filler = Thread(::fillLoop, "RiffWholeSong").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }
    /** Disk-only hydration; unlike fetch, this method cannot resolve or request a provider range. */
    private fun acquiredBlock(block:Long):Boolean {
        if(block in complete)return true
        val cached=persistent?.read(block)?:return false
        if(size>=0)check(size==cached.total){"Cached representation size changed"}
        size=cached.total
        var at=block*262144L
        val bytes=ByteBuffer.wrap(cached.bytes)
        // A cancelled analysis hydrator must not close playback's interruptible FileChannel.
        FileChannel.open(file.toPath(),WRITE).use{output->while(bytes.hasRemaining())at+=output.write(bytes,at)}
        complete+=block;cacheHits++
        return true
    }
    private val leaseGuard = Any()
    /**
     * The media address. A song opened from disk has none until its first network read: the lease is asked for then,
     * once, and must name the same representation as the blocks on disk. AUDIO-01: a lease already started when the
     * source opened is used first; a failed or cancelled one falls back to asking again.
     */
    private fun address(): URI {
        url?.let { return it }
        val eager = eagerLease
        if (eager != null) {
            val fresh = try {
                eager.get(EAGER_LEASE_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            } catch (_: java.util.concurrent.TimeoutException) {
                eager.cancel(true)
                null
            } catch (_: CancellationException) {
                check(!closed) { "Media source closed" }
                null
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw java.io.InterruptedIOException("Media lease wait cancelled")
            } catch (_: Exception) {
                null
            }
            if (fresh != null && !expired(fresh)) synchronized(leaseGuard) {
                url?.let { return it }
                check(!closed) { "Media source closed" }
                return install(fresh)
            }
        }
        synchronized(leaseGuard) {
            url?.let { return it }
            check(!closed) { "Media source closed" }
            return install(checkNotNull(refreshLease).invoke())
        }
    }
    /** An eager lease resolved at open could be old by a long pause; inside a minute of expiry it is asked for again. */
    private fun expired(lease: MediaLease): Boolean {
        val expire = runCatching {
            lease.url.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("expire=") }?.substringAfter('=')?.toLongOrNull()
        }.getOrNull() ?: return false
        return expire * 1000L - System.currentTimeMillis() <= 60_000L
    }
    /** The one place a lease becomes this source's address, whichever path resolved it. */
    private fun install(fresh: MediaLease): URI {
        if (fresh.representation != representationKey) throw IOException("Media representation changed; reopen at content time")
        require(fresh.url.scheme == "https" || (fresh.url.host in setOf("127.0.0.1", "localhost") && fresh.url.scheme == "http"))
        headers = fresh.headers; url = fresh.url
        return fresh.url
    }
    private fun rangeRequest(start:Long,end:Long):HttpRequest.Builder {
        val request = HttpRequest.newBuilder(address()).timeout(Duration.ofSeconds(20)).header("Range", "bytes=$start-$end").header("Accept-Encoding", "identity")
        validator?.let { request.header("If-Range", it) }
        headers.filterKeys { it.lowercase() !in setOf("range", "accept-encoding", "if-range", "host", "content-length") }.forEach { (k,v) -> request.header(k,v) }
        return request
    }
    /**
     * Startup plan Phase 4: asks for block 0 as a stream and returns once its headers check out and its first
     * [FIRST_BLOCK_READY_BYTES] are on disk, leaving a thread to receive the rest. False when the answer is not a
     * plain 206 (an expired address, a whole-file 200, an error): the simple path then asks again and handles it.
     */
    private fun streamFirstBlock():Boolean {
        if(acquiredBlock(0))return true
        val exchange=client.sendAsync(rangeRequest(0,262143).GET().build(),HttpResponse.BodyHandlers.ofInputStream())
        val response=try{exchange.get(requestBudget.toMillis(),java.util.concurrent.TimeUnit.MILLISECONDS)}
            catch(error:Exception){exchange.cancel(true);throw IOException("Media request did not complete within its bounded budget",error)}
        val body=response.body()
        if(response.statusCode()!=206){body.close();return false}
        val expected=try{
            check(response.headers().firstValue("Content-Encoding").orElse("identity")=="identity"){"Encoded byte ranges are unsupported"}
            val tag=response.headers().firstValue("ETag").orElse(null)
            if(tag!=null&&!tag.startsWith("W/"))validator=tag
            val range=Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(response.headers().firstValue("Content-Range").orElse(""))
                ?: throw IOException("Invalid media Content-Range")
            val actualStart=range.groupValues[1].toLong();val actualEnd=range.groupValues[2].toLong();val total=range.groupValues[3].toLong()
            require(actualStart==0L&&actualEnd==minOf(262143L,total-1)&&total in 1..MAX_STREAM_BYTES){"Media exceeds the stream limit"}
            size=total
            (actualEnd+1).toInt()
        }catch(error:Exception){body.close();throw error}
        val first=FirstBlock(expected,body)
        firstBlock=first
        Thread({receiveFirstBlock(first)},"RiffFirstBlock").apply{isDaemon=true;start()}
        val wanted=minOf(expected,FIRST_BLOCK_READY_BYTES)
        val deadline=System.nanoTime()+requestBudget.toNanos()
        while(first.ready<wanted&&first.failure==null&&!closed){
            val left=(deadline-System.nanoTime())/1_000_000
            if(left<=0)break
            pause(left)
        }
        if(first.ready>=wanted)return true
        first.cancel()
        throw first.failure?.let{it as? IOException?:IOException("Media request failed",it)}?:IOException("Media request did not complete within its bounded budget")
    }
    /**
     * The rest of block 0, on its own thread; the scratch file gets each piece as it lands. The last piece and the
     * block's commit (persisted, marked complete) happen in one step, before [FirstBlock.ready] shows the last byte, so a
     * reader that saw every byte also finds the block complete. [PersistentAudioBlocks] has its own lock.
     */
    private fun receiveFirstBlock(first:FirstBlock){
        val bytes=ByteArray(first.expected)
        try{
            first.body.use{input->
                var received=0
                while(received<first.expected){
                    val n=input.read(bytes,received,minOf(16384,first.expected-received))
                    // A range that ends early is a broken stream, not the song's end; nothing partial is persisted.
                    if(n<0)throw java.io.EOFException("Stream ended ${first.expected-received} bytes early at 0")
                    val piece=ByteBuffer.wrap(bytes,received,n);var at=received.toLong()
                    while(piece.hasRemaining())at+=channel.write(piece,at)
                    received+=n
                    val last=received==first.expected
                    if(last&&input.read()>=0)throw IOException("Media response exceeds its bounded byte limit")
                    synchronized(firstGuard){
                        if(closed||firstBlock!==first)return
                        networkCount.addAndGet(n.toLong())
                        if(last){
                            // A close racing this write may have closed the store; the block is then simply not kept.
                            try{persistent?.write(0,size,bytes)}catch(error:Exception){persistenceWarning="Persistent audio cache write failed: ${error.javaClass.simpleName}"}
                            complete+=0L;firstBlock=null
                        }
                        first.ready=received;first.progressNanos=System.nanoTime()
                        (firstGuard as java.lang.Object).notifyAll()
                    }
                }
            }
        }catch(error:Throwable){
            first.failure=error;wake()
        }
    }
    /**
     * Waits until block 0's stream holds the byte at [position] and returns how many bytes it holds, or
     * -1 when the stream failed or stalled past the request budget; it is then dropped and the simple path asks again.
     */
    private fun awaitFirstBlock(first:FirstBlock,position:Long):Long {
        while(first.ready<=position&&first.failure==null&&firstBlock===first&&!closed){
            if(System.nanoTime()-first.progressNanos>requestBudget.toNanos())break
            pause(20)
        }
        if(first.ready>position)return first.ready.toLong()
        if(firstBlock===first){firstBlock=null;first.cancel()}
        return -1
    }
    /** One block's request, made with the current address; [background] lets [close] cancel it. */
    private fun request(block: Long, background: Boolean = false): HttpResponse<ByteArray> {
        val start = block * 262144L
        val known = size
        val end = if (known >= 0) minOf(start + 262143, known - 1) else start + 262143
        val request = rangeRequest(start, end)
        val handler=HttpResponse.BodyHandler<ByteArray> { info ->
            val limit=if(info.statusCode()==200 && start==0L)8388608L else 262144L
            BoundedMediaBody(limit)
        }
        val exchange=client.sendAsync(request.GET().build(),handler)
        if(background)fillRequest=exchange
        return try {exchange.get(requestBudget.toMillis(),java.util.concurrent.TimeUnit.MILLISECONDS)}
            catch(error:Exception){exchange.cancel(true);throw IOException("Media request did not complete within its bounded budget",error)}
            finally{if(background)fillRequest=null}
    }
    private fun fetch(block: Long,renewed:Boolean=false) {
        if(acquiredBlock(block))return
        val seen=renewals
        val response=request(block)
        if(response.statusCode() in setOf(401,403)&&!renewed&&refreshLease!=null){
            renewAddress(seen);fetch(block,true);return
        }
        store(block,response)
    }
    private val renewGuard=Any()
    /**
     * Replaces an address the server refused. Playback and the fill may both find it expired: the first asks, the other
     * waits for that answer ([seen] is the count of renewals when its refused request began). Never takes this source's
     * lock, so playback goes on reading what is on disk while the fill asks.
     */
    private fun renewAddress(seen:Int):Unit=synchronized(renewGuard){
        if(renewals!=seen)return
        val fresh=checkNotNull(refreshLease).invoke()
        if(representationKey!=null&&fresh.representation!=representationKey)throw IOException("Media representation changed; reopen at content time")
        if(representationKey==null&&validator==null)throw IOException("Media representation changed or cannot be proven; reopen at content time")
        require(fresh.url.scheme=="https"||(fresh.url.host in setOf("127.0.0.1","localhost")&&fresh.url.scheme=="http"))
        headers=fresh.headers;url=fresh.url;renewals++
    }
    /** Validates one block's answer and writes it; the caller holds this source's lock. */
    private fun store(block: Long, response: HttpResponse<ByteArray>) {
        val start = block * 262144L
        val end = if (size >= 0) minOf(start + 262143, size - 1) else start + 262143
        response.body().inputStream().use { body ->
            check(response.headers().firstValue("Content-Encoding").orElse("identity") == "identity") { "Encoded byte ranges are unsupported" }
            val tag = response.headers().firstValue("ETag").orElse(null)
            if (validator != null && validator != tag) throw IOException("Media representation changed")
            if (tag != null && !tag.startsWith("W/")) validator = tag
            val bytes: ByteArray
            if (response.statusCode() == 206) {
                val range = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(response.headers().firstValue("Content-Range").orElse(""))
                    ?: throw IOException("Invalid media Content-Range")
                val actualStart = range.groupValues[1].toLong(); val actualEnd=range.groupValues[2].toLong();val total=range.groupValues[3].toLong()
                require(actualStart == start && actualEnd == minOf(end,total-1) && total in 1..MAX_STREAM_BYTES && actualEnd < total)
                if (size >= 0 && size != total) throw IOException("Media representation changed size"); size=total
                bytes=body.readNBytes((actualEnd-start+2).toInt())
                // A range that ends early is a broken stream, not the song's end: recovery may retry it.
                if(bytes.size.toLong()!=actualEnd-start+1)throw java.io.EOFException("Stream ended ${actualEnd-start+1-bytes.size} bytes early at $start")
            } else if (response.statusCode() == 200 && start == 0L) {
                bytes=body.readNBytes(8388609);check(bytes.size <= 8388608) { "Media exceeds cache limit" };size=bytes.size.toLong()
            } else throw IOException("Media range HTTP ${response.statusCode()}")
            var at = start; val buffer=ByteBuffer.wrap(bytes)
            while(buffer.hasRemaining()) at += channel.write(buffer,at)
            try{
                if(response.statusCode()==206)persistent?.write(block,size,bytes)
                else if(persistent!=null)for(start in bytes.indices step 262144)persistent.write(start/262144L,size,bytes.copyOfRange(start,minOf(start+262144,bytes.size)))
            }catch(error:IOException){persistenceWarning="Persistent audio cache write failed: ${error.javaClass.simpleName}"}
            networkCount.addAndGet(bytes.size.toLong())
            if(response.statusCode()==200) for(b in 0..((size-1)/262144))complete+=b else complete+=block
        }
    }
    /*
     * Audit W4 (22 November 2026): the analysis copy held this source's lock, which playback's reads need, while it
     * copied the whole song and flushed it to disk. Complete blocks never change, so the copy now runs outside the lock;
     * [copies] keeps the scratch file until the last copy ends.
     */
    private var copies=0
    private fun <T> copying(action:()->T):T=try{action()}finally{synchronized(this){copies--;if(copies==0&&released)file.delete()}}
    override fun cachedEncodedSnapshot(destination:File):Boolean {
        val length=synchronized(this){
            if(closed||size<=0||size>134217728L||(0..((size-1)/262144)).any{it !in complete})return false
            copies++;size
        }
        return copying{copyAcquiredAudio(file,length,destination);true}
    }
    override fun cachedTailSnapshot()=acquiredWindow(false)
    override fun cachedHeadSnapshot()=acquiredWindow(true)
    private fun acquiredWindow(head:Boolean):CachedTailByteSource? {
        val (size,tailStart,prefix)=synchronized(this){acquiredWindowBounds(head)?.also{copies++}}?:return null
        fun copy(position:Long,count:Int):ByteArray {
            val data=ByteArray(count);val buffer=ByteBuffer.wrap(data);var at=position
            // Interrupting analysis must not close the playback channel.
            FileChannel.open(file.toPath(),READ).use{input->while(buffer.hasRemaining()){
                if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException("Cached tail snapshot cancelled")
                val n=input.read(buffer,at);if(n<=0)throw IOException("Validated acquired tail is unavailable");at+=n
            }}
            return data
        }
        return copying{
            if(head)CachedTailByteSource.fromAcquiredHead(size,durationMs,copy(0,prefix.toInt()),tailStart,copy(tailStart,(size-tailStart).toInt()))
            else CachedTailByteSource.fromAcquired(size,durationMs,copy(0,prefix.toInt()),tailStart,copy(tailStart,(size-tailStart).toInt()))
        }
    }
    /** Under the lock: the size, tail start and prefix of a window that is all on disk, or null. */
    private fun acquiredWindowBounds(head:Boolean):Triple<Long,Long,Long>? {
        if(closed||size<=0||durationMs<=0||!acquiredBlock(0))return null
        val last=(size-1)/262144
        if(!acquiredBlock(last))return null
        var first=last
        while(first>0&&(last-first+2)*262144<=CachedTailByteSource.MAX_TAIL_BYTES&&acquiredBlock(first-1))first--
        val tailStart=first*262144
        val prefix=if(head)CachedTailByteSource.headBytes(size,durationMs)else minOf(size,262144L)
        if(prefix>CachedTailByteSource.MAX_TAIL_BYTES||(0..((prefix-1)/262144)).any{!acquiredBlock(it)})return null
        if(CachedTailByteSource.safeWindow(size,durationMs,tailStart)<10000)return null
        return Triple(size,tailStart,prefix)
    }
    @Synchronized override fun length() = size
    /** Unsynchronized read across a ConcurrentHashMap-backed set, so a fetch in flight cannot stall the seek bar. */
    override fun loadedThroughByte():Long? {
        val total=size
        if(total<0)return null
        firstBlock?.let{first->if(lastRead<RANGE_BLOCK_BYTES)return minOf(first.ready.toLong(),total)}
        var block=lastRead/RANGE_BLOCK_BYTES
        while(block*RANGE_BLOCK_BYTES<total&&block in complete)block++
        return minOf(block*RANGE_BLOCK_BYTES,total)
    }
    override fun byteLength():Long?=size.takeIf{it>=0}
    @Synchronized override fun readAt(position: Long, target: ByteArray, offset: Int, count: Int): Int {
        check(!closed);require(position>=0 && offset>=0 && count>=0 && offset+count<=target.size)
        if(Thread.currentThread().isInterrupted)throw InterruptedException("Media read cancelled")
        if(count==0)return 0
        if(position>=size)return -1
        lastRead=position
        val block=position/262144
        val first=firstBlock
        if(block==0L&&first!=null&&0L !in complete){
            foregroundFetches++
            val ready=try{awaitFirstBlock(first,position)}finally{foregroundFetches--;lastForegroundNanos=System.nanoTime()}
            if(ready>position){
                val amount=minOf(count.toLong(),ready-position).toInt()
                val buffer=ByteBuffer.wrap(target,offset,amount);var at=position
                while(buffer.hasRemaining()){val n=channel.read(buffer,at);if(n<=0)throw IOException("Validated cache range is unavailable");at+=n}
                return amount
            }
            check(!closed){"Media source closed"}
        }
        if(block !in complete){
            foregroundFetches++
            try{fetch(block)}finally{foregroundFetches--;lastForegroundNanos=System.nanoTime()}
        } else cacheHits++
        val amount=minOf(count.toLong(),size-position,262144-(position%262144)).toInt()
        val buffer=ByteBuffer.wrap(target,offset,amount)
        var at=position
        while(buffer.hasRemaining()){val n=channel.read(buffer,at);if(n<=0)throw IOException("Validated cache range is unavailable");at+=n}
        return amount
    }
    override fun close(){
        // The fill's request is cancelled first so it never holds the lock waiting on the network; the thread itself is
        // never interrupted, because an interrupt during a write would close the playback channel.
        closed=true
        cancelEagerLease?.invoke()
        eagerLease?.cancel(true)
        fillRequest?.cancel(true)
        firstBlock?.cancel()
        wake()
        synchronized(this){if(released)return;released=true;try{channel.close()}finally{if(copies==0)file.delete();persistent?.close()}}
    }

    /** The next block the fill should fetch: after the play position first, then before it; null when none is due. */
    private fun nextFillBlock(): Long? {
        val total = size
        if (total <= 0) return null
        val last = (total - 1) / RANGE_BLOCK_BYTES
        val here = lastRead / RANGE_BLOCK_BYTES
        val limit = aheadLimitMs()?.let { ms ->
            if (durationMs <= 0) here else minOf(last, (lastRead + total * ms / durationMs) / RANGE_BLOCK_BYTES)
        }
        for (block in here..(limit ?: last)) if (block !in complete) return block
        if (limit != null) return null
        for (block in 0 until here) if (block !in complete) return block
        return null
    }

    private fun fillLoop() {
        var failures = 0
        var longWaits = 0
        var justRenewed = false
        while (!closed) {
            try {
                // Playback first: no request while a read waits on the network, nor just after one.
                // Startup plan Phase 4: nor while block 0 is still arriving; it has the connection to itself.
                if (foregroundFetches > 0 || firstBlock != null || System.nanoTime() - lastForegroundNanos < FILL_QUIET_MS * 1_000_000) {
                    Thread.sleep(FILL_IDLE_MS); continue
                }
                // M10: pieces already saved are taken one after another; each used to wait a second for the next.
                var taken = 0
                val block = synchronized(this) {
                    var next = if (closed) null else nextFillBlock()
                    while (next != null && taken < FILL_SAVED_AT_ONCE && acquiredBlock(next)) { taken++; next = nextFillBlock() }
                    next
                }
                if (block != null && taken == FILL_SAVED_AT_ONCE) { Thread.sleep(1); continue }
                if (block == null) {
                    if (fullyLoaded || closed) return
                    Thread.sleep(FILL_WAIT_MS); continue
                }
                val seen = renewals
                val response = request(block, background = true)
                // An expired address: the fill asks for the new one itself, while there is still music on disk. It used
                // to leave that to playback, which then had to wait for the answer (audit W6: and before that it stopped).
                if (response.statusCode() in setOf(401, 403)) {
                    if (refreshLease == null) { if (!awaitRenewal()) return; continue }
                    // The new address is refused as well: wait like after a long drop, instead of asking over and over.
                    if (justRenewed) { justRenewed = false; failures = FILL_MAX_FAILURES; throw IOException("Address refused again") }
                    try { renewAddress(seen) } catch (error: Exception) { failures = FILL_MAX_FAILURES; throw error }
                    justRenewed = true; continue
                }
                synchronized(this) {
                    if (!closed && block !in complete) {
                        val before = networkBytes
                        store(block, response)
                        backgroundBytes += networkBytes - before
                    }
                }
                failures = 0
                longWaits = 0
                justRenewed = false
            } catch (_: InterruptedException) {
                return
            } catch (error: Exception) {
                if (closed) return
                failures++
                // A dropped connection comes back: look again now and then, instead of leaving the rest of the song to playback.
                if (failures >= FILL_MAX_FAILURES) {
                    if (!awaitRenewal((fillBackoffMs * 5 shl longWaits.coerceAtMost(3)).coerceAtMost(FILL_RETRY_MAX_MS))) return
                    longWaits++; failures = FILL_MAX_FAILURES - 1; continue
                }
                try { Thread.sleep(fillBackoffMs * failures) } catch (_: InterruptedException) { return }
            }
        }
    }

    /** Waits until playback renews the address or [atMostMs] have passed (true), or the source closes (false). */
    private fun awaitRenewal(atMostMs: Long = Long.MAX_VALUE): Boolean {
        val seen = renewals
        val started = System.nanoTime()
        while (!closed && renewals == seen && (System.nanoTime() - started) / 1_000_000 < atMostMs) Thread.sleep(FILL_WAIT_MS)
        return !closed
    }

    companion object {
        /** The fill waits this long after playback's last network read before its own next request. */
        const val FILL_QUIET_MS = 300L
        const val FILL_IDLE_MS = 50L
        /** With an ahead limit, how often the fill looks again as playback moves on. */
        /** How many saved pieces the fill copies before it lets a read in. */
        private const val FILL_SAVED_AT_ONCE = 4
        const val FILL_WAIT_MS = 1_000L
        const val FILL_BACKOFF_MS = 2_000L
        const val FILL_MAX_FAILURES = 6
        /** After that many failures it tries less and less often, up to this wait. */
        const val FILL_RETRY_MAX_MS = 60_000L
    }
}

/** SABR media chunks are real provider bytes; AVIO waits on missing bytes on the decoder thread only. */
internal class GrowingMediaByteSource(directory: File, durationMs: Long, bytes: Flow<ByteArray>,private val reconnect:(suspend()->Flow<ByteArray>)?=null) : CachedByteSource(durationMs) {
    private val file: File
    private val channel: FileChannel
    private val guard=java.lang.Object()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var available=0L
    @Volatile private var done=false
    @Volatile private var closed=false
    @Volatile private var failure:Throwable?=null
    init {
        check(directory.mkdirs()||directory.isDirectory);file=File.createTempFile("riff-sabr-",".media",AudioScratch.directory(directory))
        channel=FileChannel.open(file.toPath(),READ,WRITE)
        scope.launch {
            var stream=bytes;var attempt=0
            while(isActive){
                val prefix=available;var position=0L
                try{
                    stream.collect{chunk->
                        ensureActive();check(position+chunk.size<=MAX_STREAM_BYTES){"Media exceeds the stream limit"}
                        var compared=0
                        while(position+compared<prefix&&compared<chunk.size){
                            val n=minOf(32768L,prefix-position-compared,(chunk.size-compared).toLong()).toInt()
                            val previous=ByteBuffer.allocate(n);var at=position+compared
                            while(previous.hasRemaining()){val count=channel.read(previous,at);if(count<=0)throw IOException("Cached prefix is missing");at+=count}
                            val data=previous.array();for(index in data.indices)if(data[index]!=chunk[compared+index])throw IOException("Media representation changed during reconnect; reopen at content time")
                            compared+=n
                        }
                        if(compared<chunk.size){val payload=ByteBuffer.wrap(chunk,compared,chunk.size-compared);var at=position+compared;while(payload.hasRemaining())at+=channel.write(payload,at);synchronized(guard){available=at;guard.notifyAll()}}
                        position+=chunk.size
                    }
                    check(position>=prefix){"Refreshed media ended before its validated prefix"}
                    synchronized(guard){done=true;guard.notifyAll()};break
                }catch(cancel:CancellationException){throw cancel}
                catch(error:Exception){
                    if(reconnect==null||attempt>=2||error.message.orEmpty().contains("representation changed")){synchronized(guard){failure=error;guard.notifyAll()};break}
                    delay(500L shl attempt);attempt++
                    try{stream=reconnect.invoke()}catch(cancel:CancellationException){throw cancel}catch(failed:Exception){synchronized(guard){failure=failed;guard.notifyAll()};break}
                }
            }
        }
    }
    /** Audit W4: copied outside [guard] (playback's lock); a finished stream's bytes never change. */
    private var copies=0
    override fun cachedEncodedSnapshot(destination:File):Boolean {
        val length=synchronized(guard){if(!done||closed||failure!=null||available<=0)return false;copies++;available}
        return try{copyAcquiredAudio(file,length,destination);true}finally{synchronized(guard){copies--;if(copies==0&&closed)file.delete()}}
    }
    override fun length():Long=if(done)available else -1
    /** SABR gives no total before the stream ends, so the layer appears only once everything has arrived. */
    override fun loadedThroughByte():Long?=if(done)available else null
    override fun byteLength():Long?=if(done)available else null
    override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int):Int=synchronized(guard){
        require(position>=0 && offset>=0 && count>=0 && offset+count<=target.size)
        if(count==0)return@synchronized 0
        val deadline=System.nanoTime()+30_000_000_000L
        while(position>=available && !done && !closed && failure==null){
            if(System.nanoTime()>=deadline)throw IOException("Provider audio stalled")
            guard.wait(200)
        }
        check(!closed){"Media source closed"};if(position>=available)failure?.let{throw IOException("Provider audio acquisition failed",it)}
        if(position>=available)return@synchronized -1
        val n=minOf(count.toLong(),available-position).toInt();val b=ByteBuffer.wrap(target,offset,n);var at=position
        while(b.hasRemaining()){val read=channel.read(b,at);if(read<=0)throw IOException("Cached media read failed");at+=read};n
    }
    override fun close(){synchronized(guard){closed=true;guard.notifyAll()};scope.cancel();channel.close();synchronized(guard){if(copies==0)file.delete()}}
}
/** Enforces a body cap before the JDK byte-array subscriber allocates unbounded storage. */
internal class BoundedMediaBody(private val maximum:Long):HttpResponse.BodySubscriber<ByteArray> {
    private val delegate=HttpResponse.BodySubscribers.ofByteArray()
    private var subscription:java.util.concurrent.Flow.Subscription?=null
    private var received=0L
    private var failed=false
    override fun getBody():java.util.concurrent.CompletionStage<ByteArray> = delegate.body
    override fun onSubscribe(value:java.util.concurrent.Flow.Subscription){subscription=value;delegate.onSubscribe(value)}
    override fun onNext(items:List<ByteBuffer>){
        if(failed)return
        received+=items.sumOf{it.remaining().toLong()}
        if(received>maximum){failed=true;subscription?.cancel();delegate.onError(IOException("Media response exceeds its bounded byte limit"))}
        else delegate.onNext(items)
    }
    override fun onError(error:Throwable){if(!failed){failed=true;delegate.onError(error)}}
    override fun onComplete(){if(!failed)delegate.onComplete()}
}

internal data class MediaLease(val url:URI,val headers:Map<String,String>,val representation:String?)

/** A forced owned snapshot for analysis; caller owns and removes the new file. No network or sparse holes. */
private fun copyAcquiredAudio(source:File,length:Long,destination:File){
    require(length in 1..134217728L)
    var created=false
    try{
        // An interrupted FileChannel read closes that channel. Never borrow the playback channel
        // for cancellable background analysis: own a separate read handle for this copy.
        FileChannel.open(source.toPath(),READ).use{input->
        FileChannel.open(destination.toPath(),CREATE_NEW,WRITE).use{output->
            created=true
            val bytes=ByteBuffer.allocate(65536);var at=0L
            while(at<length){
                if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException("Analysis snapshot cancelled")
                bytes.clear();bytes.limit(minOf(bytes.capacity().toLong(),length-at).toInt())
                val n=input.read(bytes,at);check(n>0){"Acquired audio snapshot is incomplete"};bytes.flip()
                while(bytes.hasRemaining())output.write(bytes)
                at+=n
            }
            output.force(true)
        }}
    }catch(error:Throwable){if(created)java.nio.file.Files.deleteIfExists(destination.toPath());throw error}
}

/**
 * Audit W9 (22 November 2026): streaming scratch files live in a folder named for the worker process that made them. A
 * worker that was killed never deleted its own; the next start removes every folder whose process is gone, and the
 * loose scratch files older builds left in the cache folder itself.
 */
internal object AudioScratch {
    private const val PREFIX = "scratch-"
    fun directory(cache: File): File = File(cache, PREFIX + ProcessHandle.current().pid()).also { check(it.mkdirs() || it.isDirectory) }
    fun reclaim(cache: File, alive: (Long) -> Boolean = { pid -> ProcessHandle.of(pid).map { it.isAlive }.orElse(false) }) {
        val me = ProcessHandle.current().pid()
        for (entry in cache.listFiles().orEmpty()) {
            if (entry.isFile && (entry.name.startsWith("riff-range-") || entry.name.startsWith("riff-sabr-")) && entry.name.endsWith(".media"))
                entry.delete()
            val pid = entry.name.removePrefix(PREFIX).takeIf { entry.isDirectory && entry.name.startsWith(PREFIX) }?.toLongOrNull() ?: continue
            if (pid != me && !alive(pid)) { entry.listFiles().orEmpty().forEach { it.delete() }; entry.delete() }
        }
    }
}
