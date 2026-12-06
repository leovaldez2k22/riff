package com.musicglass.personal

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val PLAY_COUNT_MAX_BATCH = 40
private const val PLAY_COUNT_QUEUE_CHUNK = 25
private const val PLAY_COUNT_MAX_ALBUMS = 8
private const val PLAY_COUNT_MAX_PLAYER_FALLBACKS = 40
private const val PLAY_COUNT_MAX_CACHE = 1024
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val playCountJson = Json { ignoreUnknownKeys = true; isLenient = true }
private val VIEWS_SUFFIX = Regex("""\bviews?\b""", RegexOption.IGNORE_CASE)

/** Formats a raw YouTube `viewCount` number into YouTube Music's compact play-count label (e.g. `1.7B plays`). */
internal fun formatPlayCount(count: Long): String {
    if (count < 0L) return ""
    fun compact(value: Double, suffix: String): String {
        val rounded = if (value >= 10.0) {
            value.toLong().toString()
        } else {
            val tenths = kotlin.math.floor(value * 10.0) / 10.0
            if (tenths == kotlin.math.floor(tenths)) tenths.toLong().toString()
            else String.format(Locale.ROOT, "%.1f", tenths)
        }
        return "$rounded$suffix plays"
    }
    return when {
        count >= 1_000_000_000L -> compact(count / 1e9, "B")
        count >= 1_000_000L -> compact(count / 1e6, "M")
        count >= 1_000L -> compact(count / 1e3, "K")
        count == 1L -> "1 play"
        else -> "$count plays"
    }
}

/** Normalizes YouTube's `"406M views"` into `"406M plays"` for song rows while leaving `"plays"` untouched. */
internal fun normalizePlayCountLabel(raw: String): String {
    val clean = raw.replace('\u00A0', ' ').replace('\u202F', ' ').trim()
    if (clean.isEmpty()) return ""
    return VIEWS_SUFFIX.replace(clean, "plays")
}

private val playCountHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectionPool(artworkHttpClient.connectionPool)
        .dispatcher(artworkHttpClient.dispatcher)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(14, TimeUnit.SECONDS)
        .cookieJar(CookieJar.NO_COOKIES)
        .build()
}

/**
 * Resolves play counts that YouTube Music omits from `WEB_REMIX` playlist browse and some Home song rows.
 *
 * Publishes counts incrementally as each pass resolves, running on a long-lived background scope so
 * playlist continuation updates or scroll recompositions never abort in-flight lookups:
 * 1. Batched `music/get_queue` (1 POST for up to 25 songs -> resolves video-backed/OMV songs immediately).
 * 2. Deduplicated album `browse` (1 POST per unique `MPREb_` album -> resolves official album track play counts).
 * 3. Bounded concurrent `player` metadata fallback (`videoDetails.viewCount`, semaphore=6) for remaining tracks.
 */
internal class PlayCountEnricher(
    private val runtime: RuntimeDependencies,
    private val client: OkHttpClient = playCountHttpClient,
    private val apiBaseUrl: String = "https://music.youtube.com",
) {
    /** Reactive Compose state map of `videoId -> formatted play count` (e.g. `"1.7B plays"`). */
    val counts = mutableStateMapOf<String, String>()

    private val workScope = CoroutineScope(SupervisorJob() + runtime.dispatchers.io)
    private val lock = Any()
    private val attempted = LinkedHashSet<String>()
    private val inFlight = HashSet<String>()

    /** Launches enrichment in the enricher's own IO scope so UI recompositions never cancel in-flight lookups. */
    fun enqueue(cards: List<ProviderHomeCard>, dataSaver: Boolean) {
        if (dataSaver || cards.isEmpty()) return
        workScope.launch { suspendCatching { enrich(cards, dataSaver) } }
    }

    suspend fun enrich(cards: List<ProviderHomeCard>, dataSaver: Boolean) {
        if (dataSaver || !runtime.networkConditions().validated) return
        val pending = synchronized(lock) {
            cards.asSequence()
                .filter {
                    it.kind in setOf(CatalogKind.Song, CatalogKind.Episode) &&
                        !it.videoId.isNullOrBlank() &&
                        it.facts?.count.isNullOrBlank()
                }
                .distinctBy { it.videoId }
                .filter { card ->
                    val id = card.videoId!!
                    id !in counts && id !in attempted && id !in inFlight
                }
                .take(PLAY_COUNT_MAX_BATCH)
                .toList()
                .also { picked -> picked.forEach { inFlight += it.videoId!! } }
        }
        if (pending.isEmpty()) return

        val resolvedIds = HashSet<String>()
        try {
            // Pass 1: batched music/get_queue (1 POST per 25 tracks) -> publish immediately.
            pending.chunked(PLAY_COUNT_QUEUE_CHUNK).forEach { chunk ->
                val found = fetchQueueCounts(chunk.mapNotNull { it.videoId })
                if (found.isNotEmpty()) {
                    resolvedIds += found.keys
                    publishPlayCounts(found)
                }
            }

            // Pass 2: deduplicated album browse for remaining tracks carrying an MPREb_ albumId -> publish per album.
            val afterQueue = pending.filter { it.videoId !in resolvedIds }
            val albumIds = afterQueue.mapNotNull { it.albumId?.takeIf { id -> id.startsWith("MPREb_") } }
                .distinct()
                .take(PLAY_COUNT_MAX_ALBUMS)
            if (albumIds.isNotEmpty()) {
                val gate = Semaphore(3)
                coroutineScope {
                    albumIds.map { albId ->
                        async(runtime.dispatchers.io) {
                            val albumMap = gate.withPermit { fetchAlbumCounts(albId) }
                            if (albumMap.isNotEmpty()) {
                                synchronized(resolvedIds) { resolvedIds += albumMap.keys }
                                publishPlayCounts(albumMap)
                            }
                        }
                    }.awaitAll()
                }
            }

            // Pass 3: bounded concurrent player videoDetails.viewCount fallback -> publish each track immediately.
            val remaining = synchronized(resolvedIds) {
                pending.filter { it.videoId !in resolvedIds }.take(PLAY_COUNT_MAX_PLAYER_FALLBACKS)
            }
            if (remaining.isNotEmpty()) {
                val gate = Semaphore(6)
                coroutineScope {
                    remaining.map { card ->
                        val id = card.videoId!!
                        async(runtime.dispatchers.io) {
                            val label = gate.withPermit { fetchPlayerCount(id) }
                            if (!label.isNullOrBlank()) {
                                synchronized(resolvedIds) { resolvedIds += id }
                                publishPlayCounts(mapOf(id to label))
                            }
                        }
                    }.awaitAll()
                }
            }

            // Only mark tracks attempted after all passes completed without cancellation.
            synchronized(lock) {
                pending.forEach { card ->
                    val id = card.videoId!!
                    attempted += id
                    if (attempted.size > PLAY_COUNT_MAX_CACHE) {
                        attempted.firstOrNull()?.let { attempted.remove(it) }
                    }
                }
            }
        } finally {
            synchronized(lock) {
                pending.forEach { inFlight.remove(it.videoId) }
            }
        }
    }

    private suspend fun publishPlayCounts(entries: Map<String, String>) {
        if (entries.isEmpty()) return
        withContext(runtime.dispatchers.main) {
            entries.forEach { (id, label) ->
                if (counts.size >= PLAY_COUNT_MAX_CACHE) {
                    counts.keys.firstOrNull()?.let { counts.remove(it) }
                }
                counts[id] = label
            }
        }
    }

    private suspend fun fetchQueueCounts(videoIds: List<String>): Map<String, String> = suspendCatching {
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("videoIds", buildJsonArray { videoIds.forEach { add(JsonPrimitive(it)) } })
        }
        val body = postJson("${apiBaseUrl.trimEnd('/')}/youtubei/v1/music/get_queue", payload.toString())
            ?: return@suspendCatching emptyMap()
        val root = playCountJson.parseToJsonElement(body).jsonObject
        val out = LinkedHashMap<String, String>()
        val datas = root["queueDatas"] as? JsonArray ?: return@suspendCatching emptyMap()
        for (item in datas) {
            val renderer = (item as? JsonObject)
                ?.get("content")?.let { it as? JsonObject }
                ?.get("playlistPanelVideoRenderer")?.let { it as? JsonObject }
                ?: continue
            val vid = renderer["videoId"]?.jsonPrimitive?.contentOrNull ?: continue
            val runs = renderer["longBylineText"]?.let { it as? JsonObject }
                ?.get("runs")?.let { it as? JsonArray } ?: continue
            val rawCount = runs.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
                .firstOrNull { text ->
                    val lower = text.lowercase(Locale.ROOT)
                    (lower.contains("view") || lower.contains("play")) && countNumber(text) != null
                } ?: continue
            val formatted = normalizePlayCountLabel(rawCount)
            if (formatted.isNotEmpty()) out[vid] = formatted
        }
        out
    }.getOrDefault(emptyMap())

    private suspend fun fetchAlbumCounts(albumId: String): Map<String, String> = suspendCatching {
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("browseId", albumId)
        }
        val body = postJson("${apiBaseUrl.trimEnd('/')}/youtubei/v1/browse", payload.toString())
            ?: return@suspendCatching emptyMap()
        val root = playCountJson.parseToJsonElement(body)
        val out = LinkedHashMap<String, String>()
        orderedCollectionTracks(root).forEach { track ->
            val vid = track.videoId ?: return@forEach
            val count = track.facts?.count?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            out[vid] = normalizePlayCountLabel(count)
        }
        out
    }.getOrDefault(emptyMap())

    private suspend fun fetchPlayerCount(videoId: String): String? = suspendCatching {
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("videoId", videoId)
        }
        val body = postJson("${apiBaseUrl.trimEnd('/')}/youtubei/v1/player", payload.toString())
            ?: return@suspendCatching null
        val root = playCountJson.parseToJsonElement(body).jsonObject
        val viewCount = root["videoDetails"]?.jsonObject?.get("viewCount")?.jsonPrimitive?.contentOrNull
            ?.toLongOrNull()?.takeIf { it > 0L } ?: return@suspendCatching null
        formatPlayCount(viewCount)
    }.getOrNull()

    private fun webRemixContext(): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "WEB_REMIX")
            put("clientVersion", "1.20261101.01.00")
            put("hl", "en")
            put("gl", "US")
        })
    }

    private suspend fun postJson(url: String, jsonBody: String): String? = suspendCatching {
        val request = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .build()
        val call = client.newCall(request)
        suspendCancellableCoroutine<String?> { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val text = if (res.code in 200..299) runCatching { res.body.string() }.getOrNull() else null
                        if (cont.isActive) cont.resume(text)
                    }
                }
            })
        }
    }.getOrNull()
}
