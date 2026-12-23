package com.musicglass.personal

import java.net.URI
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun isTrustedArtworkHost(host: String): Boolean =
    host == "ytimg.com" || host.endsWith(".ytimg.com") ||
    host == "ggpht.com" || host.endsWith(".ggpht.com") ||
    host == "googleusercontent.com" || host.endsWith(".googleusercontent.com") ||
    host == "gstatic.com" || host.endsWith(".gstatic.com") ||
    host == "music.youtube.com"

internal fun validProviderArtworkUrl(url: String?): String? {
    val normalized = url?.trim()?.takeIf(String::isNotEmpty)?.let {
        if (it.startsWith("//")) "https:$it" else it
    } ?: return null
    if (Edition.ownArtwork(normalized)) return normalized
    val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    return normalized.takeIf { uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null && isTrustedArtworkHost(host) }
}

private data class ArtworkCandidate(val url: String, val pixels: Long)

/** Lists are not guaranteed to be ordered; choose the largest actual thumbnail. */
internal fun providerThumbnail(node: JsonElement?): String? {
    fun candidates(value: JsonElement?): List<ArtworkCandidate> = when (value) {
        is JsonObject -> {
            val rawUrl = runCatching { value["url"]?.jsonPrimitive?.content }.getOrNull()
            val url = validProviderArtworkUrl(rawUrl)
            if (url != null) {
                fun size(key: String) = runCatching {
                    value[key]?.jsonPrimitive?.content?.toLongOrNull()
                }.getOrNull()?.coerceIn(1, 16_384) ?: 1L
                listOf(ArtworkCandidate(url, size("width") * size("height")))
            } else value.values.flatMap(::candidates)
        }
        is JsonArray -> value.flatMap(::candidates)
        else -> emptyList()
    }
    return candidates(node).maxByOrNull(ArtworkCandidate::pixels)?.url
}

/** Full-size covers for the shared artwork pipeline. */
internal val artworkTargetPx = 1024

// 5.5.1: compiled once, not on every image request the mapper sees.
private val SIZE_WH = Regex("=w(\\d+)-h(\\d+)")
private val SIZE_S = Regex("=s(\\d+)")
private val YT_THUMB = Regex("/(vi|vi_webp)/([A-Za-z0-9_-]{11})/(default|mqdefault|hqdefault|sddefault|maxresdefault)\\.(jpg|webp)")

/** Upgrade tiny CDN renditions before Coil chooses cache keys, including previously saved URLs. */
internal fun highQualityArtworkUrl(url: String, target: Int = artworkTargetPx): String {
    // Only https addresses are ever changed; anything else (a file, content://, a resource) skips the parse.
    if (!url.startsWith("https://", ignoreCase = true)) return url
    val uri = runCatching { URI(url) }.getOrNull() ?: return url
    if (uri.scheme != "https" || uri.userInfo != null) return url
    val host = uri.host?.lowercase() ?: return url
    if (host == "googleusercontent.com" || host.endsWith(".googleusercontent.com") ||
        host == "ggpht.com" || host.endsWith(".ggpht.com")) {
        val match = SIZE_WH.find(url)
        if (match != null) {
            val width = match.groupValues[1].toIntOrNull() ?: return url
            val height = match.groupValues[2].toIntOrNull() ?: return url
            return if (width < target || height < target)
                url.replaceRange(match.range, "=w${maxOf(width, target)}-h${maxOf(height, target)}") else url
        }
        val squareMatch = SIZE_S.find(url) ?: return url
        val size = squareMatch.groupValues[1].toIntOrNull() ?: return url
        return if (size < target) url.replaceRange(squareMatch.range, "=s$target") else url
    }
    if (host == "i.ytimg.com") {
        val path = uri.path
        val match = YT_THUMB.matchEntire(path) ?: return url
        val rendition = if (target < 1024) "hqdefault" else "maxresdefault"
        return "https://i.ytimg.com/${match.groupValues[1]}/${match.groupValues[2]}/$rendition.${match.groupValues[4]}"
    }
    return url
}