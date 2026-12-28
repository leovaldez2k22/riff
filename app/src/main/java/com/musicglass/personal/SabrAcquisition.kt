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
    private val produce: suspend SabrAcquisition.(emit: suspend (ByteArray) -> Unit) -> Unit,
    memoryCap: Int,
    spillFile: () -> File?,
    /** The byte a jump needs first; 0 for a download from the start. */
    private val from: Long = 0,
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
    private var furthest = from
    /** The stream's byte that [spool] starts at; -1 until a jump's first part says so. */
    private var base = if (from == 0L) 0L else -1L
    private var freed = false
    private var grace: Job? = null
    private val progressed = Channel<Unit>(Channel.CONFLATED)

    /** A jump's first part starts at byte [at]. Past the byte that was asked for, this download cannot serve it. */
    fun begin(at: Long) = lock.withLock { if (at > from) throw SabrPlaybackFailure("SABR jump landed late", null); base = at }

    /** Whether [offset] has arrived here or is about to. */
    fun reaches(offset: Long): Boolean = lock.withLock { !freed && failure == null && offset >= (if (base < 0) from else base) && offset <= (if (base < 0) from else base + spool.size) + SABR_NEAR }

    /** A jump that brought nothing: its reader goes back to the download from the start. */
    fun isMissedJump(): Boolean = lock.withLock { from > 0 && failure != null && spool.size == 0L }

    /** It broke off: who comes now gets a download of their own, while its readers still read what had arrived. */
    val brokeOff: Boolean get() = lock.withLock { failure != null }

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
                        maxOf(base, 0) + spool.size - furthest > readAhead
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
            if (base >= 0 && offset < base + spool.size) break
            failure?.let { throw it }
            if (ended) return -1
            if (!open()) throw InterruptedIOException("SABR source closed")
            try { arrived.await(250, TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { Thread.currentThread().interrupt(); throw InterruptedIOException() }
        }
        if (offset < base) throw IOException("SABR byte range is before this download")
        val count = spool.read(offset - base, into, at, length)
        if (offset + count > furthest) { furthest = offset + count; progressed.trySend(Unit) }
        count
    }

    internal val readerCount get() = lock.withLock { readers }
    internal val isFreed get() = lock.withLock { freed }
}

/** Process-wide: one acquisition per SABR key, so every reader of an entry's stream shares its bytes. */
internal object SabrAcquisitions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val live = ConcurrentHashMap<String, SabrAcquisition>(); private val made = java.util.concurrent.atomic.AtomicInteger()
    /** Where long songs spill; set by the service. Without it, everything stays in memory. */
    @Volatile var spillDir: File? = null

    fun attach(key: String, from: Long = 0, produce: suspend SabrAcquisition.(emit: suspend (ByteArray) -> Unit) -> Unit): SabrAcquisition {
        val name = if (from == 0L) key else "$key@$from"
        while (true) {
            val acquisition = live.computeIfAbsent(name) {
                SabrAcquisition(scope, produce, SABR_MEMORY_CAP, { spillDir?.let { dir -> dir.mkdirs(); File(dir, "$name.${made.incrementAndGet()}.spool") } }, from,
                    onFreed = { gone -> live.remove(name, gone) })
            }
            if (!acquisition.brokeOff && acquisition.attach()) return acquisition
            live.remove(name, acquisition)
        }
    }

    /** A download of [key] that already has byte [position] or soon will, or null. */
    fun near(key: String, position: Long): SabrAcquisition? = of(key).firstOrNull { it.reaches(position) && it.attach() }
    /** Lets go of [key]'s earlier jumps nobody reads any more, so moving along the seek line does not pile them up. */
    fun closeIdleJumps(key: String) = live.filterKeys { it.startsWith("$key@") }.values.filter { it.readerCount == 0 }.forEach(SabrAcquisition::close)
    private fun of(key: String) = live.filterKeys { it == key || it.startsWith("$key@") }.values

    /** The key was let go (4.2): the download stops and its bytes are freed. */
    fun close(key: String) { of(key).forEach(SabrAcquisition::close); SabrJumps.forget(key) }
    /** Lets go of every download the queue holds. A Short's warm-fetch ([ShortVideoWarm]) is not the queue's until the player has opened it: it is left to the timer that lets it go if nobody comes. */
    fun closeAll() { live.entries.toList().filterNot { ShortVideoWarm.isWarm(it.key) }.forEach { it.value.close() } }
    internal fun count() = live.size
}

internal const val SABR_MEMORY_CAP = 8 * 1024 * 1024
/** Up to here past what has arrived, waiting is quicker than starting a new download. */
internal const val SABR_NEAR = 1024L * 1024
internal const val SABR_READ_AHEAD = 512L * 1024
internal const val SABR_GRACE_MS = 10_000L
