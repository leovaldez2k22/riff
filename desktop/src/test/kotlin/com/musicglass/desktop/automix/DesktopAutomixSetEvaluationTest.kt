package com.musicglass.desktop.automix

import com.musicglass.desktop.CanonicalFloatEqualizer
import com.musicglass.desktop.SingModel
import com.musicglass.desktop.bundledSingModel
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Tasks 13.1–13.5 opt-in PC song-set scorer (no-op unless RIFF_AUTOMIX_PCM or RIFF_AUTOMIX_SONGS is set).
 * Runs desktop's own [DesktopBeatRuntime], [EnvelopeBuilder], [readStructure], [planSmartTransition],
 * [DesktopTransitionRenderer], and [separateStemWindow] against the owner's local PC datasets under `artifacts/automix`.
 */
class DesktopAutomixSetEvaluationTest {
    private val rate = 48_000

    private fun slice(file: File, fromMs: Long, ms: Long): ShortArray = RandomAccessFile(file, "r").use { input ->
        val from = fromMs * rate / 1_000 * 4
        val bytes = ByteArray(minOf(ms * rate / 1_000 * 4, input.length() - from).toInt())
        input.seek(from); input.readFully(bytes)
        ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    @Test fun scoreFiftySongWindowsIfPresent() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        DesktopBeatRuntime().use { model ->
            val windows = Regex("\"n\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
                .map { it.groupValues[1].toInt() to it.groupValues[2].toLong() }.toList()
            val only = System.getenv("RIFF_AUTOMIX_ONLY")?.split(',')?.map { it.trim().toInt() }?.toSet()
            val rows = windows.filter { only == null || it.first in only }.flatMap { (n, tailStart) ->
                listOf("head" to 0L, "tail" to tailStart).map { (part, startMs) ->
                    val bytes = File(folder, "$n.$part.pcm").readBytes()
                    val pcm = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
                    val mono = FloatArray(pcm.size / 2) { (pcm[2 * it] + pcm[2 * it + 1]) / 2f / 32768f }
                    val started = System.nanoTime()
                    val grid = modelBeats(mono, rate, startMs, model)
                    val ms = (System.nanoTime() - started) / 1_000_000
                    if (grid == null) "{\"n\":$n,\"part\":\"$part\",\"ms\":$ms}"
                    else "{\"n\":$n,\"part\":\"$part\",\"ms\":$ms,\"bpm\":${grid.bpm},\"confidence\":${grid.confidence}," +
                        "\"downbeatConfidence\":${grid.downbeatConfidence},\"beats\":${grid.beatsMs.joinToString(",", "[", "]")}," +
                        "\"downbeats\":${grid.downbeatsMs.joinToString(",", "[", "]")}}"
                }
            }
            File(folder, "desktop-model-beats.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
            println("DESKTOP_50_WINDOWS_WRITTEN=${rows.size}")
        }
    }

    @Test fun scoreWholeSongsAndOutrosAndLoudnessIfPresent() {
        val folder = System.getenv("RIFF_AUTOMIX_SONGS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val songs = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+)").findAll(File(folder, "songs.json").readText())
            .map { it.groupValues[1].toInt() to it.groupValues[2].toLong() }.toList()
        val only = System.getenv("RIFF_AUTOMIX_ONLY")?.split(',')?.map { it.trim().toInt() }?.toSet()
        val selected = songs.filter { only == null || it.first in only }
        val structFile = File(folder, "desktop-structure.json")
        fun parseSong(json: String): SongStructure {
            fun longs(key: String) = Regex("\"$key\":\\[([^\\]]*)]").find(json)!!.groupValues[1].split(',').filter { it.isNotBlank() }.map { it.trim().toLong() }.toLongArray()
            fun nullable(key: String) = Regex("\"$key\":(null|\\d+)").find(json)!!.groupValues[1].toLongOrNull()
            val cues = Regex("\\{\"atMs\":(\\d+),\"score\":([-\\d.E]+),\"changeDb\":([-\\d.E]+)}").findAll(json)
                .map { SongCue(it.groupValues[1].toLong(), it.groupValues[2].toFloat(), it.groupValues[3].toFloat()) }.toList()
            return SongStructure(
                Regex("\"durationMs\":(\\d+)").find(json)!!.groupValues[1].toLong(),
                Regex("\"bpm\":([\\d.]+)").find(json)?.groupValues?.get(1)?.toDouble() ?: 0.0,
                longs("phraseLines"), longs("longLines"), cues, nullable("outroStartMs"), nullable("entryMs"),
            )
        }
        DesktopBeatRuntime().use { model ->
            val structures = linkedMapOf<Int, SongStructure>()
            if (structFile.isFile && System.getenv("RIFF_AUTOMIX_REBUILD_STRUCTURE") != "1") {
                structFile.readText().lines().filter { it.startsWith("{\"n\":") }.forEach { line ->
                    structures[Regex("\"n\":(\\d+)").find(line)!!.groupValues[1].toInt()] = parseSong(line)
                }
            } else {
                val structRows = ArrayList<String>()
                for ((n, durationMs) in selected) {
                    val started = System.nanoTime()
                    val builder = EnvelopeBuilder(rate, 2, 0, beats = false)
                    val frames = ArrayList<DoubleArray?>()
                    val chroma = ChromaBuilder(rate, 2) { i, c -> while (frames.size < i) frames += null; frames += c }
                    val file = File(folder, "$n.pcm")
                    val mono = FloatArray((file.length() / 4).toInt())
                    var at = 0
                    RandomAccessFile(file, "r").use { input ->
                        val bytes = ByteArray(1 shl 16); val shorts = ShortArray(bytes.size / 2)
                        while (true) {
                            val read = input.read(bytes); if (read <= 0) break
                            val count = read / 2
                            ByteBuffer.wrap(bytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts, 0, count)
                            builder.add(shorts, count); chroma.add(shorts, count)
                            var i = 0
                            while (i + 1 < count && at < mono.size) { mono[at++] = (shorts[i] + shorts[i + 1]) / 2f / 32768f; i += 2 }
                        }
                    }
                    val env = builder.build(durationMs)
                    val grid = modelBeats(mono, rate, 0, model)?.let { bassChecked(it, env) }
                    val s = readStructure(TrackEnvelope(env.startMs, env.loudnessDb, env.lowDb, env.durationMs, grid, env.kDb), ChromaFrames(0, frames))
                    structures[n] = s
                    val ms = (System.nanoTime() - started) / 1_000_000
                    structRows += buildString {
                        append("{\"n\":$n,\"durationMs\":$durationMs,\"ms\":$ms")
                        if (grid != null) append(",\"bpm\":${grid.bpm},\"confidence\":${grid.confidence},\"downbeatConfidence\":${grid.downbeatConfidence},\"downbeats\":${grid.downbeatsMs.joinToString(",", "[", "]")}")
                        append(",\"phraseLines\":${s.phraseLinesMs.joinToString(",", "[", "]")},\"longLines\":${s.longLinesMs.joinToString(",", "[", "]")}")
                        append(",\"cues\":${s.cues.joinToString(",", "[", "]") { "{\"atMs\":${it.atMs},\"score\":${it.score},\"changeDb\":${it.changeDb}}" }}")
                        append(",\"outroStartMs\":${s.outroStartMs},\"entryMs\":${s.entryMs}}")
                    }
                }
                structFile.writeText(structRows.joinToString(",\n", "[\n", "\n]\n"))
            }

            // Stream envelopes only (not raw PCM) so all 33 songs fit comfortably inside a 512 MB JUnit heap.
            data class Envs(val tailFrom: Long, val smartTail: TrackEnvelope, val smartHead: TrackEnvelope, val tail: TrackEnvelope, val head: TrackEnvelope)
            fun envOf(pcm: ShortArray, startMs: Long, dur: Long, withModel: Boolean) =
                EnvelopeBuilder(rate, 2, startMs, if (withModel) model else null, beats = withModel, key = if (withModel) ChromaKeyReader(rate, 2) else null)
                    .apply { add(pcm, pcm.size) }.build(dur)
            val envs = selected.associate { (n, dur) ->
                val f = File(folder, "$n.pcm")
                val tailFrom = maxOf(0L, dur - ANALYSIS_LOCAL_TAIL_MS)
                val tPcm = slice(f, tailFrom, ANALYSIS_LOCAL_TAIL_MS)
                val smartTail = envOf(tPcm, tailFrom, dur, false); val tail = envOf(tPcm, tailFrom, dur, true)
                val hPcm = slice(f, 0, ANALYSIS_HEAD_MS)
                val smartHead = envOf(hPcm, 0, dur, false); val head = envOf(hPcm, 0, dur, true)
                n to Envs(tailFrom, smartTail, smartHead, tail, head)
            }
            val outroRows = ArrayList<String>()
            var maxPeakDb = -120.0
            var renderedBlends = 0
            for (i in selected.indices) {
                val (a, dur) = selected[i]; val b = selected[(i + 1) % selected.size].first
                val wa = envs.getValue(a); val wb = envs.getValue(b)
                val smart = planSmartTransition(wa.smartTail, wb.smartHead, onBeat = false)
                val automix = planSmartTransition(wa.tail, wb.head, onBeat = true, shelved = true)
                val withSong = planSmartTransition(wa.tail, wb.head, onBeat = true, shelved = true, outgoingSong = structures[a], incomingSong = structures[b])
                fun planJson(p: SmartPlan?) = p?.let { "{\"startMs\":${it.startMs},\"endMs\":${it.endMs},\"blendMs\":${it.blendMs},\"echo\":${it.echo != null}}" } ?: "null"
                outroRows += "{\"n\":$a,\"next\":$b,\"durationMs\":$dur,\"ending\":\"${wa.tail.ending()}\",\"bpm\":${wa.tail.beats?.bpm}," +
                    "\"smart\":${planJson(smart)},\"automix\":${planJson(automix)},\"automixSong\":${planJson(withSong)}}"
                if (withSong != null) {
                    val tailPcm = slice(File(folder, "$a.pcm"), withSong.startMs, withSong.blendMs)
                    val headPcm = slice(File(folder, "$b.pcm"), withSong.incomingStartMs, withSong.blendMs)
                    val renderer = DesktopTransitionRenderer(withSong, true)
                    val eqA = CanonicalFloatEqualizer(rate, 2); val eqB = CanonicalFloatEqualizer(rate, 2)
                    val frames = (renderer.endFrame - renderer.startFrame).toInt()
                    val aBuf = FloatArray(1024 * 2); val bBuf = FloatArray(1024 * 2)
                    var done = 0; var peak = 0f
                    while (done < frames) {
                        val n = minOf(1024, frames - done)
                        for (k in 0 until n * 2) {
                            val idx = done * 2 + k
                            aBuf[k] = if (idx in tailPcm.indices) tailPcm[idx] / 32768f else 0f
                            bBuf[k] = if (idx in headPcm.indices) headPcm[idx] / 32768f else 0f
                        }
                        renderer.render(aBuf, bBuf, n, n, renderer.startFrame + done, eqA, eqB, true, true, 1f)
                        for (k in 0 until n * 2) peak = maxOf(peak, abs(aBuf[k]))
                        done += n
                    }
                    val db = if (peak <= 0f) -120.0 else 20 * log10(peak.toDouble())
                    if (db > maxPeakDb) maxPeakDb = db
                    renderedBlends++
                }
            }
            File(folder, "desktop-outro-plans.json").writeText(outroRows.joinToString(",\n", "[\n", "\n]\n"))
            println("DESKTOP_SONGS_DONE=${selected.size} BLENDS=$renderedBlends MAX_PEAK_DB=${"%.2f".format(maxPeakDb)}")

            // 4.4 offline stems check on the first song using desktop's real bundled Spleeter model
            if (selected.isNotEmpty() && System.getenv("RIFF_AUTOMIX_STEMS") == "1") {
                val (a, dur) = selected.first()
                val tailFrom = maxOf(0L, dur - ANALYSIS_LOCAL_TAIL_MS)
                val seg = slice(File(folder, "$a.pcm"), tailFrom, 6_000L)
                val cacheDir = File(System.getProperty("java.io.tmpdir"), "riff-desktop-sing-eval")
                SingModel(bundledSingModel(cacheDir)).use { sing ->
                    val t0 = System.nanoTime()
                    val stemWin = separateStemWindow("song-$a", rate, 2, tailFrom, seg, sing)!!
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    var rms = 0.0; for (s in stemWin.vocals) rms += (s / 32768.0) * (s / 32768.0)
                    println("DESKTOP_STEM_EVAL song=$a took_ms=$ms frames=${stemWin.frames} vocal_rms=${"%.4f".format(sqrt(rms / stemWin.vocals.size))}")
                }
            }
        }
    }
}
