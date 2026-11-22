package com.musicglass.personal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.os.SystemClock
import android.util.Log
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Beat This! small0 on ONNX Runtime. Only [BeatModel] makes one, and only when the runtime is in this build, so a
 * light build never includes this class. Each run is logged with its time.
 *
 * On the owner's phone (30 Oct) a chunk of 1,500 frames took 1.4 to 4 s, but in each of two runs one chunk stalled
 * for minutes (207 s, 454 s) while the phone was short of memory. So a run is stopped after [RUN_LIMIT_MS]; the
 * error that gives makes the window keep stage 2's beats (EnvelopeBuilder).
 */
internal class OrtBeatLogits(model: ByteArray) : BeatLogits {
    // Its telemetry off: Riff sends no usage events (its starting provider is removed from the manifest too).
    private val env = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
    private val session = OrtSession.SessionOptions().use { opts ->
        // Two threads: on the PC two were 25 % faster than one, four little more than two.
        opts.setIntraOpNumThreads(2)
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        // D8 (13 Nov, owner's phone): with the default CPU arena the first run's working memory stayed with the
        // session for the life of the process: native heap 37 MB before it, 744 MB after. Without the arena each run
        // frees what it took (67 MB after), and a chunk takes about 1.5 s instead of 1.3 s. Turning memory patterns
        // off as well saved nothing more and made a chunk 1.95 s.
        opts.setCPUArenaAllocator(false)
        env.createSession(model, opts)
    }

    override fun run(spect: FloatArray, frames: Int): Pair<FloatArray, FloatArray> {
        val started = SystemClock.elapsedRealtime()
        val options = OrtSession.RunOptions()
        val optLock = Any(); var closed = false
        val stop = watchdog.schedule({ synchronized(optLock) { if (!closed) runCatching { options.setTerminate(true) } } }, RUN_LIMIT_MS, TimeUnit.MILLISECONDS)
        try {
            OnnxTensor.createTensor(env, FloatBuffer.wrap(spect), longArrayOf(1, frames.toLong(), MODEL_BANDS.toLong())).use { input ->
                session.run(mapOf("spect" to input), options).use { out ->
                    @Suppress("UNCHECKED_CAST")
                    val beat = (out[0].value as Array<FloatArray>)[0]
                    @Suppress("UNCHECKED_CAST")
                    val downbeat = (out[1].value as Array<FloatArray>)[0]
                    Log.i("RiffBeats", "small0: $frames frames in ${SystemClock.elapsedRealtime() - started} ms")
                    return beat to downbeat
                }
            }
        } finally {
            stop.cancel(false)
            synchronized(optLock) { closed = true; runCatching { options.close() } }
        }
    }

    private companion object {
        const val RUN_LIMIT_MS = 30_000L
        val watchdog = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "riff-beat-watchdog").apply { isDaemon = true } }
    }
}
