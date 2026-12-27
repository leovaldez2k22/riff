package com.musicglass.desktop

import androidx.compose.runtime.mutableStateMapOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.*
import java.util.Locale

internal const val PLAY_COUNT_MAX_BATCH = 40
internal const val PLAY_COUNT_QUEUE_CHUNK = 25
internal const val PLAY_COUNT_MAX_ALBUMS = 8
internal const val PLAY_COUNT_MAX_PLAYER_FALLBACKS = 40
internal const val PLAY_COUNT_MAX_CACHE = 1024
private const val UNANSWERED_REST_NANOS = 60_000_000_000L
private const val PLAY_COUNT_MAX_RESPONSE_BYTES = 4 * 1024 * 1024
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
    val clean = inRiffCounts(raw.replace('\u00A0', ' ').replace('\u202F', ' ').trim())
    if (clean.isEmpty()) return ""
    return VIEWS_SUFFIX.replace(clean, "plays")
}

/** The one network seam: a JSON POST, or null for a refused/failed answer. Tests supply a fake with no socket. */
internal fun interface PlayCountFetcher {
    suspend fun post(url: String, json: String): String?
}

/**
 * Desktop's Ktor client for the anonymous YouTube Music metadata hosts (owner-approved G3). It never carries cookies and
 * never logs a URL, body or header; [close] shuts the owned client down. Pass an existing client to share one.
 */
internal class KtorPlayCountFetcher(
    shared: HttpClient? = null,
    private val owned: Boolean = shared == null,
) : PlayCountFetcher, AutoCloseable {
    // Owner, 10 December 2026 (start-up lag): the app-wide enricher is made while the window is first composed, and
    // building the client there loaded the CIO engine on the UI thread; it is made by the first request instead.
    private val made = lazy {
        shared ?: HttpClient(CIO) {
            followRedirects = false
            install(HttpTimeout) {
                requestTimeoutMillis = 14_000
                connectTimeoutMillis = 6_000
                socketTimeoutMillis = 10_000
            }
        }
    }
    private val client by made

    override suspend fun post(url: String, json: String): String? = try {
        val response = client.post(url) {
            contentType(ContentType.Application.Json)
            setBody(json)
            header("Origin", "https://music.youtube.com")
            header("Referer", "https://music.youtube.com/")
        }
        if (response.status.value in 200..299) response.bodyAsText().takeIf { it.length <= PLAY_COUNT_MAX_RESPONSE_BYTES } else null
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }

    override fun close() { if (owned && made.isInitialized()) client.close() }
}

/**
 * 0.50.0 Phase 2.3 (T4.3), ported from `app/src/main/java/com/musicglass/personal/PlayCountEnricher.kt`: resolves play
 * counts that YouTube Music omits from `WEB_REMIX` playlist browse and some Home song rows.
 *
 * Publishes counts incrementally as each pass resolves, running on a long-lived background scope so playlist continuation
 * updates or scroll recompositions never abort in-flight lookups:
 * 1. Batched `music/get_queue` (1 POST for up to 25 songs -> resolves video-backed/OMV songs immediately).
 * 2. Deduplicated album `browse` (1 POST per unique `MPREb_` album -> resolves official album track play counts).
 * 3. Bounded concurrent anonymous `player` metadata fallback (`videoDetails.viewCount`, semaphore=6) for the rest.
 *
 * The scope is the enricher's: [enqueue] launches there, and [close] cancels it. No cookie, token or personal field is
 * read or written; the context is the fixed anonymous `WEB_REMIX` one.
 */
internal class PlayCountEnricher(
    private val fetch: PlayCountFetcher = KtorPlayCountFetcher(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val apiBaseUrl: String = "https://music.youtube.com",
) : AutoCloseable {
    /** Uses an existing Ktor client without owning it; the enricher's own scope still owns [close]. */
    constructor(client: HttpClient, apiBaseUrl: String = "https://music.youtube.com") :
        this(KtorPlayCountFetcher(client, owned = false), CoroutineScope(SupervisorJob() + Dispatchers.IO), apiBaseUrl)
    /** Reactive Compose state map of `videoId -> formatted play count` (e.g. `"1.7B plays"`). */
    val counts = mutableStateMapOf<String, String>()

    private val lock = Any()
    private val attempted = LinkedHashSet<String>()
    private val inFlight = HashSet<String>()
    /** N7: lookups YouTube did not answer. A song is only remembered as having no count when everything was answered. */
    private val unanswered = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var restUntilNanos = 0L

    /** Launches enrichment in the enricher's own scope so UI recompositions never cancel in-flight lookups. */
    fun enqueue(cards: List<ProviderHomeCard>, dataSaver: Boolean) {
        if (dataSaver || cards.isEmpty()) return
        scope.launch {
            try { enrich(cards, dataSaver) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { }
        }
    }

    suspend fun enrich(cards: List<ProviderHomeCard>, dataSaver: Boolean) {
        if (dataSaver || restUntilNanos != 0L && System.nanoTime() < restUntilNanos) return
        val before = unanswered.get()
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
                    synchronized(resolvedIds) { resolvedIds += found.keys }
                    publishPlayCounts(found)
                }
            }

            // Pass 2: deduplicated album browse for remaining tracks carrying an MPREb_ albumId -> publish per album.
            val afterQueue = pending.filter { card -> card.videoId?.let { it !in resolvedIds } ?: false }
            val albumIds = afterQueue.mapNotNull { it.albumId?.takeIf { id -> id.startsWith("MPREb_") } }
                .distinct()
                .take(PLAY_COUNT_MAX_ALBUMS)
            if (albumIds.isNotEmpty()) {
                val gate = Semaphore(3)
                coroutineScope {
                    albumIds.map { albumId ->
                        async {
                            val albumMap = gate.withPermit { fetchAlbumCounts(albumId) }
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
                pending.filter { card -> card.videoId?.let { it !in resolvedIds } ?: false }.take(PLAY_COUNT_MAX_PLAYER_FALLBACKS)
            }
            if (remaining.isNotEmpty()) {
                val gate = Semaphore(6)
                coroutineScope {
                    remaining.map { card ->
                        val id = card.videoId!!
                        async {
                            val label = gate.withPermit { fetchPlayerCount(id) }
                            if (!label.isNullOrBlank()) {
                                synchronized(resolvedIds) { resolvedIds += id }
                                publishPlayCounts(mapOf(id to label))
                            }
                        }
                    }.awaitAll()
                }
            }

            // Only mark tracks attempted after all passes completed without cancellation and without an unanswered lookup;
            // after one of those, nothing is asked for a minute, and then the songs still without a count are.
            if (unanswered.get() != before) restUntilNanos = System.nanoTime() + UNANSWERED_REST_NANOS
            else synchronized(lock) {
                pending.forEach { card ->
                    val id = card.videoId!!
                    attempted += id
                    if (attempted.size > PLAY_COUNT_MAX_CACHE) attempted.firstOrNull()?.let { attempted.remove(it) }
                }
            }
        } finally {
            synchronized(lock) { pending.forEach { card -> card.videoId?.let(inFlight::remove) } }
        }
    }

    private fun publishPlayCounts(entries: Map<String, String>) {
        if (entries.isEmpty()) return
        synchronized(lock) {
            entries.forEach { (id, label) ->
                if (counts.size >= PLAY_COUNT_MAX_CACHE) counts.keys.firstOrNull()?.let { counts.remove(it) }
                counts[id] = label
            }
        }
    }

    private suspend fun fetchQueueCounts(videoIds: List<String>): Map<String, String> {
        return try {
            val payload = buildJsonObject {
                put("context", webRemixContext())
                put("videoIds", buildJsonArray { videoIds.forEach { add(JsonPrimitive(it)) } })
            }
            val body = postJson("${apiBaseUrl.trimEnd('/')}/youtubei/v1/music/get_queue", payload.toString())
            if (body == null) emptyMap() else {
                val root = playCountJson.parseToJsonElement(body).jsonObject
                val out = LinkedHashMap<String, String>()
                val datas = root["queueDatas"] as? JsonArray ?: return emptyMap()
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
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private suspend fun fetchAlbumCounts(albumId: String): Map<String, String> {
        return try {
            val payload = buildJsonObject {
                put("context", webRemixContext())
                put("browseId", albumId)
            }
            val body = postJson("${apiBaseUrl.trimEnd('/')}/youtubei/v1/browse", payload.toString())
            if (body == null) emptyMap() else {
                val root = playCountJson.parseToJsonElement(body)
                val out = LinkedHashMap<String, String>()
                orderedCollectionTracks(root).forEach { track ->
                    val vid = track.videoId ?: return@forEach
                    val count = track.facts?.count?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                    out[vid] = normalizePlayCountLabel(count)
                }
                out
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private suspend fun fetchPlayerCount(videoId: String): String? {
        return try {
            val payload = buildJsonObject {
                put("context", webRemixContext())
                put("videoId", videoId)
            }
            val body = postJson("${apiBaseUrl.trimEnd('/')}/youtubei/v1/player", payload.toString())
            if (body == null) null else {
                val root = playCountJson.parseToJsonElement(body).jsonObject
                val viewCount = root["videoDetails"]?.jsonObject?.get("viewCount")?.jsonPrimitive?.contentOrNull
                    ?.toLongOrNull()?.takeIf { it > 0L }
                if (viewCount == null) null else formatPlayCount(viewCount)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }

    private fun webRemixContext(): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "WEB_REMIX")
            put("clientVersion", "1.20261101.01.00")
            put("hl", "en")
            put("gl", "US")
        })
    }

    private suspend fun postJson(url: String, jsonBody: String): String? = try {
        fetch.post(url, jsonBody).also { if (it == null) unanswered.incrementAndGet() }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        unanswered.incrementAndGet()
        null
    }

    override fun close() {
        scope.cancel()
        (fetch as? AutoCloseable)?.close()
    }
}
