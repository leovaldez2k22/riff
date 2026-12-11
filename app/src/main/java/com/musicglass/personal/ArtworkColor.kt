package com.musicglass.personal

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.allowHardware
import coil3.request.ImageRequest
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/** 5.5.1: the size of the one software copy of a cover that the palette, the status-bar tone and the backdrop share. */
internal const val ARTWORK_SAMPLE_PX = 128
private val artworkSamples = android.util.LruCache<String, kotlinx.coroutines.Deferred<android.graphics.Bitmap?>>(6)
private val artworkSampleScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
/** Memory pressure ([trimProcessMemory]): forgets the shared samples; a waiting reader still gets its bitmap. */
internal fun trimArtworkSamples() = synchronized(artworkSamples) { artworkSamples.evictAll() }

/**
 * A small software bitmap of [url], decoded once and shared by its three readers (5.5.1), not one request each at
 * 72, 128 and 256 px. A failed load is forgotten, so the next asker tries again.
 */
internal suspend fun artworkSample(context: android.content.Context, url: String): android.graphics.Bitmap? {
    val app = context.applicationContext
    val load = synchronized(artworkSamples) {
        artworkSamples[url] ?: artworkSampleScope.async {
            val request = ImageRequest.Builder(app).data(url).size(ARTWORK_SAMPLE_PX).allowHardware(false).build()
            suspendCatching { SingletonImageLoader.get(app).execute(request).image?.toBitmap() }.getOrNull()
        }.also { artworkSamples.put(url, it) }
    }
    val bitmap = load.await()
    if (bitmap == null) synchronized(artworkSamples) { if (artworkSamples[url] === load) artworkSamples.remove(url) }
    return bitmap
}

private val artworkColors=java.util.Collections.synchronizedMap(object:LinkedHashMap<String,Color>(64,.75f,true) {
    override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Color>?)=size>400
})
/** The colour [url]'s cover is known by, worked out once. Null when it could not be loaded. */
internal suspend fun artworkColour(context:android.content.Context,url:String):Color? = artworkColors[url] ?: withContext(Dispatchers.IO) {suspendCatching {
    // The shared sample, scaled to the 72 px the palette was tuned on.
    val sample=artworkSample(context,url)?:return@suspendCatching null
    val scale=72f/maxOf(sample.width,sample.height)
    val bitmap=if(scale>=1f) sample else android.graphics.Bitmap.createScaledBitmap(sample,(sample.width*scale).toInt().coerceAtLeast(1),(sample.height*scale).toInt().coerceAtLeast(1),true)
    val pixels=IntArray(bitmap.width*bitmap.height)
    bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
    Color(0xFF000000.toInt() or dominantArtworkRgb(pixels))
}.getOrNull()}?.also {artworkColors[url]=it}
internal val DEFAULT_ARTWORK_COLOR = Color(0xFF283444)
@Composable internal fun rememberArtworkColor(url:String?):Color = rememberArtworkColorState(url).value
@Composable internal fun rememberArtworkTargetColorState(url:String?):State<Color> {
    val context=LocalContext.current
    // Keep the last cover's colour while the next one is read. Keying the state by url reset it to the placeholder
    // on every song change, so the palette faded to dark blue and back before the new cover's colour arrived.
    val target=remember {mutableStateOf(artworkColors[url]?:DEFAULT_ARTWORK_COLOR)}
    LaunchedEffect(url) {
        if(url==null) return@LaunchedEffect
        artworkColors[url]?.let {target.value=it;return@LaunchedEffect}
        artworkColour(context,url)?.let {target.value=it}
    }
    return target
}
@Composable internal fun rememberArtworkColorState(url:String?):State<Color> {
    val target=rememberArtworkTargetColorState(url)
    return animateColorAsState(target.value,GlassMotion.timed(GlassMotion.artworkMs,LocalMotionPolicy.current),label="artwork palette")
}
/**
 * The colour a screen takes from its artwork: 48% of it, as in rc20. Q13 darkened bright covers' tone until Pink
 * read at 4.5:1; the owner wanted rc20's colours back (24 Oct 2026), and accessibility.md records the trade-off.
 */
internal fun Color.readableArtworkTone()=Color(red*.48f,green*.48f,blue*.48f)
