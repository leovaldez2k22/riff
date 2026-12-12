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
    // Owner, 12 December 2026: each opening is logged too (labels and numbers only), so a slow first song can be read.
    source.startupTiming?.let { val timing = it.copy(decoderMs = elapsedMs(started)); DesktopStartupTimings.record(timing); System.err.println("RIFF_SONG_OPEN $timing") }
    return decoder
}

/**
 * Phase 0's paired timing runs: read-only, signed out, in the data folder `riff.data.dir` names. Each run opens one
 * public song three ways: `cold` (new provider, empty cache), `mid` (same provider, empty cache: a warm connection),
 * and `replay` (same provider, the song now on disk). Prints labels and numbers only.
 */
internal object DesktopStartupTimingProbe {
    @JvmStatic fun main(args: Array<String>) = kotlinx.coroutines.runBlocking probe@{
        require(args.size in 2..3) { "Arguments: video ID, runs, [basic|phase6]" }
        val root = checkNotNull(System.getProperty("riff.data.dir")) { "Set riff.data.dir to an isolated folder" }.let { java.io.File(it) }
        val blocks = java.io.File(root, "audio-cache/verified-blocks")
        if (args.getOrNull(2) == "phase6") return@probe phaseSix(args[0], args[1].toInt(), root, blocks)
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

    private fun last() = DesktopStartupTimings.snapshot().last()
    private fun firstFrames(source: CachedByteSource) = timedDecoder(source).also { check(it.read(FloatArray(2048), 1024) > 0) { "No audio frames" } }

    /**
     * Startup plan Phase 6, the cases Phase 0's runs leave out. Labels and numbers only.
     * - `partial`: block 0 (and what else landed) on disk, a fresh provider: opens from disk with no lookup, then
     *   `far_read_ms` is a read past the cached part, which asks for the address then (lazy lease).
     * - `lookahead`: a fresh provider looks the song up ahead, a song's worth of seconds pass, then the open.
     * - `offline`: the whole song on disk and a provider whose network goes nowhere (a dead local proxy).
     * - `play60`: 60 s of decoding paced to real time with three seeks; a stall is a read later than a 500 ms buffer.
     */
    private suspend fun phaseSix(id: String, runs: Int, root: java.io.File, blocks: java.io.File) {
        val provider = java.io.File(root, "provider")
        repeat(runs) { run ->
            blocks.deleteRecursively()
            DesktopProvider(provider).use { p -> p.openAudio(id).use { s -> val b = ByteArray(1); s.readAt(262_143, b, 0, 1) } } // block 0 whole, so it is kept
            // 26 November 2026: a part-cached open can only start from disk when the first open could index the stream
            // (an lmt and a length in its address); `indexed` says whether it could, so a network open is explained.
            val indexed = java.io.File(DesktopPaths.root, "audio-cache/stream-index-v1.tsv").takeIf { it.isFile }?.readLines()?.count { it.isNotBlank() } ?: 0
            DesktopProvider(provider).use { p ->
                val source = p.openAudio(id)
                firstFrames(source).use {
                    val t = last(); val started = System.nanoTime(); val b = ByteArray(4096)
                    source.readAt(source.length() * 8 / 10, b, 0, b.size)
                    println("RIFF_STARTUP run=${run + 1} case=partial $t far_read_ms=${elapsedMs(started)} lookups=${p.lookupCount.get()} indexed=$indexed")
                }
            }
            blocks.deleteRecursively()
            DesktopProvider(provider).use { p ->
                p.lookAhead(id)
                val deadline = System.nanoTime() + 10_000_000_000
                while (p.lookupCount.get() == 0 && System.nanoTime() < deadline) Thread.sleep(20)
                Thread.sleep(5_000)
                firstFrames(p.openAudio(id)).use { println("RIFF_STARTUP run=${run + 1} case=lookahead ${last()} lookups=${p.lookupCount.get()}") }
            }
            blocks.deleteRecursively()
            DesktopProvider(provider).use { p ->
                val source = p.openAudio(id)
                firstFrames(source).use {
                    val range = source as? HttpRangeByteSource
                    val deadline = System.nanoTime() + 90_000_000_000
                    while (range != null && !range.fullyLoaded && System.nanoTime() < deadline) Thread.sleep(100)
                }
            }
            val dead = io.ktor.client.engine.cio.CIO.create { proxy = io.ktor.client.engine.ProxyBuilder.http(io.ktor.http.Url("http://127.0.0.1:9")) }
            DesktopProvider(provider, engine = dead).use { p ->
                val result = runCatching { firstFrames(p.openAudio(id)).use { last().toString() } }
                println("RIFF_STARTUP run=${run + 1} case=offline ${result.getOrElse { "failed=${it.javaClass.simpleName}" }}")
            }
            blocks.deleteRecursively()
            DesktopProvider(provider).use { p -> playSixty(run + 1, p.openAudio(id)) }
        }
    }

    private fun playSixty(run: Int, source: CachedByteSource) = firstFrames(source).use { decoder ->
        val rate = 48_000L; val chunk = 1024; val buffer = FloatArray(chunk * 2) // the decoder always gives 48 kHz stereo
        val seeks = ArrayDeque(listOf(15L * rate to 120L * rate, 30L * rate to 10L * rate, 45L * rate to 60L * rate))
        val started = System.nanoTime(); var played = 0L; var stalls = 0; var worstLateMs = 0L; var seekWorstMs = 0L
        while (played < 60L * rate) {
            if (seeks.isNotEmpty() && played >= seeks.first().first) {
                val t = System.nanoTime(); decoder.seek(seeks.removeFirst().second); seekWorstMs = maxOf(seekWorstMs, elapsedMs(t))
            }
            val got = decoder.read(buffer, chunk)
            if (got <= 0) break
            played += chunk
            val dueMs = played * 1000 / rate
            val lateMs = elapsedMs(started) - dueMs - 500
            if (lateMs > 0) { stalls++; worstLateMs = maxOf(worstLateMs, lateMs) }
            val ahead = dueMs - elapsedMs(started)
            if (ahead > 0) Thread.sleep(ahead)
        }
        println("RIFF_STARTUP run=$run case=play60 played_s=${played / rate} stall_reads=$stalls worst_late_ms=$worstLateMs worst_seek_ms=$seekWorstMs")
    }
}
