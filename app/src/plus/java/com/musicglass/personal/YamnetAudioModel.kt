package com.musicglass.personal

import kotlin.concurrent.withLock
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CancellationException
import java.io.File
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/**
 * Phase 5 (Riff+, feature 3, owner-approved ~5 MiB model): Google Research YAMNet (Apache 2.0), quantized to int8
 * (`assets/audio/yamnet-int8.onnx`, 4.75 MiB). Runs in Riff+'s existing ONNX Runtime:
 * - Input: `waveform` 1D float32 mono 16 kHz PCM in `[-1, 1]`.
 * - Outputs: `output_0` `[frames, 521]` AudioSet class scores, `output_1` `[frames, 1024]` audio embeddings.
 */
internal const val YAMNET_MODEL_ASSET = "audio/yamnet-int8.onnx"
internal const val YAMNET_SAMPLE_RATE = 16_000
/** Songs are measured one after another; two minutes after the last the model goes. */
internal const val YAMNET_IDLE_MS = 2 * 60_000L

internal data class YamnetResult(val embedding: FloatArray, val scores: FloatArray)

internal class OrtYamnetRunner(modelBytes: ByteArray) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
    private val session: OrtSession = OrtSession.SessionOptions().use { opts ->
        opts.setCPUArenaAllocator(false)
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        opts.setIntraOpNumThreads(2)
        env.createSession(modelBytes, opts)
    }

    fun run(waveform16k: FloatArray): YamnetResult? {
        if (waveform16k.size < YAMNET_SAMPLE_RATE / 2) return null
        val shape = longArrayOf(waveform16k.size.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(waveform16k), shape).use { input ->
            session.run(mapOf("waveform" to input), setOf("output_0", "output_1")).use { outputs ->
                val rawScores = outputs.get("output_0").orElse(null)?.value as? Array<*> ?: return null
                val rawEmb = outputs.get("output_1").orElse(null)?.value as? Array<*> ?: return null
                val meanScores = meanPool2d(rawScores) ?: return null
                val meanEmb = meanPool2d(rawEmb) ?: return null
                return YamnetResult(normalizeVector(meanEmb), meanScores)
            }
        }
    }

    override fun close() {
        runCatching { session.close() }
    }
}

private fun meanPool2d(rows: Array<*>): FloatArray? {
    if (rows.isEmpty()) return null
    val first = rows[0] as? FloatArray ?: return null
    val dim = first.size
    if (dim == 0) return null
    val sum = DoubleArray(dim)
    var count = 0
    for (r in rows) {
        val f = r as? FloatArray ?: continue
        if (f.size != dim) continue
        for (i in 0 until dim) sum[i] += f[i].toDouble()
        count++
    }
    if (count == 0) return null
    return FloatArray(dim) { (sum[it] / count).toFloat() }
}

/** Maps YAMNet's 521 AudioSet class probabilities into mood, energy, and style tags for Sleep queue & DJ order. */
internal fun yamnetMoodTags(scores: FloatArray, acousticFallbackTags: Set<String> = emptySet()): Pair<Float, Set<String>> {
    if (scores.size < 280) return 0.5f to acousticFallbackTags
    fun maxOf(vararg ids: Int): Float = ids.maxOf { idx -> if (idx in scores.indices) scores[idx] else 0f }

    // AudioSet class indices from yamnet_class_map.csv
    val calmScore = maxOf(241, 248, 266, 273, 138, 148, 232, 228) // Ambient, New-age, Lullaby, Tender, Acoustic guitar, Piano, Classical, Folk
    val energeticScore = maxOf(269, 240, 235, 236, 238, 242, 214, 215, 216, 212, 271, 274) // Dance, EDM, House, Techno, DnB, Trance, Rock, Metal, Punk, Hip hop, Happy, Exciting
    val moodyScore = maxOf(272, 275, 276, 246, 222, 230) // Sad, Angry, Scary, Blues, Soul, Jazz
    val energy = ((energeticScore * 1.4f - calmScore * 0.9f + 0.5f)).coerceIn(0f, 1f)

    val tags = buildSet {
        addAll(acousticFallbackTags)
        if (calmScore >= 0.08f || energy <= 0.35f) {
            add("calm"); add("chill")
            if (scores[266] >= 0.04f || scores[241] >= 0.08f || scores[248] >= 0.08f || energy <= 0.28f) add("sleep")
        }
        if (energeticScore >= 0.10f || energy >= 0.68f) {
            add("energetic")
            if (maxOf(269, 240, 235, 236, 238, 215, 216) >= 0.08f) add("workout")
            if (scores[271] >= 0.05f || scores[274] >= 0.05f) add("upbeat")
        }
        if (moodyScore >= 0.08f) add("moody")
        if (scores[272] >= 0.06f) add("sad")
        if (scores[138] >= 0.10f || scores[148] >= 0.12f) add("acoustic")
        if (maxOf(234, 235, 236, 238, 240, 242) >= 0.12f) add("electronic")
        if (maxOf(214, 215, 216) >= 0.12f) add("rock")
        if (scores[212] >= 0.12f) add("hiphop")
        if (scores[230] >= 0.12f) add("jazz")
        if (scores[232] >= 0.12f) add("classical")
    }
    return energy to tags
}

/** Decodes up to [maxSeconds] from the middle of [source] into 16 kHz mono float PCM in `[-1, 1]`. */
internal fun decodeAudioTo16kMono(source: File, maxSeconds: Int = 30): FloatArray? {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    return try {
        extractor.setDataSource(source.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null
        val fmt = extractor.getTrackFormat(track)
        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
        var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
        extractor.selectTrack(track)
        // Skip intro if the song is long enough so YAMNet hears the main musical body.
        val windowUs = maxSeconds * 1_000_000L
        val startUs = if (durationUs > windowUs * 2) (durationUs * 0.25).toLong() else 0L
        if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

        decoder = MediaCodec.createDecoderByType(mime).apply { configure(fmt, null, null, 0); start() }
        val maxOutSamples = maxSeconds * YAMNET_SAMPLE_RATE
        val out = FloatArray(maxOutSamples)
        var outCount = 0
        var phase = 0.0
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false

        while (!outDone && outCount < maxOutSamples) {
            if (!inDone) {
                val inIdx = decoder.dequeueInputBuffer(5_000)
                if (inIdx >= 0) {
                    val buf = decoder.getInputBuffer(inIdx)!!
                    buf.clear()
                    val size = extractor.readSampleData(buf, 0)
                    val pts = extractor.sampleTime
                    if (size < 0 || (durationUs > 0L && pts > startUs + windowUs + 1_000_000L)) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inDone = true
                    } else {
                        decoder.queueInputBuffer(inIdx, 0, size, pts, 0)
                        extractor.advance()
                    }
                }
            }
            val outIdx = decoder.dequeueOutputBuffer(info, 5_000)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val f = decoder.outputFormat
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
                outIdx >= 0 -> {
                    if (info.size > 0 && channels > 0 && rate > 0) {
                        val buf = decoder.getOutputBuffer(outIdx)!!
                        buf.order(ByteOrder.LITTLE_ENDIAN)
                        val step = rate.toDouble() / YAMNET_SAMPLE_RATE.toDouble()
                        val frames = info.size / (2 * channels)
                        while (phase < frames && outCount < maxOutSamples) {
                            val frame = phase.toInt()
                            var sum = 0f
                            val base = info.offset + frame * channels * 2
                            for (c in 0 until channels) sum += buf.getShort(base + c * 2) / 32768f
                            out[outCount++] = (sum / channels).coerceIn(-1f, 1f)
                            phase += step
                        }
                        phase -= frames
                        if (phase < 0.0) phase = 0.0
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
        }
        if (outCount < YAMNET_SAMPLE_RATE / 2) null else out.copyOf(outCount)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } finally {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        extractor.release()
    }
}

/** Lazy singleton loader for `assets/audio/yamnet-int8.onnx` on Riff+, matching [BeatModel]. */
internal object YamnetAudioModel {
    @Volatile private var runner: OrtYamnetRunner? = null
    @Volatile private var failed = false

    fun present(context: Context): Boolean =
        runCatching { Class.forName("ai.onnxruntime.OrtEnvironment") }.isSuccess &&
            runCatching { context.assets.open(YAMNET_MODEL_ASSET).close() }.isSuccess

    /** One at a time, and never while it is let go. */
    private val using = java.util.concurrent.locks.ReentrantLock()
    private var letGo: Thread? = null
    @Volatile private var usedAtMs = 0L
    /** Lets the model go, unless a song is being measured; the next one loads it again. */
    fun trim() { if (using.tryLock()) try { runner?.close(); runner = null } finally { using.unlock() } }
    private fun trimLater() {
        if (letGo?.isAlive == true) return
        letGo = Thread({
            while (true) {
                val left = usedAtMs + YAMNET_IDLE_MS - android.os.SystemClock.elapsedRealtime()
                if (left <= 0) { trim(); break }
                try { Thread.sleep(left) } catch (_: InterruptedException) { break }
            }
        }, "riff-yamnet-idle").apply { isDaemon = true; start() }
    }

    fun get(context: Context): OrtYamnetRunner? {
        runner?.let { return it }
        if (failed) return null
        return synchronized(this) {
            runner ?: run {
                val loaded = if (present(context)) {
                    runCatching { OrtYamnetRunner(context.assets.open(YAMNET_MODEL_ASSET).use { it.readBytes() }) }.getOrNull()
                } else null
                if (loaded == null) failed = true
                runner = loaded
                loaded
            }
        }
    }

    /** Computes a YAMNet 1024-D embedding + AudioSet mood tags for [audio], falling back to [AcousticFeatureEmbedding]. */
    fun embedAudioFile(
        context: Context,
        mediaId: String,
        audio: File,
        bpm: Double?,
        keyNumber: Int?,
        major: Boolean?,
        loudnessDb: Double?,
        structure: SongStructure?,
    ): AudioProfile {
        val acoustic = AcousticFeatureEmbedding.embed(mediaId, bpm, keyNumber, major, loudnessDb, structure)
        if (failed || !present(context)) return acoustic
        val wav = decodeAudioTo16kMono(audio) ?: return acoustic
        val res = using.withLock {
            runCatching { get(context)?.run(wav) }.getOrNull().also { usedAtMs = android.os.SystemClock.elapsedRealtime(); trimLater() }
        } ?: return acoustic
        val (yEnergy, tags) = yamnetMoodTags(res.scores, acoustic.moodTags)
        val combinedEnergy = ((yEnergy * 0.6f + acoustic.energy * 0.4f)).coerceIn(0f, 1f)
        return AudioProfile(mediaId, res.embedding, combinedEnergy, tags)
    }
}
