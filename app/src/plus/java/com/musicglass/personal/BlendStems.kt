package com.musicglass.personal

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt

/** Automix plan 4.4: decoded before and after each window, for Spleeter's edges and a blend that starts off its plan. */
internal const val STEM_PAD_MS = 1_000L
/** 4.4: longer blends are left alone; two windows of this and their pads are about 15 s of Spleeter and 20 MB. */
internal const val STEM_MAX_BLEND_MS = 24_000L
/** Shares of the blend: the outgoing vocals are gone by the first; the incoming ones come in from the second to the third. */
internal const val STEM_OUT_GONE = .4
internal const val STEM_IN_FROM = .5
internal const val STEM_IN_FULL = .9
/**
 * Whether the incoming song's vocals are held back too. Owner's blind listen, 22 Nov: a tie with today's blend; the
 * outgoing fade was liked, and the pair rated best was the one whose incoming singer was barely held. So the incoming
 * song keeps its vocals and its window is not separated (half the work); true brings the hold back.
 */
internal const val STEM_INCOMING = false
/** How far the played samples are looked for in the decoded ones: the 1 ms Opus offset after a seek (2.6), and more. */
/** 4.4: a window's first frames are a cold decode; the match with playback is judged after them (inside the pad). */
internal const val STEM_SETTLE_MS = 200L
internal const val STEM_ALIGN_REACH_MS = 5
/** Played and decoded samples further apart than this (the difference's level against the played one) are not the same. */
internal const val STEM_MATCH_DB = -20.0
/** Mean square, in 16-bit units, under which samples are too quiet to line up or to judge: about −50 dBFS. */
internal const val STEM_QUIET = 1e4
private const val STEM_ALIGN_FRAMES = 2_048

/** One song's window around a blend: the decoded samples and their vocals (the samples less Spleeter's instrumental). */
internal class StemWindow(val mediaId: String, val rate: Int, val channels: Int, startMs: Long, val original: ShortArray, val vocals: ShortArray) {
    val startFrame = startMs * rate / 1_000
    val frames get() = original.size / channels
    val startUs get() = startFrame * 1_000_000 / rate
    val endUs get() = (startFrame + frames) * 1_000_000 / rate
}

/** How much of a song's vocals stays at [us] of its own time, in a blend over [lengthUs] from [startUs] of it. */
internal fun stemVocalGain(outgoing: Boolean, us: Double, startUs: Long, lengthUs: Long): Float {
    val share = (us - startUs) / lengthUs.coerceAtLeast(1)
    fun rise(x: Double) = (.5 - .5 * cos(PI * x.coerceIn(0.0, 1.0))).toFloat()
    return if (outgoing) 1f - rise(share / STEM_OUT_GONE) else rise((share - STEM_IN_FROM) / (STEM_IN_FULL - STEM_IN_FROM))
}

/**
 * The shift within ±[reach] frames at which [window]'s decoded samples best match [count] played samples (interleaved)
 * that would be its frames from [from], and the difference's level against the played samples' in dB. Null when they
 * are too quiet to tell or the window does not hold them.
 */
internal fun stemShift(window: StemWindow, played: ShortArray, count: Int, from: Long, reach: Int): Pair<Int, Double>? {
    val ch = window.channels
    val n = minOf(count / ch, STEM_ALIGN_FRAMES)
    if (n <= 0) return null
    // Every shift within the reach must fit, or a buffer across the window's edge is judged on the wrong ones only.
    // Nor in the window's first [STEM_SETTLE_MS]: its decode starts cold at the seek (Opus has no pre-roll there), so
    // those frames are not yet the song (phone, 22 Nov: every outgoing window, judged there, was refused at -5 dB).
    if (from - reach < STEM_SETTLE_MS * window.rate / 1_000 || from + reach + n > window.frames) return null
    var energy = .0
    val mono = DoubleArray(n) { f -> var v = .0; for (c in 0 until ch) v += played[f * ch + c]; (v / ch).also { energy += it * it } }
    if (energy / n < STEM_QUIET) return null
    var best = 0; var bestE = Double.MAX_VALUE
    for (s in -reach..reach) {
        val base = from + s
        if (base < 0 || base + n > window.frames) continue
        var e = .0
        for (f in 0 until n) {
            val at = ((base + f) * ch).toInt()
            var v = .0
            for (c in 0 until ch) v += window.original[at + c]
            val d = mono[f] - v / ch
            e += d * d
            if (e >= bestE) break
        }
        if (e < bestE) { bestE = e; best = s }
    }
    if (bestE == Double.MAX_VALUE) return null
    return best to 10 * log10(maxOf(bestE, 1e-9) / energy)
}

/** A window in use for the blend now playing: its song's lane span, and what the processor found, for the event log. */
internal class StemArm(val window: StemWindow, val outgoing: Boolean, val startUs: Long, val lengthUs: Long) {
    @Volatile var shiftFrames: Int? = null
    @Volatile var residualDb: Double? = null
    @Volatile var failed: String? = null
    @Volatile var appliedFrames = 0L
}

/**
 * Automix plan 4.4 (Riff+): a blend whose two songs would sing over each other. Its two windows are separated with Sing's
 * model a minute ahead, in memory; the lanes hook arms them when the blend starts, and [StemLaneProcessor], in both
 * songs' chains, takes the outgoing song's vocals away first ([STEM_INCOMING]: the incoming one's are left as they are).
 */
internal class BlendStems(private val context: Context, private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
    private class Prepared(val key: String, val outgoing: StemWindow?, val incoming: StemWindow?)
    @Volatile private var key: String? = null
    @Volatile private var ready: Prepared? = null
    @Volatile private var armed: List<StemArm> = emptyList()
    private var job: Job? = null
    private var lateNoted = false
    @Volatile private var log: (String) -> Unit = {}
    /** Why the phone will not separate now, or null; tests replace it. */
    internal var refusal: () -> String? = {
        when {
            SingSwitch.on -> "sing"
            SingWork.state.value?.running == true -> "busy"
            singTooHot(context) -> "hot"
            !SingModel.present(context) -> "model"
            else -> null
        }
    }
    /** The separation of one window; tests replace it. */
    internal var separate: suspend (item: MediaItem, durationMs: Long, head: Boolean, fromMs: Long, lengthMs: Long) -> StemWindow? = ::separateWindow

    fun armedFor(mediaId: String?, rate: Int, channels: Int): StemArm? {
        if (mediaId == null) return null
        for (a in armed) if (a.window.mediaId == mediaId && a.window.rate == rate && a.window.channels == channels) return a
        return null
    }

    @Synchronized fun prepare(outgoing: MediaItem, outgoingDurationMs: Long, incoming: MediaItem, plan: SmartPlan, log: (String) -> Unit) {
        val k = "${outgoing.mediaId}|${incoming.mediaId}|${plan.startMs}|${plan.endMs}|${plan.incomingStartMs}"
        if (k == key) return
        this.log = log
        job?.cancel(); job = null; ready = null; key = k; lateNoted = false
        val why = when {
            outgoing.mediaId == incoming.mediaId -> "same"
            plan.blendMs > STEM_MAX_BLEND_MS -> "long"
            else -> refusal()
        }
        if (why != null) { log("blend_stems why=$why"); return }
        val length = plan.blendMs + 2 * STEM_PAD_MS
        val incomingDurationMs = incoming.mediaMetadata.durationMs ?: 0L
        job = scope.launch {
            val began = SystemClock.elapsedRealtime()
            val out = separate(outgoing, outgoingDurationMs, false, plan.startMs - STEM_PAD_MS, length)
            val inc = if (out == null || !STEM_INCOMING) null else separate(incoming, incomingDurationMs, true, (plan.incomingStartMs - STEM_PAD_MS).coerceAtLeast(0), length)
            coroutineContext.ensureActive()
            if (out == null || (STEM_INCOMING && inc == null)) {
                if (key == k) log("blend_stems why=${if (singTooHot(context)) "hot" else "source"} part=${if (out == null) "out" else "in"}")
                return@launch
            }
            synchronized(this@BlendStems) { if (key != k) return@launch; ready = Prepared(k, out, inc) }
            log("blend_stems_ready ms=${SystemClock.elapsedRealtime() - began} out_ms=${out.frames * 1_000L / out.rate}" + (inc?.let { " in_ms=${it.frames * 1_000L / it.rate}" } ?: ""))
        }
    }

    /** The lanes hook: a blend's lanes arm its windows; both null, the blend is over. */
    @Synchronized fun lanes(outgoing: BlendLanes?, incoming: BlendLanes?) {
        if (outgoing == null && incoming == null) { disarm(); return }
        val r = ready
        if (r == null || r.key != key) {
            if (job?.isActive == true && !lateNoted) { lateNoted = true; log("blend_stems why=late") }
            return
        }
        val list = armed.toMutableList()
        fun add(lane: BlendLanes?, window: StemWindow?, out: Boolean) {
            if (lane == null || window == null || list.any { it.outgoing == out }) return
            val length = (lane.gain.size - 1) * lane.stepUs
            val needed = lane.startUs + if (out) length else (length * STEM_IN_FULL).toLong()
            if (lane.startUs < window.startUs || needed > window.endUs + 50_000) { log("blend_stems part=${part(out)} why=moved"); return }
            list += StemArm(window, out, lane.startUs, length)
        }
        add(outgoing, r.outgoing, true); add(incoming, r.incoming, false)
        armed = list
    }

    private fun disarm() {
        val list = armed
        if (list.isEmpty()) return
        armed = emptyList(); ready = null; key = null
        for (a in list) {
            val fields = StringBuilder("blend_stems part=${part(a.outgoing)} applied=${a.appliedFrames > 0} ms=${a.appliedFrames * 1_000 / a.window.rate}")
            a.shiftFrames?.let { fields.append(" shift_frames=$it") }
            a.residualDb?.let { fields.append(" residual_db=").append(String.format(Locale.ROOT, "%.1f", it)) }
            a.failed?.let { fields.append(" why=$it") }
            log(fields.toString())
        }
    }

    /** The running separation, for tests. */
    internal fun preparing(): Job? = job

    @Synchronized fun release() { job?.cancel(); job = null; armed = emptyList(); ready = null; key = null }

    private fun part(outgoing: Boolean) = if (outgoing) "out" else "in"

    /** [lengthMs] of [item] from [fromMs], from the file or the music cache as the analysis reads it, separated. */
    private suspend fun separateWindow(item: MediaItem, durationMs: Long, head: Boolean, fromMs: Long, lengthMs: Long): StemWindow? {
        val job = coroutineContext[Job]
        val original = ShortList(); val instrumental = ShortList()
        var rate = 0; var channels = 0; var startMs = 0L
        return SingModel.open(context).use { model ->
            // An exception in the sink or the model is "not decoded" to the decoder; cancellation is checked again after.
            model.check = { job?.ensureActive(); if (singTooHot(context)) throw IllegalStateException("hot") }
            var chain: SingChain? = null
            val sink: (Int, Int, Long) -> PcmSink = { r, c, at ->
                check(c in 1..2)
                rate = r; channels = c; startMs = at
                val built = SingChain(model, r, c) { pcm, n -> instrumental.addFloats(pcm, n) }.also { chain = it }
                PcmSink { samples, count -> original.add(samples, count); built.feed(samples, count) }
            }
            val known = durationMs.takeIf { it > 0 }
            val local = TrackAnalysis.localSource(context, item)
            val decoded = when {
                local != null -> TrackAnalysis.span(context, local, fromMs, lengthMs, sink)
                else -> (if (head) TrackAnalysis.cachedHead(context, item, durationMs) else TrackAnalysis.cachedSource(context, item, durationMs))
                    ?.let { TrackAnalysis.span(context, it, known, fromMs, lengthMs, false, sink) }
                    ?: if (head) TrackAnalysis.cachedPrefix(context, item, TrackAnalysis.cachedPrefixBytes(context, item))
                        ?.let { TrackAnalysis.span(context, it, known, fromMs, lengthMs, true, sink) } else null
            }
            coroutineContext.ensureActive()
            val built = chain
            if (decoded == null || built == null) return@use null
            built.finish()
            val n = minOf(original.size, instrumental.size) / channels * channels
            if (n == 0) return@use null
            val samples = original.toArray(n)
            val vocals = ShortArray(n) { i -> (samples[i] - instrumental[i]).coerceIn(-32768, 32767).toShort() }
            StemWindow(item.mediaId, rate, channels, startMs, samples, vocals)
        }
    }
}

/** A growable array of 16-bit samples. */
internal class ShortList {
    private var data = ShortArray(1 shl 16)
    var size = 0; private set
    operator fun get(i: Int) = data[i]
    private fun room(n: Int) { if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n)) }
    fun add(samples: ShortArray, count: Int) { room(count); System.arraycopy(samples, 0, data, size, count); size += count }
    fun addFloats(samples: FloatArray, count: Int) {
        room(count)
        for (i in 0 until count) data[size + i] = (samples[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
        size += count
    }
    fun toArray(n: Int = size): ShortArray = data.copyOf(n)
}

/**
 * 4.4: in each song's chain, after Sing: while a blend's window is armed for the song playing, takes (1 − g) of its
 * vocals away, g from [stemVocalGain]. It lines the played samples up with the window's decoded ones on the first
 * buffer loud enough, and stops, gliding back over 30 ms, when they drift apart.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class StemLaneProcessor(private val stems: BlendStems) : BaseAudioProcessor() {
    private var mediaId: String? = null
    private var frame = 0L
    private var arm: StemArm? = null
    private var shift: Int? = null
    private var gain = 1f
    private var samples = ShortArray(0)
    private var heardE = .0; private var residualE = .0; private var heardFrames = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        mediaId = runCatching {
            val uid = streamMetadata.periodUid
            if (uid == null || streamMetadata.timeline.isEmpty) null else {
                val timeline = streamMetadata.timeline
                timeline.getWindow(timeline.getPeriodByUid(uid, Timeline.Period()).windowIndex, Timeline.Window()).mediaItem.mediaId
            }
        }.getOrNull()
        val rate = inputAudioFormat.sampleRate
        frame = if (rate > 0) (streamMetadata.positionOffsetUs.coerceAtLeast(0) * rate + 500_000) / 1_000_000 else 0
        arm = null; shift = null; gain = 1f
    }

    override fun onReset() { mediaId = null; frame = 0; arm = null; shift = null; gain = 1f }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val ch = inputAudioFormat.channelCount; val rate = inputAudioFormat.sampleRate
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val frames = bytes / (2 * ch)
        val out = replaceOutputBuffer(bytes)
        val current = stems.armedFor(mediaId, rate, ch)
        if (current != null && current !== arm) { arm = current; shift = null; heardE = .0; residualE = .0; heardFrames = 0 }
        val a = current ?: arm?.takeIf { gain < 1f }
        if (a == null) { arm = null; out.put(inputBuffer); out.flip(); frame += frames; return }
        val n = frames * ch
        if (samples.size < n) samples = ShortArray(n)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples, 0, n)
        inputBuffer.position(inputBuffer.limit())
        out.order(ByteOrder.LITTLE_ENDIAN)
        val w = a.window
        val from = frame - w.startFrame
        if (current != null && shift == null && a.failed == null) {
            stemShift(w, samples, n, from, STEM_ALIGN_REACH_MS * rate / 1_000)?.let { (s, db) ->
                a.residualDb = db
                if (db <= STEM_MATCH_DB) { shift = s; a.shiftFrames = s } else a.failed = "mismatch"
            }
        }
        val usable = current != null && shift != null && a.failed == null
        val step = 1f / (.03f * rate)
        val s = shift ?: 0
        for (f in 0 until frames) {
            val at = from + f + s
            val inside = at >= 0 && at < w.frames
            val target = if (usable) stemVocalGain(a.outgoing, (frame + f) * 1e6 / rate, a.startUs, a.lengthUs) else 1f
            gain = if (gain < target) minOf(target, gain + step) else maxOf(target, gain - step)
            val base = (at * ch).toInt()
            for (c in 0 until ch) {
                val p = samples[f * ch + c]
                if (usable && inside) { val d = (p - w.original[base + c]).toDouble(); residualE += d * d; heardE += p.toDouble() * p }
                val v = if (gain < 1f && inside) (p - (1f - gain) * w.vocals[base + c]).roundToInt().coerceIn(-32768, 32767).toShort() else p
                out.putShort(v)
            }
            if (gain < 1f && inside) a.appliedFrames++
            if (usable && inside && ++heardFrames >= rate / 5) judge(a, ch)
        }
        frame += frames
        out.flip()
    }

    /** Each 200 ms heard: the played samples still the decoded ones, or the window stops. */
    private fun judge(a: StemArm, channels: Int) {
        if (heardE / (heardFrames * channels) >= STEM_QUIET) {
            val db = 10 * log10(maxOf(residualE, 1e-9) / heardE)
            if (db > (a.residualDb ?: Double.NEGATIVE_INFINITY)) a.residualDb = db
            if (db > STEM_MATCH_DB) a.failed = "drift"
        }
        heardE = .0; residualE = .0; heardFrames = 0
    }
}
