package com.musicglass.desktop.automix

import com.musicglass.desktop.*
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

internal enum class BeatAnalysisKind { Light, Model }
internal data class AnalysedEnvelope(val envelope: TrackEnvelope, val kind: BeatAnalysisKind, val cacheKey: String, val partial: Boolean = false)
internal data class AnalysedPair(
    val outgoing: AnalysedEnvelope,
    val incoming: AnalysedEnvelope,
    val incomingInput: AnalysisFileLease?,
    val outgoingSong: SongStructure? = null,
    val incomingSong: SongStructure? = null,
)
internal sealed interface AutomixAnalysisState {
    data object Idle : AutomixAnalysisState
    data object WaitingForAcquiredAudio : AutomixAnalysisState
    data class Analysing(val part: String) : AutomixAnalysisState
    data class Ready(val modelCovered: Boolean) : AutomixAnalysisState
    data class Fallback(val code: String) : AutomixAnalysisState
}

/** One bounded background owner. Sparse immutable snapshots fail on holes; no provider opener exists here. */
internal class DesktopAutomixAnalysis(
    private val directory: File,
    private val decoderFactory: PcmDecoderFactory = PcmDecoderFactory { FfmpegPcmDecoder(it) },
    private val cachedDecoderFactory: (CachedTailByteSource) -> PcmDecoder = { FfmpegPcmDecoder(it) },
    private val modelFactory: () -> BeatLogits = { DesktopBeatRuntime() },
    private val decoderVersion: () -> String = { NativeAudio.version() },
    private val pollMs: Long = 2000,
    private val waitMs: Long = 180000,
    private val analyseAhead: () -> Boolean = { true },
    private val idleUnloadMs: Long = DEFAULT_IDLE_UNLOAD_MS,
) : AutoCloseable {
    private val generation = AtomicLong()
    private val executor = ThreadPoolExecutor(
        1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(8),
        { r -> Thread(r, "RiffAutomixAnalysis").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } },
        ThreadPoolExecutor.AbortPolicy(),
    )
    private val store = AnalysisStore(File(directory, "envelopes"), version = ANALYSIS_VERSION_MODEL, keys = true)
    internal val structureStore = SongStructureStore(File(directory, "structure"))
    private val streamed = StreamedTempos(directory)
    /** Feature 7: keeps what [pair] says about the tempo of two streamed songs, under their keys. */
    fun noteTempos(pair: AnalysedPair, outgoing: String, incoming: String) { streamed.note(outgoing, pair.outgoing.envelope, true); streamed.note(incoming, pair.incoming.envelope, false) }
    private val structureReader = DesktopSongStructureReader(decoderFactory)
    private val failedAttempts = ConcurrentHashMap<String, Pair<Int, Long>>()
    private var work: Future<*>? = null
    private val runtimeLock = Any()
    private var runtime: BeatLogits? = null
    private var runtimeUseEpoch = 0L
    private var idleScheduler: ScheduledExecutorService? = null
    private var idleUnloadFuture: ScheduledFuture<*>? = null
    private var modelUnavailable = false
    @Volatile private var closed = false
    @Volatile var state: AutomixAnalysisState = AutomixAnalysisState.Idle; private set

    init { require(pollMs in 10..2000 && waitMs >= pollMs); check(directory.mkdirs() || directory.isDirectory) }

    private class Input(val file: AnalysisFileLease? = null, val bytes: CachedTailByteSource? = null) : AutoCloseable {
        override fun close() { try { file?.close() } finally { bytes?.close() } }
    }

    @Synchronized fun cancel() { generation.incrementAndGet(); work?.cancel(true); work = null; state = AutomixAnalysisState.Idle }
    private fun current(ticket: Long) { if (closed || generation.get() != ticket || Thread.currentThread().isInterrupted) throw InterruptedException("Automix analysis superseded") }
    private fun status(ticket: Long, value: AutomixAnalysisState) { if (!closed && generation.get() == ticket) state = value }

    @Synchronized fun prepare(outgoing: BufferedAudioDeck, incoming: BufferedAudioDeck, mode: BlendMode, onReady: (AnalysedPair) -> Unit) {
        check(!closed); cancel(); executor.queue.clear(); if (mode == BlendMode.Crossfade) return
        val ticket = generation.get(); state = AutomixAnalysisState.WaitingForAcquiredAudio
        work = executor.submit {
            var a: Input? = null; var b: Input? = null
            try {
                fun input(deck: BufferedAudioDeck, head: Boolean): Input? {
                    deck.analysisInput(File(directory, "analysis-input-${UUID.randomUUID()}.media"))?.let { return Input(file = it) }
                    return (if (head) deck.cachedHeadSnapshot() else deck.cachedTailSnapshot())?.let { Input(bytes = it) }
                }
                val deadline = System.nanoTime() + waitMs * 1000000
                while (a == null || b == null) {
                    current(ticket)
                    if (outgoing.isTerminated || incoming.isTerminated) { status(ticket, AutomixAnalysisState.Fallback("DECODER_RETIRED")); return@submit }
                    if (a == null) a = input(outgoing, false); if (b == null) b = input(incoming, true)
                    if (a == null || b == null) {
                        if (System.nanoTime() >= deadline) { status(ticket, AutomixAnalysisState.Fallback("AUDIO_NOT_ACQUIRED")); return@submit }
                        Thread.sleep(pollMs)
                    }
                }
                status(ticket, AutomixAnalysisState.Analysing("outgoing tail"))
                val tail = analyse(checkNotNull(a), "tail", outgoing.durationMs, mode) { current(ticket) }
                current(ticket); status(ticket, AutomixAnalysisState.Analysing("incoming head"))
                val head = analyse(checkNotNull(b), "head", incoming.durationMs, mode) { current(ticket) }
                current(ticket)
                val outSong = structureStore.read(tail.cacheKey.substringBefore(':'))
                val inSong = structureStore.read(head.cacheKey.substringBefore(':'))
                status(ticket, AutomixAnalysisState.Ready(tail.kind == BeatAnalysisKind.Model && head.kind == BeatAnalysisKind.Model))
                onReady(AnalysedPair(tail, head, checkNotNull(b).file, outSong, inSong))
            } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            catch (_: kotlinx.coroutines.CancellationException) { Thread.currentThread().interrupt() }
            catch (error: Exception) { status(ticket, AutomixAnalysisState.Fallback(error.message?.takeIf { it.startsWith("ANALYSIS_") } ?: "ANALYSIS_FAILED")) }
            finally {
                try { a?.close() } finally { b?.close() }
                scheduleIdleUnload()
            }
        }
    }

    /** Verified completed-download lease factory: queued jobs never retain an unstarted input. */
    @Synchronized fun prime(
        mode: BlendMode,
        tailOnly: Boolean = false,
        includeStructure: Boolean = false,
        input: () -> AnalysisFileLease?,
        allowed: () -> Boolean = { true },
        done: (Boolean) -> Unit = {},
    ): Boolean {
        if (closed || !analyseAhead()) return false
        val ticket = generation.get()
        return try {
            executor.execute {
                var success = false
                try {
                    current(ticket); if (!allowed()) return@execute
                    input()?.use { lease ->
                        val acquired = Input(file = lease)
                        val duration = decoderFactory.open(lease.file.path).use { it.durationMs }
                        val tail = analyse(acquired, "tail", duration, mode) { current(ticket); check(allowed()) { "ANALYSIS_POLICY_CHANGED" } }
                        if (!tailOnly) analyse(acquired, "head", duration, mode) { current(ticket); check(allowed()) { "ANALYSIS_POLICY_CHANGED" } }
                        if (includeStructure && mode == BlendMode.Automix) {
                            val sha = tail.cacheKey.substringBefore(':')
                            if (structureStore.read(sha) == null) {
                                val model = beatModelOrNull()
                                if (model != null) {
                                    structureReader.read(lease.file, model) { current(ticket); check(allowed()) { "ANALYSIS_POLICY_CHANGED" } }
                                        ?.let { structureStore.write(sha, it) }
                                }
                            }
                        }
                        success = true
                    }
                } catch (_: InterruptedException) { Thread.currentThread().interrupt() } catch (_: Exception) {} finally {
                    done(success)
                    scheduleIdleUnload()
                }
            }; true
        } catch (_: RejectedExecutionException) { false }
    }

    internal fun hasLoadedModel(): Boolean = synchronized(runtimeLock) { runtime != null }

    private fun beatModelOrNull(): BeatLogits? = synchronized(runtimeLock) {
        idleUnloadFuture?.cancel(false)
        idleUnloadFuture = null
        runtimeUseEpoch++
        if (!modelUnavailable) {
            try {
                runtime ?: modelFactory().also { runtime = it }
            } catch (_: Exception) {
                modelUnavailable = true
                null
            }
        } else null
    }

    /**
     * Releases the native ONNX beat-model session after [idleUnloadMs] of inactivity so the audio worker does not hold
     * ~60–100 MB of native ONNX weights/buffers forever between Automix runs. Runs on [executor] so it can never race
     * with an in-flight inference pass.
     */
    private fun scheduleIdleUnload() {
        if (idleUnloadMs <= 0L) return
        synchronized(runtimeLock) {
            if (closed || runtime == null) return
            idleUnloadFuture?.cancel(false)
            val epoch = runtimeUseEpoch
            val scheduler = idleScheduler ?: Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "RiffAutomixIdle").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
            }.also { idleScheduler = it }
            idleUnloadFuture = runCatching {
                scheduler.schedule(
                    {
                        runCatching {
                            executor.execute {
                                synchronized(runtimeLock) {
                                    if (!closed && runtime != null && runtimeUseEpoch == epoch) {
                                        runCatching { (runtime as? AutoCloseable)?.close() }
                                        runtime = null
                                    }
                                }
                            }
                        }
                    },
                    idleUnloadMs,
                    TimeUnit.MILLISECONDS,
                )
            }.getOrNull()
        }
    }

    /** Automix plan 1.5: whether a previously failed song key is due for retry now. */
    internal fun retryDue(cacheKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prev = failedAttempts[cacheKey] ?: return true
        return analysisRetryDue(prev.first, prev.second, nowMs)
    }

    private fun analyse(input: Input, part: String, known: Long, mode: BlendMode, current: () -> Unit): AnalysedEnvelope {
        current()
        val file = input.file?.file; val bytes = input.bytes
        val before = file?.let { Files.readAttributes(it.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java) }
        val sha = if (file != null) digest(file, current) else checkNotNull(bytes).fingerprint()
        val length = if (part == "head") ANALYSIS_HEAD_MS else bytes?.tailWindowMs ?: ANALYSIS_LOCAL_TAIL_MS
        val partialHead = part == "head" && bytes != null && length in PARTIAL_HEAD_MIN_MS until PARTIAL_HEAD_FULL_MS
        val key = "$sha:${decoderVersion()}:kind-checked-v1:windows-f32-s16-v1:${if (bytes != null) "cached-$length:" else ""}$part${if (partialHead) PARTIAL_KEY_SUFFIX else ""}"
        fun fits(e: TrackEnvelope) = known in 1..14400000 && kotlin.math.abs(e.durationMs - known) <= 2000 &&
            e.startMs == (if (part == "tail") (e.durationMs - length).coerceAtLeast(0) else 0L) &&
            e.endMs <= e.durationMs + 100 && e.endMs - e.startMs <= length && e.loudnessDb.size <= 640
        if (!partialHead) {
            if (mode == BlendMode.Automix) store.read(key, true)?.takeIf(::fits)?.let { return AnalysedEnvelope(it, BeatAnalysisKind.Model, key) }
            else store.read(key, false)?.takeIf(::fits)?.let {
                return AnalysedEnvelope(TrackEnvelope(it.startMs, it.loudnessDb, it.lowDb, it.durationMs, kDb = it.kDb, key = it.key, vocalDb = it.vocalDb, peakDb = it.peakDb), BeatAnalysisKind.Light, key)
            }
        }
        val wantBeats = mode == BlendMode.Automix && (!partialHead || length >= PARTIAL_HEAD_BEATS_MS)
        val model = if (wantBeats) beatModelOrNull() else null
        var successes = 0; var failures = 0; var modelUsed = false
        val counted = model?.let { actual -> BeatLogits { spect, frames -> try { actual.run(spect, frames).also { successes++ } } catch (error: Exception) { failures++; throw error } } }
        val keyReader = if (mode == BlendMode.Automix) ChromaKeyReader(48000, 2) else null
        val result = try {
            (if (file != null) decoderFactory.open(file.path) else cachedDecoderFactory(checkNotNull(bytes))).use { decoder ->
                val duration = decoder.durationMs
                check(duration in 1..14400000 && known > 0 && kotlin.math.abs(duration - known) <= 2000) { "ANALYSIS_DURATION_MISMATCH" }
                val from = if (part == "tail") (duration - length).coerceAtLeast(0) else 0L
                if (from > 0) check(decoder.seek(from * 48) == from * 48) { "ANALYSIS_SEEK_FAILED" }
                // Automix plan 1.8: build onsets only for Automix (beats = wantBeats); Smart/silence skip onsets.
                val builder = EnvelopeBuilder(48000, 2, from, counted, beats = wantBeats, key = keyReader)
                val block = FloatArray(8192); val pcm = ShortArray(8192)
                var frames = 0L; val deadline = System.nanoTime() + 90000000000L
                while (frames < length * 48) {
                    current(); check(System.nanoTime() < deadline) { "ANALYSIS_DECODE_TIMEOUT" }
                    val n = decoder.read(block, minOf(4096L, length * 48 - frames).toInt()); if (n == 0) break
                    check(n in 1..4096) { "ANALYSIS_INVALID_PCM" }
                    for (i in 0 until n * 2) { check(block[i].isFinite()); pcm[i] = (block[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort() }
                    builder.add(pcm, n * 2); frames += n
                }
                check(frames > 0 && (partialHead || kotlin.math.abs(minOf(duration, from + length) - (from + frames / 48)) <= 2000)) { "ANALYSIS_INCOMPLETE_WINDOW" }
                current(); builder.build(duration).also { modelUsed = builder.modelUsed }
            }
        } catch (error: Exception) {
            val prev = failedAttempts[key]
            failedAttempts[key] = ((prev?.first ?: 0) + 1) to System.currentTimeMillis()
            throw error
        }
        current()
        if (file != null) {
            val after = Files.readAttributes(file.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java)
            check(before!!.size() == after.size() && before.lastModifiedTime() == after.lastModifiedTime() && before.fileKey() == after.fileKey() && sha == digest(file, current)) { "ANALYSIS_SOURCE_CHANGED" }
        }
        failedAttempts.remove(key)
        val used = model != null && failures == 0 && successes > 0 && modelUsed
        current()
        // 2.1: partial heads carry :partial suffix, which AnalysisStore.write refuses to persist.
        store.write(key, result, used, current)
        return AnalysedEnvelope(result, if (used) BeatAnalysisKind.Model else BeatAnalysisKind.Light, key, partial = partialHead)
    }

    private fun digest(file: File, current: () -> Unit): String {
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { current(); val n = input.read(buffer); if (n < 0) break; sha.update(buffer, 0, n) }
        }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }

    override fun close() {
        synchronized(this) { if (closed) return; closed = true; cancel(); executor.shutdownNow() }
        synchronized(runtimeLock) {
            idleUnloadFuture?.cancel(true)
            idleUnloadFuture = null
            idleScheduler?.shutdownNow()
            idleScheduler = null
        }
        // AUDIO-24: the worker's Shutdown must release WASAPI and exit 0 well inside the bridge's five-second wait, so
        // a pass that ignores its interrupt is abandoned (its thread is a daemon), not waited out for forty seconds.
        if (!executor.awaitTermination(SHUTDOWN_WAIT_MS, TimeUnit.MILLISECONDS))
            System.err.println("RIFF_AUTOMIX_SHUTDOWN_DEADLINE remaining=" + executor.queue.size)
        synchronized(runtimeLock) {
            (runtime as? AutoCloseable)?.close()
            runtime = null
        }
    }

    private companion object {
        const val SHUTDOWN_WAIT_MS = 3_000L
        const val DEFAULT_IDLE_UNLOAD_MS = 90_000L
    }
}
