package com.musicglass.desktop

import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.AudioQuality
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
