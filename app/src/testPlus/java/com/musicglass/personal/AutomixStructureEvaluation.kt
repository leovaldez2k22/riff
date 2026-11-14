package com.musicglass.personal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import org.junit.Test

/**
 * Automix plan 2.8 (14 November 2026): whole-song structure as Riff+ reads it on the phone ([SongStructureReader.read]
 * less Android's decoder), over the whole songs `scripts/automix/extract_songs.py` wrote (48 kHz stereo). Runs only when
 * RIFF_AUTOMIX_SONGS names that folder; the songs stay on the owner's PC, so elsewhere it does nothing. Writes
 * `structure.json` there: each song's grid, cues, phrase lines, outro and entry, and a per-second loudness strip, for
 * the owner's marking sheet. RIFF_AUTOMIX_ONLY (song numbers, comma-separated) limits the run; RIFF_AUTOMIX_GATE sets the
 * downbeat gate instead of the phone's and writes `structure-gate<value>.json`. Pass `--rerun`.
 */
class AutomixStructureEvaluation {
    private class PcBeatLogits(model: ByteArray) : BeatLogits {
        private val env = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
        private val session = env.createSession(model, OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2); setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); setCPUArenaAllocator(false)
        })
        override fun run(spect: FloatArray, frames: Int): Pair<FloatArray, FloatArray> =
            OnnxTensor.createTensor(env, FloatBuffer.wrap(spect), longArrayOf(1, frames.toLong(), MODEL_BANDS.toLong())).use { input ->
                session.run(mapOf("spect" to input)).use { out ->
                    @Suppress("UNCHECKED_CAST") val beat = (out[0].value as Array<FloatArray>)[0]
                    @Suppress("UNCHECKED_CAST") val downbeat = (out[1].value as Array<FloatArray>)[0]
                    beat to downbeat
                }
            }
    }

    private val rate = 48_000

    @Test fun readTheOwnersSongsWhole() {
        val folder = System.getenv("RIFF_AUTOMIX_SONGS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val asset = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/plus/assets/${BeatModel.ASSET}") }.firstOrNull { it.isFile }
            ?: error("the model asset is not found")
        val model = PcBeatLogits(asset.readBytes())
        val songs = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+)").findAll(File(folder, "songs.json").readText())
            .map { it.groupValues[1].toInt() to it.groupValues[2].toLong() }.toList()
        val gate = System.getenv("RIFF_AUTOMIX_GATE")?.toFloat()
        val only = System.getenv("RIFF_AUTOMIX_ONLY")?.split(',')?.map { it.trim().toInt() }?.toSet()
        val rows = songs.filter { only == null || it.first in only }.map { (n, durationMs) ->
            val started = System.nanoTime()
            val builder = EnvelopeBuilder(rate, 2, 0, beats = false)
            val frames = ArrayList<DoubleArray?>()
            val chroma = ChromaBuilder(rate, 2) { i, c -> while (frames.size < i) frames += null; frames += c }
            val file = File(folder, "$n.pcm")
            val mono = FloatArray((file.length() / 4).toInt())
            var at = 0
            RandomAccessFile(file, "r").use { input ->
                val bytes = ByteArray(1 shl 16)
                val shorts = ShortArray(bytes.size / 2)
                while (true) {
                    val read = input.read(bytes); if (read <= 0) break
                    val count = read / 2
                    ByteBuffer.wrap(bytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts, 0, count)
                    builder.add(shorts, count); chroma.add(shorts, count)
                    var i = 0
                    while (i + 1 < count && at < mono.size) { mono[at++] = (shorts[i] + shorts[i + 1]) / 2f / 32768f; i += 2 }
                }
            }
            val envelope = builder.build(durationMs)
            val grid = modelBeats(mono, rate, 0, model)?.let { bassChecked(it, envelope) }
            val s = readStructure(TrackEnvelope(envelope.startMs, envelope.loudnessDb, envelope.lowDb, envelope.durationMs, grid, envelope.kDb),
                ChromaFrames(0, frames), gate ?: PHRASE_DOWNBEAT_CONFIDENCE)
            val ms = (System.nanoTime() - started) / 1_000_000
            val k = envelope.kDb ?: envelope.loudnessDb
            val strip = (0 until k.size / 10).map { sec -> (0 until 10).maxOf { k[sec * 10 + it] } }
            println("song $n: ${ms} ms, ${s.cues.size} cues, outro ${s.outroStartMs}, entry ${s.entryMs}")
            buildString {
                append("{\"n\":$n,\"durationMs\":$durationMs,\"ms\":$ms")
                if (grid != null) append(",\"bpm\":${grid.bpm},\"confidence\":${grid.confidence},\"downbeatConfidence\":${grid.downbeatConfidence}," +
                    "\"downbeats\":${grid.downbeatsMs.joinToString(",", "[", "]")}")
                append(",\"phraseLines\":${s.phraseLinesMs.joinToString(",", "[", "]")},\"longLines\":${s.longLinesMs.joinToString(",", "[", "]")}")
                append(",\"cues\":${s.cues.joinToString(",", "[", "]") { "{\"atMs\":${it.atMs},\"score\":${it.score},\"changeDb\":${it.changeDb}}" }}")
                append(",\"outroStartMs\":${s.outroStartMs},\"entryMs\":${s.entryMs}")
                append(",\"strip\":${strip.joinToString(",", "[", "]") { "%.1f".format(java.util.Locale.ROOT, it) }}}")
            }
        }
        File(folder, if (gate == null) "structure.json" else "structure-gate$gate.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
    }
}
