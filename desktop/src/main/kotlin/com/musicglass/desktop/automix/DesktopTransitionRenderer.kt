package com.musicglass.desktop.automix

import com.musicglass.desktop.CanonicalFloatEqualizer
import kotlin.math.abs

/**
 * Immutable blend renderer backed by [BlendLanePair] (Automix plan 3.1, 3.2, 3.3, 4.2, 4.4).
 * Lanes are built once off the audio thread; per-frame rendering performs zero heap allocations.
 */
internal class DesktopTransitionRenderer(
    val plan: SmartPlan,
    val smart: Boolean,
    boost: Float = 1f,
    val outStem: StemArm? = null,
    val inStem: StemArm? = null,
) {
    val startFrame = plan.startMs * 48
    val endFrame = plan.endMs * 48
    val incomingStartFrame = plan.incomingStartMs * 48
    val lanes: BlendLanePair = blendLanes(plan.endMs, plan.blendMs, plan.incomingStartMs, plan, smart, boost)
    private val echo = if (plan.echo != null) FloatEcho() else null

    /** Automix plan 0.1 / 4.2: diagnostic counters on the single-output deck mix. */
    @Volatile var renderedFrames = 0L; private set
    @Volatile var lateFrames = 0L; private set
    @Volatile var missingFrames = 0L; private set
    @Volatile var peakMixed = 0f; private set

    init {
        require(plan.startMs >= 0 && plan.endMs > plan.startMs && plan.endMs <= 86400000 && plan.incomingStartMs in 0..86400000)
    }

    fun reset() {
        echo?.reset()
        outStem?.reset()
        inStem?.reset()
        renderedFrames = 0L; lateFrames = 0L; missingFrames = 0L; peakMixed = 0f
    }

    /**
     * Mixes [a] (outgoing, [frames] frames at outgoing [sourceFrame]) with [b] (incoming, [incomingFrames] frames)
     * in-place into [a]. Every lane value is evaluated at each song's own microsecond time (3.1).
     */
    fun render(
        a: FloatArray,
        b: FloatArray,
        frames: Int,
        incomingFrames: Int,
        sourceFrame: Long,
        eqA: CanonicalFloatEqualizer,
        eqB: CanonicalFloatEqualizer,
        stereoA: Boolean,
        stereoB: Boolean,
        userVolume: Float,
    ) {
        require(frames >= 0 && incomingFrames in 0..frames && frames * 2 <= a.size && incomingFrames * 2 <= b.size && userVolume in 0f..1f)
        if (incomingFrames < frames) missingFrames += (frames - incomingFrames)
        if (outStem != null) outStem.processFloat(a, frames, sourceFrame)
        if (inStem != null && incomingFrames > 0) {
            val inStartFrame = incomingStartFrame + (sourceFrame - startFrame).coerceAtLeast(0L)
            inStem.processFloat(b, incomingFrames, inStartFrame)
        }
        val outLane = lanes.outgoing
        val inLane = lanes.incoming
        var at = 0
        while (at < frames) {
            val n = minOf(32, frames - at)
            val outUs = (sourceFrame + at) * US_PER_FRAME
            val inUs = (incomingStartFrame + (sourceFrame + at - startFrame)) * US_PER_FRAME
            eqA.blendShelves(outLane.lowCutAt(outUs), outLane.aboveCutAt(outUs))
            eqA.blendSweep(outLane.highPassAt(outUs))
            eqB.blendShelves(inLane.lowCutAt(inUs), inLane.aboveCutAt(inUs))
            eqB.blendSweep(0f)
            eqA.process(a, n, stereoA, at)
            if (at < incomingFrames) eqB.process(b, minOf(n, incomingFrames - at), stereoB, at)
            at += n
        }
        plan.echo?.let { echo?.process(a, frames, sourceFrame, it) }
        val maximumGain = if (userVolume > 0f) 1f / userVolume else Float.POSITIVE_INFINITY
        for (frame in 0 until frames) {
            val absFrame = sourceFrame + frame
            val outUs = absFrame * US_PER_FRAME
            val inUs = (incomingStartFrame + (absFrame - startFrame)) * US_PER_FRAME
            val gainA = minOf(outLane.gainAt(outUs), maximumGain)
            val gainB = minOf(inLane.gainAt(inUs), maximumGain)
            for (channel in 0..1) {
                val i = frame * 2 + channel
                val mixed = a[i] * gainA + (if (frame < incomingFrames) b[i] else 0f) * gainB
                a[i] = mixed
                val m = abs(mixed)
                if (m > peakMixed) peakMixed = m
            }
        }
        renderedFrames += frames
    }

    private companion object {
        const val US_PER_FRAME = 1_000_000.0 / 48_000.0
    }
}
