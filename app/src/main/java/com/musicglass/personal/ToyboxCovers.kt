package com.musicglass.personal

import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Real covers in the year-end story (owner, 5 December). The page still loads nothing from outside the app: Riff fetches
 * each picture itself (through the image cache it already keeps), and the page asks for it by a name of its own,
 * "cov/song.jpg", answered by the web view's request interceptor. A picture that cannot be had in time is left out,
 * and the scene is drawn as before without it.
 */

/** Where a picture stands in the story: the song of the year, the top five, the top artist, the album played whole, and
 *  the track a quirk scene is about. */
internal object ToyCover {
    const val SONG = "song"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    fun top(i: Int) = "top$i"
    /** The picture of the track quirk scene [id] features, as the page's own name for it. */
    fun scene(id: String) = "s$id"
}

/** The longest the story waits for its pictures before it opens without the missing ones. */
internal const val TOYBOX_COVER_WAIT_MS = 4_000L
/** The side of each picture handed to the page: sharp at its largest (a third of a 1440 px wide screen) and small to hold. */
internal const val TOYBOX_COVER_PX = 480
internal const val TOYBOX_COVER_PREFIX = "cov/"
/** The key of the addresses in the facts block, which the window removes before the page is given it. */
internal const val TOY_COVER_URLS = "coverUrls"

/** Which picture each place takes, by its address, from [year]. Pure. [featured] are the tracks quirk scenes name. */
internal fun toyCoverUrls(year: ToyYear, artistPhoto: String?, album: String?, featured: Map<String, EncoreItem> = emptyMap()): Map<String, String> = buildMap {
    year.songs.firstOrNull()?.artwork?.let { put(ToyCover.SONG, it) }
    year.songs.take(5).forEachIndexed { i, song -> song.artwork?.let { put(ToyCover.top(i), it) } }
    val artist = year.artists.firstOrNull()
    (artistPhoto ?: artist?.artwork ?: artist?.let { a -> year.songs.firstOrNull { it.subtitle.contains(a.title, ignoreCase = true) }?.artwork })
        ?.let { put(ToyCover.ARTIST, it) }
    album?.let { name -> year.rows.lastOrNull { it.album == name && it.artwork != null }?.artwork }?.let { put(ToyCover.ALBUM, it) }
    featured.forEach { (id, song) -> song.artwork?.let { put(ToyCover.scene(id), it) } }
}

/** The page's name for the picture in place [slot]. */
internal fun toyCoverFile(slot: String) = "$TOYBOX_COVER_PREFIX$slot.jpg"

/** Only names this story handed out, and nothing that could climb out of the folder. */
internal fun toyCoverSlot(file: String): String? = file.takeIf { it.startsWith(TOYBOX_COVER_PREFIX) && it.endsWith(".jpg") }
    ?.removePrefix(TOYBOX_COVER_PREFIX)?.removeSuffix(".jpg")?.takeIf { s -> s.isNotEmpty() && s.all { it in 'a'..'z' || it in '0'..'9' } }

/**
 * Fetches every picture of [urls] at once with [fetch], waiting [waitMs] at most: the ones that came, by place. A
 * picture asked for twice (the song of the year is also first of the five) is fetched once.
 */
internal suspend fun loadToyCovers(urls: Map<String, String>, waitMs: Long = TOYBOX_COVER_WAIT_MS,
    fetch: suspend (String) -> ByteArray?): Map<String, ByteArray> = coroutineScope {
    val got = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    val jobs = urls.values.distinct().map { url -> async { suspendCatching { fetch(url) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { got[url] = it } } }
    withTimeoutOrNull(waitMs) { jobs.awaitAll() }
    jobs.forEach { it.cancel() }
    urls.mapNotNull { (slot, url) -> got[url]?.let { slot to it } }.toMap()
}

/** The addresses in [facts], by place, and the facts without them. */
internal fun JsonObject.takeToyCoverUrls(): Pair<Map<String, String>, JsonObject> =
    ((this[TOY_COVER_URLS] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.takeIf(String::isNotBlank)?.let { k to it } }?.toMap().orEmpty()) to JsonObject(this - TOY_COVER_URLS)

/** [facts] with the places that have a picture, as the page reads them: {"song":"cov/song.jpg","top":[...],"skip14":...}. */
internal fun JsonObject.withToyCovers(slots: Set<String>): JsonObject {
    if (slots.isEmpty()) return this
    val top = (0 until 5).map { i -> ToyCover.top(i).takeIf { it in slots }?.let { JsonPrimitive(toyCoverFile(it)) } ?: JsonPrimitive("") }
    val cov = buildMap {
        listOf(ToyCover.SONG, ToyCover.ARTIST, ToyCover.ALBUM).filter { it in slots }.forEach { put(it, JsonPrimitive(toyCoverFile(it))) }
        if (top.any { it.content.isNotEmpty() }) this["top"] = JsonArray(top)
        // A quirk scene's track is named by the scene, so the page reads cov[id].
        (this@withToyCovers["tr"] as? JsonObject)?.keys.orEmpty().forEach { id ->
            val slot = ToyCover.scene(id)
            if (slot in slots) put(id, JsonPrimitive(toyCoverFile(slot)))
        }
    }
    return JsonObject(this + ("cov" to JsonObject(cov)))
}

/** One picture as the page gets it: square, [TOYBOX_COVER_PX] on a side, JPEG. Null when it cannot be read. */
internal suspend fun fetchToyCover(context: android.content.Context, url: String): ByteArray? {
    val app = context.applicationContext
    val request = ImageRequest.Builder(app).data(url).size(TOYBOX_COVER_PX).allowHardware(false).build()
    val bitmap = SingletonImageLoader.get(app).execute(request).image?.toBitmap() ?: return null
    val side = minOf(bitmap.width, bitmap.height).takeIf { it > 0 } ?: return null
    val square = android.graphics.Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
    val sized = if (side > TOYBOX_COVER_PX) android.graphics.Bitmap.createScaledBitmap(square, TOYBOX_COVER_PX, TOYBOX_COVER_PX, true) else square
    return java.io.ByteArrayOutputStream().use { out -> sized.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out); out.toByteArray() }
}
