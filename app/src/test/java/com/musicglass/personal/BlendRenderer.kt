package com.musicglass.personal

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Automix plan 0.2 (13 November 2026): renders a blend offline, as the two players would play it, so each change to
 * Automix can be scored on the audio it makes rather than on the planner's arithmetic. Test code only: nothing here is
 * in the APK.
 *
 * It follows `Crossfader.blend()` step by step. The blend's clock moves in [STEP_MS] steps, and each step's volumes hold
 * until the next, as `player.volume` does. The outgoing song plays from `endMs - blendMs` on the tail player, the
 * incoming one from the plan's entry on the main player. Each player's chain runs before its volume, in the order the
 * app builds it: the edition's stages (Riff+: equalizer with the bass-swap shelves, then the echo on the tail), then
 * the booster with the song's normalization. Riff (no shelves) and any echo-out use the plain law of
 * `CrossfadeOwner`; Riff+'s smart blend uses `deckLevel` and the bass share; the trim goes through each deck's booster
 * in both laws (Automix plan 1.2).
 */
internal class BlendRenderer(val rate: Int, val channels: Int) {
    /** A stretch of a song as interleaved 16-bit PCM, its first frame [startMs] into the song. */
    class Pcm(val startMs: Long, val samples: ShortArray)

    /** One player's stages before its volume. [shelves] is called at every step of a smart blend, as `Crossfader` does. */
    open class Deck {
        /** The song's own time of the first frame this deck will be given, as a player's flush says. */
        open fun start(rate: Int, channels: Int, songUs: Long) {}
        open fun shelves(shelves: Shelves) {}
        open fun process(pcm: ShortArray): ShortArray = pcm
    }

    /** The mix and each player's share of it, as floats (1.0 is full scale, so overs can be seen), from the blend's start. */
    class Result(val mix: FloatArray, val outgoing: FloatArray, val incoming: FloatArray, val rate: Int, val channels: Int,
        /** The outgoing song's time at the blend's first frame. */
        val outgoingStartMs: Long,
        /** Each step's (outgoing, incoming) volume, for checks against the gain law. */
        val volumes: List<Pair<Float, Float>>) {
        val frames get() = mix.size / channels
        fun msOf(frame: Int) = frame * 1_000.0 / rate
        fun frameAt(ms: Double) = (ms * rate / 1_000).toInt().coerceIn(0, frames)
    }

    /**
     * The blend of [outgoing] into [incoming] under [plan] (or the plain crossfade of [blendMs] ending at [endMs] when
     * there is none). [shelved]: Riff+'s smart law with its shelves; false is Riff's, or Riff+ in plain Crossfade.
     * The outgoing deck is run from its PCM's start up to the blend first, so its filters and echo are warm, as the tail
     * player's are after the muted alignment.
     */
    fun render(outgoing: Pcm, incoming: Pcm, plan: SmartPlan?, blendMs: Long = plan?.blendMs ?: 6_000, endMs: Long = plan?.endMs ?: 0,
        shelved: Boolean = false, outDeck: Deck = Deck(), inDeck: Deck = Deck(), outgoingGain: Float = 1f, incomingGain: Float = 1f,
        base: Float = 1f): Result {
        val overlap = blendMs
        val outFrom = endMs - overlap
        val entry = plan?.incomingStartMs ?: 0L
        val echo = plan?.echo
        val smart = plan != null && echo == null && shelved
        val echoCut = echo?.let { ((it.cutMs - outFrom).toFloat() / overlap).coerceIn(0f, 1f) }
        val swap = plan?.swap ?: BassSwap(endMs - overlap / 2, BASS_SWAP_MS)
        val frames = (overlap * rate / 1_000).toInt()
        val step = (STEP_MS * rate / 1_000).toInt()

        // The two chains, each in its own song's time; the boosters carry the normalization, as each player's does.
        val outBoost = PcmVolumeBoost().apply { trim = outgoingGain; reset() }
        val inBoost = PcmVolumeBoost().apply { trim = incomingGain; reset() }
        outDeck.start(rate, channels, outgoing.startMs * 1_000)
        inDeck.start(rate, channels, entry * 1_000)
        var outAt = 0
        // Warm-up: the tail plays (muted) from its start to the blend.
        val warm = frameIndex(outgoing, outFrom)
        while (outAt < warm) { val n = minOf(step, warm - outAt); boost(outBoost, outDeck.process(slice(outgoing, outAt, n))); outAt += n }
        var inAt = frameIndex(incoming, entry)

        val mix = FloatArray(frames * channels); val outShare = FloatArray(frames * channels); val inShare = FloatArray(frames * channels)
        val owner = CrossfadeOwner()
        val grant = owner.take("out", "in", overlap, base, 0, echoCut)!!
        val volumes = ArrayList<Pair<Float, Float>>()
        // The first step plays at the handover's levels: the tail at the level, the incoming silent.
        var outVolume = grant.base; var inVolume = 0f
        fun trims(songAt: Long) { plan?.trimsAt(songAt)?.let { (o, i) -> outBoost.blendTrim = dbToGain(o); inBoost.blendTrim = dbToGain(i) } }
        trims(outFrom)
        var frame = 0; var clock = 0L
        while (frame < frames) {
            val n = minOf(step, frames - frame)
            val outPcm = boost(outBoost, outDeck.process(slice(outgoing, outAt, n)))
            val inPcm = boost(inBoost, inDeck.process(slice(incoming, inAt, n)))
            outAt += n; inAt += n
            volumes += outVolume to inVolume
            for (i in 0 until n * channels) {
                val o = outPcm.getOrElse(i) { 0 } / 32768f * outVolume
                val c = inPcm.getOrElse(i) { 0 } / 32768f * inVolume
                val at = frame * channels + i
                outShare[at] = o; inShare[at] = c; mix[at] = o + c
            }
            frame += n
            // The loop's next tick: the clock has moved one step and the volumes are written for the next.
            clock += STEP_MS
            val levels = owner.levels(grant, clock, incomingPlaying = true, outgoingPlaying = true) ?: break
            val songAt = outFrom + (levels.progress * overlap).toLong()
            if (smart) {
                val share = bassShare(songAt, swap)
                val out = deckLevel(levels.outgoing, grant.base * (1 - share))
                val inc = deckLevel(levels.incoming, grant.base * share)
                outVolume = out.volume; inVolume = inc.volume
                outDeck.shelves(out.shelves); inDeck.shelves(inc.shelves)
            } else { outVolume = levels.outgoing; inVolume = levels.incoming }
            trims(songAt)
        }
        return Result(mix, outShare, inShare, rate, channels, outFrom, volumes)
    }

    private fun frameIndex(pcm: Pcm, songMs: Long) = ((songMs - pcm.startMs) * rate / 1_000).toInt().coerceAtLeast(0)
    /** [n] frames from [frame], silence past the end. */
    private fun slice(pcm: Pcm, frame: Int, n: Int): ShortArray {
        val out = ShortArray(n * channels)
        val from = frame * channels
        if (from < pcm.samples.size) System.arraycopy(pcm.samples, from, out, 0, minOf(out.size, pcm.samples.size - from))
        return out
    }
    private fun boost(stage: PcmVolumeBoost, pcm: ShortArray): ShortArray {
        val input = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN); pcm.forEach { input.putShort(it) }; input.flip()
        val output = ByteBuffer.allocate(input.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        stage.process(input, output, rate, channels); output.flip()
        return ShortArray(pcm.size) { output.short }
    }

    companion object {
        /** The blend loop's tick (`Crossfade.kt`: `wait(16)`). */
        const val STEP_MS = 16L
    }
}

/** A [PcmEqualizer]-style or [PcmEcho]-style stage fed through 16-bit byte buffers, for a [BlendRenderer.Deck]. */
internal fun runShorts(pcm: ShortArray, stage: (ByteBuffer, ByteBuffer) -> Unit): ShortArray {
    val input = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN); pcm.forEach { input.putShort(it) }; input.flip()
    val output = ByteBuffer.allocate(input.remaining()).order(ByteOrder.LITTLE_ENDIAN)
    stage(input, output); output.flip()
    return ShortArray(pcm.size) { output.short }
}

/**
 * The measures of the Automix plan's section 7.1 on a rendered blend. Loudness is ITU-R BS.1770 K-weighted mean square
 * over the blend's channels (the filter's 48 kHz coefficients: the fixtures here are 48 kHz).
 */
internal object BlendMetrics {
    /** Short-term loudness (LUFS-like, no gating) of [signal] in windows of [windowMs], every [hopMs]. */
    fun shortTermLoudness(signal: FloatArray, rate: Int, channels: Int, windowMs: Int = 400, hopMs: Int = 100): List<Double> {
        require(rate == 48_000) { "the K-weighting coefficients here are for 48 kHz" }
        val weighted = kWeight(signal, channels)
        val frames = signal.size / channels
        val window = rate * windowMs / 1_000; val hop = rate * hopMs / 1_000
        return (0..frames - window step hop).map { from ->
            var sum = 0.0
            for (f in from until from + window) for (c in 0 until channels) { val v = weighted[f * channels + c]; sum += v * v }
            -0.691 + 10 * log10((sum / window).coerceAtLeast(1e-12))
        }
    }

    /** The two-stage K-weighting (shelf, then high-pass) of BS.1770, per channel. */
    fun kWeight(signal: FloatArray, channels: Int): DoubleArray {
        val out = DoubleArray(signal.size)
        for (c in 0 until channels) {
            val shelf = Biquad(1.53512485958697, -2.69169618940638, 1.19839281085285, -1.69065929318241, .73248077421585)
            val high = Biquad(1.0, -2.0, 1.0, -1.99004745483398, .99007225036621)
            var i = c
            while (i < signal.size) { out[i] = high.next(shelf.next(signal[i].toDouble())); i += channels }
        }
        return out
    }

    /** Level in dB of [signal] below [cutoffHz] (a fourth-order low-pass), in windows of [windowMs]. */
    fun lowBandDb(signal: FloatArray, rate: Int, channels: Int, cutoffHz: Double = 120.0, windowMs: Int = 100): List<Double> {
        val frames = signal.size / channels
        val mono = DoubleArray(frames) { f -> (0 until channels).sumOf { signal[f * channels + it].toDouble() } / channels }
        val a = Biquad.lowPass(cutoffHz, rate, .5412); val b = Biquad.lowPass(cutoffHz, rate, 1.3066)
        val low = DoubleArray(frames) { b.next(a.next(mono[it])) }
        val window = rate * windowMs / 1_000
        return (0 until frames / window).map { w ->
            var sum = 0.0; for (f in w * window until (w + 1) * window) sum += low[f] * low[f]
            10 * log10((sum / window).coerceAtLeast(1e-12))
        }
    }

    /**
     * The blend's low band as two unrelated songs give it: each player's level below [cutoffHz], added as powers, so two
     * fixture bass lines a few hertz apart do not beat inside a window and read as a dip that two songs would not have.
     */
    fun lowBandDb(result: BlendRenderer.Result, cutoffHz: Double = 120.0, windowMs: Int = 100): List<Double> {
        val a = lowBandDb(result.outgoing, result.rate, result.channels, cutoffHz, windowMs)
        val b = lowBandDb(result.incoming, result.rate, result.channels, cutoffHz, windowMs)
        return a.indices.map { 10 * log10(Math.pow(10.0, a[it] / 10) + Math.pow(10.0, b[it] / 10)) }
    }

    fun peak(signal: FloatArray) = signal.maxOf { kotlin.math.abs(it) }
    fun rms(signal: FloatArray, from: Int, to: Int) = sqrt((from until to).sumOf { signal[it].toDouble() * signal[it] } / (to - from).coerceAtLeast(1))
}

/** A direct-form-I biquad with a0 = 1. */
internal class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
    fun next(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }
    companion object {
        /** RBJ cookbook low-pass. */
        fun lowPass(hz: Double, rate: Int, q: Double): Biquad {
            val w = 2 * Math.PI * hz / rate; val alpha = kotlin.math.sin(w) / (2 * q); val cos = kotlin.math.cos(w)
            val a0 = 1 + alpha
            return Biquad((1 - cos) / 2 / a0, (1 - cos) / a0, (1 - cos) / 2 / a0, -2 * cos / a0, (1 - alpha) / a0)
        }
    }
}

/** Synthetic fixtures (plan 7.2): made in code, so no audio enters git. */
internal object BlendFixtures {
    /** Deterministic white noise at [db] dBFS RMS, [ms] long, from [startMs] of its song. */
    fun noise(seed: Long, startMs: Long, ms: Long, db: Double, rate: Int = 48_000, channels: Int = 2): BlendRenderer.Pcm {
        val random = java.util.Random(seed)
        val amplitude = Math.pow(10.0, db / 20) * sqrt(3.0) // uniform noise: RMS is amplitude / sqrt 3
        val frames = (ms * rate / 1_000).toInt()
        return BlendRenderer.Pcm(startMs, ShortArray(frames * channels) { ((random.nextDouble() * 2 - 1) * amplitude * 32767).toInt().toShort() })
    }

    /** A sine of [hz] at [db] dBFS RMS. */
    fun sine(hz: Double, startMs: Long, ms: Long, db: Double, rate: Int = 48_000, channels: Int = 2): BlendRenderer.Pcm {
        val amplitude = Math.pow(10.0, db / 20) * sqrt(2.0)
        val frames = (ms * rate / 1_000).toInt()
        return BlendRenderer.Pcm(startMs, ShortArray(frames * channels) { i ->
            (kotlin.math.sin(2 * Math.PI * hz * (i / channels) / rate) * amplitude * 32767).toInt().toShort() })
    }

    /** [a] and [b] added sample by sample (both from the same song time). */
    fun sum(a: BlendRenderer.Pcm, b: BlendRenderer.Pcm) = BlendRenderer.Pcm(a.startMs,
        ShortArray(a.samples.size) { (a.samples[it] + b.samples.getOrElse(it) { 0 }).coerceIn(-32768, 32767).toShort() })
}
