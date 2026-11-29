package com.musicglass.personal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.net.Uri
import android.os.Process
import android.util.Log
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Phone plan Phase 4 (Riff+, feature 1): plain English lyrics timed on the phone. Once Sing has kept a song's
 * instrumental, the song is decoded again and the instrumental taken from it, leaving the vocals; they are resampled to
 * 16 kHz and read by wav2vec 2.0 base 960h ([WAV2VEC_ASSET_NAME]) in 20 s windows with 1 s of context either side, and
 * [viterbiAlignCtc] places the known words. The result is kept by [TimedLyricsCache] and shown marked
 * [LYRIC_TIMED_ON_PHONE]. One song at a time, at background priority, as Sing runs. `LyricTimingTrial` runs the same
 * [ctcFramesOverSong] and [VocalsAt16k] on the PC.
 */
internal const val LYRIC_MODEL_RATE = 16_000
internal const val LYRIC_MODEL_HOP = 320
internal const val LYRIC_FRAME_MS = 1_000.0 * LYRIC_MODEL_HOP / LYRIC_MODEL_RATE
private const val LYRIC_WINDOW_SAMPLES = 20 * LYRIC_MODEL_RATE
private const val LYRIC_CONTEXT_SAMPLES = LYRIC_MODEL_RATE
/** Songs longer than this are not timed: the aligner's memory grows with the song's length times its lyrics. */
internal const val LYRIC_TIMING_LONGEST_MS = 12 * 60_000L
/** The aligner's back-pointers take a byte per frame per state; above this many it does not run. */
internal const val LYRIC_TIMING_STATE_BUDGET = 96_000_000L

/** Lines the aligner can place: not blank, and with a word the model can spell. */
internal fun timeableLyricLines(doc: LyricsDocument): List<String> =
    doc.lines.map { it.text.trim() }.filter { line ->
        line.isNotEmpty() && Regex("[A-Za-z0-9']+").findAll(line).any { w -> w.value.uppercase().any { it in WAV2VEC_CTC_VOCAB } }
    }

/** Zero mean, unit variance: what the model's feature extractor does to each input. */
internal fun normalisedForCtc(window: FloatArray): FloatArray {
    var mean = 0.0
    for (v in window) mean += v
    mean /= window.size.coerceAtLeast(1)
    var variance = 0.0
    for (v in window) variance += (v - mean) * (v - mean)
    val sd = sqrt(variance / window.size.coerceAtLeast(1) + 1e-7)
    return FloatArray(window.size) { ((window[it] - mean) / sd).toFloat() }
}

/** Log-probabilities from one frame's logits. */
internal fun logSoftmax(row: FloatArray): FloatArray {
    val max = row.max()
    var sum = 0.0
    for (v in row) sum += exp((v - max).toDouble())
    val lse = max + ln(sum).toFloat()
    return FloatArray(row.size) { row[it] - lse }
}

/**
 * CTC frames every [LYRIC_FRAME_MS] over [audio] (16 kHz mono). [run] gives `[frames][vocab]` log-probabilities for one
 * window; each window covers 20 s and is read with 1 s of context either side, of which only its own 20 s are kept.
 */
internal fun ctcFramesOverSong(audio: FloatArray, vocabSize: Int = 32, run: (FloatArray) -> Array<FloatArray>): Array<FloatArray> {
    val total = audio.size / LYRIC_MODEL_HOP
    val frames = arrayOfNulls<FloatArray>(total)
    var start = 0
    while (start < audio.size) {
        val from = maxOf(0, start - LYRIC_CONTEXT_SAMPLES)
        val to = minOf(audio.size, start + LYRIC_WINDOW_SAMPLES + LYRIC_CONTEXT_SAMPLES)
        if (to - from < 2 * LYRIC_MODEL_HOP) break
        val probs = run(audio.copyOfRange(from, to))
        for (i in probs.indices) {
            val at = from + i * LYRIC_MODEL_HOP
            val f = at / LYRIC_MODEL_HOP
            if (f in 0 until total && at >= start && at < start + LYRIC_WINDOW_SAMPLES) frames[f] = probs[i]
        }
        start += LYRIC_WINDOW_SAMPLES
    }
    val blank = FloatArray(vocabSize) { if (it == 0) 0f else -20f }
    return Array(total) { frames[it] ?: blank }
}

/**
 * The vocals at 16 kHz mono: each frame of the song as decoded from its start, less the kept instrumental's frame at the
 * same place (both at the song's own rate and channels), averaged over the channels.
 */
internal class VocalsAt16k(private val rate: Int, private val channels: Int, private val instrumental: (frame: Long, channel: Int) -> Float) {
    private val pieces = ArrayList<FloatArray>()
    private val resampler = Resampler(rate, LYRIC_MODEL_RATE, 1) { pcm, n -> pieces += pcm.copyOf(n) }
    private var frame = 0L

    fun add(samples: ShortArray, count: Int) {
        val frames = count / channels
        val mono = FloatArray(frames)
        for (f in 0 until frames) {
            var v = 0f
            for (c in 0 until channels) v += samples[f * channels + c] / 32768f - instrumental(frame, c)
            mono[f] = v / channels
            frame++
        }
        resampler.feed(mono, mono.size)
    }

    fun finish(): FloatArray {
        resampler.finish()
        val all = FloatArray(pieces.sumOf { it.size })
        var at = 0
        for (p in pieces) { System.arraycopy(p, 0, all, at, p.size); at += p.size }
        return all
    }
}

/** wav2vec 2.0 on ONNX Runtime, memory-mapped from the uncompressed asset, open for one song. */
private class LyricCtcModel(context: Context) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
    private val session: OrtSession = context.assets.openFd(WAV2VEC_ASSET_NAME).use { fd ->
        fd.createInputStream().use { stream ->
            OrtSession.SessionOptions().use { opts ->
                opts.setCPUArenaAllocator(false)
                opts.setIntraOpNumThreads(2)
                opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                env.createSession(stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength), opts)
            }
        }
    }

    fun logProbs(window: FloatArray): Array<FloatArray> {
        val input = normalisedForCtc(window)
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, input.size.toLong())).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { out ->
                @Suppress("UNCHECKED_CAST") val logits = (out[0].value as Array<Array<FloatArray>>)[0]
                Array(logits.size) { logSoftmax(logits[it]) }
            }
        }
    }

    override fun close() = session.close()
}

/** Times plain English lyrics for songs Sing has prepared, and keeps what it timed. */
internal object LyricTimer {
    private val gate = Mutex()
    /** Songs that could not be timed in this process, so they are not tried again until Riff restarts. */
    private val failed = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * [doc]'s lines with times, from the cache or timed now, or null when they cannot be: not plain English, no model,
     * Sing has not prepared the song (when Sing is preparing it, this waits for it), or the phone is too warm.
     */
    suspend fun timed(context: Context, mediaId: String, durationMs: Long, doc: LyricsDocument): LyricsDocument? {
        if (!isEnglishPlainLyrics(doc) || !LyricTimingModel.present(context)) return null
        val lines = timeableLyricLines(doc)
        val cache = TimedLyricsCache.get(context)
        withContext(Dispatchers.IO) { cache.read(mediaId) }?.takeIf { cached -> cached.lines.map { it.text.trim() } == lines }?.let { return it }
        if (mediaId in failed || durationMs > LYRIC_TIMING_LONGEST_MS) return null
        SingWork.state.value?.takeIf { it.mediaId == mediaId && it.running }?.let {
            SingWork.state.first { job -> job?.mediaId != mediaId || !job.running }
        }
        if (!SingStore.get(context).has(mediaId)) return null
        return withContext(Dispatchers.Default) {
            gate.withLock {
                val thread = Process.myTid()
                val priority = Process.getThreadPriority(thread)
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                try {
                    val started = android.os.SystemClock.elapsedRealtime()
                    val timed = runCatching { align(context, mediaId, lines) }.onFailure { Log.w("RiffLyricTiming", "failed", it) }.getOrNull()
                    Log.i("RiffLyricTiming", "${if (timed != null) "timed" else "not timed"} in ${android.os.SystemClock.elapsedRealtime() - started} ms")
                    if (timed == null) failed += mediaId else cache.write(mediaId, timed)
                    timed
                } finally {
                    Process.setThreadPriority(priority)
                }
            }
        }
    }

    private fun align(context: Context, mediaId: String, lines: List<String>): LyricsDocument? {
        if (singTooHot(context)) return null
        val track = SingStore.get(context).open(mediaId) ?: return null
        // As Sing reads it: a download or phone file, else a streamed song copied whole out of the music cache.
        val streamed = if (djSource(context, mediaId) == null) wholeStreamedSong(context, mediaId) ?: return null else null
        val source: Uri = streamed?.let(Uri::fromFile) ?: djSource(context, mediaId) ?: return null
        try {
            var vocals: VocalsAt16k? = null
            val decoded = TrackAnalysis.window(context, source, 0.0, 24L * 3_600_000) { rate, channels, _ ->
                check(rate == track.rate && channels == track.channels) { "the song no longer matches its instrumental" }
                val reader = VocalsAt16k(rate, channels) { f, c ->
                    if (f >= track.frames) 0f else track.samples.get((f * channels + c).toInt()) / 32768f
                }.also { vocals = it }
                PcmSink { samples, count -> reader.add(samples, count) }
            }
            val audio = (if (decoded == null) null else vocals?.finish()) ?: return null
            val frames = audio.size / LYRIC_MODEL_HOP
            val tokens = lines.sumOf { it.length + 1 }
            if (frames.toLong() * (2L * tokens + 1) > LYRIC_TIMING_STATE_BUDGET) return null
            val logProbs = LyricCtcModel(context).use { model ->
                ctcFramesOverSong(audio) { window -> if (singTooHot(context)) error("too warm"); model.logProbs(window) }
            }
            return viterbiAlignCtc(logProbs, LYRIC_FRAME_MS, lines)
        } finally {
            streamed?.delete()
        }
    }
}
