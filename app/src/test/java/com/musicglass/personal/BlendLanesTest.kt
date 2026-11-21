package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Automix plan 3.1: a blend's lanes, read by the booster in each song's own time. */
class BlendLanesTest {
    private val rate = 48_000

    private fun run(stage: PcmVolumeBoost, frames: Int, value: Short = 10_000): ShortArray {
        val input = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { input.putShort(value) }; input.flip()
        val output = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        stage.process(input, output, rate, 1); output.flip()
        return ShortArray(frames) { output.short }
    }

    /** From 0 at [fromUs] to 1 a second later, one value a millisecond. */
    private fun rise(fromUs: Long) = BlendLanes(fromUs, 1_000, FloatArray(1_001) { it / 1_000f })

    @Test fun aLaneIsReadAtTheSongsTimeNotTheClocks() {
        val stage = PcmVolumeBoost().apply { reset(10_000_000) }
        stage.lane = rise(10_000_000)
        val out = run(stage, rate)
        assertEquals("silent at its start", 0, out[0].toInt())
        assertEquals("half way at half a second of song", 5_000.0, out[rate / 2].toDouble(), 2.0)
        assertEquals("full once past its end", 10_000, out.last().toInt())
        // A seek back into the song (the flush gives its position) reads the lane there again.
        stage.reset(10_250_000)
        assertEquals(2_500.0, run(stage, 1)[0].toDouble(), 2.0)
        // At any speed the song's position decides: a stage flushed half a second before the lane waits for it.
        stage.reset(9_500_000)
        assertEquals(0, run(stage, rate / 2).maxOf { abs(it.toInt()) })
    }

    @Test fun noLaneIsBitExact() {
        val stage = PcmVolumeBoost().apply { reset(5_000_000) }
        assertTrue(run(stage, 480, 1_234).all { it.toInt() == 1_234 })
    }

    @Test fun anArmedLaneHoldsItsPlayerSilentUntilTheSeeksFlush() {
        val stage = PcmVolumeBoost().apply { reset(180_000_000) }
        stage.arm(BlendLanes(0, 1_000, floatArrayOf(.5f)))
        assertEquals("what the player had before the seek is not heard", 0, run(stage, 4_800).maxOf { abs(it.toInt()) })
        stage.reset(0)
        assertEquals("then the new song at its lane's level", 5_000, run(stage, 480).last().toInt())
    }

    @Test fun withOneOutputTheFramesBeforeTheSeekAreHeard() {
        // 4.2: the main player's last frames of the outgoing song play on until the seek's flush.
        val stage = PcmVolumeBoost().apply { reset(180_000_000) }
        stage.arm(BlendLanes(0, 1_000, floatArrayOf(.5f)), silent = false)
        assertTrue(run(stage, 4_800).all { it.toInt() == 10_000 })
        stage.reset(0)
        assertEquals("then the new song at its lane's level", 5_000, run(stage, 480).last().toInt())
    }

    @Test fun anArmedLaneStartsByItselfIfNoFlushComes() {
        val stage = PcmVolumeBoost().apply { reset(0) }
        stage.arm(BlendLanes(0, 1_000, floatArrayOf(.5f)))
        // As a player hands it audio: a buffer at a time.
        val out = (0 until 50).flatMap { run(stage, rate / 50).toList() }
        assertEquals(0, out.take(rate / 2 - rate / 50).maxOf { abs(it.toInt()) })
        assertEquals(5_000, out.last().toInt())
    }

    @Test fun aLaneTakenAwayGlidesBackWithoutAJump() {
        val stage = PcmVolumeBoost().apply { reset(0) }
        stage.lane = BlendLanes(0, 1_000, floatArrayOf(.25f))
        assertEquals(2_500, run(stage, 480).last().toInt())
        stage.lane = null
        val after = run(stage, rate / 10)
        val steps = (listOf(2_500) + after.map { it.toInt() }).zipWithNext { a, b -> abs(b - a) }
        // The ramp moves the gain 2 in (rate × 30 ms) a frame: 14 here.
        assertTrue("no step larger than the 30 ms ramp's: ${steps.max()}", steps.max() <= 14)
        assertEquals(10_000, after.last().toInt())
    }

    @Test fun aHardSwapLandsWithinAMillisecondOfItsPlannedSample() {
        // The swap at 197.25 s of the outgoing song, no length: the bass changes hands on that sample.
        val plan = SmartPlan(194_000, 200_000, 0, swap = BassSwap(197_250, 0))
        val pair = blendLanes(200_000, 6_000, 0, plan, shelved = true)
        val low = pair.outgoing.lowCutDb!!
        val swapAt = low.indices.first { low[it] != low[0] }
        val atUs = pair.outgoing.startUs + swapAt * pair.outgoing.stepUs
        assertTrue("the lane changes ${abs(atUs - 197_250_000)} µs from the plan", abs(atUs - 197_250_000) <= 1_000)
        // And the booster plays a step in a gain lane on the frame it is due, wherever the stage was flushed.
        val step = BlendLanes(197_000_000, 1_000, FloatArray(501) { if (it < 250) 1f else .5f })
        val stage = PcmVolumeBoost().apply { reset(197_000_000) }
        stage.lane = step
        val out = run(stage, rate / 2)
        val heardAt = out.indexOfFirst { it < 9_000 }
        val dueAt = rate / 4
        assertTrue("heard ${heardAt - dueAt} frames from its sample", abs(heardAt - dueAt) <= rate / 1_000)
    }

    @Test fun theOutgoingLaneGlidesToItsFirstCutAndTheIncomingOneDoesNot() {
        val cut = .92f
        val out = BlendLanes(10_000_000, 1_000, floatArrayOf(cut, .5f), leadInUs = 1_000_000)
        assertEquals(1f, out.gainAt(8_000_000.0), 0f)
        assertEquals(1f, out.gainAt(9_000_000.0), 0f)
        assertEquals(1f + (cut - 1f) / 2, out.gainAt(9_500_000.0), 1e-6f)
        assertEquals(cut, out.gainAt(10_000_000.0), 0f)
        val incoming = BlendLanes(10_000_000, 1_000, floatArrayOf(0f, .5f))
        assertEquals(0f, incoming.gainAt(9_500_000.0), 0f)
        assertEquals(LANE_LEAD_IN_US, blendLanes(200_000, 6_000, 0, null, shelved = false).outgoing.leadInUs)
        assertEquals(0L, blendLanes(200_000, 6_000, 0, null, shelved = false).incoming.leadInUs)
    }
}
