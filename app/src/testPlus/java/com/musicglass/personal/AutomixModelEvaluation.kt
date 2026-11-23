package com.musicglass.personal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import org.junit.Test

/**
 * Automix plan 0.3 (13 November 2026): the beat model as Riff+ runs it on the phone (its resampler, log-mel, chunks and
 * [gridFromLogits], with the shipped int8 model), over the owner's test set, keeping each window's confidences. Runs only
 * when RIFF_AUTOMIX_PCM names the folder `scripts/automix/extract_windows.py` wrote; the songs stay on the owner's PC,
 * so elsewhere it does nothing (the lane allows no skipped tests). Writes `riff-model-beats.json` there for
 * `scripts/automix/score_beats.py --confidence`. RIFF_AUTOMIX_ONLY (song numbers, comma-separated) limits the run.
 *
 * Gradle does not count an environment variable as an input of the test task, so after a run without the folder it
 * calls the task up to date and runs nothing: pass `--rerun`, for example
 * `./gradlew :app:testPlusDebugUnitTest --tests '*AutomixModelEvaluation*' --rerun`. About 5 s a window on the PC.
 */
class AutomixModelEvaluation {
    /** The model on the PC's ONNX Runtime, as [OrtBeatLogits] runs it on the phone (two threads, no arena). */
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

    @Test fun runTheModelOverTheOwnersSet() {
        val folder = System.getenv("RIFF_AUTOMIX_PCM")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val asset = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/plus/assets/${BeatModel.ASSET}") }.firstOrNull { it.isFile }
            ?: File("src/plus/assets/${BeatModel.ASSET}").takeIf { it.isFile } ?: error("the model asset is not found")
        val model = PcBeatLogits(asset.readBytes())
        val windows = Regex("\"n\": (\\d+),[^}]*?\"tailStartMs\": (\\d+)").findAll(File(folder, "windows.json").readText())
            .map { it.groupValues[1].toInt() to it.groupValues[2].toLong() }.toList()
        val only = System.getenv("RIFF_AUTOMIX_ONLY")?.split(',')?.map { it.trim().toInt() }?.toSet()
        val rows = windows.filter { only == null || it.first in only }.flatMap { (n, tailStart) ->
            listOf("head" to 0L, "tail" to tailStart).map { (part, startMs) ->
                val bytes = File(folder, "$n.$part.pcm").readBytes()
                val pcm = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
                // One channel, as EnvelopeBuilder keeps it for the model.
                val mono = FloatArray(pcm.size / 2) { (pcm[2 * it] + pcm[2 * it + 1]) / 2f / 32768f }
                val started = System.nanoTime()
                val grid = modelBeats(mono, 48_000, startMs, model)
                val ms = (System.nanoTime() - started) / 1_000_000
                if (grid == null) "{\"n\":$n,\"part\":\"$part\",\"ms\":$ms}"
                else "{\"n\":$n,\"part\":\"$part\",\"ms\":$ms,\"bpm\":${grid.bpm},\"confidence\":${grid.confidence}," +
                    "\"downbeatConfidence\":${grid.downbeatConfidence},\"beats\":${grid.beatsMs.joinToString(",", "[", "]")}," +
                    "\"downbeats\":${grid.downbeatsMs.joinToString(",", "[", "]")}}"
            }
        }
        File(folder, "riff-model-beats.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
    }
}
