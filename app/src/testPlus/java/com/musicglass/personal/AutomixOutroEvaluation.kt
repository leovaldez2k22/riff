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
 * Automix plan 2.4's acceptance (15 November 2026): over the owner's 33 whole songs (`scripts/automix/extract_songs.py`,
 * 48 kHz stereo), each song blends into the next (the last into the first) as a download does on the phone: a 64 s
 * tail and a 30 s head, each read as Riff+ reads it (the beat model on the PC's ONNX Runtime, the bass check, the
 * key), planned by Smart (no beats), Automix, and Automix with 2.8's whole-song structure from `structure.json`.
 * Writes `outro-plans.json` beside the songs for `scripts/automix/score_outro.py`, which scores the starts against the
 * owner's outro marks. No lyrics, Sing stems or normalization gains (none are on the PC), so vocals play no part.
 * Runs only when RIFF_AUTOMIX_SONGS names that folder; elsewhere it does nothing. Pass `--rerun`.
 */
class AutomixOutroEvaluation {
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

    /** [ms] of the song from [fromMs], as 16-bit stereo. */
    private fun slice(file: File, fromMs: Long, ms: Long): ShortArray = RandomAccessFile(file, "r").use { input ->
        val from = fromMs * rate / 1_000 * 4
        val bytes = ByteArray(minOf(ms * rate / 1_000 * 4, input.length() - from).toInt())
        input.seek(from); input.readFully(bytes)
        ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    private fun envelope(pcm: ShortArray, startMs: Long, durationMs: Long, model: BeatAnalysis?): TrackEnvelope =
        EnvelopeBuilder(rate, 2, startMs, model, beats = model != null, key = if (model != null) ChromaKeyReader(rate, 2) else null)
            .apply { add(pcm, pcm.size) }.build(durationMs)

    private fun song(json: String): SongStructure {
        fun longs(key: String) = Regex("\"$key\":\\[([^\\]]*)]").find(json)!!.groupValues[1].split(',').filter { it.isNotBlank() }.map { it.trim().toLong() }.toLongArray()
        fun nullable(key: String) = Regex("\"$key\":(null|\\d+)").find(json)!!.groupValues[1].toLongOrNull()
        val cues = Regex("\\{\"atMs\":(\\d+),\"score\":([-\\d.E]+),\"changeDb\":([-\\d.E]+)}").findAll(json)
            .map { SongCue(it.groupValues[1].toLong(), it.groupValues[2].toFloat(), it.groupValues[3].toFloat()) }.toList()
        return SongStructure(Regex("\"durationMs\":(\\d+)").find(json)!!.groupValues[1].toLong(),
            Regex("\"bpm\":([\\d.]+)").find(json)?.groupValues?.get(1)?.toDouble() ?: 0.0,
            longs("phraseLines"), longs("longLines"), cues, nullable("outroStartMs"), nullable("entryMs"))
    }

    @Test fun planTheOwnersSongsIntoEachOther() {
        val folder = System.getenv("RIFF_AUTOMIX_SONGS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val asset = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/plus/assets/${BeatModel.ASSET}") }.firstOrNull { it.isFile }
            ?: error("the model asset is not found")
        val logits = PcBeatLogits(asset.readBytes())
        val model = BeatAnalysis { mono, r, startMs -> modelBeats(mono, r, startMs, logits) }
        val songs = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+)").findAll(File(folder, "songs.json").readText())
            .map { it.groupValues[1].toInt() to it.groupValues[2].toLong() }.toList()
        val structures = File(folder, "structure.json").readText().lines().filter { it.startsWith("{\"n\":") }
            .associate { Regex("\"n\":(\\d+)").find(it)!!.groupValues[1].toInt() to song(it) }
        class Windows(val smartTail: TrackEnvelope, val smartHead: TrackEnvelope, val tail: TrackEnvelope, val head: TrackEnvelope)
        val windows = songs.associate { (n, durationMs) ->
            val file = File(folder, "$n.pcm")
            val tailFrom = maxOf(0L, durationMs - ANALYSIS_LOCAL_TAIL_MS)
            val tail = slice(file, tailFrom, ANALYSIS_LOCAL_TAIL_MS); val head = slice(file, 0, ANALYSIS_HEAD_MS)
            n to Windows(envelope(tail, tailFrom, durationMs, null), envelope(head, 0, durationMs, null),
                envelope(tail, tailFrom, durationMs, model), envelope(head, 0, durationMs, model))
        }
        val rows = songs.indices.map { i ->
            val (a, durationMs) = songs[i]; val b = songs[(i + 1) % songs.size].first
            val wa = windows.getValue(a); val wb = windows.getValue(b)
            val smart = planSmartTransition(wa.smartTail, wb.smartHead, onBeat = false)
            val automix = planSmartTransition(wa.tail, wb.head, onBeat = true, shelved = true)
            val withSong = planSmartTransition(wa.tail, wb.head, onBeat = true, shelved = true, outgoingSong = structures[a], incomingSong = structures[b])
            fun plan(p: SmartPlan?) = p?.let { "{\"startMs\":${it.startMs},\"endMs\":${it.endMs},\"blendMs\":${it.blendMs},\"echo\":${it.echo != null}}" } ?: "null"
            println("song $a → $b: smart ${smart?.startMs}, automix ${automix?.startMs}, with song ${withSong?.startMs}, ending ${wa.tail.ending()}")
            "{\"n\":$a,\"next\":$b,\"durationMs\":$durationMs,\"ending\":\"${wa.tail.ending()}\",\"bpm\":${wa.tail.beats?.bpm}," +
                "\"smart\":${plan(smart)},\"automix\":${plan(automix)},\"automixSong\":${plan(withSong)}}"
        }
        File(folder, "outro-plans.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
    }
}
