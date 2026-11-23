package com.musicglass.personal

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Test

/** Roadmap 4.1.1: the settings are worked out when they change, not every buffer, and the samples stay the same. */
class EqualizerPlanTest {
    private fun tone(frames: Int, channels: Int, rate: Int, from: Int): ByteBuffer {
        val b = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) {
            val t = (from + f).toDouble() / rate
            val v = .3 * sin(2 * PI * 80 * t) + .3 * sin(2 * PI * 1_000 * t) + .2 * sin(2 * PI * 9_000 * t)
            repeat(channels) { b.putShort((v * 32767).toInt().toShort()) }
        }
        b.flip(); return b
    }
    private fun out(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
    private fun bytes(b: ByteBuffer) = ByteArray(b.position()).also { b.flip(); b.get(it) }

    /** Runs the same steps through both and compares every buffer. */
    private fun compare(rate: Int, channels: Int, steps: List<(PcmEqualizer, ReferencePcmEqualizer) -> Unit>) {
        val now = PcmEqualizer(); val before = ReferencePcmEqualizer()
        now.configure(rate, channels); before.configure(rate, channels)
        var at = 0
        for ((index, step) in steps.withIndex()) {
            step(now, before)
            repeat(6) {
                val a = out(1_000 * channels * 2); val b = out(1_000 * channels * 2)
                now.process(tone(1_000, channels, rate, at), a); before.process(tone(1_000, channels, rate, at), b)
                assertArrayEquals("step $index, buffer $it", bytes(b), bytes(a))
                at += 1_000
            }
        }
    }

    private val manual = EqualizerConfig(enabled = true, mode = EqMode.Manual, manual = listOf(6f, -3f, 0f, 4f, 0f, -6f, 2f), balance = .4f)

    @Test fun settingsChangesGiveTheSameSamples() = compare(48_000, 2, listOf(
        { _, _ -> },
        { a, b -> a.config = manual; b.config = manual },
        { a, b -> manual.copy(manual = List(7) { 0f }).let { a.config = it; b.config = it } },
        { a, b -> EqualizerConfig().let { a.config = it; b.config = it } },
    ))

    @Test fun automixCutsDuringABlendGiveTheSameSamples() = compare(44_100, 2, listOf(
        { a, b -> a.config = manual; b.config = manual },
        { a, b -> a.bassCutDb = -12f; b.bassCutDb = -12f },
        { a, b -> a.bassCutDb = -24f; b.bassCutDb = -24f; a.aboveBassCutDb = -6f; b.aboveBassCutDb = -6f },
        { a, b -> a.bassCutDb = 0f; b.bassCutDb = 0f; a.aboveBassCutDb = 0f; b.aboveBassCutDb = 0f },
    ))

    // Automix plan 3.1: a lane's cuts are the setters' at once (as after a reset), and taken away they glide back alike.
    @Test fun aBlendLaneGivesTheSettersSamples() = compare(48_000, 2, listOf(
        { a, b -> a.config = manual; b.config = manual },
        { a, b ->
            a.lane = BlendLanes(0, 1_000, floatArrayOf(1f), floatArrayOf(-12f), floatArrayOf(-6f)); a.reset()
            b.bassCutDb = -12f; b.aboveBassCutDb = -6f; b.reset()
        },
        { a, b -> a.lane = null; b.bassCutDb = 0f; b.aboveBassCutDb = 0f },
    ))

    // Automix plan 3.3: the sweep's high-pass, 12 dB an octave, at three cutoffs: an octave under each, at it, an octave over.
    @Test fun theSweepsHighPassHasItsMagnitude() {
        val rate = 48_000
        for (cutoff in listOf(60f, 300f, 1_500f)) for ((ratio, expected) in listOf(.5 to -12.3, 1.0 to -3.0, 2.0 to -.26)) {
            val eq = PcmEqualizer(); eq.configure(rate, 1)
            eq.lane = BlendLanes(0, 1_000, floatArrayOf(1f), highPassHz = floatArrayOf(cutoff))
            val hz = cutoff * ratio; val frames = rate
            val input = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
            repeat(frames) { input.putShort((sin(2 * PI * hz * it / rate) * 16_000).toInt().toShort()) }; input.flip()
            val output = out(frames * 2); eq.process(input, output); output.flip()
            val samples = ShortArray(frames) { output.short }.drop(frames / 2)
            val rms = Math.sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
            val db = 20 * Math.log10(rms / (16_000 / Math.sqrt(2.0)))
            org.junit.Assert.assertEquals("$hz Hz through a $cutoff Hz high-pass", expected, db, .3)
        }
    }

    @Test fun aNewFormatAndAResetGiveTheSameSamples() = compare(48_000, 1, listOf(
        { a, b -> a.config = manual; b.config = manual },
        { a, b -> a.configure(32_000, 1); b.configure(32_000, 1) },
        { a, b -> a.bassCutDb = -18f; b.bassCutDb = -18f; a.reset(); b.reset() },
    ))
}
