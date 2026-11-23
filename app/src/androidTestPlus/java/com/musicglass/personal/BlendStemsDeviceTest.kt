package com.musicglass.personal

import android.media.MediaDataSource
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Automix plan 4.4 on the phone, playing nothing: for pairs of songs this debug build has downloaded (up to
 * `-e stemPairs 4`; first pairs whose timed lyrics clash in the windows, then any), a 12 s blend from 20 s before the outgoing song's end into the incoming one's 10 s. The windows are
 * separated as the app does (time and memory written), then each song is decoded through Media3's extractor from a
 * few seconds before its part, as playback reads it, and run through [StemLaneProcessor]: it must line up and take the
 * vocals away. Each pair's blend is written as two WAVs in `files/stems/`, today's and with stems, for the owner's
 * rating. Run in the morning plan's phone session:
 *   adb shell am instrument -w -e class com.musicglass.personal.BlendStemsDeviceTest com.musicglass.personal.debug.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class BlendStemsDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "stems").also { it.mkdirs() }
    private fun log(line: String) { Log.i("BlendStems", line); File(dir, "stems.txt").appendText(line + "\n") }

    @Test
    fun clashingWindowsAreSeparatedInTimeAndLineUpWithPlayback() {
        // The phone freezes an app with nothing on screen, so the app stays in front.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.runOnMainSync { activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        try { measure() } finally { instrumentation.runOnMainSync { activity.finish() } }
    }

    private fun measure() = runBlocking {
        val pairs = InstrumentationRegistry.getArguments().getString("stemPairs")?.toIntOrNull() ?: 4
        val store = OfflineMusicStore.get(context)
        // A cold test process reads the account scope as unverified until the session has loaded; wait for it.
        val until = System.currentTimeMillis() + 20_000
        while (store.currentScope == UNVERIFIED_SCOPE_KEY && System.currentTimeMillis() < until) kotlinx.coroutines.delay(250)
        log("scope=${if (store.currentScope == UNVERIFIED_SCOPE_KEY) "unverified" else "account"}")
        // The track's own duration is not saved with a download; the row's is, and the file's is the last resort.
        val songs = store.rows(store.currentScope).mapNotNull { row -> store.audio(store.currentScope, row.track.videoId)?.let { f -> (row.durationMs.takeIf { it > 0 } ?: row.track.durationMs ?: fileMs(f)).takeIf { it > 60_000 }?.let { Triple("yt:${row.track.videoId}", f, it) } } }
        log("downloads=${songs.size}")
        assumeTrue("fewer than two downloaded songs in this build", songs.size >= 2)
        // Real clashes first: both songs sung in their windows by their downloaded timed lyrics, as Automix reads them.
        val sung = songs.associate { (id, _, ms) ->
            val spans = store.lyrics(store.currentScope, id.removePrefix("yt:"))?.takeIf { it.timed }?.let { vocalSpans(it.lines) }.orEmpty()
            fun sungIn(from: Long, to: Long) = spans.sumOf { maxOf(0L, minOf(it.last, to) - maxOf(it.first, from)) } >= 3_000
            id to (sungIn(ms - 20_000, ms - 8_000) to sungIn(10_000, 22_000))
        }
        val clashing = songs.flatMap { a -> songs.filter { b -> b !== a && sung[a.first]!!.first && sung[b.first]!!.second }.map { a to it } }
        val chosen = ArrayList<Pair<Triple<String, File, Long>, Triple<String, File, Long>>>()
        for (pair in clashing) if (chosen.size < pairs && chosen.none { it.first === pair.first || it.second === pair.second }) chosen += pair
        val clashes = chosen.size
        for (k in 0 until songs.size - 1) if (chosen.size < pairs) chosen += songs[k] to songs[k + 1]
        log("songs=${songs.size} with_lyrics=${sung.values.count { it.first || it.second }} clash_pairs=$clashes of ${chosen.size}")
        var good = 0; var tried = 0
        for ((k, pair) in chosen.withIndex()) {
            val (outId, outFile, outMs) = pair.first; val (inId, inFile, _) = pair.second
            log("pair=$k clash=${if (k < clashes) 1 else 0} out=$outId in=$inId")
            val plan = SmartPlan(startMs = outMs - 20_000, endMs = outMs - 8_000, incomingStartMs = 10_000, vocalBeats = 8.0)
            val lines = ArrayList<String>()
            val stems = BlendStems(context)
            val heapBefore = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
            stems.prepare(MediaItem.Builder().setMediaId(outId).build(), outMs, MediaItem.Builder().setMediaId(inId).build(), plan) { lines += it }
            stems.preparing()?.join()
            val heapAfter = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
            tried++
            lines.forEach { log("pair=$k $it") }
            log("pair=$k heap_mb=${(heapAfter - heapBefore) / 1_048_576}")
            if (lines.none { it.startsWith("blend_stems_ready") }) continue
            val lanes = blendLanes(plan.endMs, plan.blendMs, plan.incomingStartMs, plan, shelved = false)
            stems.lanes(lanes.outgoing, lanes.incoming)
            val out = played(stems, outId, outFile, plan.startMs - 3_000, plan.blendMs + 3_000)
            val inc = played(stems, inId, inFile, plan.incomingStartMs, plan.blendMs)
            stems.lanes(null, null)
            val arms = lines.drop(lines.indexOfFirst { it.startsWith("blend_stems_ready") } + 1)
            arms.forEach { log("pair=$k $it") }
            // How much the lanes took away where each song's vocals are fully out: the window's vocals, as heard.
            fun removedDb(p: Played?, fromMs: Long, toMs: Long): String {
                p ?: return "none"
                val a = maxOf(0, ((fromMs - p.startMs) * p.rate / 1_000).toInt() * p.channels); val b = minOf(p.raw.size, ((toMs - p.startMs) * p.rate / 1_000).toInt() * p.channels)
                var raw = 0.0; var gone = 0.0
                for (i in a until b) { val r = p.raw[i].toDouble(); val d = r - p.processed[i]; raw += r * r; gone += d * d }
                return if (raw <= 0) "none" else "%.1f".format(java.util.Locale.ROOT, 10 * kotlin.math.log10(maxOf(gone, 1e-9) / raw))
            }
            val share = { x: Double -> (plan.blendMs * x).toLong() }
            log("pair=$k out_removed_db=${removedDb(out, plan.startMs + share(STEM_OUT_GONE), plan.endMs)} in_removed_db=${removedDb(inc, plan.incomingStartMs, plan.incomingStartMs + share(STEM_IN_FROM))}")
            if (arms.size == (if (STEM_INCOMING) 2 else 1) && arms.all { it.contains("applied=true") && !it.contains("why=") }) good++
            if (out != null && inc != null && out.rate == inc.rate && out.channels == inc.channels) {
                render(File(dir, "pair$k-today.wav"), out, inc, plan, lanes, processed = false)
                render(File(dir, "pair$k-stems.wav"), out, inc, plan, lanes, processed = true)
            } else log("pair=$k render=skipped (rates differ)")
            stems.release()
        }
        log("pairs=$tried clash_pairs=$clashes lined_up=$good")
        assertTrue("not every pair's windows lined up with playback", tried > 0 && good == tried)
    }

    /** A song's part as played (decoded through Media3's extractor) and after the stem lanes, from its decode's start. */
    private class Played(val rate: Int, val channels: Int, val startMs: Long, val raw: ShortArray, val processed: ShortArray)

    private fun played(stems: BlendStems, id: String, file: File, fromMs: Long, lengthMs: Long): Played? {
        val raw = ShortList(); val processed = ShortList()
        var rate = 0; var channels = 0; var start = 0L
        TrackAnalysis.span(context, CachedTail(FileSource(file), 0), null, fromMs, lengthMs, false) { r, c, at ->
            rate = r; channels = c; start = at
            val timeline = SinglePeriodTimeline(600_000_000, true, false, false, null, MediaItem.Builder().setMediaId(id).build())
            val p = StemLaneProcessor(stems).apply {
                configure(AudioProcessor.AudioFormat(r, c, C.ENCODING_PCM_16BIT))
                flush(AudioProcessor.StreamMetadata.Builder().setTimeline(timeline).setPeriodUid(timeline.getUidOfPeriod(0)).setPositionOffsetUs(at * 1_000).build())
            }
            PcmSink { samples, n ->
                raw.add(samples, n)
                val b = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.LITTLE_ENDIAN); b.asShortBuffer().put(samples, 0, n); b.limit(n * 2)
                p.queueInput(b)
                val o = p.output.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); val got = ShortArray(o.remaining()); o.get(got); processed.add(got, got.size)
            }
        } ?: return null
        return Played(rate, channels, start, raw.toArray(), processed.toArray())
    }

    /** The blend as the lanes level it: the outgoing song from its start, the incoming one from its entry, summed. */
    private fun render(file: File, out: Played, inc: Played, plan: SmartPlan, lanes: BlendLanePair, processed: Boolean) {
        val rate = out.rate; val ch = out.channels
        val frames = (plan.blendMs * rate / 1_000).toInt()
        val a = if (processed) out.processed else out.raw; val b = if (processed) inc.processed else inc.raw
        val aFrom = ((plan.startMs - out.startMs) * rate / 1_000).toInt(); val bFrom = ((plan.incomingStartMs - inc.startMs) * rate / 1_000).toInt()
        val pcm = ByteBuffer.allocate(frames * ch * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) {
            val ga = lanes.outgoing.gainAt((plan.startMs * 1_000 + f * 1e6 / rate)); val gb = lanes.incoming.gainAt((plan.incomingStartMs * 1_000 + f * 1e6 / rate))
            for (c in 0 until ch) {
                val x = a.getOrElse((aFrom + f) * ch + c) { 0 } * ga + b.getOrElse((bFrom + f) * ch + c) { 0 } * gb
                pcm.putShort(x.toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.capacity()); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(ch.toShort())
            putInt(rate); putInt(rate * ch * 2); putShort((ch * 2).toShort()); putShort(16); put("data".toByteArray()); putInt(pcm.capacity())
        }
        file.outputStream().use { it.write(header.array()); it.write(pcm.array()) }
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
    private fun fileMs(f: File): Long = android.media.MediaMetadataRetriever().run {
        try { setDataSource(f.path); extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } catch (_: Exception) { 0L } finally { release() }
    }
}
