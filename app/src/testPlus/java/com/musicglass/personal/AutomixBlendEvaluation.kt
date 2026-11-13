package com.musicglass.personal

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Test

/**
 * Automix plan 1.2's acceptance (13 November 2026): each song of the owner's test set blended into the next, from the
 * windows `scripts/automix/extract_windows.py` cut (tail 45 s, head 30 s, 48 kHz stereo), planned by the app's own Smart
 * planner on envelopes built from that audio, and rendered by [BlendRenderer] with Riff's law and with Riff+'s shelved
 * law (its equalizer as the shelves). Each blend is rendered with its trim and without it. The measure is the plan's
 * section 7.1 loudness deviation: the largest distance between the blend's short-term loudness (K-weighted, 3 s; 400 ms
 * for blends under 4 s) and the straight line from the outgoing song's level just before the blend to the incoming
 * song's just after it. Peaks are reported per player and for their sum.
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
    private class Row(val pair: String, val law: String, val blendMs: Long, val trimmed: Double, val plain: Double,
        val trimRange: String, val sumPeak: Float, val deckPeak: Float, val ownTrimmed: Double, val ownPlain: Double)

    @Test fun blendTheOwnersSet() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val windows = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
            .map { Window(it.groupValues[1].toInt(), it.groupValues[2].toLong(), it.groupValues[3].toLong()) }.sortedBy { it.n }.toList()
        val rows = ArrayList<Row>(); val skipped = ArrayList<String>()
        for ((a, b) in windows.zipWithNext()) {
            val tail = BlendRenderer.Pcm(a.tailStartMs, read(File(folder, "${a.n}.tail.pcm")))
            val head = BlendRenderer.Pcm(0, read(File(folder, "${b.n}.head.pcm")))
            val tailEnvelope = envelope(tail, a.durationMs); val headEnvelope = envelope(head, b.durationMs)
            for (shelved in listOf(false, true)) {
                val law = if (shelved) "Riff+" else "Riff"
                val plan = planSmartTransition(tailEnvelope, headEnvelope, onBeat = false, shelved = shelved)
                if (plan == null || plan.trimDb == null) { if (!shelved) skipped += "${a.n}→${b.n}: ${if (plan == null) "no plan" else "no trim"}"; continue }
                fun render(p: SmartPlan) = renderer.render(tail, head, p, shelved = shelved,
                    outDeck = if (shelved) Shelved() else BlendRenderer.Deck(), inDeck = if (shelved) Shelved() else BlendRenderer.Deck())
                val trimmed = render(plan); val plain = render(plan.copy(trimDb = null))
                val windowMs = if (plan.blendMs < 4_000) 400 else 3_000
                val before = level(tail, plan.startMs - windowMs, windowMs)
                val after = level(head, plan.incomingStartMs + plan.blendMs, windowMs)
                rows += Row("${a.n}→${b.n}", law, plan.blendMs, deviation(trimmed, windowMs, before, after), deviation(plain, windowMs, before, after),
                    "%.1f..%.1f".format(plan.trimDb.minOrNull() ?: 0f, plan.trimDb.maxOrNull() ?: 0f),
                    BlendMetrics.peak(trimmed.mix), maxOf(BlendMetrics.peak(trimmed.outgoing), BlendMetrics.peak(trimmed.incoming)),
                    ownEnds(trimmed, windowMs), ownEnds(plain, windowMs))
            }
        }
        File(folder, "blend-trim-report.md").writeText(report(rows, skipped))
    }

    private fun read(file: File): ShortArray {
        val bytes = file.readBytes()
        return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    /** The envelope the app builds while it decodes, without beats (Smart). */
    private fun envelope(pcm: BlendRenderer.Pcm, durationMs: Long): TrackEnvelope =
        EnvelopeBuilder(rate, 2, pcm.startMs, beats = false).apply { add(pcm.samples) }.build(durationMs)

    /** Short-term loudness of [pcm] over [windowMs] from [fromMs] of its song. */
    private fun level(pcm: BlendRenderer.Pcm, fromMs: Long, windowMs: Int): Double {
        val from = (((fromMs - pcm.startMs) * rate / 1_000).toInt().coerceAtLeast(0)) * 2
        val to = minOf(from + windowMs * rate / 1_000 * 2, pcm.samples.size)
        val signal = FloatArray(to - from) { pcm.samples[from + it] / 32768f }
        return BlendMetrics.shortTermLoudness(signal, rate, 2, windowMs = windowMs, hopMs = windowMs).first()
    }

    /** The largest distance, in LU, of the blend's short-term loudness from the line between [before] and [after]. */
    private fun deviation(result: BlendRenderer.Result, windowMs: Int, before: Double, after: Double): Double {
        val loudness = BlendMetrics.shortTermLoudness(result.mix, rate, 2, windowMs = windowMs, hopMs = 100)
        val blendMs = result.msOf(result.frames)
        return loudness.withIndex().maxOf { (i, l) ->
            val centre = i * 100.0 + windowMs / 2.0
            abs(l - (before + (after - before) * centre / blendMs))
        }
    }

    /**
     * The same distance against the line between the blend's own first and last windows: how far the blend sags or
     * bulges between where it starts and where it ends, whatever the songs did just outside it (an outro's fade).
     */
    private fun ownEnds(result: BlendRenderer.Result, windowMs: Int): Double {
        val loudness = BlendMetrics.shortTermLoudness(result.mix, rate, 2, windowMs = windowMs, hopMs = 100)
        val first = loudness.first(); val last = loudness.last(); val steps = (loudness.size - 1).coerceAtLeast(1)
        return loudness.withIndex().maxOf { (i, l) -> abs(l - (first + (last - first) * i / steps)) }
    }

    private fun report(rows: List<Row>, skipped: List<String>): String {
        val out = StringBuilder("# Automix plan 1.2: the trim on the owner's set\n\n")
        out.append("Each song's tail blended into the next song's head, planned by Smart (no beats), rendered with each law. ")
        out.append("Songs' line: largest distance in LU of the blend's short-term loudness (3 s; 400 ms under 4 s) from the line between the outgoing song's level just before the blend and the incoming one's just after. ")
        out.append("Own ends: the same against the line between the blend's own first and last windows. Plan target: within 1.5 LU in 90 % of pairs.\n\n")
        out.append("| Law | Pairs | Songs' line within 1.5 LU (trimmed / untrimmed) | Songs' line medians | Own ends within 1.5 LU (trimmed / untrimmed) | Own ends medians | Trim made own ends worse | Sum over full scale | A player over full scale |\n|---|---|---|---|---|---|---|---|---|\n")
        for (law in listOf("Riff", "Riff+")) {
            val r = rows.filter { it.law == law }
            if (r.isEmpty()) continue
            fun pct(n: Int) = "${n} (${Math.round(100.0 * n / r.size)} %)"
            fun median(f: (Row) -> Double) = String.format(java.util.Locale.ROOT, "%.2f", r.map(f).sorted()[r.size / 2])
            out.append("| $law | ${r.size} | ${pct(r.count { it.trimmed <= 1.5 })} / ${pct(r.count { it.plain <= 1.5 })} | ${median { it.trimmed }} / ${median { it.plain }} | " +
                "${pct(r.count { it.ownTrimmed <= 1.5 })} / ${pct(r.count { it.ownPlain <= 1.5 })} | ${median { it.ownTrimmed }} / ${median { it.ownPlain }} | " +
                "${r.count { it.ownTrimmed > it.ownPlain + .1 }} | ${r.count { it.sumPeak > 1f }} | ${r.count { it.deckPeak > 1f }} |\n")
        }
        out.append("\n| Pair | Law | Blend ms | Trim dB | Songs' line trimmed | untrimmed | Own ends trimmed | untrimmed | Sum peak | Player peak |\n|---|---|---|---|---|---|---|---|---|---|\n")
        rows.forEach { out.append(String.format(java.util.Locale.ROOT, "| %s | %s | %d | %s | %.2f | %.2f | %.2f | %.2f | %.3f | %.3f |\n",
            it.pair, it.law, it.blendMs, it.trimRange, it.trimmed, it.plain, it.ownTrimmed, it.ownPlain, it.sumPeak, it.deckPeak)) }
        if (skipped.isNotEmpty()) out.append("\nNot planned: ${skipped.joinToString("; ")}\n")
        return out.toString()
    }
}
