package com.musicglass.desktop.automix

import com.musicglass.desktop.CanonicalFloatEqualizer
import com.musicglass.desktop.LyricLine
import com.musicglass.desktop.SpectrogramMask
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tasks 13.1–13.5: desktop ports of Android 0.40.0 Automix overhaul tests (Phases 0–4: diagnostics, quick wins,
 * planner/analysis, DSP lanes & headroom & sweep, single-output 60-blend long run, and transition-window stems).
 */
class AutomixOverhaulTest {
    @get:Rule val temp = TemporaryFolder()
    private val rate = 48_000

    private fun envelope(startMs: Long, durationMs: Long, vararg runs: Pair<Float, Int>, beats: BeatGrid? = null): TrackEnvelope {
        val levels = runs.flatMap { (db, blocks) -> List(blocks) { db } }.toFloatArray()
        return TrackEnvelope(startMs, levels, levels.copyOf(), durationMs, beats)
    }

    private fun grid(bpm: Double, firstMs: Long, bars: Int, confidence: Float = .9f, downbeat: Float = .9f): BeatGrid {
        val beat = 60_000.0 / bpm
        return BeatGrid(bpm, LongArray(bars * 4) { (firstMs + it * beat).toLong() }, LongArray(bars) { (firstMs + it * beat * 4).toLong() }, confidence, downbeat)
    }

    private fun noisePcm(seed: Long, ms: Long, db: Double): ShortArray {
        val random = java.util.Random(seed)
        val amplitude = Math.pow(10.0, db / 20) * sqrt(3.0)
        val frames = (ms * rate / 1_000).toInt()
        return ShortArray(frames * 2) { ((random.nextDouble() * 2 - 1) * amplitude * 32767).toInt().toShort() }
    }

    private fun sinePcm(hz: Double, ms: Long, db: Double): ShortArray {
        val amplitude = Math.pow(10.0, db / 20) * sqrt(2.0)
        val frames = (ms * rate / 1_000).toInt()
        return ShortArray(frames * 2) { i -> (sin(2 * PI * hz * (i / 2) / rate) * amplitude * 32767).toInt().toShort() }
    }

    private fun buildEnv(pcm: ShortArray, startMs: Long, durationMs: Long, beats: Boolean = false): TrackEnvelope =
        EnvelopeBuilder(rate, 2, startMs, beats = beats).apply { add(pcm, pcm.size) }.build(durationMs)

    /** Offline desktop renderer driving the real [DesktopTransitionRenderer] and [CanonicalFloatEqualizer]. */
    private fun renderDesktopBlend(
        outPcm: ShortArray,
        outStartMs: Long,
        inPcm: ShortArray,
        inStartMs: Long,
        plan: SmartPlan,
        smart: Boolean = true,
        boost: Float = 1f,
        outStem: StemArm? = null,
        inStem: StemArm? = null,
    ): FloatArray {
        val renderer = DesktopTransitionRenderer(plan, smart, boost, outStem, inStem)
        val eqA = CanonicalFloatEqualizer(rate, 2)
        val eqB = CanonicalFloatEqualizer(rate, 2)
        val totalFrames = (renderer.endFrame - renderer.startFrame).toInt()
        val out = FloatArray(totalFrames * 2)
        val aBuf = FloatArray(1024 * 2); val bBuf = FloatArray(1024 * 2)
        val outOffset = ((plan.startMs - outStartMs) * 48).toInt().coerceAtLeast(0)
        val inOffset = ((plan.incomingStartMs - inStartMs) * 48).toInt().coerceAtLeast(0)
        var done = 0
        while (done < totalFrames) {
            val n = minOf(1024, totalFrames - done)
            for (i in 0 until n * 2) {
                val ai = (outOffset + done) * 2 + i
                val bi = (inOffset + done) * 2 + i
                aBuf[i] = if (ai in outPcm.indices) outPcm[ai] / 32768f else 0f
                bBuf[i] = if (bi in inPcm.indices) inPcm[bi] / 32768f else 0f
            }
            renderer.render(aBuf, bBuf, n, n, renderer.startFrame + done, eqA, eqB, true, true, 1f)
            System.arraycopy(aBuf, 0, out, done * 2, n * 2)
            done += n
        }
        assertEquals("single-output desktop mixer has zero late frames", 0L, renderer.lateFrames)
        assertEquals("single-output desktop mixer has zero missing frames", 0L, renderer.missingFrames)
        return out
    }

    // --- Task 13.1 (Phase 0): diagnostics & measurement ---

    @Test fun phase0DiagnosticsMatchPhoneKeys() {
        val plan = SmartPlan(185_000, 193_000, 1_200, onBeat = true, phrase = true, trimDb = floatArrayOf(0f, -1.8f, -0.4f), why = PlanWhy.ALIGNED_PHRASE)
        val line = automixPlanLine(plan, tail = "ready", head = "partial", beats = "model", song = true, deck = true)
        assertTrue(line.contains("automix_plan blend_ms=8000"))
        assertTrue(line.contains("trim_low_db=-1.8"))
        assertTrue(line.contains("why=aligned_phrase"))
        assertTrue(line.contains("tail=ready head=partial beats=model song=true deck=1"))
        val timing = crossfadeTimingLine(0L, 0L, "local", leadMs = 0L, why = PlanWhy.ALIGNED_PHRASE, meetMs = 0L, deck = true)
        assertTrue(timing.contains("crossfade_timing handover_delta_ms=0 seek_to_sound_ms=0 source=local lead_ms=0 why=aligned_phrase meet_ms=0 deck=1"))
        val sts = SeekToSound(seekAtMs = 1_000, targetMs = 500)
        assertNull(sts.observe(1_050, true, 500))
        assertEquals(60L, sts.observe(1_110, true, 550))
        assertEquals(15L, meetErrorMs(515, 500, 10_000, 10_000))
    }

    // --- Task 13.2 (Phase 1): quick wins 1.1–1.11 ---

    @Test fun phase1QuickWinsTempoTrimClockMemoLatePlanGapless() {
        // 1.1: thirds folding
        assertEquals(0.0, foldedTempoGap(90.0, 270.0), 1e-9)
        assertEquals(0.0, foldedTempoGap(180.0, 60.0), 1e-9)
        assertEquals(foldedTempoGap(128.0, 90.0), tempoGap(128.0, 90.0), 1e-9)
        // 1.2: trim clamp 0.25..2, K-weighted trim, songs'-own target, echo entry trim -1.5 dB
        assertEquals(TRIM_GAIN_MIN, clampedTrimGain(-30f), 1e-6f)
        assertEquals(TRIM_GAIN_MAX, clampedTrimGain(20f), 1e-6f)
        val echo = EchoOut(cutMs = 190_000, delayMs = 500, sendFromMs = 188_000)
        assertEquals(ECHO_ENTRY_TRIM_DB, echoEntryTrim(190_000, echo), 1e-5f)
        assertEquals(0f, echoEntryTrim(192_000, echo), 1e-5f)
        val tail = envelope(180_000, 220_000, -10f to 300)
        val plan = SmartPlan(185_000, 193_000, 0)
        val shelved = loudnessTrim(plan, tail, envelope(0, 200_000, -10f to 300), 0f, 0f, shelvedGains(plan))!!
        assertTrue("shelved law needs cut mid-blend: ${shelved.minOrNull()}", shelved.minOrNull()!! < -.5f)
        assertTrue(shelved.all { it in TRIM_DOWN_DB..TRIM_UP_DB })
        // 1.3: speed-aware clock
        assertEquals(4_800L, blendClockMs(6_000, 1.25f))
        assertEquals(6_000L, blendClockMs(6_000, Float.NaN))
        assertEquals(6_000L, blendClockMs(6_000, -1f))
        // 1.4: PlanMemo
        val memo = PlanMemo()
        val p1 = memo.plan(listOf("a", "b")) { plan }
        val p2 = memo.plan(listOf("a", "b")) { error("must not recompute") }
        assertEquals(p1, p2); assertEquals(1, memo.runs)
        // 1.5: adoptLatePlan & analysisRetryDue
        assertTrue(adoptLatePlan(SmartPlan(180_000, 190_000, 0), 160_000, 200_000))
        assertFalse(adoptLatePlan(SmartPlan(180_000, 190_000, 0), 170_000, 200_000))
        assertTrue(analysisRetryDue(1, 0L, 60_000L))
        assertFalse(analysisRetryDue(1, 0L, 59_999L))
        assertFalse(analysisRetryDue(3, 0L, 120_000L))
        // 1.8: beats=false builds no beats
        val noBeats = buildEnv(sinePcm(100.0, 2_000, -10.0), 0, 2_000, beats = false)
        assertNull(noBeats.beats)
        assertNotNull(noBeats.kDb); assertNotNull(noBeats.peakDb)
        // 1.10: tempo-aware length shortens with gap and meets at swap past 1.5 %
        val outGrid = grid(120.0, 150_000, 26)
        val inGrid = grid(122.0, 0, 20) // 1.67 % gap -> > 1.5 %, longest = 7.5 s
        val aligned = alignToBeats(SmartPlan(184_000, 196_000, 2_000), outGrid, inGrid)!!
        assertTrue("tempo gap shortens blend below 10 s: ${aligned.blendMs}", aligned.blendMs < 10_000L)
        // 1.11: gapless join & sameAlbum
        val contTail = envelope(170_000, 200_000, -10f to 300)
        val contHead = envelope(0, 180_000, -10f to 300)
        assertTrue(gaplessJoin(contTail, contHead))
        assertTrue(sameAlbum("The Dark Side of the Moon", " the dark side of the moon "))
        val gapPlan = planSmartTransition(contTail, contHead)!!
        assertEquals(PlanWhy.GAPLESS, gapPlan.why)
        assertEquals(SMART_MIN_BLEND_MS, gapPlan.blendMs)
    }

    // --- Task 13.3 (Phase 2): planner, analysis, keys, vocals, structure ---

    @Test fun phase2PartialHeadsNeverPersistedAndStoreV5V6RoundTrip() {
        val dir = temp.newFolder("analysis")
        val store = AnalysisStore(dir, version = ANALYSIS_VERSION_MODEL, keys = true)
        val env = buildEnv(sinePcm(440.0, 2_000, -9.0), 0, 2_000)
        val keyed = TrackEnvelope(env.startMs, env.loudnessDb, env.lowDb, env.durationMs, null, env.kDb, KeyGuess(9, true, .82f), FloatArray(env.loudnessDb.size) { -15f }, env.peakDb)
        store.write("song1:head$PARTIAL_KEY_SUFFIX", keyed, true)
        assertNull("2.1: partial heads are never persisted to disk", store.read("song1:head$PARTIAL_KEY_SUFFIX", true))
        store.write("song1:head", keyed, true)
        val back = store.read("song1:head", true)!!
        assertEquals(KeyGuess(9, true, .82f), back.key)
        assertEquals(env.loudnessDb.size, back.kDb!!.size)
        assertEquals(env.loudnessDb.size, back.peakDb!!.size)
        assertEquals(env.loudnessDb.size, back.vocalDb!!.size)
    }

    @Test fun phase2GatesBassCheckChoiceEndingsKeysVocals() {
        // 2.2: bassChecked halves downbeatConfidence when another bar phase is >2 dB louder
        val beats = grid(120.0, 0, 8, confidence = .95f, downbeat = .8f)
        val low = FloatArray(160) { block -> if ((block % 20) in 5..6) -5f else -25f } // beat 2 louder than beat 1
        val env = TrackEnvelope(0, FloatArray(160) { -10f }, low, 16_000, beats)
        val checked = bassChecked(beats, env)
        assertEquals(.4f, checked.downbeatConfidence, 1e-5f)
        // 2.3: chooseTransition table
        assertEquals(Transition.SMART, chooseTransition(false, false, Ending.Plain, 0.0, true))
        assertEquals(Transition.ECHO, chooseTransition(true, true, Ending.Plain, .2, true))
        assertEquals(Transition.FADE, chooseTransition(true, false, Ending.FadeOut(180_000), 0.0, true))
        assertEquals(Transition.SWEEP, chooseTransition(true, false, Ending.Plain, 0.0, true, canSweep = true, keysClash = true))
        assertEquals(Transition.BEAT, chooseTransition(true, false, Ending.Plain, .02, true))
        assertEquals(Transition.SHORT, chooseTransition(true, false, Ending.Plain, .15, true))
        // 2.4: endings
        val fadeLevels = FloatArray(300) { i -> if (i < 220) -10f else -10f - (i - 220) * 0.25f }
        assertTrue(TrackEnvelope(170_000, fadeLevels, fadeLevels.copyOf(), 200_000).ending() is Ending.FadeOut)
        val cold = envelope(170_000, 200_000, -10f to 250, -70f to 50)
        assertEquals(Ending.Cold, cold.ending())
        // 2.5: clashing keys shorten blend to <= 6 s and sweeps remain off by default
        val tail = envelope(155_000, 200_000, -10f to 340, -20f to 100, -80f to 10)
        val head = envelope(0, 180_000, -30f to 120, -10f to 180)
        val c = KeyGuess(0, false, .8f); val fSharp = KeyGuess(6, false, .8f)
        val clashTail = TrackEnvelope(tail.startMs, tail.loudnessDb, tail.lowDb, tail.durationMs, key = c)
        val clashHead = TrackEnvelope(head.startMs, head.loudnessDb, head.lowDb, head.durationMs, key = fSharp)
        val clashPlan = planSmartTransition(clashTail, clashHead, onBeat = true, shelved = true)!!
        assertTrue("clashing keys <= 6 s: ${clashPlan.blendMs}", clashPlan.blendMs <= SMART_MAX_BLEND_MS / 2)
        assertFalse("3.3: SWEEPS_PLAYED is false", clashPlan.sweep)
        assertTrue("3.3: sweep still available when explicitly requested", planSmartTransition(clashTail, clashHead, onBeat = true, shelved = true, sweeps = true)!!.sweep)
        // 2.6: SingVocalReader + sungSpans()
        val orig = sinePcm(500.0, 2_000, -10.0)
        val inst = ShortArray(orig.size) // silence instrumental -> all vocal
        val vr = SingVocalReader(rate, 2, inst).apply { add(orig, orig.size) }
        val vocalEnv = TrackEnvelope(0, FloatArray(20) { -10f }, FloatArray(20) { -20f }, 2_000, vocalDb = vr.levelsDb())
        val spans = vocalEnv.sungSpans()!!
        assertEquals(1, spans.size)
        assertEquals(0L..2_000L, spans.single())
    }

    @Test fun phase2SongStructureAndStoreRoundTrip() {
        val sr = 22_050; val barMs = 2_000L
        val cMaj = doubleArrayOf(261.63, 329.63, 392.0)
        val aMin = doubleArrayOf(220.0, 261.63, 329.63)
        val fMaj = doubleArrayOf(174.61, 220.0, 261.63)
        data class Sec(val bars: Int, val notes: DoubleArray, val level: Double, val kick: Boolean)
        val sections = listOf(Sec(8, cMaj, .03, false), Sec(16, aMin, .1, true), Sec(16, fMaj, .2, true), Sec(16, aMin, .1, true), Sec(16, fMaj, .2, true), Sec(8, cMaj, .05, false))
        val bars = sections.sumOf { it.bars }; val durationMs = bars * barMs
        val pcm = ShortArray((sr * durationMs / 1_000).toInt() * 2)
        var bar = 0; var at = 0
        for (s in sections) {
            val end = ((bar + s.bars) * barMs * sr / 1_000).toInt()
            while (at < end) {
                val t = at.toDouble() / sr
                var x = s.notes.sumOf { sin(2 * PI * it * t) } * s.level / s.notes.size
                if (s.kick) { val sb = t % .5; x += .3 * exp(-sb * 30) * sin(2 * PI * 60 * sb) }
                val v = (x * 32767).toInt().coerceIn(-32768, 32767).toShort()
                pcm[at * 2] = v; pcm[at * 2 + 1] = v; at++
            }
            bar += s.bars
        }
        val chroma = ArrayList<DoubleArray?>()
        val builder = EnvelopeBuilder(sr, 2, 0, beats = false)
        val cb = ChromaBuilder(sr, 2) { _, c -> chroma += c }
        builder.add(pcm); cb.add(pcm)
        val e = builder.build(durationMs)
        val g = BeatGrid(120.0, LongArray(bars * 4) { it * 500L }, LongArray(bars) { it * barMs }, .95f, .9f)
        val s = readStructure(TrackEnvelope(e.startMs, e.loudnessDb, e.lowDb, e.durationMs, g, e.kDb), ChromaFrames(0, chroma))
        assertTrue(s.cues.size <= CUE_COUNT)
        assertEquals(144_000.0, s.outroStartMs!!.toDouble(), barMs.toDouble())
        assertEquals(16_000.0, s.entryMs!!.toDouble(), barMs.toDouble())
        val store = SongStructureStore(temp.newFolder("structure"))
        store.write("songA", s)
        val back = store.read("songA")!!
        assertEquals(s.durationMs, back.durationMs)
        assertEquals(s.outroStartMs, back.outroStartMs)
        assertEquals(s.entryMs, back.entryMs)
        assertArrayEquals(s.phraseLinesMs, back.phraseLinesMs)
    }

    // --- Task 13.4 (Phase 3): BlendLanes, BlendHeadroom, and Sweep EQ ---

    @Test fun phase3HardSwapWithinOneMillisecondAndHeadroomPreventsClipping() {
        // 3.1: hard swap lands within 1 ms
        val swapPlan = SmartPlan(194_000, 200_000, 0, swap = BassSwap(197_250, 0))
        val pair = blendLanes(200_000, 6_000, 0, swapPlan, shelved = true)
        val low = pair.outgoing.lowCutDb!!
        val swapAt = low.indices.first { low[it] != low[0] }
        val atUs = pair.outgoing.startUs + swapAt * pair.outgoing.stepUs
        assertTrue("swap within 1 ms: ${abs(atUs - 197_250_000)} us", abs(atUs - 197_250_000) <= 1_000)
        // 4.2: leadInUs glides smoothly from 1.0 to gain[0]
        assertEquals(LANE_LEAD_IN_US, pair.outgoing.leadInUs)
        assertEquals(0L, pair.incoming.leadInUs)
        assertEquals(1f, pair.outgoing.gainAt((pair.outgoing.startUs - LANE_LEAD_IN_US).toDouble()), 1e-6f)

        // 3.2: two full-scale noises never clip when headroom is applied
        val outNoise = noisePcm(1, 20_000, -4.8)
        val inNoise = noisePcm(2, 20_000, -4.8)
        val bare = SmartPlan(194_000, 200_000, 0)
        val outEnv = buildEnv(outNoise, 180_000, 200_000)
        val inEnv = buildEnv(inNoise, 0, 200_000)
        val withHeadroom = bare.copy(peaks = blendPeaks(bare, outEnv, inEnv, 0f, 0f))
        val looseMix = renderDesktopBlend(outNoise, 180_000, inNoise, 0, bare, smart = false)
        val heldMix = renderDesktopBlend(outNoise, 180_000, inNoise, 0, withHeadroom, smart = false)
        assertTrue("without headroom full-scale noises clip", looseMix.maxOf { abs(it) } > 1f)
        val heldPeakDb = 20 * log10(heldMix.maxOf { abs(it) }.toDouble())
        assertTrue("with headroom peak <= -0.1 dBFS, got $heldPeakDb", heldPeakDb <= -0.1)

        // 3.3: high-pass sweep filter attenuates 100 Hz while passing 4 kHz
        val eq = CanonicalFloatEqualizer(rate, 2).apply { blendSweep(1_500f); reset() }
        fun rmsAfterSweep(hz: Double): Double {
            val buf = FloatArray(rate * 2) { i -> (sin(2 * PI * hz * (i / 2) / rate) * .5).toFloat() }
            eq.reset(); eq.process(buf, rate, true)
            var sum = 0.0; for (i in rate until rate * 2) sum += buf[i].toDouble() * buf[i]
            return sqrt(sum / rate)
        }
        assertTrue("100 Hz strongly cut by 1.5 kHz HPF", rmsAfterSweep(100.0) < rmsAfterSweep(4_000.0) * 0.15)
    }

    // --- Task 13.5 (Phase 4): 60-blend single-output long run & transition-window stems ---

    @Test fun phase4SixtyBlendSingleOutputLongRunAndStems() {
        // 4.2: 60 consecutive single-output blends through DesktopTransitionRenderer with zero NaNs/late/missing frames
        val aNoise = noisePcm(10, 4_000, -8.0)
        val bNoise = noisePcm(11, 4_000, -8.0)
        val envA = buildEnv(aNoise, 196_000, 200_000)
        val envB = buildEnv(bNoise, 0, 200_000)
        val basePlan = SmartPlan(197_000, 200_000, 0, swap = BassSwap(198_500, 0))
        val plan = basePlan.copy(peaks = blendPeaks(basePlan, envA, envB, 0f, 0f))
        repeat(60) {
            val mixed = renderDesktopBlend(aNoise, 196_000, bNoise, 0, plan, smart = true)
            assertTrue("blend $it finite", mixed.all { s -> s.isFinite() })
            val peakDb = 20 * log10(mixed.maxOf { abs(it) }.toDouble())
            assertTrue("blend $it under -0.1 dBFS: $peakDb", peakDb <= -0.1)
        }

        // 4.4: stems fade outgoing vocals by 40 %, keep incoming vocals when STEM_INCOMING = false
        assertFalse(STEM_INCOMING)
        assertEquals(1f, stemVocalGain(true, 0.0, 0, 10_000_000), 1e-5f)
        assertEquals(0f, stemVocalGain(true, 4_000_000.0, 0, 10_000_000), 1e-5f)
        assertEquals(0f, stemVocalGain(false, 5_000_000.0, 0, 10_000_000), 1e-5f)
        assertEquals(1f, stemVocalGain(false, 9_000_000.0, 0, 10_000_000), 1e-5f)

        // Separate a 3 s non-periodic window with a mock SpectrogramMask that zeroes accompaniment (so vocal == original)
        val vocalTone = noisePcm(42, 3_000, -12.0)
        val window = separateStemWindow("song-out", rate, 2, 196_000, vocalTone, SpectrogramMask { FloatArray(it.size) })!!
        val stemPlan = SmartPlan(197_000, 199_000, 0)
        val lanes = blendLanes(199_000, 2_000, 0, stemPlan, shelved = true)
        val outArm = armStemWindow(window, lanes.outgoing, outgoing = true)!!
        val rendered = renderDesktopBlend(vocalTone, 196_000, ShortArray(vocalTone.size), 0, stemPlan, smart = true, outStem = outArm)
        assertEquals("aligned at shift 0", 0, outArm.shiftFrames)
        assertNull("no alignment/drift failure", outArm.failed)
        assertTrue("stem vocals applied", outArm.appliedFrames > rate / 2)
        // After 40 % (800 ms) of the 2 s blend, the vocal-only outgoing signal is nearly gone.
        var tailEnergy = 0.0
        val from = (1_200 * 48) * 2
        for (i in from until rendered.size) tailEnergy += rendered[i].toDouble() * rendered[i]
        val tailRms = sqrt(tailEnergy / (rendered.size - from))
        assertTrue("outgoing vocal suppressed past 40 %: rms=$tailRms", tailRms < 0.03)
    }
}
