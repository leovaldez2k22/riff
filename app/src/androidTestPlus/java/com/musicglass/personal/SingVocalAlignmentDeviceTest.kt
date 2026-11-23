package com.musicglass.personal

import android.media.MediaDataSource
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.log10

/**
 * Automix plan 2.6 (a) on the phone: Riff+'s vocal lane is the song less the instrumental Sing kept for it, so it is as
 * good as the separation only if the two are in step, sample for sample, as the analysis decodes the song. For each
 * song this debug build has downloaded (up to `-e vocalSongs 4`): Sing prepares it on the phone; a window decoded the
 * way Sing reads it is compared with the kept instrumental at shifts of up to 50 ms, and the leftover must be least at
 * no shift; and the end's vocal lane through Media3's extractor (a cached stream's path) is compared block for block
 * with the platform extractor's (a file's path). Writes nothing outside this build. Run with the phone muted:
 *   adb shell am instrument -w -e class com.musicglass.personal.SingVocalAlignmentDeviceTest com.musicglass.personal.debug.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class SingVocalAlignmentDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(line: String) { Log.i("VocalAlign", line); println(line); File(context.filesDir, "vocal-align.txt").appendText(line + "\n") }

    @Test
    fun theVocalLaneIsTheSongLessItsInstrumentalInStep() {
        // The phone freezes an app with nothing on screen (as AutomixHeadsInstrumentation found), so the app stays in front.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.runOnMainSync { activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        try { measure() } finally { instrumentation.runOnMainSync { activity.finish() } }
    }

    private fun measure() = runBlocking {
        val count = InstrumentationRegistry.getArguments().getString("vocalSongs")?.toIntOrNull() ?: 4
        val store = OfflineMusicStore.get(context)
        val songs = store.downloadList(store.currentScope).mapNotNull { t -> store.audio(store.currentScope, t.videoId)?.let { t to it } }.take(count)
        assumeTrue("no downloaded songs in this build", songs.isNotEmpty())
        var aligned = 0; var agreeing = 0
        for ((track, file) in songs) {
            val id = "yt:${track.videoId}"
            if (SingStore.get(context).open(id) == null) {
                val began = System.currentTimeMillis()
                val failure = prepareSing(context, id, track.durationMs ?: 0L) {}
                log("$id sing=${failure ?: "kept"} ms=${System.currentTimeMillis() - began}")
                if (failure != null) continue
            }
            val sing = SingStore.get(context).open(id) ?: continue
            // Where the offset comes from: the same measure from the song's very start (no seek) and further in, and the
            // decoder's first timestamps, in microseconds, from the start and after a seek.
            val along = listOf(0.0, 0.2, 0.7, 0.95).joinToString(" ") { share -> bestShift(file, sing, share).let { "$share:${it.frames}/${"%.1f".format(it.atStatedDb)}/reader${"%.2f".format(it.readerDb)}" } }
            log("$id shifts_by_share=$along first_pts_us=${firstTimes(file, 0)} after_seek_pts_us=${firstTimes(file, 60_000_000)}")
            val shift = bestShift(file, sing)
            log("$id rate=${sing.rate} channels=${sing.channels} best_shift_frames=${shift.frames} at_stated_db=${"%.1f".format(shift.atStatedDb)} leftover_db=${"%.1f".format(shift.leftoverDb)} reader_db=${"%.2f".format(shift.readerDb)}")
            // In step: what StemVocalReader leaves of the instrumental is within 1 dB of the least that any place leaves.
            if (shift.readerDb < 1.0) aligned++
            val platform = TrackAnalysis.envelope(context, Uri.fromFile(file), -60_000, 60_000, beatModel = false, beats = false, mediaId = id)
            val media3 = TrackAnalysis.envelope(context, CachedTail(FileSource(file), 60_000), null, beatModel = false, beats = false, mediaId = id)
            val a = platform?.vocalDb; val b = media3?.vocalDb
            if (platform == null || media3 == null || a == null || b == null) { log("$id lanes platform=${a?.size} media3=${b?.size}"); continue }
            // Block i of each starts at its own startMs; compare the blocks that cover the same place.
            val offset = ((media3.startMs - platform.startMs) / ENVELOPE_BLOCK_MS).toInt()
            val pairs = a.indices.mapNotNull { i -> b.getOrNull(i - offset)?.let { a[i] to it } }
            val medianGap = pairs.map { abs(it.first - it.second) }.sorted().let { it.getOrElse(it.size / 2) { 0f } }
            val sungA = platform.sungSpans().orEmpty(); val sungB = media3.sungSpans().orEmpty()
            val blocks = pairs.indices.map { platform.startMs + it * ENVELOPE_BLOCK_MS + ENVELOPE_BLOCK_MS / 2 }
            val same = blocks.count { at -> sungA.any { at in it } == sungB.any { at in it } }
            val agreement = if (blocks.isEmpty()) 0.0 else same.toDouble() / blocks.size
            val sungShare = blocks.count { at -> sungA.any { at in it } }.toDouble() / blocks.size.coerceAtLeast(1)
            log("$id starts platform=${platform.startMs} media3=${media3.startMs} blocks=${pairs.size} median_gap_db=${"%.2f".format(medianGap)} sung_agreement=${"%.3f".format(agreement)} sung_share=${"%.2f".format(sungShare)}")
            if (agreement >= 0.8) agreeing++
        }
        log("songs=${songs.size} aligned=$aligned media3_agreeing=$agreeing")
        assertTrue("not every song's instrumental is in step with its decode", aligned == songs.size)
        assertTrue("Media3's lane disagrees with the platform's", agreeing == songs.size)
    }

    /** The first few output buffers' times and frame counts, decoding from [seekUs]. */
    private fun firstTimes(file: File, seekUs: Long): String {
        val extractor = android.media.MediaExtractor().apply { setDataSource(file.path) }
        val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        extractor.selectTrack(track); extractor.seekTo(seekUs, android.media.MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val format = extractor.getTrackFormat(track)
        val codec = android.media.MediaCodec.createDecoderByType(format.getString(android.media.MediaFormat.KEY_MIME)!!).apply { configure(format, null, null, 0); start() }
        val info = android.media.MediaCodec.BufferInfo(); val seen = ArrayList<String>()
        val inputs = ArrayList<Long>()
        try {
            var guard = 0
            while (seen.size < 4 && guard++ < 2_000) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) { val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0); if (n < 0) break; if (inputs.size < 3) inputs += extractor.sampleTime; codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o >= 0) { if (info.size > 0) seen += "${info.presentationTimeUs}+${info.size / 4}"; codec.releaseOutputBuffer(o, false) }
            }
        } finally { codec.stop(); codec.release(); extractor.release() }
        return "${format.getString(android.media.MediaFormat.KEY_MIME)} in=${inputs.joinToString(",")} out=${seen.joinToString(",")}"
    }

    /** [frames]: the shift of the instrumental against the window's stated start that leaves the least of it;
     *  [atStatedDb]: the leftover at the stated start against that; [leftoverDb]: the least against the song itself;
     *  [readerDb]: what [StemVocalReader] itself leaves against the least. Mono, as the reader reads it. */
    private class Shift(val frames: Int, val atStatedDb: Double, val leftoverDb: Double, val readerDb: Double)

    private fun bestShift(file: File, sing: SingTrack, share: Double = 0.4): Shift {
        val song = ArrayList<Float>(); var start = 0L
        var reader: StemVocalReader? = null
        TrackAnalysis.window(context, Uri.fromFile(file), share, 6_000) { _, _, at ->
            start = at
            val r = StemVocalReader(sing, at).also { reader = it }
            PcmSink { samples, n -> r.add(samples, n); var i = 0; while (i + sing.channels <= n) { var v = 0f; for (c in 0 until sing.channels) v += samples[i + c] / 32768f; song += v / sing.channels; i += sing.channels } }
        }
        val mono = song.toFloatArray()
        val base = start * sing.rate / 1_000
        val reach = sing.rate / 20
        fun instr(f: Long): Float { if (f < 0 || f >= sing.frames) return 0f; var v = 0f; for (c in 0 until sing.channels) v += sing.samples.get((f * sing.channels + c).toInt()) / 32768f; return v / sing.channels }
        val inst = FloatArray(mono.size + 2 * reach) { instr(base - reach + it) }
        fun leftover(s: Int): Double { var e = 0.0; for (f in mono.indices) { val d = mono[f] - inst[f + reach + s]; e += d * d }; return e }
        var best = 0; var bestE = leftover(0)
        for (s in -reach..reach step 8) { val e = leftover(s); if (e < bestE) { bestE = e; best = s } }
        for (s in best - 8..best + 8) if (s in -reach..reach) { val e = leftover(s); if (e < bestE) { bestE = e; best = s } }
        val songE = mono.sumOf { (it * it).toDouble() }.coerceAtLeast(1e-12)
        // The reader's blocks are each block's mean power: back to a sum over the frames it covered, and the least over the same frames.
        val blockFrames = (sing.rate * ENVELOPE_BLOCK_MS / 1_000).toInt()
        val levels = reader?.levelsDb() ?: FloatArray(0)
        val readerE = levels.sumOf { Math.pow(10.0, it / 10.0) * blockFrames }
        val covered = minOf(mono.size, levels.size * blockFrames)
        var leastE = 0.0; for (f in 0 until covered) { val d = mono[f] - inst[f + reach + best]; leastE += d * d }
        return Shift(best, 10 * log10(leftover(0) / bestE.coerceAtLeast(1e-12)), 10 * log10(bestE.coerceAtLeast(1e-12) / songE),
            10 * log10(readerE.coerceAtLeast(1e-12) / leastE.coerceAtLeast(1e-12)))
    }

    private class FileSource(file: File) : MediaDataSource() {
        private val raf = RandomAccessFile(file, "r")
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= raf.length()) return -1
            raf.seek(position); return raf.read(buffer, offset, size)
        }
        override fun getSize() = raf.length()
        override fun close() = raf.close()
    }
}
