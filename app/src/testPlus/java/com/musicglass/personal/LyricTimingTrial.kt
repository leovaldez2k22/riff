package com.musicglass.personal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Locale
import kotlin.math.abs
import org.junit.Test

/**
 * Phone plan Phase 4, step 1 (25 November 2026): the PC trial of timing plain English lyrics. Each song of the owner's
 * set (`artifacts/automix/songs`, 48 kHz stereo s16) that has LRCLIB synced lyrics (`lrc/<n>.lrc`, the answer key) goes
 * through Sing's chain with the bundled Spleeter model; the vocals (the song less its instrumental) are resampled to
 * 16 kHz and run through wav2vec 2.0 base 960h (int8 ONNX) in 20 s windows with 1 s of context each side; the lyrics,
 * stripped of their times, are placed by [viterbiAlignCtc]. Each line's start is compared with the key. The raw mix runs
 * too, for comparison. Writes `report.md`, `scores.json` and `out/<n>.lrc` in the trial folder. Runs only when
 * RIFF_LYRIC_TRIAL names the trial folder and RIFF_AUTOMIX_PCM the songs; pass `--rerun`.
 */
class LyricTimingTrial {
    private val rate = 48_000

    private class SpleeterMask(model: File) : SpectrogramMask, AutoCloseable {
        private val env = OrtEnvironment.getEnvironment()
        private val session = env.createSession(model.path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(8) })
        private val shape = longArrayOf(1, SING_MODEL_FRAMES.toLong(), SING_MODEL_BINS.toLong(), 2)
        override fun mask(magnitudes: FloatArray): FloatArray =
            OnnxTensor.createTensor(env, FloatBuffer.wrap(magnitudes), shape).use { input ->
                session.run(mapOf(session.inputNames.first() to input)).use { out ->
                    val buffer = (out[0] as OnnxTensor).floatBuffer
                    FloatArray(buffer.remaining()).also { buffer.get(it) }
                }
            }
        override fun close() = session.close()
    }

    private class Ctc(model: File) : AutoCloseable {
        private val env = OrtEnvironment.getEnvironment()
        private val session = env.createSession(model.path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(8) })

        /** Log-probabilities `[frames][32]` for one window, read as the phone reads it. */
        fun logProbs(window: FloatArray): Array<FloatArray> {
            val input = normalisedForCtc(window)
            return OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, input.size.toLong())).use { tensor ->
                session.run(mapOf(session.inputNames.first() to tensor)).use { out ->
                    @Suppress("UNCHECKED_CAST") val logits = (out[0].value as Array<Array<FloatArray>>)[0]
                    Array(logits.size) { logSoftmax(logits[it]) }
                }
            }
        }
        override fun close() = session.close()
    }

    private data class KeyLine(val ms: Long, val text: String)
    private data class Score(val n: Int, val name: String, val english: Boolean, val lines: Int, val errors: List<Long>, val seconds: Double)

    @Test fun timeTheOwnersSet() {
        val trial = System.getenv("RIFF_LYRIC_TRIAL")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val songs = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val spleeter = listOf(File("src/plusDebug/assets/$SING_MODEL_ASSET"), File("app/src/plusDebug/assets/$SING_MODEL_ASSET")).first { it.isFile }
        val names = Regex("\"n\":\\s*(\\d+),\\s*\"file\":\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(File(songs, "songs.json").readText())
            .associate { it.groupValues[1].toInt() to it.groupValues[2].substringAfterLast("\\\\").removeSuffix(".m4a") }
        val only = System.getenv("RIFF_LYRIC_TRIAL_ONLY")?.split(',')?.map { it.trim().toInt() }?.toSet()
        val keys = File(trial, "lrc").listFiles { f -> f.name.matches(Regex("\\d+\\.lrc")) }!!
            .map { it.name.substringBefore('.').toInt() to it }.filter { only == null || it.first in only }.sortedBy { it.first }
        val out = File(trial, "out").apply { mkdirs() }
        val vocals = ArrayList<Score>(); val mixes = ArrayList<Score>()
        SpleeterMask(spleeter).use { mask -> Ctc(File(trial, "model/model_quantized.onnx")).use { ctc ->
            for ((n, lrc) in keys) {
                val key = parseKey(lrc.readText())
                val plain = LyricsDocument("trial", "", key.map { LyricLine(-1, -1, it.text) })
                val english = isEnglishPlainLyrics(plain)
                val pcm = File(songs, "$n.pcm").readBytes()
                val stereo = ShortArray(pcm.size / 2).also { ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
                val mono = FloatArray(stereo.size / 2) { (stereo[2 * it] + stereo[2 * it + 1]) / 65536f }
                var started = System.nanoTime()
                val inst = FloatArray(stereo.size); var at = 0
                val chain = SingChain(mask, rate, 2) { p, c -> val k = minOf(c, inst.size - at); System.arraycopy(p, 0, inst, at, k); at += k }
                var fed = 0
                while (fed < stereo.size) { val c = minOf(2 * rate, stereo.size - fed); chain.feed(stereo.copyOfRange(fed, fed + c), c); fed += c }
                chain.finish()
                val voice = FloatArray(mono.size) { mono[it] - (inst[2 * it] + inst[2 * it + 1]) / 2 }
                val name = names[n] ?: "$n"
                for ((label, signal, into) in listOf(Triple("vocals", voice, vocals), Triple("mix", mono, mixes))) {
                    if (label == "mix") started = System.nanoTime()
                    val doc = viterbiAlignCtc(ctcFramesOverSong(to16k(signal)) { ctc.logProbs(it) }, LYRIC_FRAME_MS, key.map { it.text })
                    val errors = if (doc == null || doc.lines.size != key.size) emptyList() else key.indices.map { doc.lines[it].startMs - key[it].ms }
                    if (doc != null && label == "vocals") File(out, "$n.lrc").writeText(formatEnhancedLrc(doc))
                    into += Score(n, name, english, key.size, errors, (System.nanoTime() - started) / 1e9)
                    println("trial $n $label lines=${key.size} aligned=${errors.size} median=${median(errors)} within500=${share(errors, 500)}")
                }
            }
        } }
        File(trial, "scores.json").writeText((vocals.map { "vocals" to it } + mixes.map { "mix" to it }).joinToString(",\n", "[\n", "\n]\n") { (k, s) ->
            "{\"input\":\"$k\",\"n\":${s.n},\"english\":${s.english},\"lines\":${s.lines},\"errorsMs\":[${s.errors.joinToString(",")}]}"
        })
        File(trial, "report.md").writeText(report(vocals, mixes))
    }

    /** LRC lines with at least one word the model can spell, in order; metadata tags and empty lines are left out. */
    private fun parseKey(lrc: String): List<KeyLine> {
        val tag = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        return lrc.lineSequence().flatMap { raw ->
            val tags = tag.findAll(raw).toList()
            val text = raw.replace(tag, "").trim()
            if (tags.isEmpty() || Regex("[A-Za-z0-9']+").findAll(text).none { w -> w.value.uppercase().any { it in WAV2VEC_CTC_VOCAB } }) emptySequence()
            else tags.asSequence().map { m ->
                val frac = m.groupValues[3]
                val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').toLong()
                KeyLine(m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1_000 + ms, text)
            }
        }.sortedBy { it.ms }.toList()
    }

    private fun to16k(signal: FloatArray): FloatArray {
        val chunks = ArrayList<FloatArray>()
        val resampler = Resampler(rate, LYRIC_MODEL_RATE, 1) { p, c -> chunks += p.copyOf(c) }
        var at = 0
        while (at < signal.size) { val c = minOf(48_000, signal.size - at); resampler.feed(signal.copyOfRange(at, at + c), c); at += c }
        resampler.finish()
        val all = FloatArray(chunks.sumOf { it.size }); var o = 0
        for (c in chunks) { System.arraycopy(c, 0, all, o, c.size); o += c.size }
        return all
    }

    private fun median(e: List<Long>): Long? = e.map { abs(it) }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
    private fun share(e: List<Long>, ms: Long): Double = if (e.isEmpty()) 0.0 else e.count { abs(it) <= ms }.toDouble() / e.size

    private fun report(vocals: List<Score>, mixes: List<Score>): String = buildString {
        fun pct(x: Double) = String.format(Locale.ROOT, "%.0f%%", 100 * x)
        appendLine("# Phase 4 trial: timing plain English lyrics on the owner's set\n")
        appendLine("Answer key: LRCLIB synced lyrics. Error = aligned line start minus the key's. Input \"vocals\" is Sing's (Spleeter) vocals, as on the phone; \"mix\" is the song as it is.\n")
        for ((label, set) in listOf("vocals" to vocals, "mix" to mixes)) {
            val english = set.filter { it.english && it.errors.isNotEmpty() }
            val all = english.flatMap { it.errors }
            appendLine("## $label\n")
            appendLine("English songs aligned: ${english.size}; lines: ${all.size}; median |error| ${median(all)} ms; within 250 ms ${pct(share(all, 250))}, 500 ms ${pct(share(all, 500))}, 1 s ${pct(share(all, 1_000))}, 2 s ${pct(share(all, 2_000))}.\n")
            appendLine("| # | Song | English | Lines | Median ms | ≤500 ms | ≤1 s | Seconds |")
            appendLine("|---|---|---|---|---|---|---|---|")
            for (s in set) appendLine("| ${s.n} | ${s.name.replace("|", "/")} | ${if (s.english) "yes" else "no"} | ${s.lines} | ${median(s.errors) ?: "failed"} | ${pct(share(s.errors, 500))} | ${pct(share(s.errors, 1_000))} | ${String.format(Locale.ROOT, "%.0f", s.seconds)} |")
            appendLine()
        }
    }
}
