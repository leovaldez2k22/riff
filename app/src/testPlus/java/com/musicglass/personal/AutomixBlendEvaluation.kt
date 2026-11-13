package com.musicglass.personal

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import org.junit.Test

/**
 * Automix plan 1.2's acceptance (13 November 2026): each song of the owner's test set blended into the next, from the
 * windows `scripts/automix/extract_windows.py` cut (tail 45 s, head 30 s, 48 kHz stereo), planned by the app's own Smart
 * planner on envelopes built from that audio, and rendered by [BlendRenderer] with Riff's law and with Riff+'s shelved
 * law (its equalizer as the shelves). Each blend is rendered with its trim and without it, and the trim is predicted
 * two ways: from the envelopes' K-weighted lane (as the app does) and from their unweighted one (as it did before).
 *
 * Three measures of the blend's short-term loudness (K-weighted, 3 s; 400 ms for blends under 4 s), each the largest
 * distance in LU over the blend:
 * - songs' line (the plan's section 7.1): from the outgoing song's level just before the blend to the incoming song's
 *   just after it;
 * - own ends: from the blend's own first window to its last;
 * - the songs' own: at each window, each song's loudness on its own (unblended, same window) crossed over in dB by the
 *   blend's progress. It leaves out what the songs do by themselves (an outro's fade, a drum fill), which no trim
 *   should follow, and keeps what the blend adds: the dip or bump of two songs summed.
 *
 * Runs only when RIFF_AUTOMIX_PCM names that folder (the songs stay on the owner's PC); elsewhere it does nothing.
 * Writes `blend-trim-report.md` there. Pass `--rerun` (see [AutomixModelEvaluation]).
 */
class AutomixBlendEvaluation {
    private val rate = 48_000
    private val renderer = BlendRenderer(rate, 2)

    /** The app's equalizer, flat, with only Automix's two cuts set at each step (as in `BlendRenderPlusTest`). */
    private class Shelved : BlendRenderer.Deck() {
        val eq = PcmEqualizer()
        override fun start(rate: Int, channels: Int, songUs: Long) = eq.configure(rate, channels)
        override fun shelves(shelves: Shelves) { eq.bassCutDb = shelves.lowCutDb; eq.aboveBassCutDb = shelves.aboveCutDb }
        override fun process(pcm: ShortArray) = runShorts(pcm) { input, output -> eq.process(input, output) }
    }

    private class Window(val n: Int, val durationMs: Long, val tailStartMs: Long)
    /** One measure, trimmed and untrimmed. */
    private class Measure(val trimmed: Double, val plain: Double)
    private class Row(val pair: String, val law: String, val prediction: String, val blendMs: Long, val trimRange: String,
        val line: Measure, val ends: Measure, val own: Measure, val sumPeak: Float, val deckPeak: Float, val ending: String = "")

    @Test fun blendTheOwnersSet() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val windows = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
            .map { Window(it.groupValues[1].toInt(), it.groupValues[2].toLong(), it.groupValues[3].toLong()) }.sortedBy { it.n }.toList()
        val rows = ArrayList<Row>(); val skipped = ArrayList<String>()
        for ((a, b) in windows.zipWithNext()) {
            val tail = BlendRenderer.Pcm(a.tailStartMs, read(File(folder, "${a.n}.tail.pcm")))
            val head = BlendRenderer.Pcm(0, read(File(folder, "${b.n}.head.pcm")))
            val weighted = envelope(tail, a.durationMs) to envelope(head, b.durationMs)
            val unweighted = weighted.first.withoutK() to weighted.second.withoutK()
            for (shelved in listOf(false, true)) for ((prediction, envelopes) in listOf("K-weighted" to weighted, "unweighted" to unweighted)) {
                val law = if (shelved) "Riff+" else "Riff"
                val plan = planSmartTransition(envelopes.first, envelopes.second, onBeat = false, shelved = shelved)
                if (plan == null || plan.trimDb == null) {
                    if (!shelved && prediction == "K-weighted") skipped += "${a.n}→${b.n}: ${if (plan == null) "no plan" else "no trim"}"; continue
                }
                fun render(p: SmartPlan) = renderer.render(tail, head, p, shelved = shelved,
                    outDeck = if (shelved) Shelved() else BlendRenderer.Deck(), inDeck = if (shelved) Shelved() else BlendRenderer.Deck())
                val trimmed = render(plan); val plain = render(plan.copy(trimDb = null))
                val windowMs = if (plan.blendMs < 4_000) 400 else 3_000
                val before = level(tail, plan.startMs - windowMs, windowMs)
                val after = level(head, plan.incomingStartMs + plan.blendMs, windowMs)
                val outOwn = ownLoudness(tail, plan.startMs, plan.blendMs, windowMs)
                val inOwn = ownLoudness(head, plan.incomingStartMs, plan.blendMs, windowMs)
                fun measure(f: (BlendRenderer.Result) -> Double) = Measure(f(trimmed), f(plain))
                rows += Row("${a.n}→${b.n}", law, prediction, plan.blendMs,
                    String.format(Locale.ROOT, "%.1f..%.1f", plan.trimDb.minOrNull() ?: 0f, plan.trimDb.maxOrNull() ?: 0f),
                    measure { songsLine(it, windowMs, before, after) }, measure { ownEnds(it, windowMs) },
                    measure { songsOwn(it, windowMs, outOwn, inOwn) },
                    BlendMetrics.peak(trimmed.mix), maxOf(BlendMetrics.peak(trimmed.outgoing), BlendMetrics.peak(trimmed.incoming)),
                    envelopes.first.ending()?.let { if (it is Ending.FadeOut) "fade from ${it.startMs / 1_000} s" else it.toString() } ?: "none")
            }
        }
        File(folder, "blend-trim-report.md").writeText(report(rows, skipped))
    }

    private fun TrackEnvelope.withoutK() = TrackEnvelope(startMs, loudnessDb, lowDb, durationMs, beats)

    private fun read(file: File): ShortArray {
        val bytes = file.readBytes()
        return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    /** The envelope the app builds while it decodes, without beats (Smart). */
    private fun envelope(pcm: BlendRenderer.Pcm, durationMs: Long): TrackEnvelope =
        EnvelopeBuilder(rate, 2, pcm.startMs, beats = false).apply { add(pcm.samples) }.build(durationMs)

    /** [pcm] from [fromMs] of its song for [ms], as floats. */
    private fun slice(pcm: BlendRenderer.Pcm, fromMs: Long, ms: Long): FloatArray {
        val from = (((fromMs - pcm.startMs) * rate / 1_000).toInt().coerceAtLeast(0)) * 2
        val to = minOf(from + (ms * rate / 1_000).toInt() * 2, pcm.samples.size)
        return FloatArray(to - from) { pcm.samples[from + it] / 32768f }
    }

    /** Short-term loudness of [pcm] over [windowMs] from [fromMs] of its song. */
    private fun level(pcm: BlendRenderer.Pcm, fromMs: Long, windowMs: Int): Double =
        BlendMetrics.shortTermLoudness(slice(pcm, fromMs, windowMs.toLong()), rate, 2, windowMs = windowMs, hopMs = windowMs).first()

    /** One song's own short-term loudness through the blend, window by window as the mix is measured. */
    private fun ownLoudness(pcm: BlendRenderer.Pcm, fromMs: Long, blendMs: Long, windowMs: Int): List<Double> =
        BlendMetrics.shortTermLoudness(slice(pcm, fromMs, blendMs), rate, 2, windowMs = windowMs, hopMs = 100)

    private fun mixLoudness(result: BlendRenderer.Result, windowMs: Int) =
        BlendMetrics.shortTermLoudness(result.mix, rate, 2, windowMs = windowMs, hopMs = 100)

    /** Against the line between [before] and [after]. */
    private fun songsLine(result: BlendRenderer.Result, windowMs: Int, before: Double, after: Double): Double {
        val blendMs = result.msOf(result.frames)
        return mixLoudness(result, windowMs).withIndex().maxOf { (i, l) ->
            abs(l - (before + (after - before) * (i * 100.0 + windowMs / 2.0) / blendMs))
        }
    }

    /** Against the line between the blend's own first and last windows. */
    private fun ownEnds(result: BlendRenderer.Result, windowMs: Int): Double {
        val loudness = mixLoudness(result, windowMs)
        val first = loudness.first(); val last = loudness.last(); val steps = (loudness.size - 1).coerceAtLeast(1)
        return loudness.withIndex().maxOf { (i, l) -> abs(l - (first + (last - first) * i / steps)) }
    }

    /** Against each song's own loudness, crossed over in dB by the blend's progress. */
    private fun songsOwn(result: BlendRenderer.Result, windowMs: Int, outgoing: List<Double>, incoming: List<Double>): Double {
        val blendMs = result.msOf(result.frames)
        val loudness = mixLoudness(result, windowMs)
        return loudness.indices.filter { it < outgoing.size && it < incoming.size }.maxOf { i ->
            val x = ((i * 100.0 + windowMs / 2.0) / blendMs).coerceIn(0.0, 1.0)
            abs(loudness[i] - (outgoing[i] * (1 - x) + incoming[i] * x))
        }
    }

    private fun report(rows: List<Row>, skipped: List<String>): String {
        val out = StringBuilder("# Automix plan 1.2: the trim on the owner's set\n\n")
        out.append("Each song's tail blended into the next song's head (49 pairs), planned by Smart (no beats), rendered with each law, the trim predicted from K-weighted or unweighted envelopes. ")
        out.append("Each cell: pairs within 1.5 LU trimmed / untrimmed, then the median distance trimmed / untrimmed. Songs' line: the plan's section 7.1 measure. ")
        out.append("Own ends: the line between the blend's own first and last windows. Songs' own: each song's own loudness crossed over by the blend's progress.\n\n")
        out.append("| Law | Trim from | Pairs | Songs' line | Own ends | Songs' own | Trim made songs' own worse | Sum over full scale | A player over full scale |\n|---|---|---|---|---|---|---|---|---|\n")
        for (law in listOf("Riff", "Riff+")) for (prediction in listOf("K-weighted", "unweighted")) {
            val r = rows.filter { it.law == law && it.prediction == prediction }
            if (r.isEmpty()) continue
            fun pct(n: Int) = "$n (${Math.round(100.0 * n / r.size)} %)"
            fun median(f: (Row) -> Double) = String.format(Locale.ROOT, "%.2f", r.map(f).sorted()[r.size / 2])
            fun cell(m: (Row) -> Measure) = "${pct(r.count { m(it).trimmed <= 1.5 })} / ${pct(r.count { m(it).plain <= 1.5 })}; ${median { m(it).trimmed }} / ${median { m(it).plain }}"
            out.append("| $law | $prediction | ${r.size} | ${cell { it.line }} | ${cell { it.ends }} | ${cell { it.own }} | " +
                "${r.count { it.own.trimmed > it.own.plain + .1 }} | ${r.count { it.sumPeak > 1f }} | ${r.count { it.deckPeak > 1f }} |\n")
        }
        out.append("\n| Pair | Law | Trim from | Ending | Blend ms | Trim dB | Songs' line | Own ends | Songs' own | Sum peak |\n|---|---|---|---|---|---|---|---|---|---|\n")
        rows.forEach { out.append(String.format(Locale.ROOT, "| %s | %s | %s | %s | %d | %s | %.2f / %.2f | %.2f / %.2f | %.2f / %.2f | %.3f |\n",
            it.pair, it.law, it.prediction, it.ending, it.blendMs, it.trimRange, it.line.trimmed, it.line.plain, it.ends.trimmed, it.ends.plain,
            it.own.trimmed, it.own.plain, it.sumPeak)) }
        if (skipped.isNotEmpty()) out.append("\nNot planned: ${skipped.joinToString("; ")}\n")
        return out.toString()
    }
}
