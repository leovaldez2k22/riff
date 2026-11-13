package com.musicglass.personal

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test

/**
 * Automix plan 2.3's set statistics (14 November 2026): every ordered pair of the owner's 50 songs (2,450), each tail
 * into each head, planned as Riff+'s Automix (the model's grids from `riff-model-beats.json`, bass-checked) and as
 * Smart, counted by the plan's reason; with how many of the echo-outs the narrower row (loud and percussive at the cut,
 * [echoLoudAndPercussive]) would keep, and the blends' lengths. Writes `transition-stats.md`. Runs only when
 * RIFF_AUTOMIX_PCM names the folder.
 */
class AutomixTransitionStats {
    private val rate = 48_000

    @Test fun countTheTransitionsOverEveryPair() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val windows = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
            .map { Triple(it.groupValues[1].toInt(), it.groupValues[2].toLong(), it.groupValues[3].toLong()) }.sortedBy { it.first }.toList()
        val grids = Json.parseToJsonElement(File(folder, "riff-model-beats.json").readText()).jsonArray.mapNotNull { row ->
            val o = row.jsonObject
            val beats = o["beats"]?.jsonArray?.map { it.jsonPrimitive.long }?.toLongArray() ?: return@mapNotNull null
            "${o["n"]!!.jsonPrimitive.int}.${o["part"]!!.jsonPrimitive.content}" to BeatGrid(o["bpm"]!!.jsonPrimitive.content.toDouble(), beats,
                o["downbeats"]!!.jsonArray.map { it.jsonPrimitive.long }.toLongArray(), o["confidence"]!!.jsonPrimitive.float, o["downbeatConfidence"]!!.jsonPrimitive.float)
        }.toMap()
        val tails = windows.associate { (n, duration, tailStart) -> n to envelope(File(folder, "$n.tail.pcm"), tailStart, duration, grids["$n.tail"]) }
        val heads = windows.associate { (n, duration, _) -> n to envelope(File(folder, "$n.head.pcm"), 0, duration, grids["$n.head"]) }
        val automix = HashMap<String, MutableList<Long>>(); val smart = HashMap<String, MutableList<Long>>()
        var echoes = 0; var narrow = 0; var clashes = 0; var keyed = 0; var shortened = 0; var cutMs = 0L
        for (a in windows.map { it.first }) for (b in windows.map { it.first }) {
            if (a == b) continue
            val tail = tails[a]!!; val head = heads[b]!!
            if (tail.key != null && head.key != null) { keyed++; if (keysClash(tail.key, head.key)) clashes++ }
            val unkeyed = planSmartTransition(tail.withoutKey(), head.withoutKey(), onBeat = true, shelved = true)
            planSmartTransition(tail, head, onBeat = true, shelved = true)?.also { p ->
                if (unkeyed != null && unkeyed.blendMs > p.blendMs) { shortened++; cutMs += unkeyed.blendMs - p.blendMs }
            }?.let { p ->
                automix.getOrPut(p.why) { ArrayList() } += p.blendMs
                p.echo?.let { echoes++; if (echoLoudAndPercussive(tail, it.cutMs)) narrow++ }
            }
            planSmartTransition(tail.withoutBeats(), head.withoutBeats(), onBeat = false)?.let { p -> smart.getOrPut(p.why) { ArrayList() } += p.blendMs }
        }
        val out = StringBuilder("# Automix plan 2.3: the transitions over every pair of the owner's set\n\n")
        out.append("Each of the 50 songs' tails into each other song's head (2,450 pairs), planned by the app's planner on the windows' envelopes. ")
        out.append("Automix: Riff+ with the model's grids. Smart: no beats (Riff and Riff+).\n\n")
        fun table(name: String, rows: Map<String, List<Long>>) {
            val total = rows.values.sumOf { it.size }
            out.append("## $name ($total planned)\n\n| Reason | Pairs | Share | Median blend s |\n|---|---|---|---|\n")
            rows.entries.sortedByDescending { it.value.size }.forEach { (why, ms) ->
                out.append(String.format(Locale.ROOT, "| %s | %d | %.1f %% | %.1f |\n", why, ms.size, 100.0 * ms.size / total, ms.sorted()[ms.size / 2] / 1_000.0))
            }
            out.append("\n")
        }
        table("Automix (Riff+)", automix); table("Smart", smart)
        out.append(String.format(Locale.ROOT, "Echo-outs: %d; the narrower row (loud and percussive at the cut) would keep %d (%.0f %%). Not applied: the owner listens first (Q1).\n",
            echoes, narrow, if (echoes == 0) 0.0 else 100.0 * narrow / echoes))
        // Automix plan 2.5: the set has each song's start and end only, so a window's key is checked against the
        // other end's (a proxy for the whole song's): how often the two agree, MIREX-weighted.
        val both = windows.map { it.first }.mapNotNull { n -> tails[n]!!.key?.let { t -> heads[n]!!.key?.let { h -> t to h } } }
        fun MusicalKeyOf(k: KeyGuess) = MusicalKey(k.tonic, k.minor)
        val mirex = both.map { (t, h) -> MusicalKey.mirexScore(MusicalKeyOf(t), MusicalKeyOf(h)) }
        out.append(String.format(Locale.ROOT, "\nKeys (2.5): a sure key in %d of %d tails and %d of %d heads; both ends of %d songs, agreeing at %.3f MIREX-weighted (%d exactly). " +
            "Pairs with both keys: %d; clashing (more than 2 steps): %d (%.1f %%), whose blends are held to 6 s. Automix blends the keys shortened: %d, by %.1f s on average.\n",
            tails.values.count { it.key != null }, tails.size, heads.values.count { it.key != null }, heads.size, both.size,
            if (mirex.isEmpty()) 0.0 else mirex.average(), mirex.count { it == 1.0 }, keyed, clashes, if (keyed == 0) 0.0 else 100.0 * clashes / keyed, shortened, if (shortened == 0) 0.0 else cutMs / 1_000.0 / shortened))
        File(folder, "transition-stats.md").writeText(out.toString())
    }

    private fun TrackEnvelope.withoutKey() = TrackEnvelope(startMs, loudnessDb, lowDb, durationMs, beats, kDb, null, vocalDb)
    private fun TrackEnvelope.withoutBeats() = TrackEnvelope(startMs, loudnessDb, lowDb, durationMs, null, kDb, key, vocalDb)

    private fun envelope(file: File, startMs: Long, durationMs: Long, grid: BeatGrid?): TrackEnvelope {
        val bytes = file.readBytes()
        val pcm = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        val e = EnvelopeBuilder(rate, 2, startMs, beats = false, key = Edition.keyReader(rate, 2)).apply { add(pcm) }.build(durationMs)
        return TrackEnvelope(e.startMs, e.loudnessDb, e.lowDb, e.durationMs, grid?.let { bassChecked(it, e) }, e.kDb, e.key)
    }
}
