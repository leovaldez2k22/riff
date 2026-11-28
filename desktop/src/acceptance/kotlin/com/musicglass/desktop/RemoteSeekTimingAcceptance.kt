package com.musicglass.desktop

import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/**
 * PLAN Task 2.15 / recovery R1.11: times a cold seek on a live remote stream without any audio output.
 * Opens a fresh profile (empty audio cache), seeks a decoder deep into the track, and records how long the seek and the
 * first read after it take, which seek path ran, and which byte source the provider chose. The same decoder then seeks again
 * with the old rewind-and-decode path on the now warm source so the two outputs can be compared sample for sample.
 * No WASAPI endpoint is opened, so it is safe under the listening hold.
 */
internal object RemoteSeekTimingAcceptance {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        require(args.size == 3)
        val output = File(args[0]).canonicalFile.apply { mkdirs() }
        val video = args[1]; require(video.matches(Regex("[A-Za-z0-9_-]{11}")))
        val targetSeconds = args[2].toLong(); require(targetSeconds in 10..900)
        val profile = File(output, "profile-${System.currentTimeMillis()}").apply { mkdirs() }
        System.setProperty("riff.data.dir", profile.path)
        val result = buildJsonObject {
            put("videoId", video); put("targetSeconds", targetSeconds)
            try {
                withTimeout(300_000) {
                    DesktopProvider(File(profile, "provider")).use { provider ->
                        val resolveStarted = System.nanoTime()
                        val source = provider.openAudio(video)
                        put("byteSource", source.javaClass.simpleName)
                        put("resolveMs", (System.nanoTime() - resolveStarted) / 1_000_000)
                        val target = targetSeconds * 48_000 + 777 // off a 20 ms Opus frame boundary, so the trim is exercised
                        val window = 4096
                        val indexed = FloatArray(window * 2)
                        val linear = FloatArray(window * 2)
                        FfmpegPcmDecoder(source).use { decoder ->
                            put("codec", decoder.codecName); put("durationMs", decoder.durationMs)
                            check(decoder.durationMs > targetSeconds * 1000 + 5000) { "Target lies beyond the track" }
                            val started = System.nanoTime()
                            val landed = decoder.seek(target)
                            put("coldSeekMs", (System.nanoTime() - started) / 1_000_000)
                            put("landedFrame", landed)
                            put("seekPath", decoder.lastSeekPath)
                            val readStarted = System.nanoTime()
                            check(decoder.read(indexed, window) == window) { "Short read after seek" }
                            put("firstReadMs", (System.nanoTime() - readStarted) / 1_000_000)
                            check(landed == target) { "Seek landed on $landed, not $target" }
                            // The source is cached now, so the reference decode costs CPU, not network.
                            val linearStarted = System.nanoTime()
                            check(decoder.seekLinear(target) == target)
                            put("warmLinearSeekMs", (System.nanoTime() - linearStarted) / 1_000_000)
                            check(decoder.read(linear, window) == window)
                            val warmStarted = System.nanoTime()
                            decoder.seek(30 * 48_000)
                            put("warmBackSeekMs", (System.nanoTime() - warmStarted) / 1_000_000)
                            put("warmBackSeekPath", decoder.lastSeekPath)
                        }
                        var maxDiff = 0f; var peak = 0f
                        for (i in indexed.indices) { maxDiff = maxOf(maxDiff, kotlin.math.abs(indexed[i] - linear[i])); peak = maxOf(peak, kotlin.math.abs(linear[i])) }
                        put("referencePeak", peak); put("maxSampleDifference", maxDiff)
                        check(peak > 0.001f) { "Reference window is silent, so the comparison means nothing" }
                        check(maxDiff < 0.02f) { "Indexed seek output differs from the linear decode by $maxDiff" }
                    }
                }
                check(NativeAudio.handleCounts().contentEquals(longArrayOf(0, 0))) { "Seek probe leaked native ownership" }
                put("status", "PASS")
            } catch (error: Throwable) {
                val chain = generateSequence(error) { it.cause }.take(12).map { it.javaClass.simpleName + ": " + it.message.orEmpty().replace(Regex("https?://[^\\s]+"), "[remote URL redacted]").take(240) }.toList()
                put("status", "FAIL"); put("failureChain", JsonArray(chain.map(::JsonPrimitive)))
            }
            put("note", "Network-only seek timing; no audio output. Not a hardware-output or listening claim.")
        }
        File(output, "result-$video-${System.currentTimeMillis()}.json").writeText(result.toString())
        println(result)
        check(result["status"]?.jsonPrimitive?.content == "PASS")
    }
}
