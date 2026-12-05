package com.musicglass.personal

import androidx.media3.common.MimeTypes
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

internal interface AnimatedArtworkProvider {
    suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover?
}

private val APPLE_SCRIPT_REGEX = Regex("""/assets/index(?:-legacy)?[~-][A-Za-z0-9_-]+\.js""")
private val APPLE_ALBUM_URL_ID_REGEX = Regex("""/album/[^/]+/(\d+)""")
private val JWT_REGEX = Regex("""ey[A-Za-z0-9_-]+\.ey[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
private val COUNTRY_CODE_LOWER = Regex("""^[a-z]{2}$""")
private val COUNTRY_CODE_UPPER = Regex("""^[A-Z]{2}$""")

private const val MAX_APPLE_SCRIPTS = 3
private const val MAX_APPLE_ALBUM_LOOKUPS = 2
private const val MAX_REJECTED_TOKENS = 8
private const val MAX_REDIRECT_HOPS = 3
private const val JWT_MARGIN_MS = 60_000L
private const val SCRAPE_BACKOFF_MS = 30 * 60_000L
private const val RATE_LIMIT_BACKOFF_MS = 15 * 60_000L
private const val TIDAL_PUBLIC_TOKEN = "vNVdglQOjFJJGG2U"

private val animatedArtworkJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun isAllowedAnimatedArtworkHost(host: String): Boolean {
    val h = host.lowercase(Locale.ROOT).trimEnd('.')
    if (h.isEmpty()) return false
    fun under(domain: String) = h == domain || h.endsWith(".$domain")
    return h == "music.apple.com" ||
        h == "amp-api.music.apple.com" ||
        h == "api.tidal.com" ||
        h == "resources.tidal.com" ||
        under("mzstatic.com") ||
        under("apple.com") ||
        under("tidal.com")
}

internal fun isAllowedAnimatedArtworkUrl(
    url: HttpUrl,
    allowLoopbackForTests: Boolean = false,
): Boolean {
    if (allowLoopbackForTests && url.host in setOf("127.0.0.1", "localhost")) {
        return url.scheme == "http" || url.scheme == "https"
    }
    return url.scheme == "https" && isAllowedAnimatedArtworkHost(url.host)
}

internal fun isAllowedAnimatedArtworkUrl(
    rawUrl: String,
    allowLoopbackForTests: Boolean = false,
): Boolean = rawUrl.toHttpUrlOrNull()?.let { isAllowedAnimatedArtworkUrl(it, allowLoopbackForTests) } == true

/**
 * Cookie-free OkHttp client dedicated to animated cover metadata and video streams.
 * Enforces HTTPS + host allowlist on the initial request and every redirect hop before opening a socket.
 */
internal fun newAnimatedArtworkHttpClient(allowLoopbackForTests: Boolean = false): OkHttpClient =
    OkHttpClient.Builder()
        .connectionPool(artworkHttpClient.connectionPool)
        .dispatcher(artworkHttpClient.dispatcher)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            var request = chain.request()
            for (hops in 0..MAX_REDIRECT_HOPS) {
                if (!isAllowedAnimatedArtworkUrl(request.url, allowLoopbackForTests)) {
                    throw IOException("Blocked animated artwork URL host=${hostClass(request.url.host)}")
                }
                val response = chain.proceed(request)
                if (response.code !in setOf(301, 302, 303, 307, 308)) return@addInterceptor response
                val location = response.header("Location")
                if (location.isNullOrBlank() || hops >= MAX_REDIRECT_HOPS) {
                    response.close()
                    throw IOException("Blocked animated artwork redirect")
                }
                val nextUrl = request.url.resolve(location)
                if (nextUrl == null || !isAllowedAnimatedArtworkUrl(nextUrl, allowLoopbackForTests)) {
                    response.close()
                    throw IOException("Blocked animated artwork redirect host=${hostClass(nextUrl?.host)}")
                }
                response.close()
                val nextBuilder = request.newBuilder().url(nextUrl)
                if (nextUrl.host != request.url.host) {
                    nextBuilder.removeHeader("Authorization").removeHeader("X-Tidal-Token")
                }
                request = nextBuilder.build()
            }
            throw IOException("Blocked animated artwork redirect")
        }
        .build()

internal val animatedArtworkHttpClient: OkHttpClient by lazy { newAnimatedArtworkHttpClient() }

internal class AppleMusicArtworkProvider(
    private val client: OkHttpClient = animatedArtworkHttpClient,
    private val browseBaseUrl: String = "https://music.apple.com",
    private val apiBaseUrl: String = "https://amp-api.music.apple.com",
    private val allowLoopbackForTests: Boolean = false,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val monotonicClock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val storefrontProvider: () -> String = { Locale.getDefault().country },
) : AnimatedArtworkProvider {
    private val tokenMutex = Mutex()
    private var cachedJwt: String? = null
    private var jwtExpiresAtMs: Long = 0L
    private val rejectedTokens = ArrayDeque<String>()
    private var scrapeBackoffUntilMs: Long = 0L
    @Volatile private var rateLimitUntilMs: Long = 0L

    override suspend fun lookup(
        videoId: String,
        title: String,
        artist: String,
        album: String?,
    ): AnimatedCover? = suspendCatching {
        if (monotonicClock() < rateLimitUntilMs) return@suspendCatching null
        val cleaned = cleanCatalogTitle(title)
        val query = listOf(cleaned, artist.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        if (query.isEmpty()) return@suspendCatching null

        val storefront = resolveStorefront()
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val searchUrl = "${apiBaseUrl.trimEnd('/')}/v1/catalog/$storefront/search" +
            "?term=$encoded&types=songs,albums&limit=10&extend=editorialVideo&include=albums"

        val body = executeWithTokenRetry(searchUrl) ?: return@suspendCatching null
        val root = parseJsonObject(body) ?: return@suspendCatching null
        val results = root.obj("results") ?: return@suspendCatching null
        val songs = results.obj("songs")?.arr("data")
        val searchAlbums = results.obj("albums")?.arr("data")
        val includedAlbums = indexIncludedAlbums(results, root)

        val ranked = songs?.mapNotNull { element ->
            val song = element as? JsonObject ?: return@mapNotNull null
            val attrs = song.obj("attributes") ?: return@mapNotNull null
            val hitTitle = attrs.str("name").orEmpty()
            val hitArtist = attrs.str("artistName").orEmpty()
            val hitAlbum = attrs.str("albumName")
            val score = scoreAppleCandidate(title, artist, album, hitTitle, hitArtist, hitAlbum)
                ?: return@mapNotNull null
            ScoredAppleSong(song, attrs, score)
        }?.sortedByDescending { it.score }.orEmpty()

        // Step 1a: check inline editorialVideo on ranked songs or their directly included album.
        for (candidate in ranked) {
            val inlineVideo = candidate.attrs.obj("editorialVideo")
                ?: candidate.albumId()?.let { includedAlbums[it]?.obj("attributes")?.obj("editorialVideo") }
            val coverFromInline = inlineVideo?.let { extractCover(videoId, it) }
            if (coverFromInline != null) return@suspendCatching coverFromInline
        }

        // Step 1b: check all albums returned in results.albums.data (catches alternate animated editions in 1 call).
        val targetAlbums = buildList {
            album?.takeIf { it.isNotBlank() }?.let(::add)
            ranked.take(3).mapNotNull { it.attrs.str("albumName")?.takeIf { n -> n.isNotBlank() } }.forEach(::add)
        }.distinct()
        findCoverInAlbums(videoId, searchAlbums, artist, targetAlbums)?.let { return@suspendCatching it }

        // Step 1c: bounded follow-up /albums/{id} fetches for ranked songs not already in includedAlbums.
        var albumFollowUps = 0
        val checkedAlbumIds = HashSet<String>(includedAlbums.keys)
        for (candidate in ranked) {
            val albumId = candidate.albumId() ?: continue
            if (!checkedAlbumIds.add(albumId)) continue
            if (albumFollowUps >= MAX_APPLE_ALBUM_LOOKUPS) break
            albumFollowUps++
            val albumUrl = "${apiBaseUrl.trimEnd('/')}/v1/catalog/$storefront/albums/$albumId?extend=editorialVideo"
            val albumBody = executeWithTokenRetry(albumUrl) ?: continue
            val albumVideo = parseJsonObject(albumBody)
                ?.arr("data")
                ?.firstOrNull()
                ?.let { it as? JsonObject }
                ?.obj("attributes")
                ?.obj("editorialVideo")
            val coverFromAlbum = albumVideo?.let { extractCover(videoId, it) }
            if (coverFromAlbum != null) return@suspendCatching coverFromAlbum
        }

        // Step 1d: one album-specific search when we know the album name (finds explicit/animated editions for deep cuts).
        val primaryAlbum = targetAlbums.firstOrNull { !isCompilationOrPlaylistCandidate("", it) }
        if (primaryAlbum != null) {
            val albumQuery = listOf(cleanCatalogTitle(primaryAlbum), artist.trim())
                .filter { it.isNotEmpty() }.joinToString(" ")
            val encodedAlbum = URLEncoder.encode(albumQuery, StandardCharsets.UTF_8.name())
            val albumSearchUrl = "${apiBaseUrl.trimEnd('/')}/v1/catalog/$storefront/search" +
                "?term=$encodedAlbum&types=albums&limit=10&extend=editorialVideo"
            val albumSearchBody = executeWithTokenRetry(albumSearchUrl)
            val fallbackAlbums = albumSearchBody?.let(::parseJsonObject)?.obj("results")?.obj("albums")?.arr("data")
            findCoverInAlbums(videoId, fallbackAlbums, artist, targetAlbums)?.let { return@suspendCatching it }
        }
        null
    }.getOrNull()

    private fun findCoverInAlbums(
        videoId: String,
        albums: JsonArray?,
        wantArtist: String,
        targetAlbums: List<String>,
    ): AnimatedCover? {
        if (albums == null || targetAlbums.isEmpty()) return null
        for (elem in albums) {
            val albumObj = elem as? JsonObject ?: continue
            val attrs = albumObj.obj("attributes") ?: continue
            val hitAlbum = attrs.str("name").orEmpty()
            val hitArtist = attrs.str("artistName").orEmpty()
            if (!matchesAppleAlbumCandidate(wantArtist, targetAlbums, hitAlbum, hitArtist)) continue
            val ev = attrs.obj("editorialVideo") ?: continue
            extractCover(videoId, ev)?.let { return it }
        }
        return null
    }

    private fun resolveStorefront(): String {
        val cc = storefrontProvider().trim().lowercase(Locale.ROOT)
        return if (COUNTRY_CODE_LOWER.matches(cc)) cc else "us"
    }

    private suspend fun executeWithTokenRetry(url: String): String? {
        repeat(2) { attempt ->
            if (monotonicClock() < rateLimitUntilMs) return null
            val jwt = getValidToken() ?: return null
            val response = fetch(url) {
                header("Authorization", "Bearer $jwt")
                header("Origin", "https://music.apple.com")
                header("Referer", "https://music.apple.com/")
            } ?: return null
            when (response.code) {
                in 200..299 -> return response.body
                401 -> {
                    invalidateToken(jwt)
                    if (attempt > 0) return null
                }
                403, 429 -> {
                    rateLimitUntilMs = monotonicClock() + RATE_LIMIT_BACKOFF_MS
                    return null
                }
                else -> return null
            }
        }
        return null
    }

    private suspend fun getValidToken(): String? = tokenMutex.withLock {
        val nowWall = wallClock()
        val existing = cachedJwt
        if (existing != null && nowWall < jwtExpiresAtMs - JWT_MARGIN_MS) return existing
        if (monotonicClock() < scrapeBackoffUntilMs) return null

        val scraped = scrapeToken(nowWall)
        if (scraped != null) {
            cachedJwt = scraped.first
            jwtExpiresAtMs = scraped.second
            return scraped.first
        }
        cachedJwt = null
        jwtExpiresAtMs = 0L
        scrapeBackoffUntilMs = monotonicClock() + SCRAPE_BACKOFF_MS
        null
    }

    private suspend fun invalidateToken(token: String) = tokenMutex.withLock {
        if (token !in rejectedTokens) {
            if (rejectedTokens.size >= MAX_REJECTED_TOKENS) rejectedTokens.removeFirst()
            rejectedTokens.addLast(token)
        }
        if (cachedJwt == token) {
            cachedJwt = null
            jwtExpiresAtMs = 0L
        }
    }

    private suspend fun scrapeToken(nowWall: Long): Pair<String, Long>? {
        val base = browseBaseUrl.trimEnd('/')
        // /us/search (~337 KB) is ~8x lighter than /us/browse (~2.5 MB) and embeds the same asset bundle.
        val html = fetch("$base/us/search")?.takeIf { it.code in 200..299 && APPLE_SCRIPT_REGEX.containsMatchIn(it.body) }?.body
            ?: fetch("$base/us/browse")?.takeIf { it.code in 200..299 }?.body
            ?: return null
        val scripts = APPLE_SCRIPT_REGEX.findAll(html)
            .map { it.value }
            .distinct()
            .take(MAX_APPLE_SCRIPTS)
            .toList()
        for (scriptPath in scripts) {
            val js = fetch("$base$scriptPath")?.takeIf { it.code in 200..299 }?.body ?: continue
            for (match in JWT_REGEX.findAll(js)) {
                val candidate = match.value
                if (candidate in rejectedTokens) continue
                val expMs = validateAppleJwt(candidate, nowWall) ?: continue
                return candidate to expMs
            }
        }
        return null
    }

    private fun validateAppleJwt(token: String, nowWall: Long): Long? {
        val parts = token.split('.')
        if (parts.size != 3) return null
        val header = decodeBase64Url(parts[0]) ?: return null
        val payload = decodeBase64Url(parts[1]) ?: return null
        if (!header.contains("WebPlayKid") && !payload.contains("AMPWebPlay")) return null
        val expSec = parseJsonObject(payload)?.get("exp")?.jsonPrimitive?.longOrNull ?: return null
        val expMs = expSec * 1_000L
        return expMs.takeIf { it > nowWall + JWT_MARGIN_MS }
    }

    private fun indexIncludedAlbums(results: JsonObject, root: JsonObject): Map<String, JsonObject> {
        val map = LinkedHashMap<String, JsonObject>()
        results.obj("albums")?.arr("data")?.forEach { elem ->
            val obj = elem as? JsonObject ?: return@forEach
            val id = obj.str("id") ?: return@forEach
            map[id] = obj
        }
        root.obj("resources")?.obj("albums")?.forEach { (id, elem) ->
            val obj = elem as? JsonObject ?: return@forEach
            map[id] = obj
        }
        return map
    }

    private fun extractCover(videoId: String, editorialVideo: JsonObject): AnimatedCover? {
        val square = editorialVideoUrl(editorialVideo, "motionDetailSquare")
            ?: editorialVideoUrl(editorialVideo, "motionSquareVideo1x1")
        val tall = editorialVideoUrl(editorialVideo, "motionDetailTall")
            ?: editorialVideoUrl(editorialVideo, "motionTallVideo3x4")
        val raw = editorialVideoUrl(editorialVideo, "motionDetailRaw")
        val primary = square ?: tall ?: raw ?: return null
        val fallback = listOfNotNull(square, tall, raw).firstOrNull { it != primary }
        return AnimatedCover(
            videoId = videoId,
            source = AnimatedCoverSource.AppleMusic,
            primaryUrl = primary,
            fallbackUrl = fallback,
            tallUrl = tall,
            mimeType = MimeTypes.APPLICATION_M3U8,
        )
    }

    private fun editorialVideoUrl(editorialVideo: JsonObject, key: String): String? {
        val url = editorialVideo.obj(key)?.str("video")?.trim() ?: return null
        return url.takeIf { it.isNotEmpty() && isAllowedAnimatedArtworkUrl(it, allowLoopbackForTests) }
    }

    private suspend fun fetch(url: String, configure: Request.Builder.() -> Unit = {}): HttpTextResponse? =
        executeTextGet(client, url, configure)

    private data class ScoredAppleSong(
        val song: JsonObject,
        val attrs: JsonObject,
        val score: Int,
    ) {
        fun albumId(): String? =
            song.obj("relationships")
                ?.obj("albums")
                ?.arr("data")
                ?.firstOrNull()
                ?.let { it as? JsonObject }
                ?.str("id")
                ?: attrs.str("url")?.let { APPLE_ALBUM_URL_ID_REGEX.find(it)?.groupValues?.getOrNull(1) }
    }
}

internal class TidalArtworkProvider(
    private val client: OkHttpClient = animatedArtworkHttpClient,
    private val apiBaseUrl: String = "https://api.tidal.com",
    private val videoBaseUrl: String = "https://resources.tidal.com",
    private val allowLoopbackForTests: Boolean = false,
    private val monotonicClock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val countryProvider: () -> String = { Locale.getDefault().country },
) : AnimatedArtworkProvider {
    @Volatile private var rateLimitUntilMs: Long = 0L

    override suspend fun lookup(
        videoId: String,
        title: String,
        artist: String,
        album: String?,
    ): AnimatedCover? = suspendCatching {
        if (monotonicClock() < rateLimitUntilMs) return@suspendCatching null
        val cleaned = cleanCatalogTitle(title)
        val query = listOf(cleaned, artist.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        if (query.isEmpty()) return@suspendCatching null

        val country = resolveCountry()
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val searchUrl = "${apiBaseUrl.trimEnd('/')}/v1/search" +
            "?query=$encoded&limit=10&types=TRACKS&countryCode=$country"

        val response = executeTextGet(client, searchUrl) {
            header("X-Tidal-Token", TIDAL_PUBLIC_TOKEN)
        } ?: return@suspendCatching null

        if (response.code in setOf(401, 403, 429)) {
            rateLimitUntilMs = monotonicClock() + RATE_LIMIT_BACKOFF_MS
            return@suspendCatching null
        }
        if (response.code !in 200..299) return@suspendCatching null

        val items = parseJsonObject(response.body)
            ?.obj("tracks")
            ?.arr("items")
            ?: return@suspendCatching null

        for (element in items) {
            val item = element as? JsonObject ?: continue
            val hitTitle = item.str("title").orEmpty()
            val albumObj = item.obj("album")
            val hitAlbum = albumObj?.str("title")
            val videoCover = albumObj?.str("videoCover")
            val hitArtists = extractTidalArtists(item)
            if (!matchesTidalCandidate(title, artist, hitTitle, hitArtists, hitAlbum)) continue
            val videoUrl = tidalVideoUrl(videoCover, videoBaseUrl) ?: continue
            if (!isAllowedAnimatedArtworkUrl(videoUrl, allowLoopbackForTests)) continue
            return@suspendCatching AnimatedCover(
                videoId = videoId,
                source = AnimatedCoverSource.Tidal,
                primaryUrl = videoUrl,
                fallbackUrl = null,
                tallUrl = null,
                mimeType = MimeTypes.VIDEO_MP4,
            )
        }
        null
    }.getOrNull()

    private fun resolveCountry(): String {
        val cc = countryProvider().trim().uppercase(Locale.ROOT)
        return if (COUNTRY_CODE_UPPER.matches(cc)) cc else "US"
    }

    private fun extractTidalArtists(item: JsonObject): List<String> {
        val list = item.arr("artists")?.mapNotNull { (it as? JsonObject)?.str("name") }.orEmpty()
        if (list.isNotEmpty()) return list
        return listOfNotNull(item.obj("artist")?.str("name"))
    }
}

private data class HttpTextResponse(val code: Int, val body: String)

private suspend fun executeTextGet(
    client: OkHttpClient,
    url: String,
    configure: Request.Builder.() -> Unit = {},
): HttpTextResponse? = suspendCatching {
    val request = Request.Builder().url(url).get().apply(configure).build()
    val call = client.newCall(request)
    suspendCancellableCoroutine<HttpTextResponse> { cont ->
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val text = runCatching { res.body?.string().orEmpty() }.getOrElse { "" }
                    if (cont.isActive) cont.resume(HttpTextResponse(res.code, text))
                }
            }
        })
    }
}.getOrNull()

private fun decodeBase64Url(segment: String): String? = runCatching {
    String(Base64.getUrlDecoder().decode(segment), StandardCharsets.UTF_8)
}.getOrNull()

private fun parseJsonObject(raw: String): JsonObject? = runCatching {
    animatedArtworkJson.parseToJsonElement(raw).jsonObject
}.getOrNull()

private fun JsonObject.obj(key: String): JsonObject? = runCatching { this[key]?.jsonObject }.getOrNull()
private fun JsonObject.arr(key: String): JsonArray? = runCatching { this[key]?.jsonArray }.getOrNull()
private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
