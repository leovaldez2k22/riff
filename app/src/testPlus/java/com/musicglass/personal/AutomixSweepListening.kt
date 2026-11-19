package com.musicglass.personal

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test

/**
 * Automix plan 3.3, for the owner's listen (7.3): the filter sweep against the plain smart blend on pairs whose keys
 * clash. Each pair of the owner's set that Riff+'s Automix now plans as a sweep for a key clash (the model's beats from
 * `riff-model-beats.json`, keys read from the windows) is rendered twice with Riff+'s stages: as the sweep, and as
 * Smart's blend of the same pair. Each clip holds 8 s before the blend, the blend, and 8 s after; A and B at random
 * (seeded), `key.json` not for the listener. Writes `artifacts/automix/listen-sweep/`. Runs only when RIFF_AUTOMIX_PCM
 * names the folder.
 */
class AutomixSweepListening {
    private val rate = 48_000
    private val renderer = BlendRenderer(rate, 2)

    private class Shelved : BlendRenderer.Deck() {
        val eq = PcmEqualizer()
        override fun start(rate: Int, channels: Int, songUs: Long) = eq.configure(rate, channels, songUs)
        override fun lanes(lanes: BlendLanes) { eq.lane = lanes }
        override fun process(pcm: ShortArray) = runShorts(pcm) { input, output -> eq.process(input, output) }
    }

    @Test fun renderTenSweepsForABlindListen() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val out = File(folder.parentFile, "listen-sweep").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val windows = Regex("\"n\": (\\d+),[^}]*?\"durationMs\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
            .map { Triple(it.groupValues[1].toInt(), it.groupValues[2].toLong(), it.groupValues[3].toLong()) }.sortedBy { it.first }.toList()
        val grids = Json.parseToJsonElement(File(folder, "riff-model-beats.json").readText()).jsonArray.mapNotNull { row ->
            val o = row.jsonObject
            val beats = o["beats"]?.jsonArray?.map { it.jsonPrimitive.long }?.toLongArray() ?: return@mapNotNull null
            "${o["n"]!!.jsonPrimitive.int}.${o["part"]!!.jsonPrimitive.content}" to BeatGrid(o["bpm"]!!.jsonPrimitive.content.toDouble(), beats,
                o["downbeats"]!!.jsonArray.map { it.jsonPrimitive.long }.toLongArray(), o["confidence"]!!.jsonPrimitive.float, o["downbeatConfidence"]!!.jsonPrimitive.float)
        }.toMap()
        val random = Random(20261119)
        val key = ArrayList<String>(); val sheet = StringBuilder(); val considered = ArrayList<String>()
        var clip = 0; var sweeps = 0; var clashSweeps = 0
        for ((a, b) in windows.zipWithNext()) {
            val tail = BlendRenderer.Pcm(a.third, read(File(folder, "${a.first}.tail.pcm")))
            val head = BlendRenderer.Pcm(0, read(File(folder, "${b.first}.head.pcm")))
            val tailEnv = envelope(tail, a.second, grids["${a.first}.tail"]); val headEnv = envelope(head, b.second, grids["${b.first}.head"])
            val plan = planSmartTransition(tailEnv, headEnv, onBeat = true, shelved = true, sweeps = true)
            val clash = keysClash(tailEnv.key, headEnv.key)
            considered += "${a.first}→${b.first}: ${plan?.why ?: "no plan"}${if (clash) " (keys clash)" else ""}"
            if (plan?.sweep != true) continue
            sweeps++
            if (!clash) continue
            clashSweeps++
            if (clip == 10) continue
            val smart = planSmartTransition(tailEnv, headEnv, onBeat = false, shelved = true) ?: continue
            clip++
            fun render(p: SmartPlan) = clipOf(tail, head, p, renderer.render(tail, head, p, shelved = true, outDeck = Shelved(), inDeck = Shelved()))
            val sweepPcm = render(plan); val smartPcm = render(smart)
            val sweepIsA = random.nextBoolean()
            val name = String.format(Locale.ROOT, "pair-%02d", clip)
            wav(File(out, "$name-A.wav"), if (sweepIsA) sweepPcm else smartPcm)
            wav(File(out, "$name-B.wav"), if (sweepIsA) smartPcm else sweepPcm)
            key += String.format(Locale.ROOT, "{\"clip\":\"%s\",\"pair\":\"%d→%d\",\"sweep\":\"%s\",\"keys\":\"%s / %s\",\"sweep_blend_ms\":%d,\"smart_blend_ms\":%d}",
                name, a.first, b.first, if (sweepIsA) "A" else "B", tailEnv.key, headEnv.key, plan.blendMs, smart.blendMs)
            sheet.append("| $name | | | |\n")
        }
        considered += "sweeps: $sweeps of ${windows.size - 1} pairs, $clashSweeps for a key clash"
        File(out, "key.json").writeText(key.joinToString(",\n", "[\n", "\n]\n"))
        File(out, "considered.txt").writeText(considered.joinToString("\n", postfix = "\n"))
        File(out, "listening-sheet.md").writeText("# Filter sweeps, blind (Automix plan 3.3)\n\n" +
            "Each pair is one song going into the next whose keys clash, played two ways, A and B: 8 s before the change, the change, 8 s after. " +
            "One of the two is a filter sweep (the outgoing song thinned from the bass up as the next comes in), the other a plain smart blend. " +
            "Without looking at `key.json`, mark which you prefer, and how much (slightly, clearly, strongly), and anything that bothered you.\n\n" +
            "| Pair | Prefer (A/B/same) | How much | Notes |\n|---|---|---|---|\n$sheet")
    }

    /** 8 s of the outgoing song before the blend, the blend, and 8 s of the incoming song after it, as 16-bit PCM. */
    private fun clipOf(tail: BlendRenderer.Pcm, head: BlendRenderer.Pcm, plan: SmartPlan, blend: BlendRenderer.Result): ShortArray {
        val before = section(tail, plan.endMs - plan.blendMs - CONTEXT_MS, CONTEXT_MS)
        val after = section(head, plan.incomingStartMs + plan.blendMs, CONTEXT_MS)
        val mixed = ShortArray(blend.mix.size) { (blend.mix[it] * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
        return before + mixed + after
    }
    private fun section(pcm: BlendRenderer.Pcm, fromMs: Long, ms: Long): ShortArray {
        val from = (((fromMs - pcm.startMs) * rate / 1_000).toInt().coerceAtLeast(0)) * 2
        val to = minOf(from + (ms * rate / 1_000).toInt() * 2, pcm.samples.size)
        return if (to <= from) ShortArray(0) else pcm.samples.copyOfRange(from, to)
    }

    private fun wav(file: File, pcm: ShortArray) = RandomAccessFile(file, "rw").use { f ->
        val data = pcm.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(data)
        pcm.forEach { b.putShort(it) }
        f.setLength(0); f.write(b.array())
    }

    private fun read(file: File): ShortArray {
        val bytes = file.readBytes()
        return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    /** The envelope Riff+ builds: the model's grid (bass-checked) and the window's key, with its peaks. */
    private fun envelope(pcm: BlendRenderer.Pcm, durationMs: Long, grid: BeatGrid?): TrackEnvelope {
        val e = EnvelopeBuilder(rate, 2, pcm.startMs, beats = false, key = ChromaKeyReader(rate, 2)).apply { add(pcm.samples) }.build(durationMs)
        return TrackEnvelope(e.startMs, e.loudnessDb, e.lowDb, e.durationMs, grid?.let { bassChecked(it, e) }, e.kDb, e.key, peakDb = e.peakDb)
    }

    private companion object { const val CONTEXT_MS = 8_000L }
}
