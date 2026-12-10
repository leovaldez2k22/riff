package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Owner, 10 December 2026: the phone's 20 stand-in covers (ArtworkFallback.kt), for an album, playlist or other
 * collection whose picture is missing or cannot be fetched. The same key picks the same cover as on the phone
 * (floorMod of the key's hash code), so a collection looks alike on both.
 */
internal const val COVER_FALLBACK_COUNT = 20
internal fun coverFallbackIndex(key: String) = Math.floorMod(key.hashCode(), COVER_FALLBACK_COUNT)
private val decodedFallbacks = ConcurrentHashMap<Int, ImageBitmap>()

/** The stand-in cover for [key], decoded once per cover and kept; null if the resource cannot be read. */
internal fun coverFallbackBitmap(key: String): ImageBitmap? {
    val index = coverFallbackIndex(key)
    decodedFallbacks[index]?.let { return it }
    val name = "/cover-fallback/cover_fallback_%02d.webp".format(index + 1)
    val bytes = CoverFallbackResources::class.java.getResourceAsStream(name)?.use { it.readBytes() } ?: return null
    val image = runCatching { org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull() ?: return null
    return decodedFallbacks.putIfAbsent(index, image) ?: image
}
private object CoverFallbackResources

/** [coverFallbackBitmap] for composition: a cover already decoded shows on the first frame, otherwise it is decoded off the UI thread. */
@Composable internal fun rememberCoverFallback(key: String?): ImageBitmap? {
    if (key == null) return null
    val image by produceState(decodedFallbacks[coverFallbackIndex(key)], key) {
        if (value == null) value = withContext(Dispatchers.Default) { coverFallbackBitmap(key) }
    }
    return image
}
