package com.musicglass.personal

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.findSabrProtocolException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The bytes one SABR download has produced so far, in order, readable at any offset (4.4). The first [memoryCap] bytes
 * stay in memory; the rest go to [spillFile], so a long song does not sit in RAM. Not thread-safe on its own: the
 * owning [SabrAcquisition] holds its lock around every call.
 */
internal class SabrSpool(private val memoryCap: Int, private val spillFile: () -> File?) {
    private var memory = ByteArray(minOf(memoryCap, 256 * 1024))
    private var inMemory = 0
    private var file: RandomAccessFile? = null
    private var fileOf: File? = null
    private var spilled = 0L
    val size get() = inMemory + spilled

    fun append(data: ByteArray) {
        var from = 0
        val room = memoryCap - inMemory
        if (room > 0) {
            val take = minOf(room, data.size)
            if (inMemory + take > memory.size) memory = memory.copyOf(minOf(memoryCap, maxOf(memory.size * 2, inMemory + take)))
            data.copyInto(memory, inMemory, 0, take); inMemory += take; from = take
        }
        if (from == data.size) return
        val out = file ?: run {
            // Without a folder to spill to, memory just grows when needed: the song still plays.
            val f = spillFile() ?: run {
                val needed = inMemory + data.size - from
                if (needed > memory.size) memory = memory.copyOf(maxOf(memory.size * 2, needed))
                null
            }
            f?.let { fileOf = it; RandomAccessFile(it, "rw").also { raf -> raf.setLength(0); file = raf } }
        }
        if (out == null) { data.copyInto(memory, inMemory, from, data.size); inMemory += data.size - from; return }
        out.seek(spilled); out.write(data, from, data.size - from); spilled += data.size - from
    }

    /** Copies up to [length] bytes from [offset], which must be below [size]. */
    fun read(offset: Long, into: ByteArray, at: Int, length: Int): Int {
        val count = minOf(length.toLong(), size - offset).toInt()
        if (offset < inMemory) {
            val n = minOf(count, (inMemory - offset).toInt())
            memory.copyInto(into, at, offset.toInt(), offset.toInt() + n); return n
        }
        val raf = checkNotNull(file); raf.seek(offset - inMemory); raf.readFully(into, at, count); return count
    }

    fun free() { runCatching { file?.close() }; fileOf?.delete(); file = null; fileOf = null; memory = ByteArray(0); inMemory = 0; spilled = 0 }
}

/**
 * One download of one SABR representation, shared by every reader of the same bootstrap key (4.4). A reopen at an
 * offset that has already arrived is answered at once instead of downloading the song again from its first byte.
 * The download runs at most [readAhead] bytes past the furthest reader, as the old per-reader channel did.
 */
@OptIn(ExperimentalSabrApi::class)
internal class SabrAcquisition(
    private val scope: CoroutineScope,
    private val produce: suspend (emit: suspend (ByteArray) -> Unit) -> Unit,
    memoryCap: Int,
    spillFile: () -> File?,
    private val readAhead: Long = SABR_READ_AHEAD,
    private val graceMs: Long = SABR_GRACE_MS,
    private val onFreed: (SabrAcquisition) -> Unit = {},
) {
    private val lock = ReentrantLock()
    private val arrived = lock.newCondition()
    private val spool = SabrSpool(memoryCap, spillFile)
    private var readers = 0
    private var producer: Job? = null
    private var ended = false
    private var failure: IOException? = null
    private var furthest = 0L
    private var freed = false
    private var grace: Job? = null
    private val progressed = Channel<Unit>(Channel.CONFLATED)

    /** False once freed: the caller makes a new acquisition. */
    fun attach(): Boolean = lock.withLock {
        if (freed) return false
        readers++; grace?.cancel(); grace = null
        if (producer == null) producer = scope.launch { run() }
        true
    }

    fun detach() {
        lock.withLock {
            if (--readers > 0 || freed) return
            // Media3 closes and reopens around seeks: keep what arrived for a moment before letting it go.
            grace = scope.launch { delay(graceMs); lock.withLock { if (readers == 0) free() } }
        }
    }

    /** Lets everything go at once: the entry left the queue (4.2) or the queue was replaced. */
    fun close() { lock.withLock { free() } }

    private fun free() {
        if (freed) return
        freed = true; producer?.cancel(); grace?.cancel(); spool.free(); arrived.signalAll()
        onFreed(this)
    }

    private suspend fun run() {
        try {
            produce { chunk ->
                while (true) {
                    val wait = lock.withLock {
                        if (freed) throw CancellationException("freed")
                        spool.size - furthest > readAhead
                    }
                    if (!wait) break
                    progressed.receive()
                }
                lock.withLock { if (!freed) { spool.append(chunk); arrived.signalAll() } }
            }
            lock.withLock { ended = true; arrived.signalAll() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // Library errors can contain signed URLs; keep them out of Media3 logs.
            lock.withLock {
                failure = error as? SabrPlaybackFailure
                    ?: SabrPlaybackFailure("SABR playback failed (${error::class.simpleName})", error.findSabrProtocolException()?.kind)
                arrived.signalAll()
            }
        }
    }

    /**
     * Blocks until byte [offset] has arrived, then copies what it can. Returns -1 at the end of the stream. [open]
     * is checked while waiting, so a reader closed on another thread stops waiting.
     */
    fun read(offset: Long, into: ByteArray, at: Int, length: Int, open: () -> Boolean): Int = lock.withLock {
        if (offset > furthest) { furthest = offset; progressed.trySend(Unit) }
        while (true) {
            if (freed) throw IOException("SABR playback session expired")
            if (offset < spool.size) break
            failure?.let { throw it }
            if (ended) return -1
            if (!open()) throw InterruptedIOException("SABR source closed")
            try { arrived.await(250, TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { Thread.currentThread().interrupt(); throw InterruptedIOException() }
        }
        val count = spool.read(offset, into, at, length)
        if (offset + count > furthest) { furthest = offset + count; progressed.trySend(Unit) }
        count
    }

    internal val readerCount get() = lock.withLock { readers }
    internal val isFreed get() = lock.withLock { freed }
}

/** Process-wide: one acquisition per SABR key, so every reader of an entry's stream shares its bytes. */
internal object SabrAcquisitions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val live = ConcurrentHashMap<String, SabrAcquisition>()
    /** Where long songs spill; set by the service. Without it, everything stays in memory. */
    @Volatile var spillDir: File? = null

    fun attach(key: String, produce: suspend (emit: suspend (ByteArray) -> Unit) -> Unit): SabrAcquisition {
        while (true) {
            val acquisition = live.computeIfAbsent(key) {
                SabrAcquisition(scope, produce, SABR_MEMORY_CAP, { spillDir?.let { dir -> dir.mkdirs(); File(dir, "$key.spool") } },
                    onFreed = { gone -> live.remove(key, gone) })
            }
            if (acquisition.attach()) return acquisition
            live.remove(key, acquisition)
        }
    }

    /** The key was let go (4.2): the download stops and its bytes are freed. */
    fun close(key: String) { live[key]?.close() }
    fun closeAll() { live.values.toList().forEach(SabrAcquisition::close) }
    internal fun count() = live.size
}

internal const val SABR_MEMORY_CAP = 8 * 1024 * 1024
internal const val SABR_READ_AHEAD = 512L * 1024
internal const val SABR_GRACE_MS = 10_000L
