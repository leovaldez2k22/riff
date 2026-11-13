package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automix plan 0.2: Riff+'s blend rendered with its own stages, the bass-swap shelves and the echo. */
class BlendRenderPlusTest {
    private val rate = 48_000
    private val renderer = BlendRenderer(rate, 2)

    /** The app's equalizer, flat, with only Automix's two cuts set at each step. */
    private class EqDeck : BlendRenderer.Deck() {
        val eq = PcmEqualizer()
        override fun start(rate: Int, channels: Int, songUs: Long) = eq.configure(rate, channels)
        override fun shelves(shelves: Shelves) { eq.bassCutDb = shelves.lowCutDb; eq.aboveBassCutDb = shelves.aboveCutDb }
        override fun process(pcm: ShortArray) = runShorts(pcm) { input, output -> eq.process(input, output) }
    }

    /** The tail player's echo stage, armed in song time as `Crossfader` arms it. */
    private class EchoDeck(private val cue: EchoOut) : BlendRenderer.Deck() {
        val echo = PcmEcho()
        override fun start(rate: Int, channels: Int, songUs: Long) { echo.configure(rate, channels, songUs); echo.cue = cue }
        override fun process(pcm: ShortArray) = runShorts(pcm) { input, output -> echo.process(input, output) }
    }

    // Each song: a bass line (60 and 70 Hz) under a quieter body of noise.
    private val bassOut = BlendFixtures.sum(BlendFixtures.sine(60.0, 180_000, 20_000, -18.0), BlendFixtures.noise(3, 180_000, 20_000, -30.0))
    private val bassIn = BlendFixtures.sum(BlendFixtures.sine(70.0, 0, 20_000, -18.0), BlendFixtures.noise(4, 0, 20_000, -30.0))
    /** The low band against the outgoing song's own before the swap, per [windowMs], from the blend's start. */
    private fun lowEnd(swapMs: Long, windowMs: Int): List<Double> {
        val plan = SmartPlan(192_000, 200_000, 0, swap = BassSwap(196_000, swapMs))
        val low = BlendMetrics.lowBandDb(renderer.render(bassOut, bassIn, plan, shelved = true, outDeck = EqDeck(), inDeck = EqDeck()), windowMs = windowMs)
        val reference = low.take(1_000 / windowMs).sorted()[500 / windowMs]
        // The first 300 ms are the filters settling in from the warm-up; the measure is the blend's.
        return low.drop(300 / windowMs).map { it - reference }
    }

    // Replaces the arithmetic-only check (AutomixPhaseOneTest.theLowEndNeverFallsMoreThan3dBThroughTheSwap) with rendered audio.
    @Test fun theSwapKeepsTheLowEndWithin3dB() {
        // A one-beat swap: mid-swap each song carries half the bass in amplitude, so two unrelated bass lines sum to
        // exactly -3 dB, the design's own floor (the arithmetic test's -3.05 dB tolerance). Seen in 50 ms windows.
        val worst = lowEnd(500, 50).minOrNull()!!
        assertTrue("one-beat swap: the low end at most 3 dB down, worst ${"%.2f".format(worst)} dB", worst >= -3.05)
    }

    /**
     * Found by this renderer, 13 November 2026, and not by the arithmetic: a hard swap (both downbeats sure) leaves a
     * hole in the low end. Its two shelves glide over 30 ms in opposite directions (0 to -26 dB and back), crossing near
     * -13 dB each, so for about 50 ms the bass is some 6 to 7 dB down (50 ms windows). Fix 3.1 (the blend's lanes in the processors,
     * placed to the sample) must bring this inside 3 dB; until then this test holds the hole to what it is today, so it
     * cannot grow unnoticed.
     */
    @Test fun theHardSwapLeavesAShortHoleInTheLowEnd() {
        // 50 ms windows: three cycles of the bass line, steady to about 0.3 dB away from the swap.
        val low = lowEnd(0, 50)
        val holeMs = low.count { it < -3.0 } * 50
        val deepest = low.minOrNull()!!
        val summary = "${holeMs} ms below -3 dB, at worst ${"%.1f".format(deepest)} dB; windows below -1 dB: ${low.count { it < -1.0 }}"
        assertTrue("the hole today: $summary", holeMs in 50..100 && deepest >= -10.0)
        assertTrue("and only there: $summary", low.count { it < -1.0 } <= holeMs / 50 + 1)
    }

    @Test fun anEchoOutCutsOnTheSample() {
        val cut = 196_000L; val delay = 468L
        val cue = EchoOut(cutMs = cut, delayMs = delay, sendFromMs = cut - 4 * delay)
        val plan = SmartPlan(cut - 4 * delay, cut + ECHO_RING_MS, 0, echo = cue)
        val song = BlendFixtures.sine(1_000.0, 180_000, 20_000, -12.0)
        // The same song, as if it simply stopped at the cut's sample.
        val stopped = BlendRenderer.Pcm(song.startMs, song.samples.copyOf().also { s ->
            val from = ((cut - song.startMs) * rate / 1_000).toInt() * 2; s.fill(0, from, s.size) })
        val inc = BlendFixtures.noise(5, 0, 20_000, -20.0)
        val echoed = renderer.render(song, inc, plan, outDeck = EchoDeck(cue))
        val reference = renderer.render(stopped, inc, plan, outDeck = EchoDeck(cue))
        val cutFrame = ((cut - echoed.outgoingStartMs) * rate / 1_000).toInt()
        val fadeFrames = rate * 5 / 1_000
        // The two inputs differ only from the cut's sample on. If the stage cuts there, the outputs differ only during its
        // 5 ms fade: a late cut would leave a difference after it, an early one none at the cut itself.
        for (f in 0 until echoed.frames) for (c in 0 until 2) {
            val i = f * 2 + c
            val difference = kotlin.math.abs(echoed.outgoing[i] - reference.outgoing[i])
            if (f < cutFrame || f >= cutFrame + fadeFrames) assertEquals("frame $f, outside the cut's 5 ms fade", 0f, difference, 1e-6f)
        }
        val atCut = (cutFrame until cutFrame + 24).maxOf { kotlin.math.abs(echoed.outgoing[it * 2] - reference.outgoing[it * 2]) }
        assertTrue("the song is still there at the cut's sample: $atCut", atCut > .05f)
        val before = BlendMetrics.rms(echoed.outgoing, (cutFrame - fadeFrames) * 2, cutFrame * 2)
        assertTrue("the song plays up to the cut", before > .1)
        // The incoming song is placed by the control loop's clock, so it comes in up to one 16 ms step after the cut
        // (fix 3.1 moves it into the processors, to the sample).
        val firstIn = (0 until echoed.frames).first { echoed.incoming[it * 2] != 0f }
        val lagMs = (firstIn - cutFrame) * 1_000.0 / rate
        assertTrue("the incoming song comes in within a step of the cut: $lagMs ms", lagMs in 0.0..BlendRenderer.STEP_MS.toDouble())
    }


}
