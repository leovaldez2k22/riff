package com.musicglass.personal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/*
 * Feature 20 (Riff+): Sing. A song on the phone (saved, or a file of the user's) is separated once with Deezer's
 * Spleeter 2-stems model (MIT, fetched on first use since 1.0, see [SingModelFile]), and its instrumental kept as 16-bit PCM at the song's
 * own rate and channels. While Sing is on, SingProcessor puts the instrumental in place of the song's samples, frame for
 * frame, so lyrics, seeking, speed and pitch all stay as they are; turning it off or on glides over 30 ms.
 */

/** Only debug builds carry it. */
internal const val SING_MODEL_ASSET = "sing/spleeter-2stems.onnx"
/**
 * The instrumentals kept: no size cap (owner, 9 November 2026); the least recently used go first only when the phone
 * would have less than [CACHE_KEEP_FREE_BYTES] free.
 */
internal const val SING_CACHE_BYTES = Long.MAX_VALUE
private const val SING_PREFS = "sing"
private const val SING_HEADER = 32
private const val SING_MAGIC = 0x52534E47 // "RSNG"
private const val SING_VERSION = 1

/** Why a preparation stopped short. */
internal enum class SingFailure { NotOnPhone, Unsupported, Hot, Failed }

/** The Spleeter model on ONNX Runtime, open for one preparation; memory-mapped from its file. */
internal class SingModel private constructor(context: Context) : SpectrogramMask, AutoCloseable {
    private val env = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
    // Mapped: ONNX Runtime reads the model from a direct buffer, without a 79 MB copy on the heap.
    private val session: OrtSession = SingModelFile.get(context).kept()?.let { file -> file.inputStream().use { session(it, 0, file.length()) } }
        ?: context.assets.openFd(SING_MODEL_ASSET).use { fd -> fd.createInputStream().use { session(it, fd.startOffset, fd.declaredLength) } }
    private fun session(stream: java.io.FileInputStream, from: Long, size: Long) = OrtSession.SessionOptions().use { opts ->
        opts.setCPUArenaAllocator(false)
        opts.setIntraOpNumThreads(2)
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        env.createSession(stream.channel.map(FileChannel.MapMode.READ_ONLY, from, size), opts)
    }
    private val shape = longArrayOf(1, SING_MODEL_FRAMES.toLong(), SING_MODEL_BINS.toLong(), 2)
    var check: () -> Unit = {}

    override fun mask(magnitudes: FloatArray): FloatArray {
        check()
        val started = android.os.SystemClock.elapsedRealtime()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(magnitudes), shape).use { input ->
            session.run(mapOf(session.inputNames.first() to input)).use { out ->
                val buffer = (out[0] as OnnxTensor).floatBuffer
                val mask = FloatArray(buffer.remaining()).also { buffer.get(it) }
                Log.i("RiffSing", "chunk in ${android.os.SystemClock.elapsedRealtime() - started} ms")
                return mask
            }
        }
    }

    override fun close() = session.close()

    companion object {
        /** Whether the model is here and its runtime too, without loading either. */
        fun present(context: Context): Boolean =
            runCatching { Class.forName("ai.onnxruntime.OrtEnvironment") }.isSuccess &&
                (SingModelFile.get(context).kept() != null || runCatching { context.assets.openFd(SING_MODEL_ASSET).close() }.isSuccess)

        fun open(context: Context) = SingModel(context)
    }
}

/** A kept instrumental, mapped: interleaved 16-bit samples at [rate] with [channels], [frames] long. */
internal class SingTrack(val mediaId: String, val rate: Int, val channels: Int, val frames: Long, val samples: ShortBuffer)

/** The instrumentals on the phone, in noBackupFilesDir/sing, one file each, the oldest used removed past [SING_CACHE_BYTES]. */
internal open class SingStore(private val dir: File, private val limit: Long = SING_CACHE_BYTES,
    private val keepFree: Long = CACHE_KEEP_FREE_BYTES, private val free: () -> Long = { dir.usableSpace }) {
    /** Bumped whenever an instrumental is added or removed, so the player and the screens look again. */
    val generation = MutableStateFlow(0)

    fun file(mediaId: String) = File(dir, sha256Hex(mediaId).take(32) + ".pcm")

    fun has(mediaId: String) = file(mediaId).isFile

    /** The instrumental for [mediaId], mapped, or null when there is none or it is unreadable (then it is removed). */
    open fun open(mediaId: String): SingTrack? {
        val file = file(mediaId).takeIf { it.isFile } ?: return null
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteBuffer.allocate(SING_HEADER).order(ByteOrder.LITTLE_ENDIAN)
                raf.channel.read(header, 0); header.flip()
                require(header.int == SING_MAGIC && header.int == SING_VERSION)
                val rate = header.int; val channels = header.int; val frames = header.long
                require(rate in 8_000..384_000 && channels in 1..2 && frames > 0 && SING_HEADER + frames * channels * 2 <= raf.length())
                val mapped = raf.channel.map(FileChannel.MapMode.READ_ONLY, SING_HEADER.toLong(), frames * channels * 2)
                // Asks the kernel to page the mapping in now, on this I/O thread, rather than under the audio callback (4.1.2).
                mapped.load()
                val data = mapped.order(ByteOrder.LITTLE_ENDIAN)
                file.setLastModified(System.currentTimeMillis())
                SingTrack(mediaId, rate, channels, frames, data.asShortBuffer())
            }
        } catch (e: Exception) {
            file.delete(); null
        }
    }

    /** Writes an instrumental through [write] into a part file, then puts it in place and trims the store. */
    fun put(mediaId: String, rate: Int, channels: Int, write: (BufferedOutputStream) -> Long): Boolean {
        dir.mkdirs()
        val part = File(dir, file(mediaId).name + ".part")
        try {
            val frames = BufferedOutputStream(FileOutputStream(part), 1 shl 16).use { out ->
                out.write(ByteArray(SING_HEADER))
                write(out)
            }
            if (frames <= 0) { part.delete(); return false }
            RandomAccessFile(part, "rw").use { raf ->
                raf.write(ByteBuffer.allocate(SING_HEADER).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(SING_MAGIC).putInt(SING_VERSION).putInt(rate).putInt(channels).putLong(frames).array())
                raf.fd.sync()
            }
            if (!part.renameTo(file(mediaId))) { part.delete(); return false }
            trim(keep = file(mediaId))
            generation.value++
            return true
        } catch (e: Exception) {
            part.delete(); throw e
        }
    }

    fun remove(mediaId: String) { if (file(mediaId).delete()) generation.value++ }
    /** Settings' Clear: every instrumental goes; songs prepare again when Sing is next used. */
    fun clear() { dir.listFiles()?.forEach { it.delete() }; generation.value++ }

    /** Bytes kept now. */
    fun size(): Long = dir.listFiles()?.filter { it.name.endsWith(".pcm") }?.sumOf { it.length() } ?: 0

    private fun trim(keep: File) {
        val files = dir.listFiles()?.filter { it.name.endsWith(".pcm") || it.name.endsWith(".part") }.orEmpty().sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= limit && free() >= keepFree) break
            if (f == keep) continue
            total -= f.length(); f.delete()
        }
    }

    companion object {
        @Volatile private var instance: SingStore? = null
        fun get(context: Context): SingStore = instance ?: synchronized(this) {
            instance ?: SingStore(File(context.applicationContext.noBackupFilesDir, "sing")).also { instance = it }
        }
    }
}

/** Whether Sing is on: kept across songs and restarts, read by the player on its own thread. */
internal object SingSwitch {
    @Volatile var on = false
        private set

    fun load(context: Context) { on = context.getSharedPreferences(SING_PREFS, Context.MODE_PRIVATE).getBoolean("on", false) }
    fun set(context: Context, value: Boolean) {
        on = value
        context.getSharedPreferences(SING_PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", value).apply()
    }

    @androidx.annotation.VisibleForTesting internal fun setForTest(value: Boolean) { on = value }
}

/** Whether the phone is too hot to go on separating: only at SEVERE, since the user asked for this song now. */
internal fun singTooHot(context: Context): Boolean =
    (context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE

private class SingStopped : Exception()

/**
 * Separates [mediaId]'s vocals from the rest and keeps its instrumental. [progress] gets 0 to 1 by the song's
 * [durationMs] (when known). Null when it is kept, else why not.
 */
internal suspend fun prepareSing(context: Context, mediaId: String, durationMs: Long, progress: (Float) -> Unit): SingFailure? {
    // A streamed song is read from the music cache once the player has loaded all of it (owner, 9 November 2026).
    val streamed = if (djSource(context, mediaId) == null) wholeStreamedSong(context, mediaId) ?: return SingFailure.NotOnPhone else null
    val source = streamed?.let(Uri::fromFile) ?: djSource(context, mediaId) ?: return SingFailure.NotOnPhone
    val job = coroutineContext
    val started = android.os.SystemClock.elapsedRealtime()
    // The decoder turns any exception but cancellation into "not decoded", so a stop records its reason first.
    var failure: SingFailure? = null
    fun stop(why: SingFailure): Nothing { failure = why; throw SingStopped() }
    var rate = 0; var channels = 0; var frames = 0L
    var chain: SingChain? = null
    var out: BufferedOutputStream? = null
    val tmp = File(context.cacheDir, "sing-${System.nanoTime()}.raw")
    val ok = try {
        SingModel.open(context).use { model ->
            model.check = { job.ensureActive(); if (singTooHot(context)) stop(SingFailure.Hot) }
            val decoded = TrackAnalysis.window(context, source, 0.0, 24L * 3_600_000) { r, c, _ ->
                rate = r; channels = c
                if (c > 2) stop(SingFailure.Unsupported)
                val stream = BufferedOutputStream(FileOutputStream(tmp), 1 shl 16).also { out = it }
                val built = SingChain(model, r, c) { pcm, n -> writePcm16(stream, pcm, n); frames += n / c }.also { chain = it }
                val total = if (durationMs > 0) durationMs * r / 1000 else 0L
                var fed = 0L
                PcmSink { samples, count ->
                    built.feed(samples, count)
                    fed += count / c
                    if (total > 0) progress((fed.toFloat() / total).coerceIn(0f, .99f))
                }
            }
            if (decoded == null || failure != null) return@use false
            chain?.finish()
            out?.close(); out = null
            frames > 0 && SingStore.get(context).put(mediaId, rate, channels) { o -> tmp.inputStream().use { it.copyTo(o, 1 shl 16) }; frames }
        }
    } catch (e: SingStopped) {
        false
    } finally {
        runCatching { out?.close() }
        tmp.delete()
        streamed?.delete()
    }
    job.ensureActive()
    Log.i("RiffSing", "${if (ok) "kept" else "not kept ($failure)"} in ${android.os.SystemClock.elapsedRealtime() - started} ms")
    if (ok) progress(1f)
    return if (ok) null else failure ?: SingFailure.Failed
}

/** Whether [mediaId] is a streamed song the music cache holds whole, so Sing can prepare it. */
internal fun streamedWhole(context: Context, mediaId: String): Boolean =
    mediaId.startsWith("yt:") && MusicDiskCache.playable(context, OfflineMusicStore.get(context).currentScope, mediaId.removePrefix("yt:"),
        AppContainer.get(context).provider.streamQualityName())?.second == CachedPart.Whole

/** A streamed song copied whole out of the music cache for one preparation, or null when it is not all there yet. */
internal fun wholeStreamedSong(context: Context, mediaId: String): File? {
    if (!mediaId.startsWith("yt:")) return null
    val into = File(context.cacheDir, "sing-source-${System.nanoTime()}")
    val ok = MusicDiskCache.copyWhole(context, OfflineMusicStore.get(context).currentScope, mediaId.removePrefix("yt:"),
        AppContainer.get(context).provider.streamQualityName(), into)
    return if (ok) into else { into.delete(); null }
}

private fun writePcm16(out: BufferedOutputStream, pcm: FloatArray, n: Int) {
    val bytes = ByteArray(n * 2)
    for (i in 0 until n) {
        val s = (pcm[i] * 32768f).roundToInt().coerceIn(-32768, 32767)
        bytes[2 * i] = s.toByte(); bytes[2 * i + 1] = (s shr 8).toByte()
    }
    out.write(bytes)
}

/**
 * The song's own rate and channels → 44.1 kHz stereo → Spleeter → back to its rate and channels: what goes in at the
 * song's rate comes out at it, as many frames (give or take the resampler's rounding), in [out] as interleaved floats.
 */
internal class SingChain(model: SpectrogramMask, rate: Int, private val channels: Int, out: (FloatArray, Int) -> Unit) {
    private val back = Resampler(SING_RATE, rate, channels, out)
    private val separator = SingSeparator(model) { stereo, n ->
        if (channels == 2) back.feed(stereo, n)
        else { val mono = FloatArray(n / 2) { (stereo[2 * it] + stereo[2 * it + 1]) / 2 }; back.feed(mono, mono.size) }
    }
    private val to44 = Resampler(rate, SING_RATE, 2) { stereo, n -> separator.feed(stereo, n) }

    init { require(channels in 1..2) }

    fun feed(samples: ShortArray, count: Int) {
        val frames = count / channels
        val stereo = FloatArray(frames * 2)
        for (f in 0 until frames) {
            val l = samples[f * channels] / 32768f
            stereo[2 * f] = l; stereo[2 * f + 1] = if (channels == 2) samples[f * 2 + 1] / 32768f else l
        }
        to44.feed(stereo, stereo.size)
    }

    fun finish() { to44.finish(); separator.finish(); back.finish() }
}

/** Where a preparation stands, for the panel: running (with progress, null while unknown), or how it ended. */
internal data class SingJob(val mediaId: String, val progress: Float?, val failure: SingFailure? = null, val running: Boolean = true)

/**
 * The one preparation at a time; it carries on if the panel closes. A stopped preparation can still be inside the model
 * (it leaves at the next chunk), so the next one waits on [gate] before it starts its own, and only the preparation
 * that is current may write [state]: a late end of the stopped one never clears the next song's progress.
 */
internal object SingWork {
    val state = MutableStateFlow<SingJob?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val gate = Mutex()
    private val current = AtomicInteger()
    private var job: Job? = null
    /** The heavy part; tests replace it. */
    @Volatile internal var prepare: suspend (Context, String, Long, (Float) -> Unit) -> SingFailure? = ::prepareSing

    @Synchronized fun start(context: Context, mediaId: String, durationMs: Long) {
        if (state.value?.running == true) return
        val mine = current.incrementAndGet()
        fun publish(value: SingJob?) { synchronized(this) { if (current.get() == mine) state.value = value } }
        val app = context.applicationContext
        val work = prepare
        publish(SingJob(mediaId, if (durationMs > 0) 0f else null))
        job = scope.launch {
            gate.withLock {
                ensureActive()
                val thread = Process.myTid()
                val priority = Process.getThreadPriority(thread)
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                try {
                    val failure = suspendCatching { work(app, mediaId, durationMs) { p -> if (durationMs > 0) publish(SingJob(mediaId, p)) } }
                        .getOrElse { Log.w("RiffSing", "failed", it); SingFailure.Failed }
                    publish(SingJob(mediaId, 1f, failure, running = false))
                } finally {
                    Process.setThreadPriority(priority)
                }
            }
        }.also { it.invokeOnCompletion { cause -> if (cause is kotlinx.coroutines.CancellationException) publish(null) } }
    }

    @Synchronized fun cancel() { current.incrementAndGet(); job?.cancel(); job = null; state.value = null }
}

/**
 * First in Riff+'s chain: while Sing is on and the song playing has a kept instrumental, its samples in place of the
 * song's. It learns which song and where from each flush (Media3 hands every processor the timeline, the period and
 * the position of the first sample after it) and counts frames from there. Past the instrumental's end, for another
 * format, or with Sing off, the song passes through untouched.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class SingProcessor(private val store: () -> SingStore?) : BaseAudioProcessor() {
    private var mediaId: String? = null
    private var frame = 0L
    /**
     * Instrumentals opened on I/O (4.1.2), by media id: the song playing and the ones that may follow it, so a gapless
     * join finds the next one ready. The audio thread only reads this; hashing, opening, the header, the mapping and the
     * file's date all happen in [loader]. Kept for one store generation.
     */
    private val opened = java.util.concurrent.ConcurrentHashMap<String, SingTrack>()
    private val missing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val loading = java.util.concurrent.ConcurrentHashMap<String, Job>()
    @Volatile private var openedGeneration = -1
    private var wanted: List<String> = emptyList()
    private val loader = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** 0 = the song, 1 = its instrumental; glides toward Sing's switch. */
    private var mix = 0f
    /** Phase 2.2: 0 = dry, 1 = vocal clarity stem mix; glides smoothly over 30 ms. */
    private var clarityMix = 0f
    /** True while this processor is actively using a prepared Sing track (karaoke or stem vocal clarity). */
    @Volatile var usingStems = false; private set

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val ids = runCatching {
            val timeline = streamMetadata.timeline; val uid = streamMetadata.periodUid
            if (uid == null || timeline.isEmpty) emptyList()
            else {
                val window = Timeline.Window()
                val index = timeline.getPeriodByUid(uid, Timeline.Period()).windowIndex
                // The song after this one in either order: the processor is not told whether shuffle is on.
                val next = listOf(false, true).map { shuffled -> timeline.getNextWindowIndex(index, androidx.media3.common.Player.REPEAT_MODE_OFF, shuffled) }
                (listOf(index) + next).filter { it != C.INDEX_UNSET }.map { timeline.getWindow(it, window).mediaItem.mediaId }.distinct()
            }
        }.getOrDefault(emptyList())
        mediaId = ids.firstOrNull()
        val rate = inputAudioFormat.sampleRate
        frame = if (rate > 0) (streamMetadata.positionOffsetUs.coerceAtLeast(0) * rate + 500_000) / 1_000_000 else 0
        wanted = ids
        if (SingSwitch.on || VocalClaritySettings.current != VocalClarityLevel.Off) prepare()
        mix = if (SingSwitch.on && usable() != null) 1f else 0f
        clarityMix = if (!SingSwitch.on && VocalClaritySettings.current != VocalClarityLevel.Off && usable() != null) 1f else 0f
    }

    override fun onReset() {
        mediaId = null; wanted = emptyList(); frame = 0; mix = 0f; clarityMix = 0f; usingStems = false
        loading.values.forEach { it.cancel() }; loading.clear()
    }

    fun release() { onReset(); loader.cancel() }

    /**
     * Starts opening whatever [wanted] needs and is not open yet. Never waits: it only launches work on [loader]. A
     * track that is not ready yet plays the song itself, and the instrumental glides in when it is.
     */
    private fun prepare() {
        val s = store() ?: return
        val generation = s.generation.value
        if (generation != openedGeneration) {
            opened.clear(); missing.clear()
            loading.values.forEach { it.cancel() }; loading.clear()
            openedGeneration = generation
        }
        opened.keys.retainAll(wanted.toSet())
        for (id in wanted) {
            if (opened.containsKey(id) || id in missing || loading.containsKey(id)) continue
            val job = loader.launch(start = CoroutineStart.LAZY) {
                val self = coroutineContext[Job]
                try {
                    val track = s.open(id)
                    // A generation that moved meanwhile (an instrumental added or removed) is opened again next time.
                    if (s.generation.value == generation && openedGeneration == generation) {
                        if (track != null) opened[id] = track else missing += id
                    }
                } finally { if (self != null) loading.remove(id, self) }
            }
            loading[id] = job
            job.start()
        }
    }

    /** The preparations still running; for tests. */
    internal fun preparing(): List<Job> = loading.values.toList()

    private fun usable(): SingTrack? {
        val id = mediaId ?: return null
        val s = store() ?: return null
        if (s.generation.value != openedGeneration ||
            ((SingSwitch.on || VocalClaritySettings.current != VocalClarityLevel.Off) &&
                !opened.containsKey(id) && id !in missing && !loading.containsKey(id))) {
            prepare()
        }
        return opened[id]?.takeIf { it.rate == inputAudioFormat.sampleRate && it.channels == inputAudioFormat.channelCount }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val frames = bytes / (2 * channels)
        val out = replaceOutputBuffer(bytes)
        val wantSing = if (SingSwitch.on) 1f else 0f
        val clarityLevel = if (SingSwitch.on) VocalClarityLevel.Off else VocalClaritySettings.current
        val wantClarity = if (clarityLevel != VocalClarityLevel.Off) 1f else 0f
        val needStems = wantSing > 0f || mix > 0f || wantClarity > 0f || clarityMix > 0f
        val instrumental = if (needStems) usable() else null
        if (instrumental == null || (wantSing == 0f && mix == 0f && wantClarity == 0f && clarityMix == 0f)) {
            usingStems = false
            out.put(inputBuffer); out.flip(); frame += frames
            if (instrumental == null) { mix = 0f; clarityMix = 0f }
            return
        }
        usingStems = true
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN); out.order(ByteOrder.LITTLE_ENDIAN)
        val step = 1f / (.03f * inputAudioFormat.sampleRate)
        val samples = instrumental.samples
        val vocalGain = clarityLevel.linearVocalGain
        for (f in 0 until frames) {
            mix = if (mix < wantSing) minOf(wantSing, mix + step) else maxOf(wantSing, mix - step)
            clarityMix = if (clarityMix < wantClarity) minOf(wantClarity, clarityMix + step) else maxOf(wantClarity, clarityMix - step)
            val at = frame + f
            val inside = at < instrumental.frames
            for (c in 0 until channels) {
                val original = inputBuffer.short
                val value = if (inside) {
                    val replaced = samples.get((at * channels + c).toInt())
                    if (mix > 0f) {
                        (original + (replaced - original) * mix).roundToInt().coerceIn(-32768, 32767).toShort()
                    } else {
                        mixStemVocalClarity(original, replaced, vocalGain, clarityMix)
                    }
                } else original
                out.putShort(value)
            }
        }
        frame += frames
        out.flip()
    }
}

/**
 * Automix plan 2.6: a window's vocals as the song less its kept instrumental ([track], at the song's own rate and
 * channels), from [startMs] of the song, as the window is decoded: the mono mix's power per 100 ms block, in dB.
 * Past the instrumental's end there are no blocks. A window's stated start can be off by a little: after a seek, the
 * phone's Opus decoder labels the WebM blocks 1 ms past the samples Sing counted from the song's start (measured 20 Nov,
 * `SingVocalAlignmentDeviceTest`), and 1 ms left the instrumental in the lane. So the first second is held, and the
 * instrumental is read from the place within [VOCAL_ALIGN_REACH_MS] that leaves the least of it.
 */
internal class StemVocalReader(private val track: SingTrack, startMs: Long) : VocalReader {
    private val start = startMs * track.rate / 1_000
    private var frame = start
    private val blockFrames = (track.rate * ENVELOPE_BLOCK_MS / 1_000).toInt().coerceAtLeast(1)
    private var inBlock = 0; private var sum = 0.0
    private val levels = ArrayList<Float>()
    private val held = ShortArray(track.rate * track.channels)
    private var holding = 0 // samples held for the alignment; -1 once aligned

    override fun add(samples: ShortArray, count: Int) {
        if (holding < 0) return read(samples, count)
        val take = minOf(count, held.size - holding)
        System.arraycopy(samples, 0, held, holding, take); holding += take
        if (holding < held.size) return
        align()
        if (take < count) read(samples.copyOfRange(take, count), count - take)
    }

    override fun levelsDb(): FloatArray { if (holding > 0) align(); return levels.toFloatArray() }

    /** The instrumental's mono sample at [f], silence outside it. */
    private fun instrumental(f: Long): Double {
        if (f < 0 || f >= track.frames) return .0
        var v = .0
        for (c in 0 until track.channels) v += track.samples.get((f * track.channels + c).toInt()) / 32768.0
        return v / track.channels
    }

    private fun align() {
        val channels = track.channels; val n = holding / channels
        val song = DoubleArray(n) { f -> var v = .0; for (c in 0 until channels) v += held[f * channels + c] / 32768.0; v / channels }
        val reach = (track.rate * VOCAL_ALIGN_REACH_MS / 1_000).toInt()
        val inst = DoubleArray(n + 2 * reach) { instrumental(start - reach + it) }
        fun leftover(s: Int): Double { var e = .0; for (f in 0 until n) { val d = song[f] - inst[f + reach + s]; e += d * d }; return e }
        val atZero = leftover(0)
        var best = 0; var bestE = atZero
        for (s in -reach..reach) { val e = leftover(s); if (e < bestE) { bestE = e; best = s } }
        // Nothing to go by (silence, or a sound that repeats): the stated place.
        if (bestE > atZero * .5) best = 0
        frame = start + best
        val count = holding; holding = -1
        read(held, count)
    }

    private fun read(samples: ShortArray, count: Int) {
        val channels = track.channels
        var i = 0
        while (i + channels <= count) {
            if (frame >= track.frames) return
            var v = 0.0
            for (c in 0 until channels) v += (samples[i + c] - (if (frame < 0) 0 else track.samples.get((frame * channels + c).toInt()))) / 32768.0
            v /= channels; sum += v * v
            i += channels; frame++
            if (++inBlock == blockFrames) {
                levels += if (sum / inBlock <= 1e-12) -120f else (10 * kotlin.math.log10(sum / inBlock)).toFloat()
                inBlock = 0; sum = 0.0
            }
        }
    }
}

/** 2.6: how far a window's stated start may be from the instrumental's frames, either way. */
internal const val VOCAL_ALIGN_REACH_MS = 3
