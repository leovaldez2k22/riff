package com.musicglass.personal

import kotlin.math.pow

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/** 3.3: the sweep's width: Butterworth, so the cutoff is where it is 3 dB down. */
private const val SWEEP_Q = .7071f
/** Coefficients are moved toward their targets every this many frames. */
private const val EQ_UPDATE_FRAMES = 32
/** How long a change of gain or width takes to settle. */
private const val EQ_SMOOTH_S = .03f

/**
 * Feature 10: Riff's equalizer on 16-bit PCM, before the booster. Each of the ten sections is a TPT state-variable
 * filter; its gain and width glide to a new setting over about 30 ms, so a dragged fader or puck never clicks. With
 * the equalizer off, flat and centred, samples pass through untouched.
 */
internal class PcmEqualizer {
    /**
     * Everything [process] needs that depends only on the settings and the stream's format (4.1.1). Immutable and
     * rebuilt by whoever changes a setting, never on the audio thread, which only reads [plan].
     */
    private class Plan(val shaping: List<EqSection>, val shapingPreampDb: Float, val sections: List<EqSection>, val targetPreamp: Float,
        val targetLeft: Float, val targetRight: Float, val glide: Float, val passThrough: Boolean)

    var config: EqualizerConfig = EqualizerConfig()
        set(value) { synchronized(lock) { field = value; plan = buildPlan(reshape = true) } }
    /** Automix's bass swap: how far the low end is turned down during a blend, 0 the rest of the time. */
    var bassCutDb: Float = 0f
        set(value) { synchronized(lock) { if (field != value) { field = value; plan = buildPlan(reshape = false) } } }
    /** Automix's smart blend: how far everything above the bass is turned down while the bass holds, 0 the rest of the time. */
    var aboveBassCutDb: Float = 0f
        set(value) { synchronized(lock) { if (field != value) { field = value; plan = buildPlan(reshape = false) } } }
    /**
     * Automix plan 3.1: this player's blend lane. While it is here its two cut sections follow the lane's shelves at the
     * song's own position, set every [EQ_UPDATE_FRAMES] frames without a glide (the lane is the curve, a millisecond a
     * step, so a hard swap lands where it was planned); taken away, they glide back to [bassCutDb] and [aboveBassCutDb].
     */
    @Volatile var lane: BlendLanes? = null
    /** Where the next frame is in the song, from the position the last flush gave. */
    private var positionUs = 0.0
    /** The lane the sections followed last: a change means nothing is settled any more. */
    private var laneSeen: BlendLanes? = null
    private val lock = Any()
    @Volatile private var sampleRate = 0
    @Volatile private var channels = 0
    @Volatile private var plan: Plan = buildPlan(reshape = true, previous = null)

    /**
     * [reshape] false: only Automix's two cuts moved, many times a second during a blend. The ten shaping sections
     * and their preamp (64 probe frequencies) are kept from [previous]; only the two cut sections are made again.
     */
    private fun buildPlan(reshape: Boolean, previous: Plan? = plan): Plan {
        val rate = sampleRate.coerceAtLeast(8_000)
        val config = config
        val keep = previous?.takeIf { !reshape }
        val shaping = keep?.shaping ?: eqSections(config)
        val preampDb = keep?.shapingPreampDb ?: preampFor(shaping, rate)
        val sections = shaping + bassSwapSection(bassCutDb) + aboveBassSection(aboveBassCutDb)
        val (l, r) = balanceGains(if (config.enabled && channels == 2) config.balance else 0f)
        val preamp = dbToGain(if (config.enabled) preampDb else 0f)
        return Plan(shaping, preampDb, sections, preamp, l, r, (1 - exp(-EQ_UPDATE_FRAMES / (EQ_SMOOTH_S * rate))).toFloat(),
            passThrough = !config.enabled && bassCutDb == 0f && aboveBassCutDb == 0f && sections.all { it.gainDb == 0f } &&
                preamp == 1f && l == 1f && r == 1f)
    }

    /**
     * Per section, the bass swap's and its counterpart's after the ten, then 3.3's sweep: its current gain and width,
     * gliding toward the config's. The sweep's section has no gain: 1 while a lane sweeps, 0 (skipped) otherwise.
     */
    private val count = EqLayout.SECTIONS + 3
    private val sweepAt = count - 1
    /** 3.3: the sweep's cutoff the coefficients were made for. */
    private var sweepHz = 0f
    private val gain = FloatArray(count)
    private val width = FloatArray(count) { 1f }
    private var preamp = 1f
    private var left = 1f
    private var right = 1f
    /** Per section, per channel: the filter's two integrator states. */
    private var ic1 = Array(count) { DoubleArray(0) }
    private var ic2 = Array(count) { DoubleArray(0) }
    private val a1 = DoubleArray(count); private val a2 = DoubleArray(count); private val a3 = DoubleArray(count)
    private val m0 = DoubleArray(count); private val m1 = DoubleArray(count); private val m2 = DoubleArray(count)
    private var countdown = 0
    /** The plan every glide has reached: nothing moves until the plan changes. */
    private var settledOn: Plan? = null
    /** The plan the coefficients were last made for; a new one makes them all again. */
    private var coefficientsFor: Plan? = null

    /** At a flush: [positionUs] is where in the song the next frame is (the sink's `positionOffsetUs`). */
    fun configure(rate: Int, channelCount: Int, positionUs: Long = 0) {
        this.positionUs = positionUs.toDouble()
        synchronized(lock) { sampleRate = rate; channels = channelCount; plan = buildPlan(reshape = true) }
        ic1 = Array(count) { DoubleArray(channelCount) }; ic2 = Array(count) { DoubleArray(channelCount) }
        reset()
    }

    /** Jumps to the current settings at once: at a seek or a new stream, where there is nothing to glide from. */
    fun reset() {
        val p = synchronized(lock) { buildPlan(reshape = true).also { plan = it } }
        val sections = p.sections
        for (i in sections.indices) { gain[i] = sections[i].gainDb; width[i] = sections[i].q }
        preamp = p.targetPreamp; left = p.targetLeft; right = p.targetRight
        ic1.forEach { it.fill(0.0) }; ic2.forEach { it.fill(0.0) }
        for (i in sections.indices) coefficients(i, sections[i].shape, sections[i].frequency)
        gain[sweepAt] = 0f; sweepHz = 0f
        countdown = 0; settledOn = p; coefficientsFor = p
    }

    fun process(input: ByteBuffer, output: ByteBuffer) {
        require(sampleRate > 0 && channels > 0 && input.remaining() % (2 * channels) == 0)
        input.order(ByteOrder.LITTLE_ENDIAN); output.order(ByteOrder.LITTLE_ENDIAN)
        val p = plan
        val l = lane
        if (l !== laneSeen) { laneSeen = l; settledOn = null }
        val frameUs = 1e6 / sampleRate
        if (l == null && p.passThrough && settledOn === p) {
            positionUs += input.remaining() / (2 * channels) * frameUs; output.put(input); return
        }
        val sections = p.sections; val glide = p.glide
        while (input.hasRemaining()) {
            if (countdown-- <= 0) {
                countdown = EQ_UPDATE_FRAMES
                if (l != null || settledOn !== p) {
                    val fresh = coefficientsFor !== p
                    var settled = l == null
                    for (i in sections.indices) {
                        val s = sections[i]
                        val was = gain[i]; val wasWidth = width[i]
                        val laneDb = when {
                            l == null -> null
                            i == sweepAt - 2 -> l.lowCutAt(positionUs).coerceIn(-30f, 0f)
                            i == sweepAt - 1 -> l.aboveCutAt(positionUs).coerceIn(-30f, 0f)
                            else -> null
                        }
                        gain[i] = laneDb ?: approach(gain[i], s.gainDb, glide); width[i] = approach(width[i], s.q, glide)
                        // A section that has glided back to flat starts from rest when it is next used.
                        if (was != 0f && gain[i] == 0f) { ic1[i].fill(0.0); ic2[i].fill(0.0) }
                        // The same gain and width give the same coefficients: tan, pow and sqrt only while it moves.
                        if (fresh || gain[i] != was || width[i] != wasWidth) coefficients(i, s.shape, s.frequency)
                        if (gain[i] != s.gainDb || width[i] != s.q) settled = false
                    }
                    coefficientsFor = p
                    sweep(l?.highPassAt(positionUs) ?: 0f)
                    preamp = approach(preamp, p.targetPreamp, glide); left = approach(left, p.targetLeft, glide); right = approach(right, p.targetRight, glide)
                    if (settled && preamp == p.targetPreamp && left == p.targetLeft && right == p.targetRight) settledOn = p
                }
            }
            for (channel in 0 until channels) {
                var v = input.short / 32768.0 * preamp
                for (i in 0 until count) {
                    if (gain[i] == 0f) continue
                    val v3 = v - ic2[i][channel]
                    val v1 = a1[i] * ic1[i][channel] + a2[i] * v3
                    val v2 = ic2[i][channel] + a2[i] * ic1[i][channel] + a3[i] * v3
                    ic1[i][channel] = 2 * v1 - ic1[i][channel]; ic2[i][channel] = 2 * v2 - ic2[i][channel]
                    v = m0[i] * v + m1[i] * v1 + m2[i] * v2
                }
                if (channels == 2) v *= if (channel == 0) left else right
                output.putShort((v * 32768).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            positionUs += frameUs
        }
    }

    /** 3.3: the sweep's section follows [hz] (0: off), its state cleared when it starts so it starts from rest. */
    private fun sweep(hz: Float) {
        if (hz <= 0f) { gain[sweepAt] = 0f; sweepHz = 0f; return }
        if (gain[sweepAt] == 0f) { ic1[sweepAt].fill(0.0); ic2[sweepAt].fill(0.0) }
        gain[sweepAt] = 1f; width[sweepAt] = SWEEP_Q
        if (hz != sweepHz) { sweepHz = hz; coefficients(sweepAt, EqShape.HighPass, hz) }
    }

    private fun approach(current: Float, target: Float, glide: Float): Float {
        val next = current + (target - current) * glide
        return if (kotlin.math.abs(target - next) < 1e-3f) target else next
    }

    /** Simper's mixes for a TPT SVF: bell, low shelf and high shelf at the section's current gain and width. */
    private fun coefficients(i: Int, shape: EqShape, frequency: Float) {
        if (gain[i] == 0f) return
        val a = 10.0.pow(gain[i] / 40.0); val q = width[i].toDouble().coerceAtLeast(.05)
        val base = tan(PI * frequency.coerceAtMost(sampleRate * .49f) / sampleRate)
        val g: Double; val k: Double
        when (shape) {
            EqShape.Bell -> { g = base; k = 1 / (q * a); m0[i] = 1.0; m1[i] = k * (a * a - 1); m2[i] = 0.0 }
            EqShape.LowShelf -> { g = base / sqrt(a); k = 1 / q; m0[i] = 1.0; m1[i] = k * (a - 1); m2[i] = a * a - 1 }
            EqShape.HighShelf -> { g = base * sqrt(a); k = 1 / q; m0[i] = a * a; m1[i] = k * (1 - a) * a; m2[i] = 1 - a * a }
            EqShape.HighPass -> { g = base; k = 1 / q; m0[i] = 1.0; m1[i] = -k; m2[i] = -1.0 }
        }
        a1[i] = 1 / (1 + g * (g + k)); a2[i] = g * a1[i]; a3[i] = g * a2[i]
    }
}


@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class EqualizerProcessor(
    /** Feature 10: the main player's stage also hands what it wrote to the visualizer; the tail's never does. */
    private val tap: Boolean = false) : BaseAudioProcessor() {
    val equalizer = PcmEqualizer()
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat // Stays in the chain, so turning it on applies at once.
    }
    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        equalizer.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, streamMetadata.positionOffsetUs)
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        equalizer.process(inputBuffer, output)
        output.flip()
        if (tap && VisualizerTap.active) VisualizerTap.feed(output, inputAudioFormat.channelCount, inputAudioFormat.sampleRate)
    }
}
