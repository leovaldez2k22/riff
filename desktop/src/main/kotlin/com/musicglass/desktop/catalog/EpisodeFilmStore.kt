package com.musicglass.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image

/**
 * An episode's film (ported from the phone's `EpisodeFilm.kt`, owner 9 December 2026): YouTube's small pictures of it
 * from start to end, and whether they move at all. [still] is true for a cover with sound; the player then says
 * "Sound only" and offers no Watch.
 */
internal class EpisodeFilm(val id: String, val lengthMs: Long, val levels: List<FrameLevel>, val still: Boolean) {
    /** The level drawn on the film strip: the smallest with pictures. */
    val small: FrameLevel get() = levels.first()
}

/**
 * Fetches films and the text under an episode, one `/player` request each, kept while the app runs. No account and no
 * cookie goes with it, as on the phone.
 */
internal object EpisodeFilmStore {
    private val http: HttpClient by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build() }
    private val films = object : LinkedHashMap<String, EpisodeFilm>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EpisodeFilm>?) = size > KEPT
    }
    private val abouts = object : LinkedHashMap<String, String>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > KEPT
    }
    private val sheets = object : LinkedHashMap<String, ImageBitmap>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > SHEETS_KEPT
    }
    private val without = java.util.Collections.synchronizedSet(HashSet<String>())
    private val gate = Mutex()

    fun known(id: String): EpisodeFilm? = synchronized(films) { films[id] }
    fun knownAbout(id: String): String? = synchronized(abouts) { abouts[id] }

    /** Null without pictures, and when they could not be had. */
    suspend fun film(id: String, lengthMs: Long): EpisodeFilm? = known(id) ?: if (lengthMs <= 0 || id in without || !id.matches(PLAYABLE_ID)) null
        else gate.withLock { known(id) ?: find(id, lengthMs) }

    /** What is written under the episode, which comes with its film. Empty where it could not be had. */
    suspend fun about(id: String, lengthMs: Long): String { if (knownAbout(id) == null) film(id, lengthMs); return knownAbout(id).orEmpty() }

    /** One storyboard sheet, decoded once and kept. Only i.ytimg.com sheets are fetched. */
    suspend fun sheet(url: String): ImageBitmap? = synchronized(sheets) { sheets[url] } ?: withContext(Dispatchers.IO) {
        val bytes = fetch(url) ?: return@withContext null
        runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()?.also { synchronized(sheets) { sheets[url] = it } }
    }

    private suspend fun find(id: String, lengthMs: Long): EpisodeFilm? = withContext(Dispatchers.IO) {
        var heard = false
        for ((name, version) in CLIENTS) {
            val levels = ask(id, name, version) ?: continue
            heard = true
            if (levels.isEmpty()) continue
            val small = levels.first()
            val still = small.count <= small.perSheet && fetch(small.sheet(0))?.let { nothingMoves(small, it) } == true
            return@withContext EpisodeFilm(id, lengthMs, levels, still).also { synchronized(films) { films[id] = it } }
        }
        if (heard) without += id
        null
    }

    private fun ask(id: String, client: String, version: String): List<FrameLevel>? = runCatching {
        val body = buildJsonObject {
            putJsonObject("context") { putJsonObject("client") { put("clientName", client); put("clientVersion", version); put("hl", "en") } }
            put("videoId", id); put("contentCheckOk", true); put("racyCheckOk", true)
        }.toString()
        val request = HttpRequest.newBuilder(URI("https://www.youtube.com/youtubei/v1/player?prettyPrint=false"))
            .timeout(Duration.ofMillis(WAIT_MS)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build()
        val answer = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (answer.statusCode() >= 400) return@runCatching null
        val root = Json.parseToJsonElement(answer.body())
        catalogRenderer(root, "videoDetails")?.get("shortDescription")?.textOrNull?.let { text -> synchronized(abouts) { abouts[id] = text.take(MOST_WORDS) } }
        storyboardSpec(root)?.let(::frameLevels).orEmpty()
    }.getOrNull()

    private fun fetch(url: String): ByteArray? = runCatching {
        val host = URI(url).host?.lowercase().orEmpty()
        if (!URI(url).scheme.equals("https", true) || !(host == "i.ytimg.com" || host == "i9.ytimg.com")) return null
        val answer = http.send(HttpRequest.newBuilder(URI(url)).timeout(Duration.ofMillis(WAIT_MS)).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
        answer.body().takeIf { answer.statusCode() < 400 && it.size <= MAX_SHEET_BYTES }
    }.getOrNull()

    /** The phone's test: sixteen pictures sampled across the film; all but one alike means nothing moves. */
    private fun nothingMoves(level: FrameLevel, encoded: ByteArray): Boolean = runCatching {
        val bitmap = Bitmap.makeFromImage(Image.makeFromEncoded(encoded))
        val last = level.count - 1
        if (last < 2) return@runCatching false
        val samples = (1..STILL_SAMPLES).map { n ->
            val index = (last / 10 + n * (last - last / 5) / STILL_SAMPLES).coerceIn(0, last)
            val x0 = index % level.columns * level.width; val y0 = index / level.columns * level.height
            IntArray(GRID * GRID) { k ->
                val x = (x0 + (k % GRID + .5f) * level.width / GRID).toInt().coerceIn(0, bitmap.width - 1)
                val y = (y0 + (k / GRID + .5f) * level.height / GRID).toInt().coerceIn(0, bitmap.height - 1)
                bitmap.getColor(x, y)
            }
        }
        framesStill(samples)
    }.getOrDefault(false)

    private const val KEPT = 40
    private const val SHEETS_KEPT = 24
    private const val WAIT_MS = 12_000L
    private const val MOST_WORDS = 8_000
    private const val STILL_SAMPLES = 16
    private const val GRID = 8
    private const val MAX_SHEET_BYTES = 4 * 1024 * 1024
    private val CLIENTS = listOf("ANDROID" to "20.10.38", "IOS" to "20.10.4")
}
