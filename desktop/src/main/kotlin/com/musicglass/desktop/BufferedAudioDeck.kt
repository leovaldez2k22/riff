package com.musicglass.desktop

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * AUDIO-10: a seek that a newer seek replaced before the decoder reached it. It is not a playback failure: the newer
 * target owns the timeline, and the older caller is told so cleanly.
 */
internal class SeekSuperseded:AudioOperationException("SEEK_SUPERSEDED","A newer seek replaced this one",java.nio.channels.ClosedChannelException())

/** Bounded SPSC decoded ring. File/network/codec work never runs on the mix thread. */
internal class BufferedAudioDeck(source:String,factory:PcmDecoderFactory,private val onTerminated:(BufferedAudioDeck)->Unit={}) : AutoCloseable {
    private val terminated=java.util.concurrent.CountDownLatch(1)
    val isTerminated:Boolean get()=terminated.count==0L
    fun awaitTermination(milliseconds:Long):Boolean=terminated.await(milliseconds.coerceAtLeast(0),TimeUnit.MILLISECONDS)
    private val samples = FloatArray(48000 * 2)
    private val written = AtomicLong()
    private val read = AtomicLong()
    private val seek = AtomicReference<Pair<Long, CompletableFuture<Long>>?>()
    private val ready = CompletableFuture<Long>()
    private val primeSeek=AtomicReference<CompletableFuture<Long>?>()
    /**
     * AUDIO-14: the fill thread's monitor. The producer waits here untimed when the ring is full or the source ended,
     * and `readInto`, `seekTo`, `close` and a new source all wake it, so an idle or paused deck costs no wakeups.
     */
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val fillLock=java.lang.Object()
    /**
     * AUDIO-09 test seam: when positive, [readInto] returns at most this many frames, reproducing the short read a
     * concurrent seek can cause mid-blend. Never set in production.
     */
    @Volatile internal var shortReadLimit:Int=0
    @Volatile private var analysisDecoder:PcmDecoder?=null
    fun analysisInput(destination:java.io.File):com.musicglass.desktop.automix.AnalysisFileLease? {
        val actual=analysisDecoder?:return null
        actual.retainAnalysisInput()?.let{return it}
        return if(actual.cachedEncodedSnapshot(destination))com.musicglass.desktop.automix.AnalysisFileLease.snapshot(destination,destination.parentFile)else null
    }
    fun cachedTailSnapshot():CachedTailByteSource?=analysisDecoder?.cachedTailSnapshot()
    fun cachedHeadSnapshot():CachedTailByteSource?=analysisDecoder?.cachedHeadSnapshot()
    /** The bytes fetched ahead of playback, for the seek bar's loaded layer. */
    fun loadedThroughByte():Long?=analysisDecoder?.loadedThroughByte()
    fun byteLength():Long?=analysisDecoder?.byteLength()
    @Volatile private var closed = false
    @Volatile private var eof = false
    @Volatile private var failure: Throwable? = null
    val decodeFailure:Throwable? get()=failure
    val availableFrames:Int get()=(written.get()-read.get()).coerceIn(0,48000).toInt()
    val exhausted:Boolean get()=eof&&availableFrames==0
    @Volatile var knownDurationMs:Long=0;private set
    @Volatile var sourceChannels=2;private set
    @Volatile var sourceSampleRate=0;private set
    /** The encoded file's size in bytes, for the format line's bitrate; null when unknown. */
    fun encodedBytes():Long?=analysisDecoder?.let{it.byteLength()?:it.analysisFile?.takeIf{f->f.isFile}?.length()}
    @Volatile var sourceKind="unknown";private set
    @Volatile var seekPath="none";private set
    @Volatile var loudnessDb:Double?=null;private set
    private val normalization=DeckNormalization()
    fun normalize(samples:FloatArray,frames:Int,enabled:Boolean)=normalization.process(samples,frames,normalizationGain(enabled,loudnessDb))
    @Volatile var codecName="unknown";private set
    @Volatile var playbackRate=1f;private set
    @Volatile var pitchSemitones=0;private set
    @Volatile private var contentUnits=0L
    var contentFrame:Long
        get()=contentUnits/100
        private set(value){contentUnits=value*100}
    private val worker = Thread({
        try {
            factory.open(source).use { decoder ->
                analysisDecoder=decoder
                codecName=decoder.codecName;sourceKind=decoder.sourceKind;playbackRate=decoder.playbackRate;pitchSemitones=decoder.pitchSemitones;loudnessDb=validLoudnessDb(decoder.loudnessDb)
                val block = FloatArray(1024 * 2)
                while (!closed) {
                    seek.getAndSet(null)?.let { request ->
                        try {
                            val actual=decoder.seek(request.first); seekPath=decoder.seekPath; written.set(0); read.set(0); contentFrame = actual; eof = false
                            if (seek.get() != null) {
                                request.second.completeExceptionally(SeekSuperseded())
                                continue
                            }
                            primeSeek.getAndSet(request.second)?.completeExceptionally(SeekSuperseded())
                        } catch (t: Throwable) { request.second.completeExceptionally(t); throw t }
                    }
                    if (eof || written.get() - read.get() > 48000 - 1024) {
                        synchronized(fillLock) {
                            // Re-checked under the monitor, so a read/seek/close that lands just before the wait is not lost.
                            if (!closed && seek.get() == null && (eof || written.get() - read.get() > 48000 - 1024)) {
                                try { fillLock.wait() } catch (_: InterruptedException) { /* close, seek or a read re-checks it */ }
                            }
                        }
                        continue
                    }
                    val count = decoder.read(block, 1024)
                    if (count == 0) { eof = true; primeSeek.getAndSet(null)?.complete(contentFrame); if (!ready.isDone) ready.completeExceptionally(java.io.EOFException("Audio contains no decoded frames")); continue }
                    sourceChannels=decoder.sourceChannelCount;sourceSampleRate=decoder.sourceSampleRate
                    val at = written.get()
                    for (i in 0 until count * 2) samples[((at * 2 + i) % samples.size).toInt()] = block[i]
                    written.set(at + count)
                    primeSeek.getAndSet(null)?.complete(contentFrame)
                    if (!ready.isDone) {knownDurationMs=decoder.durationMs;ready.complete(knownDurationMs)}
                }
            }
        } catch (t: Throwable) {
            failure = t; ready.completeExceptionally(t); seek.getAndSet(null)?.second?.completeExceptionally(t);primeSeek.getAndSet(null)?.completeExceptionally(t)
        }finally{analysisDecoder=null;try{onTerminated(this@BufferedAudioDeck)}finally{terminated.countDown()}}
    }, "RiffDecodeDeck").apply { isDaemon = true; start() }
    /**
     * Waits up to 30 s for the first sound. Owner, 10 December 2026 (a live station "timed out the audio engine"): a
     * source that has not sounded by then is a source failure, reported as one, never as an engine that stopped, which
     * restarted the whole engine and paused everything.
     */
    val durationMs: Long get() = try { ready.get(30, TimeUnit.SECONDS) }
        catch (slow: java.util.concurrent.TimeoutException) { throw java.io.IOException("The source gave no sound within 30 s", slow) }
    fun readInto(target: FloatArray, frames: Int): Int {
        val at = read.get(); val available = (written.get() - at).toInt()
        if (available == 0) {failure?.let{throw java.io.IOException("Audio decoding failed",it)};return if(eof)-1 else 0}
        val limit = shortReadLimit
        val count = if(limit>0)minOf(frames, available, limit) else minOf(frames, available)
        for (i in 0 until count * 2) target[i] = samples[((at * 2 + i) % samples.size).toInt()]
        read.set(at + count);contentUnits+=count*kotlin.math.round(playbackRate*100).toLong()
        // AUDIO-14: the decoder may be waiting for room; one notify per block is the whole cost.
        synchronized(fillLock){fillLock.notifyAll()}
        return count
    }
    /**
     * Caller pauses the consumer before changing its decode timeline.
     *
     * AUDIO-10: a newer seek supersedes an in-flight one instead of throwing "Seek already in progress"; the older
     * call fails with [SeekSuperseded] and the newest target is installed.
     */
    fun seekTo(frame: Long): Long {
        check(!closed){"Decoder deck is closed"}
        val done = CompletableFuture<Long>()
        val request = frame to done
        while(true){
            val previous=seek.get()
            if(previous==null){
                if(seek.compareAndSet(null,request))break
                continue
            }
            if(seek.compareAndSet(previous,request)){
                previous.second.completeExceptionally(SeekSuperseded())
                break
            }
        }
        // A fast decoder thread may already have taken this request and parked its own future here to be primed; only
        // an older seek's future is superseded (it used to fail this call with SEEK_SUPERSEDED now and then).
        primeSeek.getAndUpdate{if(it===done)it else null}?.takeIf{it!==done}?.completeExceptionally(SeekSuperseded())
        synchronized(fillLock){fillLock.notifyAll()}
        // Close may race the initial guard, before the request was visible to its cleanup.
        if(closed)seek.getAndSet(null)?.second?.completeExceptionally(java.nio.channels.ClosedChannelException())
        // A growing SABR source may have to acquire an unseen encoded prefix. Its readAt
        // stall deadline remains 30 s; permit up to 90 s total acquisition/decode, cancellable
        // by the worker operation. This is bounded recovery, not indexed-seek latency parity.
        return done.get(if(sourceKind=="network")90 else 30, TimeUnit.SECONDS)
    }
    override fun close() { closed = true;val error=java.nio.channels.ClosedChannelException();ready.completeExceptionally(error);seek.getAndSet(null)?.second?.completeExceptionally(error);primeSeek.getAndSet(null)?.completeExceptionally(error);synchronized(fillLock){fillLock.notifyAll()};worker.interrupt() }
}
