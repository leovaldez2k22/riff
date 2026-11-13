package com.musicglass.personal

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test

/**
 * Automix plan 2.2 (13 November 2026): the bass-phase cross-check, measured on the owner's set before it is chosen. For
 * each window the model's grid (`riff-model-beats.json`) is read against the window's low band (the envelope's 100 ms
 * lane), scoring each of the four phases of the beat by [bassPhaseScores]. Writes `bass-phase.json` for
 * `scripts/automix/bass_phase.py`. Runs only when RIFF_AUTOMIX_PCM names the folder; pass `--rerun`.
 */
class AutomixBassPhaseEvaluation {
    @Test fun scoreThePhasesOnTheOwnersSet() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val tails = Regex("\"n\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
            .associate { it.groupValues[1].toInt() to it.groupValues[2].toLong() }
        val rows = Json.parseToJsonElement(File(folder, "riff-model-beats.json").readText()).jsonArray.mapNotNull { row ->
            val o = row.jsonObject
            val beats = o["beats"]?.jsonArray?.map { it.jsonPrimitive.long }?.toLongArray() ?: return@mapNotNull null
            val downbeats = o["downbeats"]!!.jsonArray.map { it.jsonPrimitive.long }.toLongArray()
            val n = o["n"]!!.jsonPrimitive.int; val part = o["part"]!!.jsonPrimitive.content
            val startMs = if (part == "head") 0L else tails[n]!!
            val bytes = File(folder, "$n.$part.pcm").readBytes()
            val pcm = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
            val envelope = EnvelopeBuilder(48_000, 2, startMs, beats = false).apply { add(pcm) }.build(Long.MAX_VALUE)
            val grid = BeatGrid(120.0, beats, downbeats, 1f, 1f)
            val level = bassPhaseScores(grid, envelope, BassPhaseMeasure.Level)
            val rise = bassPhaseScores(grid, envelope, BassPhaseMeasure.Rise)
            "{\"n\":$n,\"part\":\"$part\",\"level\":${level?.joinToString(",", "[", "]") ?: "null"},\"rise\":${rise?.joinToString(",", "[", "]") ?: "null"}}"
        }
        File(folder, "bass-phase.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
    }
}
