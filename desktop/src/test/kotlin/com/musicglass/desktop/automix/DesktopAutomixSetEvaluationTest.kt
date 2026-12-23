package com.musicglass.desktop.automix

import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Tasks 13.1–13.5 opt-in PC song-set scorer (no-op unless RIFF_AUTOMIX_PCM or RIFF_AUTOMIX_SONGS is set).
 * Runs desktop's own [DesktopBeatRuntime], [EnvelopeBuilder], [readStructure], [planSmartTransition],
 * [DesktopTransitionRenderer], and [separateStemWindow] against the owner's local PC datasets under `artifacts/automix`.
 */
class DesktopAutomixSetEvaluationTest {
    private val rate = 48_000

    @Test fun scoreFiftySongWindowsIfPresent() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        DesktopBeatRuntime().use { model ->
            val windows = Regex("\"n\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
                .map { it.groupValues[1].toInt() to it.groupValues[2].toLong() }.toList()
            val only = System.getenv("RIFF_AUTOMIX_ONLY")?.split(',')?.map { it.trim().toInt() }?.toSet()
            val rows = windows.filter { only == null || it.first in only }.flatMap { (n, tailStart) ->
                listOf("head" to 0L, "tail" to tailStart).map { (part, startMs) ->
                    val bytes = File(folder, "$n.$part.pcm").readBytes()
                    val pcm = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
                    val mono = FloatArray(pcm.size / 2) { (pcm[2 * it] + pcm[2 * it + 1]) / 2f / 32768f }
                    val started = System.nanoTime()
                    val grid = modelBeats(mono, rate, startMs, model)
                    val ms = (System.nanoTime() - started) / 1_000_000
                    if (grid == null) "{\"n\":$n,\"part\":\"$part\",\"ms\":$ms}"
                    else "{\"n\":$n,\"part\":\"$part\",\"ms\":$ms,\"bpm\":${grid.bpm},\"confidence\":${grid.confidence}," +
                        "\"downbeatConfidence\":${grid.downbeatConfidence},\"beats\":${grid.beatsMs.joinToString(",", "[", "]")}," +
                        "\"downbeats\":${grid.downbeatsMs.joinToString(",", "[", "]")}}"
                }
            }
            File(folder, "desktop-model-beats.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
            println("DESKTOP_50_WINDOWS_WRITTEN=${rows.size}")
        }
    }

}
