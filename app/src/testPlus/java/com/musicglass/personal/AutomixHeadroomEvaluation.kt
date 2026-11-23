package com.musicglass.personal

import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.log10

/**
 * Automix plan 3.2 on the owner's set: each song's tail blended into the next song's head (49 pairs), planned by Smart
 * from envelopes built from the audio, rendered with each law with the headroom and without it. Reports each pair's sum
 * peak and the dip the headroom makes (400 ms windows of loudness, without against with).
 *
 * Runs only when RIFF_AUTOMIX_PCM names that folder (the songs stay on the owner's PC); elsewhere it does nothing.
 * Writes `headroom-report.md` there. Pass `--rerun`.
 */
class AutomixHeadroomEvaluation {
    private val rate = 48_000
    private val renderer = BlendRenderer(rate, 2)

    private class Shelved : BlendRenderer.Deck() {
        val eq = PcmEqualizer()
        override fun start(rate: Int, channels: Int, songUs: Long) = eq.configure(rate, channels, songUs)
        override fun lanes(lanes: BlendLanes) { eq.lane = lanes }
        override fun process(pcm: ShortArray) = runShorts(pcm) { input, output -> eq.process(input, output) }
    }

    private class Row(val pair: String, val law: String, val held: Double, val loose: Double, val dip: Double)

    @Test fun headroomOnTheOwnersSet() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val windows = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
            .map { Triple(it.groupValues[1].toInt(), it.groupValues[2].toLong(), it.groupValues[3].toLong()) }.sortedBy { it.first }.toList()
        val rows = ArrayList<Row>()
        for ((a, b) in windows.zipWithNext()) {
            val tail = BlendRenderer.Pcm(a.third, read(File(folder, "${a.first}.tail.pcm")))
            val head = BlendRenderer.Pcm(0, read(File(folder, "${b.first}.head.pcm")))
            val outEnvelope = envelope(tail, a.second); val inEnvelope = envelope(head, b.second)
            for (shelved in listOf(false, true)) {
                val plan = planSmartTransition(outEnvelope, inEnvelope, onBeat = false, shelved = shelved) ?: continue
                fun render(p: SmartPlan) = renderer.render(tail, head, p, shelved = shelved,
                    outDeck = if (shelved) Shelved() else BlendRenderer.Deck(), inDeck = if (shelved) Shelved() else BlendRenderer.Deck())
                val held = render(plan); val loose = render(plan.copy(peaks = null))
                val withLoudness = BlendMetrics.shortTermLoudness(held.mix, rate, 2)
                val withoutLoudness = BlendMetrics.shortTermLoudness(loose.mix, rate, 2)
                rows += Row("${a.first}→${b.first}", if (shelved) "Riff+" else "Riff", db(BlendMetrics.peak(held.mix)), db(BlendMetrics.peak(loose.mix)),
                    withLoudness.indices.maxOfOrNull { withoutLoudness[it] - withLoudness[it] } ?: 0.0)
            }
        }
        File(folder, "headroom-report.md").writeText(report(rows))
    }

    private fun db(peak: Float) = 20 * log10(peak.toDouble().coerceAtLeast(1e-9))

    private fun report(rows: List<Row>): String {
        val out = StringBuilder("# Automix plan 3.2: the headroom of the sum on the owner's set\n\n")
        out.append("Smart's plans (no beats) from envelopes of the audio; each pair rendered with the headroom and without. Peak: the sum's sample peak in dBFS. ")
        out.append("Dip: the largest fall of 400 ms loudness that the headroom makes.\n\n")
        out.append("| Law | Pairs | Over −0.1 dBFS without | Over −0.1 dBFS with | Highest peak with | Pairs cut | Largest dip | Median dip of those cut |\n|---|---|---|---|---|---|---|---|\n")
        for (law in listOf("Riff", "Riff+")) {
            val r = rows.filter { it.law == law }
            if (r.isEmpty()) continue
            val cut = r.filter { it.dip > .05 }
            out.append(String.format(Locale.ROOT, "| %s | %d | %d | %d | %.2f | %d | %.2f | %.2f |\n", law, r.size, r.count { it.loose > -.1 }, r.count { it.held > -.1 },
                r.maxOf { it.held }, cut.size, r.maxOf { it.dip }, cut.map { it.dip }.sorted().getOrElse(cut.size / 2) { 0.0 }))
        }
        out.append("\n| Pair | Law | Peak without | Peak with | Dip |\n|---|---|---|---|---|\n")
        rows.forEach { out.append(String.format(Locale.ROOT, "| %s | %s | %.2f | %.2f | %.2f |\n", it.pair, it.law, it.loose, it.held, it.dip)) }
        return out.toString()
    }

    private fun read(file: File): ShortArray {
        val bytes = file.readBytes()
        return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    private fun envelope(pcm: BlendRenderer.Pcm, durationMs: Long): TrackEnvelope =
        EnvelopeBuilder(rate, 2, pcm.startMs, beats = false).apply { add(pcm.samples) }.build(durationMs)
}
