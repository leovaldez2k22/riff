package com.musicglass.desktop

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Playback startup speed plan, Phase 0 (25 November 2026): how long one song took to open. Labels and numbers only,
 * never an address, host, track ID or title.
 *
 * - [source]: `network` (a stream lookup ran), `cache_whole` or `cache_start` (opened from disk first).
 * - [resolveMs]: the stream lookup; 0 when none ran before the source opened.
 * - [openMs]: the byte source ready with block 0.
 * - [decoderMs]: FFmpeg opening the source, when the worker measured it.
 */
internal data class StartupTiming(val source: String, val resolveMs: Long, val openMs: Long, val decoderMs: Long? = null) {
    init { require(source in SOURCES && resolveMs >= 0 && openMs >= 0 && (decoderMs ?: 0) >= 0) }
    fun json() = JsonObject(mapOf("source" to JsonPrimitive(source), "resolveMs" to JsonPrimitive(resolveMs),
        "openMs" to JsonPrimitive(openMs), "decoderMs" to (decoderMs?.let(::JsonPrimitive) ?: JsonNull)))
    override fun toString() = "source=$source resolve_ms=$resolveMs open_ms=$openMs decoder_ms=${decoderMs ?: "-"}"
    companion object { val SOURCES = setOf("network", "cache_whole", "cache_start") }
}

/** The worker's last [LIMIT] song openings, in memory only, for the diagnostics answer. */
internal object DesktopStartupTimings {
    const val LIMIT = 16
    private val entries = ArrayDeque<StartupTiming>()
    @Synchronized fun record(timing: StartupTiming) { entries.addLast(timing); while (entries.size > LIMIT) entries.removeFirst() }
    @Synchronized fun snapshot(): List<StartupTiming> = entries.toList()
    fun json() = JsonArray(snapshot().map { it.json() })
    @Synchronized internal fun clearForTest() = entries.clear()
}

internal fun elapsedMs(fromNanos: Long, toNanos: Long = System.nanoTime()) = ((toNanos - fromNanos) / 1_000_000).coerceAtLeast(0)

/** Opens FFmpeg on [source] and records the source's timing with the decoder's open time. */
internal fun timedDecoder(source: CachedByteSource): FfmpegPcmDecoder {
    val started = System.nanoTime()
    val decoder = FfmpegPcmDecoder(source)
    source.startupTiming?.let { DesktopStartupTimings.record(it.copy(decoderMs = elapsedMs(started))) }
    return decoder
}

/**
 * Phase 0's paired timing runs: read-only, signed out, in the data folder `riff.data.dir` names. Each run opens one
 * public song three ways: `cold` (new provider, empty cache), `mid` (same provider, empty cache: a warm connection),
 * and `replay` (same provider, the song now on disk). Prints labels and numbers only.
 */
internal object DesktopStartupTimingProbe {
    @JvmStatic fun main(args: Array<String>) = kotlinx.coroutines.runBlocking {
        require(args.size == 2) { "Arguments: video ID, runs" }
        val root = checkNotNull(System.getProperty("riff.data.dir")) { "Set riff.data.dir to an isolated folder" }.let { java.io.File(it) }
        val blocks = java.io.File(root, "audio-cache/verified-blocks")
        repeat(args[1].toInt()) { run ->
            blocks.deleteRecursively()
            DesktopProvider(java.io.File(root, "provider")).use { provider ->
                for (case in listOf("cold", "mid", "replay")) {
                    if (case == "mid") blocks.deleteRecursively()
                    val source = provider.openAudio(args[0])
                    // Closing the decoder closes the source too.
                    timedDecoder(source).use { decoder ->
                        check(decoder.read(FloatArray(2048), 1024) > 0) { "No audio frames" }
                        println("RIFF_STARTUP run=${run + 1} case=$case ${DesktopStartupTimings.snapshot().last()}")
                        // The replay needs the whole song on disk: wait for the background fill (bounded).
                        val range = source as? HttpRangeByteSource
                        val deadline = System.nanoTime() + 90_000_000_000
                        while (case == "mid" && range != null && !range.fullyLoaded && System.nanoTime() < deadline) Thread.sleep(100)
                    }
                }
            }
        }
    }
}
