package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap

/**
 * Port of Android `PageColour` (`app/src/main/java/com/musicglass/personal/PageColour.kt`) for cover-driven,
 * mood-tinted, and fixed-colour pages in the desktop redesign.
 */
internal object RiffPageColour {
    /** Second lines on a coloured page: the faintest text allowed there. */
    val dim = Color.White.copy(alpha = 0.86f)
    /** Round buttons and raised rows on the colour. */
    val button = Color.Black.copy(alpha = 0.20f)
    /** Under a row that is picked up, over the page colour. */
    val held = Color.Black.copy(alpha = 0.34f)
    /** Over a glass bar, whose words stand on whatever passes under it. */
    val bar = Color.Black.copy(alpha = 0.30f)
    /** Where a cover is about to be. */
    val slot = Color.White.copy(alpha = 0.08f)
    /** Default minimum contrast ratio for second lines over a coloured page. */
    const val CONTRAST = 4.5
    /** Artist page: deeper colour so its rows and records stand out. */
    const val DEEP = 8.4
    /** Encore: lower half is words on the bare page. */
    const val ENCORE = 6.0
    /** Page colour transition duration in ms (RULES.md / PageColour.kt). */
    const val EASE_MS = 300
    /** Strongest RGB channel floor for dark covers so buttons still stand out. */
    const val DARKEST = 0.2f
    /** 01-home.html mood ground: 30% black fade to the bottom of the window. */
    const val moodBottomShadeAlpha = 0.30f
    /** 13-downloads.html fixed deep teal ground. */
    val downloadsTeal = Color(0xFF0F2A2A)
    /** 03-podcasts.html fixed dark floor. */
    val podcastsFloor = Color(0xFF0C0C0F)
}

/** WCAG 2.1 sRGB contrast ratio (ported from Android `DesignTokens.kt`). */
internal fun pageContrastRatio(foreground: Color, background: Color): Double {
    fun channel(value: Float): Double = if (value <= 0.04045f) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
    fun luminance(color: Color): Double = 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    val a = luminance(foreground)
    val b = luminance(background)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}

/**
 * [cover]'s colour as a page under white text: darkened only where [RiffPageColour.dim] would not reach [contrast]
 * (4.5:1 default, 8.4:1 Artist, 6.0:1 Encore). A black cover lifts to [RiffPageColour.DARKEST] so buttons stand out.
 */
internal fun pageTone(cover: Color, contrast: Double = RiffPageColour.CONTRAST): Color {
    val base = cover.readableTone()
    val maxChannel = maxOf(base.red, base.green, base.blue)
    var tone = if (maxChannel >= RiffPageColour.DARKEST) {
        base
    } else {
        lerp(base, Color.White, (RiffPageColour.DARKEST - maxChannel) / (1f - maxChannel))
    }
    var guard = 0
    while (pageContrastRatio(RiffPageColour.dim.compositeOver(tone), tone) < contrast && guard < 120) {
        tone = Color(tone.red * 0.95f, tone.green * 0.95f, tone.blue * 0.95f, 1f)
        guard++
    }
    return tone
}

/** A mood's own colour, darkened only until white words can be read on it (28 December 2026: pale yellow hid the window's buttons). */
internal fun moodTone(colour: Color): Color {
    var tone = colour.copy(alpha = 1f)
    repeat(120) {
        if (pageContrastRatio(Color.White, tone) >= RiffPageColour.CONTRAST) return tone
        tone = Color(tone.red * 0.95f, tone.green * 0.95f, tone.blue * 0.95f, 1f)
    }
    return tone
}
internal fun article(word: String): String = if (word.firstOrNull()?.lowercaseChar() in setOf('a', 'e', 'i', 'o')) "an" else "a"

/**
 * Recovery R4.8 (M9): the page colour the full player fills itself with. The phone's `readableArtworkTone` was 48 % of
 * the artwork's dominant colour since the owner's 24 October decision; it moves to a new song over `artworkMs`.
 */
internal fun Color.readableTone() = Color(red * RiffImmersive.toneFactor, green * RiffImmersive.toneFactor,
    blue * RiffImmersive.toneFactor)

@Composable
internal fun rememberArtworkTone(track: SongItem): State<Color> {
    val motion = LocalMotionPolicy.current
    val colour by rememberArtworkColour(track)
    return animateColorAsState(colour.readableTone(),
        GlassMotion.timed(GlassMotion.artworkMs, motion), label = "player tone")
}

/** Albums and playlists: deep enough that their faintest words, white at 72 %, still reach 4.5:1 (problem 19). */
internal const val COLLECTION_CONTRAST = 5.7

/** The player's colour for the surfaces above it (the chip faces and the Play pill's text read it). */
internal val LocalPageTint = androidx.compose.runtime.compositionLocalOf { RiffColors.ink }

/**
 * Owner (#2): album & playlist backdrop tinting that extracts colour from the actual rendered cover (including custom
 * playlist art, WebP/YouTube fallback covers, and mosaic art) and runs through [pageTone] so dark covers are lifted
 * instead of collapsing into pitch black behind the song list.
 */
@Composable
internal fun rememberCollectionTone(track: SongItem, fallbackKey: String? = null): State<Color> {
    val motion = LocalMotionPolicy.current
    val repoColour by rememberArtworkColour(track)
    val coverBitmap = rememberTrackArtworkBitmap(track, requestPixels = 256, fallbackKey = fallbackKey)
    val bitmapColour by produceState<Color?>(
        initialValue = coverBitmap?.let { CollectionBitmapColourCache.get(it) },
        coverBitmap,
    ) {
        val bmp = coverBitmap ?: run { value = null; return@produceState }
        value = CollectionBitmapColourCache.get(bmp) ?: withContext(Dispatchers.Default) {
            extractBitmapDominantColor(bmp).also { CollectionBitmapColourCache.put(bmp, it) }
        }
    }
    val resolved = bitmapColour ?: repoColour
    return animateColorAsState(
        pageTone(resolved, COLLECTION_CONTRAST),
        GlassMotion.timed(GlassMotion.artworkMs, motion),
        label = "collection tone",
    )
}

private object CollectionBitmapColourCache {
    private val map = object : LinkedHashMap<ImageBitmap, Color>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ImageBitmap, Color>?): Boolean = size > 16
    }
    fun get(image: ImageBitmap): Color? = synchronized(map) { map[image] }
    fun put(image: ImageBitmap, color: Color) = synchronized(map) { map[image] = color }
}

internal fun extractBitmapDominantColor(image: ImageBitmap, side: Int = 64): Color {
    val src = image.toPixelMap()
    val sw = src.width.coerceAtLeast(1)
    val sh = src.height.coerceAtLeast(1)
    val w = side.coerceAtMost(sw).coerceAtLeast(1)
    val h = side.coerceAtMost(sh).coerceAtLeast(1)
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
        val sy = ((y + 0.5f) * sh / h).toInt().coerceIn(0, sh - 1)
        val row = y * w
        for (x in 0 until w) {
            val sx = ((x + 0.5f) * sw / w).toInt().coerceIn(0, sw - 1)
            pixels[row + x] = src[sx, sy].toArgb()
        }
    }
    return Color(dominantArtworkRgb(pixels) or 0xFF000000.toInt())
}

/** Returns the actual cover colour once cached, reading synchronously from RAM cache when available. */
@Composable internal fun rememberArtworkColour(track:SongItem):State<Color> {
    val repository=LocalArtworkRepository.current
    val effectiveUrl = track.artworkUrl ?: youtubeFallbackArtwork(track)
    val initial=androidx.compose.runtime.remember(track.artworkKey,effectiveUrl,track.dominantColor,repository) {
        // Lag audit (11 December 2026): memory only while composing; the cache files are read below, off the UI thread.
        val key=track.artworkKey?:effectiveUrl?.let{repository?.knownKey(it)}
        key?.takeIf{it.matches(ARTWORK_KEY)}?.let{repository?.metadataInMemory(it)?.dominant}?.let{Color(it or 0xFF000000.toInt())}?:track.dominantColor
    }
    return produceState(initial,track.artworkKey,effectiveUrl,track.dominantColor,repository) {
        value=initial
        if(repository!=null&&(track.artworkKey!=null||effectiveUrl!=null))try {
            val colour=withContext(Dispatchers.IO) {
                val key=repository.obtain(track.copy(artworkUrl=effectiveUrl).record()).artworkKey
                key?.let{repository.metadata(it)?.dominant}?.let{Color(it or 0xFF000000.toInt())}
            }
            colour?.let{value=it}
        }catch(cancel:CancellationException){throw cancel}catch(_:Exception){value=initial}
    }
}

/**
 * Owner, 20 November (bug 6): the top bar's band takes the colour of the album, playlist or artist page under it. A page
 * with a tone registers it here while it is shown; elsewhere the band stays black.
 */
internal class TopBarTone { var color by androidx.compose.runtime.mutableStateOf<Color?>(null) }
internal val LocalTopBarTone = androidx.compose.runtime.staticCompositionLocalOf<TopBarTone?> { null }
@Composable internal fun ShareToneWithTopBar(tone: Color) {
    val bar = LocalTopBarTone.current ?: return
    val latest by androidx.compose.runtime.rememberUpdatedState(tone)
    androidx.compose.runtime.SideEffect { bar.color = tone }
    androidx.compose.runtime.DisposableEffect(bar) { onDispose { if (bar.color == latest) bar.color = null } }
}

private val ARTWORK_KEY=Regex("[0-9a-f]{64}")
