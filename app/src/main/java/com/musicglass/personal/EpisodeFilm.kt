package com.musicglass.personal

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

/** An episode's film is this many of its own pictures, from its start to its end. */
internal const val FILM_FRAMES = 20
/** The middle of the film's picture [k]. */
internal fun frameMs(k: Int, lengthMs: Long) = ((k + .5) / FILM_FRAMES * lengthMs).toLong()
/** The film's picture at [ms]. */
internal fun frameAt(ms: Long, lengthMs: Long) = if (lengthMs <= 0) 0 else (ms * FILM_FRAMES / lengthMs).coerceIn(0L, FILM_FRAMES - 1L).toInt()

/**
 * The little pictures of one episode. [still]: nothing moves in it, it is a cover with sound, so there is nothing to watch.
 * Sheets are fetched when one of their pictures is wanted.
 */
internal class EpisodeFilm(val id: String, private val lengthMs: Long, private val levels: List<FrameLevel>, val still: Boolean, private val sheets: FilmSheets) {
    /** Picture [k]: for the strip, or [large] for the card over it. */
    suspend fun picture(k: Int, large: Boolean): ImageBitmap? {
        val level = (if (large) levels.last() else levels.firstOrNull { it.width >= STRIP_WIDTH } ?: levels.last())
        return sheets.cut(level, level.at(frameMs(k, lengthMs), lengthMs))
    }
    private companion object { const val STRIP_WIDTH = 160 }
}

/** Sheets of little pictures, and the pictures cut out of them. Only the cut ones are kept for long. */
internal class FilmSheets(private val load: suspend (String) -> Bitmap?) {
    private val cut = object : LruCache<FrameSpot, ImageBitmap>(KEPT_BYTES) { override fun sizeOf(key: FrameSpot, value: ImageBitmap) = value.width * value.height * 4 }
    private val whole = object : LruCache<String, Bitmap>(2) {}
    private val gates = Array(GATES) { Mutex() }
    suspend fun sheet(url: String): Bitmap? = gates[(url.hashCode() and Int.MAX_VALUE) % GATES].withLock { whole.get(url) ?: load(url)?.also { whole.put(url, it) } }
    suspend fun cut(level: FrameLevel, spot: FrameSpot): ImageBitmap? = cut.get(spot) ?: sheet(spot.sheet)?.let { sheet -> withContext(Dispatchers.Default) {
        if (spot.x + level.width > sheet.width || spot.y + level.height > sheet.height) null
        else Bitmap.createBitmap(sheet, spot.x, spot.y, level.width, level.height).asImageBitmap().also { cut.put(spot, it) } } }
    private companion object { const val KEPT_BYTES = 12 * 1024 * 1024; const val GATES = 8 }
}

/** The mean difference of [a] and [b] in one colour, 0 to 255. */
private fun difference(a: IntArray, b: IntArray): Double { var sum = 0L
    for (i in a.indices) { sum += abs((a[i] shr 16 and 255) - (b[i] shr 16 and 255)) + abs((a[i] shr 8 and 255) - (b[i] shr 8 and 255)) + abs((a[i] and 255) - (b[i] and 255)) }
    return sum / (a.size * 3.0) }
/** True when the pictures of [level] on [sheet], its only one, are all but the same. When unsure: false, and Watch is offered. */
internal fun nothingMoves(level: FrameLevel, sheet: Bitmap): Boolean {
    if (level.count < 10 || level.columns * level.width > sheet.width) return false
    fun read(n: Int): IntArray? { val x = n % level.columns * level.width; val y = n / level.columns * level.height
        return if (y + level.height > sheet.height) null else IntArray(level.width * level.height).also { sheet.getPixels(it, 0, level.width, x, y, level.width, level.height) } }
    // Not the first and the last: many covers have a short film before and after them.
    val last = minOf(level.count, level.columns * level.rows) - 1
    val some = (1..STILL_SAMPLES).map { read(last / 10 + it * (last - last / 5) / STILL_SAMPLES) ?: return false }
    return some.zipWithNext().count { (a, b) -> difference(a, b) > STILL_MOST } <= 1
}
private const val STILL_SAMPLES = 16
private const val STILL_MOST = 4.0

/** Fetches films: one request for an episode, kept while the app runs. No account and no cookie goes with it. */
internal class FilmStore(private val http: HttpClient, load: suspend (String) -> Bitmap?) {
    private val sheets = FilmSheets(load)
    private val films = object : LruCache<String, EpisodeFilm>(KEPT) {}
    private val without = java.util.Collections.synchronizedSet(HashSet<String>())
    private val abouts = object : LruCache<String, String>(KEPT) {}
    private val gates = Array(GATES) { Mutex() }
    fun known(id: String): EpisodeFilm? = films.get(id)
    /** Null without frames, and when they could not be had: the page then shows the ordinary picture. */
    suspend fun film(id: String, lengthMs: Long): EpisodeFilm? = films.get(id) ?: if (lengthMs <= 0 || id in without || !id.matches(PLAYABLE_ID)) null
        else gates[(id.hashCode() and Int.MAX_VALUE) % GATES].withLock { films.get(id) ?: find(id, lengthMs) }
    /** What is written under the episode, which comes with its film. Empty where it could not be had. */
    suspend fun about(id: String, lengthMs: Long): String { if (abouts.get(id) == null) film(id, lengthMs); return abouts.get(id).orEmpty() }
    private suspend fun find(id: String, lengthMs: Long): EpisodeFilm? {
        var heard = false
        for (client in CLIENTS) { val levels = ask(id, client) ?: continue; heard = true; if (levels.isEmpty()) continue
            val small = levels.first(); val still = small.count <= small.columns * small.rows && sheets.sheet(small.sheet(0))?.let { withContext(Dispatchers.Default) { nothingMoves(small, it) } } == true
            return EpisodeFilm(id, lengthMs, levels, still, sheets).also { films.put(id, it) } }
        if (heard) without += id
        return null
    }
    private suspend fun ask(id: String, client: Pair<String, String>): List<FrameLevel>? = try { withTimeoutOrNull(WAIT_MS) {
        val answer = http.post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false") { contentType(ContentType.Application.Json); setBody(buildJsonObject {
            putJsonObject("context") { putJsonObject("client") { put("clientName", client.first); put("clientVersion", client.second); put("hl", "en") } }
            put("videoId", id); put("contentCheckOk", true); put("racyCheckOk", true) }.toString()) }
        if (answer.status.value >= 400) null else Json.parseToJsonElement(answer.bodyAsText()).let { root -> catalogRenderer(root, "videoDetails")?.get("shortDescription")?.textOrNull?.let { abouts.put(id, it.take(MOST_WORDS)) }; storyboardSpec(root)?.let(::frameLevels).orEmpty() } }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    private companion object { const val KEPT = 40; const val GATES = 8; const val WAIT_MS = 12_000L; const val MOST_WORDS = 8_000; val CLIENTS = listOf("ANDROID" to "20.10.38", "IOS" to "20.10.4") }
}
/** A sheet as it is, past the memory cache: only its pieces are kept. */
internal suspend fun loadSheet(context: Context, url: String): Bitmap? = suspendCatching { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context.applicationContext).data(url).size(Size.ORIGINAL)
    .allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()).image?.toBitmap() }.getOrNull()
