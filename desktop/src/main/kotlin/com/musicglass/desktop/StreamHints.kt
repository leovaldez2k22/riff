package com.musicglass.desktop

import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ExtractedStream
import java.io.File

/** Android ProviderStreamResolver.premiumOnlyFormat (Q18-090): 256 kbps Opus (774) and 256 kbps AAC (141). */
internal fun premiumOnlyFormat(itag: Int?): Boolean = itag == 774 || itag == 141

/**
 * Android ProviderStreamResolver.streamHints (Task 13.11 / D33):
 * - HLS is never asked for audio-only desktop playback.
 * - SABR is allowed for signed-out songs and downloads, matching Android's narrowing (signed-in songs prefer direct
 *   audio and avoid tokenless SABR).
 * - Bounded-range answers are requested only for downloads.
 * - Q18-090: Premium is asked for only once it is confirmed for this account, and only for high-quality audio.
 */
internal fun desktopStreamHints(
    download: Boolean,
    quality: AudioQuality,
    premium: Boolean,
    signedOut: Boolean = false,
): ContentHints =
    ContentHints().withStreamCapabilities(
        allowHls = false,
        allowSabr = download || signedOut,
        allowBoundedRange = download,
    ).let { if (premium && quality == AudioQuality.HIGH) it.withPremium() else it }

/** Android Q18-089: a download asks WEB_REMIX first, falling back to the library's own client order if it cannot answer. */
internal fun desktopDownloadClientOverride(download: Boolean, excluded: Set<String>): String? =
    "WEB_REMIX".takeIf { download && it !in excluded }

/**
 * Android signedOutSongExclusions: signed out, VISIONOS's SABR has no proof-of-origin token and stops after its first
 * segment (5 October), so a signed-out song never asks it.
 */
internal fun desktopSongExclusions(signedOut: Boolean, download: Boolean): Set<String> =
    if (signedOut && !download) setOf("VISIONOS_SABR") else emptySet()

/**
 * AUDIO-23 (G6a = Yes): how long a signed-out SABR resolution's parameters may be used again. The resolution's own
 * expiry wins, bounded by six hours for a session parameter set; a resolution that gave no expiry is treated like an
 * undated address. A minute of skew is kept back so a use never races the server's own cutoff.
 */
internal const val SABR_PARAMETER_MAX_REUSE_MS = 6L * 60 * 60 * 1000
private const val SABR_PARAMETER_EXPIRY_SKEW_MS = 60_000L
internal fun sabrParameterExpiryMs(stream: ExtractedStream, now: Long): Long {
    val declared = runCatching { stream.expiresAt?.toEpochMilliseconds() }.getOrNull()
    val fromUrl = runCatching {
        val address = stream.sabrBootstrap?.serverAbrStreamingUrl ?: stream.audioUrl
        java.net.URI(address).rawQuery.orEmpty().split('&')
            .firstOrNull { it.startsWith("expire=") }?.substringAfter('=')?.toLongOrNull()?.times(1000L)
    }.getOrNull()
    val natural = declared ?: fromUrl ?: (now + LOOKUP_UNDATED_REUSE_MS)
    return minOf(natural, now + SABR_PARAMETER_MAX_REUSE_MS) - SABR_PARAMETER_EXPIRY_SKEW_MS
}

/**
 * AUDIO-23 (G6a = Yes): a signed-out SABR resolution's parameters, kept strictly in memory for this provider (one
 * account scope), bounded, and used only until the resolution's own expiry minus a minute. A take returns a fresh copy
 * with a fresh bootstrap, so every open still starts its own one-shot SABR session. Nothing is written to disk: the URL
 * and bootstrap parameters stay in memory as the owner required, and a new provider (or process) simply asks again.
 */
internal class SabrParameterCache(
    private val maximumEntries: Int = 256,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class Key(val scope: String, val videoId: String, val quality: String, val download: Boolean)
    private class Entry(val stream: ExtractedStream, val expiresAtMs: Long)
    private val entries = object : LinkedHashMap<Key, Entry>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>) = size > maximumEntries
    }
    private var hits = 0L

    /** A fresh resolution for a still-valid entry, or null when there is none or it has expired. */
    @Synchronized fun take(scope: String, videoId: String, quality: String, download: Boolean): ExtractedStream? {
        val key = Key(scope, videoId, quality, download)
        val entry = entries[key] ?: return null
        if (now() >= entry.expiresAtMs) { entries.remove(key); return null }
        hits++
        return entry.stream.freshSabrCopy()
    }

    @Synchronized fun put(scope: String, videoId: String, quality: String, download: Boolean, stream: ExtractedStream, expiresAtMs: Long) {
        if (stream.sabrBootstrap == null) return
        val key = Key(scope, videoId, quality, download)
        if (expiresAtMs <= now()) { entries.remove(key); return }
        entries[key] = Entry(stream.freshSabrCopy(), expiresAtMs)
    }

    @Synchronized fun size(): Int = entries.size
    @Synchronized fun clear() = entries.clear()
    @Synchronized fun remove(scope: String, videoId: String, quality: String, download: Boolean) {
        entries.remove(Key(scope, videoId, quality, download))
    }
    @Synchronized internal fun cacheHits(): Long = hits
}

/** A distinct bootstrap object for one open, sharing only the (immutable) session parameters. */
private fun ExtractedStream.freshSabrCopy(): ExtractedStream =
    sabrBootstrap?.let { copy(sabrBootstrap = it.copy()) } ?: this

/**
 * Q18-090: Premium is known for an account only once YouTube served it a Premium-only format. Kept per account scope in
 * the provider's own folder; holds no credential, only the scope digest and true.
 */
internal class PremiumConfirmations(private val directory: File) {
    private val file get() = File(directory, "stream-quality.properties")
    private fun read() = java.util.Properties().apply { runCatching { if (file.isFile) file.inputStream().use { load(it) } } }

    @Synchronized fun confirmed(scope: String?): Boolean = scope != null && read().getProperty("premium:$scope") == "true"

    @Synchronized fun record(scope: String?) {
        if (scope == null || confirmed(scope)) return
        val values = read().apply { setProperty("premium:$scope", "true") }
        val temp = File(directory, "stream-quality.properties.tmp")
        // Pass E (23 November 2026): this runs inside a stream lookup. A folder it cannot write (disk full, locked) only
        // means Premium is asked for later, so the failure is dropped rather than failing the song that resolved.
        runCatching {
            directory.mkdirs()
            temp.outputStream().use { values.store(it, "Premium formats served per account scope; no credentials") }
            java.nio.file.Files.move(temp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }.onFailure { temp.delete() }
    }
}
