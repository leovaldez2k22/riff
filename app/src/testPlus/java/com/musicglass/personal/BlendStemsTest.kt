package com.musicglass.personal

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Automix plan 4.4 (Riff+): a vocal clash's windows, separated ahead and taken away in turn while the blend plays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class BlendStemsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val rate = 8_000

    /** A song as an instrumental (a tone) and vocals (noise, so it lines up in one place only), from [fromMs]. */
    private fun instrumental(frame: Long) = (6_000 * sin(2 * PI * 220 * frame / rate)).toInt()
    private fun vocal(frame: Long, seed: Int): Int { var x = (frame * 1_103_515_245 + seed * 12_345 + 7) and 0x7fffffff; x = x xor (x shr 13); return (x % 6_001 - 3_000).toInt() }
    private fun window(id: String, seed: Int, fromMs: Long, lengthMs: Long): StemWindow {
        val start = fromMs * rate / 1_000; val n = (lengthMs * rate / 1_000).toInt()
        val original = ShortArray(n) { (instrumental(start + it) + vocal(start + it, seed)).toShort() }
        val vocals = ShortArray(n) { vocal(start + it, seed).toShort() }
        return StemWindow(id, rate, 1, fromMs, original, vocals)
    }

    private val plan = SmartPlan(startMs = 10_000, endMs = 18_000, incomingStartMs = 2_000, vocalBeats = 4.0)
    private val lines = mutableListOf<String>()
    private fun stems(ready: Boolean = true): BlendStems = BlendStems(context).apply {
        refusal = { null }
        val never = CompletableDeferred<Unit>()
        separate = { item, _, head, fromMs, lengthMs ->
            if (!ready) never.await()
            window(item.mediaId, if (head) 2 else 1, fromMs, lengthMs)
        }
        prepare(MediaItem.Builder().setMediaId("a").build(), 200_000, MediaItem.Builder().setMediaId("b").build(), plan) { lines += it }
        if (ready) runBlocking { preparing()?.join() }
    }
    /** The blend's lanes as the Crossfader builds them: 8 s from the outgoing song's 10 s and the incoming one's 2 s. */
    private fun lane(startMs: Long) = BlendLanes(startMs * 1_000, 1_000_000, FloatArray(9) { 1f })

    private fun processor(stems: BlendStems, id: String, atMs: Long) = StemLaneProcessor(stems).apply {
        val timeline = SinglePeriodTimeline(60_000_000, true, false, false, null, MediaItem.Builder().setMediaId(id).build())
        configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))
        flush(AudioProcessor.StreamMetadata.Builder().setTimeline(timeline).setPeriodUid(timeline.getUidOfPeriod(0)).setPositionOffsetUs(atMs * 1_000).build())
    }
    private fun StemLaneProcessor.play(fromMs: Long, frames: Int, offsetFrames: Int = 0, played: (Long) -> Int): ShortArray {
        val start = fromMs * rate / 1_000 + offsetFrames
        val b = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) b.putShort(played(start + f).toShort())
        b.flip(); queueInput(b)
        val out = output.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(out.remaining()).also { out.get(it) }
    }

    @Test fun theOutgoingVocalsGoFirstAndTheIncomingOnesComeInAfter() {
        val start = 10_000_000L; val length = 8_000_000L
        fun out(share: Double) = stemVocalGain(true, start + share * length, start, length)
        fun inc(share: Double) = stemVocalGain(false, start + share * length, start, length)
        assertEquals(1f, out(-.1), 0f); assertEquals(1f, out(0.0), 0f); assertEquals(0f, out(STEM_OUT_GONE), 1e-6f); assertEquals(0f, out(1.0), 0f)
        assertEquals(0f, inc(0.0), 0f); assertEquals(0f, inc(STEM_IN_FROM), 1e-6f); assertEquals(1f, inc(STEM_IN_FULL), 1e-6f); assertEquals(1f, inc(1.2), 0f)
        // Never both singing: the incoming vocals start only once the outgoing ones are gone.
        for (k in 0..100) { val s = k / 100.0; assertTrue("at $s", out(s) == 0f || inc(s) == 0f) }
        for (k in 1..100) { assertTrue(out(k / 100.0) <= out((k - 1) / 100.0)); assertTrue(inc(k / 100.0) >= inc((k - 1) / 100.0)) }
    }

    @Test fun thePlayedSamplesAreFoundAMillisecondOffAndOtherAudioIsNot() {
        val w = window("a", 1, 9_000, 4_000)
        val from = 2_000L
        val late = ShortArray(1_024) { w.original[(from + 8 + it).toInt()] }
        val (shift, db) = stemShift(w, late, late.size, from, 40)!!
        assertEquals(8, shift)
        assertTrue("$db dB", db < -60)
        val other = ShortArray(1_024) { vocal(it.toLong(), 9).toShort() }
        assertTrue(stemShift(w, other, other.size, from, 40)!!.second > STEM_MATCH_DB)
        assertNull(stemShift(w, ShortArray(1_024), 1_024, from, 40))
    }

    @Test fun aWindowsEdgeAndItsColdFirstFramesAreNotJudged() {
        val w = window("a", 1, 9_000, 4_000)
        // The outgoing song plays into its window: a buffer across the start would be judged with shift 0 out
        // of reach; and its decode's first frames, cold after the seek, are not yet the song.
        val across = ShortArray(1_024) { if (it < 100) 0 else w.original[it - 100] }
        assertNull(stemShift(w, across, across.size, -100, 40))
        val settling = ShortArray(1_024) { w.original[924 + it] }
        assertNull("a cold decode's first frames", stemShift(w, settling, settling.size, 924, 40))
        val next = ShortArray(1_024) { w.original[2_000 + it] }
        assertEquals(0, stemShift(w, next, next.size, 2_000, 40)!!.first)
    }

    @Test fun inTheBlendTheOutgoingSongLosesItsVocalsAndTheIncomingOneKeepsThem() {
        val stems = stems()
        assertTrue(lines.single(), lines.single().startsWith("blend_stems_ready ") && "in_ms" !in lines.single())
        stems.lanes(lane(10_000), lane(2_000))
        // Half-way through the blend: the outgoing song is its instrumental, a millisecond off as after a seek.
        val out = processor(stems, "a", 14_000).play(14_000, 1_600, offsetFrames = 8) { instrumental(it) + vocal(it, 1) }
        for (f in 400 until 1_600) assertTrue("outgoing $f", abs(out[f] - instrumental(14_000L * rate / 1_000 + 8 + f)) <= 1)
        // 22 Nov (STEM_INCOMING off): the incoming song keeps its vocals from its first frame; only its window's
        // separation is skipped.
        val early = processor(stems, "b", 4_600).play(4_600, 800) { instrumental(it) + vocal(it, 2) }
        for (f in 0 until 800) assertEquals(instrumental(4_600L * rate / 1_000 + f) + vocal(4_600L * rate / 1_000 + f, 2), early[f].toInt())
        val late = processor(stems, "b", 9_400).play(9_400, 800) { instrumental(it) + vocal(it, 2) }
        for (f in 0 until 800) assertEquals(instrumental(9_400L * rate / 1_000 + f) + vocal(9_400L * rate / 1_000 + f, 2), late[f].toInt())
        stems.lanes(null, null)
        val outLine = lines.single { it.startsWith("blend_stems part=out") }
        assertTrue(outLine, outLine.contains("applied=true") && outLine.contains("shift_frames=8") && !outLine.contains("why="))
        assertTrue(lines.none { it.startsWith("blend_stems part=in") })
        // Once the blend is over the song passes through untouched.
        val after = processor(stems, "a", 14_000).play(14_000, 400) { instrumental(it) + vocal(it, 1) }
        for (f in 0 until 400) assertEquals(instrumental(14_000L * rate / 1_000 + f) + vocal(14_000L * rate / 1_000 + f, 1), after[f].toInt())
    }

    @Test fun audioThatIsNotTheWindowIsLeftAlone() {
        val stems = stems()
        stems.lanes(lane(10_000), lane(2_000))
        val out = processor(stems, "a", 14_000).play(14_000, 800) { vocal(it, 5) }
        for (f in 0 until 800) assertEquals(vocal(14_000L * rate / 1_000 + f, 5), out[f].toInt())
        stems.lanes(null, null)
        assertTrue(lines.single { it.startsWith("blend_stems part=out") }.let { it.contains("applied=false") && it.contains("why=mismatch") })
    }

    @Test fun windowsNotReadyWhenTheBlendStartsLeaveTodaysBlend() {
        val stems = stems(ready = false)
        stems.lanes(lane(10_000), lane(2_000))
        assertEquals(listOf("blend_stems why=late"), lines)
        val out = processor(stems, "a", 14_000).play(14_000, 400) { instrumental(it) + vocal(it, 1) }
        for (f in 0 until 400) assertEquals(instrumental(14_000L * rate / 1_000 + f) + vocal(14_000L * rate / 1_000 + f, 1), out[f].toInt())
        assertNotNull(stems.preparing()); stems.release()
    }

    @Test fun aBlendStartedOffItsWindowsIsNotArmed() {
        val stems = stems()
        // The plan's windows run from 9 s; a blend that starts at 5 s is not the one they were made for.
        stems.lanes(lane(5_000), null)
        assertTrue(lines.last(), lines.last() == "blend_stems part=out why=moved")
        stems.lanes(null, null)
        assertEquals(2, lines.size)
    }
}
