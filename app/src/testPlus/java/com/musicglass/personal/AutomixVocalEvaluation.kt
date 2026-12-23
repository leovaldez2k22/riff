package com.musicglass.personal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Test

/**
 * Automix plan 2.6 (14 November 2026): whether a band heuristic can tell where a window is sung, against Sing's own
 * separation. Each window of the owner's set (`scripts/automix/extract_windows.py`, 48 kHz stereo) goes through
 * [SingChain] with the bundled Spleeter model on the PC's ONNX Runtime; the vocals are the song less its instrumental,
 * and a 100 ms block is sung where they are within [VOCAL_BELOW_BODY_DB] of the song's body (the plan's 2.6 (a)).
 * The heuristic (b) is the share of the block's power between 300 Hz and 3.4 kHz, raw and against the window's own
 * median; its best single threshold over the whole set is an upper bound on what it could reach. The plan ships (b)
 * only at 0.7 or more. Writes `vocal-report.md` and `vocal-truth.json`. Runs only when RIFF_AUTOMIX_PCM names the
 * folder; pass `--rerun`.
 */
class AutomixVocalEvaluation {
    private val rate = 48_000

    private class OnnxMask(model: File) : SpectrogramMask, AutoCloseable {
        private val env = OrtEnvironment.getEnvironment()
        private val session: OrtSession = env.createSession(model.path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(8) })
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

    /** One biquad (RBJ), direct form I. */
    private class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun next(x: Double): Double { val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; return y }
        companion object {
            fun pass(rate: Int, hz: Double, high: Boolean): Biquad {
                val w = 2 * PI * hz / rate; val alpha = sin(w) / (2 * .7071); val c = cos(w); val a0 = 1 + alpha
                return if (high) Biquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
                else Biquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
            }
        }
    }

    private class Window(val name: String, val sung: BooleanArray, val audible: BooleanArray, val ratio: FloatArray)

    @Test fun separateTheOwnersSet() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val model = listOf(File("src/plusDebug/assets/$SING_MODEL_ASSET"), File("app/src/plusDebug/assets/$SING_MODEL_ASSET")).first { it.isFile }
        val files = folder.listFiles { f -> f.name.matches(Regex("\\d+\\.(head|tail)\\.pcm")) }!!.sortedWith(compareBy({ it.name.substringBefore('.').toInt() }, { it.name }))
        val windows = ArrayList<Window>()
        OnnxMask(model).use { mask -> for (file in files) windows += window(file, mask) }
        File(folder, "vocal-truth.json").writeText(windows.joinToString(",\n", "[\n", "\n]\n") { w ->
            "{\"window\":\"${w.name}\",\"sung\":\"${w.sung.joinToString("") { if (it) "1" else "0" }}\",\"audible\":\"${w.audible.joinToString("") { if (it) "1" else "0" }}\"}"
        })
        File(folder, "vocal-report.md").writeText(report(windows))
    }

    private fun window(file: File, mask: SpectrogramMask): Window {
        val bytes = file.readBytes()
        val song = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        val instrumental = FloatArray(song.size); var at = 0
        val chain = SingChain(mask, rate, 2) { pcm, n -> val k = minOf(n, instrumental.size - at); System.arraycopy(pcm, 0, instrumental, at, k); at += k }
        chain.feed(song, song.size); chain.finish()
        val block = rate / 10; val blocks = song.size / 2 / block
        val songDb = FloatArray(blocks); val vocalDb = FloatArray(blocks); val ratio = FloatArray(blocks)
        val high = Biquad.pass(rate, 300.0, true); val low = Biquad.pass(rate, 3_400.0, false)
        for (b in 0 until blocks) {
            var s = 0.0; var v = 0.0; var band = 0.0
            for (f in b * block until (b + 1) * block) {
                val l = song[2 * f] / 32768.0; val r = song[2 * f + 1] / 32768.0
                val vl = l - instrumental[2 * f]; val vr = r - instrumental[2 * f + 1]
                s += l * l + r * r; v += vl * vl + vr * vr
                val m = (l + r) / 2; val x = low.next(high.next(m)); band += x * x
            }
            fun db(p: Double) = if (p <= 1e-12) -120f else (10 * log10(p)).toFloat()
            songDb[b] = db(s / block / 2); vocalDb[b] = db(v / block / 2)
            ratio[b] = db(band / block) - db(s / block / 2)
        }
        val body = songDb.filter { it > AUDIBLE_DBFS }.sorted().let { if (it.isEmpty()) -120f else it[it.size * 3 / 4] }
        val audible = BooleanArray(blocks) { songDb[it] > AUDIBLE_DBFS }
        return Window(file.name.removeSuffix(".pcm"), BooleanArray(blocks) { audible[it] && vocalDb[it] >= body - VOCAL_BELOW_BODY_DB }, audible, ratio)
    }

    private fun report(windows: List<Window>): String {
        val out = StringBuilder("# Automix plan 2.6: vocals without lyrics on the owner's set\n\n")
        val frames = windows.sumOf { w -> w.audible.count { it } }
        val sung = windows.sumOf { w -> w.sung.indices.count { w.audible[it] && w.sung[it] } }
        out.append(String.format(Locale.ROOT, "%d windows, %d audible 100 ms blocks, %.1f %% sung by the separation (vocals within %.0f dB of the body).\n\n",
            windows.size, frames, 100.0 * sung / frames, VOCAL_BELOW_BODY_DB))
        out.append(String.format(Locale.ROOT, "Always 'sung': %.3f; always 'not sung': %.3f.\n\n", sung.toDouble() / frames, 1 - sung.toDouble() / frames))
        out.append("| Heuristic | Best threshold (dB) | Frame accuracy | Sung found | Not sung found |\n|---|---|---|---|---|\n")
        fun feature(name: String, value: (Window, Int) -> Float) {
            val points = windows.flatMap { w -> w.sung.indices.filter { w.audible[it] }.map { value(w, it) to w.sung[it] } }
            var best = Triple(0f, 0.0, 0 to 0)
            for (t in -30..10) for (step in 0 until 4) {
                val th = t + step / 4f
                val hit = points.count { (it.first >= th) == it.second }
                val acc = hit.toDouble() / points.size
                if (acc > best.second) best = Triple(th, acc, points.count { it.second && it.first >= th } to points.count { !it.second && it.first < th })
            }
            val yes = points.count { it.second }; val no = points.size - yes
            out.append(String.format(Locale.ROOT, "| %s | %.2f | %.3f | %.3f | %.3f |\n", name, best.first, best.second,
                best.third.first.toDouble() / maxOf(1, yes), best.third.second.toDouble() / maxOf(1, no)))
        }
        feature("band share") { w, i -> w.ratio[i] }
        val medians = windows.associateWith { w -> w.ratio.filterIndexed { i, _ -> w.audible[i] }.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] } }
        feature("band share over the window's median") { w, i -> w.ratio[i] - medians[w]!! }
        val smoothed = windows.associateWith { w -> FloatArray(w.ratio.size) { i -> (maxOf(0, i - 5)..minOf(w.ratio.size - 1, i + 5)).map { w.ratio[it] }.average().toFloat() - medians[w]!! } }
        feature("the same over 1.1 s") { w, i -> smoothed[w]!![i] }
        out.append("\nThe plan ships (b) at a frame accuracy of 0.7 or more; these are upper bounds (the threshold is fitted to the set).\n")
        return out.toString()
    }

    private companion object { const val VOCAL_BELOW_BODY_DB = 12f }
}
