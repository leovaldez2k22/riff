package com.musicglass.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.Base64
import java.util.Locale

/**
 * T5.2 (`G3`): cookie-free animated-cover providers, ported from the phone. Every request, including each redirect hop,
 * must stay on the approved hosts; a URL or token is never written to a log or exception message. The shared JDK client
 * has no cookie handler and no authenticator.
 */
internal interface AnimatedArtworkProvider {
    suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover?
}

/** The `G3` host allowlist; `*.apple.com`/`*.tidal.com`/`*.mzstatic.com` are suffix-matched, never open redirects. */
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

internal fun isAllowedAnimatedArtworkUri(uri: URI, allowLoopbackForTests: Boolean = false): Boolean {
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    if (uri.rawUserInfo != null || uri.rawFragment != null) return false
    if (allowLoopbackForTests && host in setOf("127.0.0.1", "localhost")) {
        return uri.scheme == "http" || uri.scheme == "https"
    }
    if (uri.port != -1) return false
    return uri.scheme == "https" && isAllowedAnimatedArtworkHost(host)
}

internal fun isAllowedAnimatedArtworkUrl(rawUrl: String, allowLoopbackForTests: Boolean = false): Boolean =
    runCatching { isAllowedAnimatedArtworkUri(URI(rawUrl), allowLoopbackForTests) }.getOrDefault(false)

private data class AnimatedHttpResponse(val code: Int, val bytes: ByteArray)

/**
 * A bounded, redirect-checked HTTPS reader. Redirects are followed by hand (at most three), with the same allowlist on
 * every hop; when the host changes, credentials for the previous host are removed. No cookie jar, no logs.
 */
internal class AnimatedArtworkHttp(
    private val allowLoopbackForTests: Boolean = false,
    private val client: HttpClient = defaultHttpClient(),
) {
    suspend fun getText(url: String, headers: Map<String, String> = emptyMap(), maxBytes: Int = 2_000_000): String? =
        getTextWithCode(url, headers, maxBytes)?.takeIf { it.first in 200..299 }?.second

    /** The status and body, so a provider can tell a refused token (401) from a rate limit (403/429). */
    suspend fun getTextWithCode(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Int = 2_000_000,
    ): Pair<Int, String>? = withContext(Dispatchers.IO) {
        runCatching { execute(url, headers, maxBytes) }.getOrNull()
            ?.let { it.code to it.bytes.toString(StandardCharsets.UTF_8) }
    }

    suspend fun getBytes(url: String, headers: Map<String, String> = emptyMap(), maxBytes: Int = 2_000_000): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching { execute(url, headers, maxBytes) }.getOrNull()
                ?.takeIf { it.code in 200..299 }
                ?.bytes
        }

    /** Streams [url] to [destination] through the same allowlist; returns false without writing on any problem. */
    suspend fun download(url: String, destination: File, maxBytes: Long = MAX_ANIMATED_MEDIA_BYTES): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                var current = URI(url)
                var headers = emptyMap<String, String>()
                var hops = 0
                while (true) {
                    if (!isAllowedAnimatedArtworkUri(current, allowLoopbackForTests)) {
                        throw IOException("Blocked animated artwork host")
                    }
                    val request = request(current, headers)
                    val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
                    val code = response.statusCode()
                    if (code in REDIRECT_CODES) {
                        val location = response.headers().firstValue("Location").orElse(null)
                        response.body().close()
                        if (location.isNullOrBlank() || hops >= MAX_REDIRECT_HOPS) {
                            throw IOException("Blocked animated artwork redirect")
                        }
                        val next = runCatching { current.resolve(location) }.getOrNull()
                            ?: throw IOException("Blocked animated artwork redirect")
                        if (!isAllowedAnimatedArtworkUri(next, allowLoopbackForTests)) {
                            throw IOException("Blocked animated artwork redirect")
                        }
                        if (next.host?.lowercase(Locale.ROOT) != current.host?.lowercase(Locale.ROOT)) {
                            headers = headers.filterKeys { it != "Authorization" && it != "X-Tidal-Token" }
                        }
                        current = next
                        hops++
                        continue
                    }
                    if (code !in 200..299) {
                        response.body().close()
                        return@runCatching false
                    }
                    destination.parentFile?.mkdirs()
                    val temporary = File(destination.parentFile, "${destination.name}.part")
                    try {
                        response.body().use { input ->
                            temporary.outputStream().buffered().use { output ->
                                if (!copyBounded(input, output, maxBytes)) return@runCatching false
                            }
                        }
                        Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        return@runCatching true
                    } finally {
                        temporary.delete()
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }.getOrDefault(false)
        }

    private fun execute(url: String, initialHeaders: Map<String, String>, maxBytes: Int): AnimatedHttpResponse {
        var current = URI(url)
        var headers = initialHeaders
        var hops = 0
        while (true) {
            if (!isAllowedAnimatedArtworkUri(current, allowLoopbackForTests)) throw IOException("Blocked animated artwork host")
            val request = request(current, headers)
            val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
            val code = response.statusCode()
            if (code in REDIRECT_CODES) {
                val location = response.headers().firstValue("Location").orElse(null)
                response.body().close()
                if (location.isNullOrBlank() || hops >= MAX_REDIRECT_HOPS) throw IOException("Blocked animated artwork redirect")
                val next = runCatching { current.resolve(location) }.getOrNull()
                    ?: throw IOException("Blocked animated artwork redirect")
                if (!isAllowedAnimatedArtworkUri(next, allowLoopbackForTests)) throw IOException("Blocked animated artwork redirect")
                if (next.host?.lowercase(Locale.ROOT) != current.host?.lowercase(Locale.ROOT)) {
                    headers = headers.filterKeys { it != "Authorization" && it != "X-Tidal-Token" }
                }
                current = next
                hops++
                continue
            }
            val bytes = response.body().use { input ->
                val out = java.io.ByteArrayOutputStream()
                if (!copyBounded(input, out, maxBytes.toLong())) null else out.toByteArray()
            } ?: throw IOException("Animated artwork response is too large")
            return AnimatedHttpResponse(code, bytes)
        }
    }

    private fun request(uri: URI, headers: Map<String, String>): HttpRequest {
        val builder = HttpRequest.newBuilder(uri).GET().timeout(Duration.ofSeconds(20))
            .header("User-Agent", "Riff-Desktop")
        headers.forEach { (name, value) -> builder.header(name, value) }
        return builder.build()
    }

    private fun copyBounded(input: InputStream, output: java.io.OutputStream, limit: Long): Boolean {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return true
            total += read
            if (total > limit) return false
            output.write(buffer, 0, read)
        }
    }

    private companion object {
        const val MAX_REDIRECT_HOPS = 3
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

internal const val MAX_ANIMATED_MEDIA_BYTES = 64L * 1024 * 1024
/**
 * Owner, 11 December 2026 (animated covers never showed): Apple's web player script, which carries the token, is 3.3 MB
 * now, past the reader's 2 MB default, so no token was found and every lookup came back empty.
 */
internal const val APPLE_SCRIPT_MAX_BYTES = 12_000_000

private fun defaultHttpClient(): HttpClient = HttpClient.newBuilder()
    .followRedirects(HttpClient.Redirect.NEVER)
    .connectTimeout(Duration.ofSeconds(6))
    .build()

internal val animatedArtworkHttpClient: AnimatedArtworkHttp by lazy { AnimatedArtworkHttp() }

private val APPLE_SCRIPT_REGEX = Regex("""/assets/index(?:-legacy)?[~-][A-Za-z0-9_-]+\.js""")
private val APPLE_ALBUM_URL_ID_REGEX = Regex("""/album/[^/]+/(\d+)""")
private val JWT_REGEX = Regex("""ey[A-Za-z0-9_-]+\.ey[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
private val COUNTRY_CODE_LOWER = Regex("""^[a-z]{2}$""")
private val COUNTRY_CODE_UPPER = Regex("""^[A-Z]{2}$""")

private const val MAX_APPLE_SCRIPTS = 3
private const val MAX_APPLE_ALBUM_LOOKUPS = 2
private const val MAX_REJECTED_TOKENS = 8
private const val JWT_MARGIN_MS = 60_000L
private const val SCRAPE_BACKOFF_MS = 30 * 60_000L
private const val RATE_LIMIT_BACKOFF_MS = 15 * 60_000L
private const val TIDAL_PUBLIC_TOKEN = "vNVdglQOjFJJGG2U"

private val animatedArtworkJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** Cookie-free Apple Music search using a scraped, validated public web-play JWT. */
internal class AppleMusicArtworkProvider(
    private val http: AnimatedArtworkHttp = animatedArtworkHttpClient,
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

        for (candidate in ranked) {
            val inlineVideo = candidate.attrs.obj("editorialVideo")
                ?: candidate.albumId()?.let { includedAlbums[it]?.obj("attributes")?.obj("editorialVideo") }
            val coverFromInline = inlineVideo?.let { extractCover(videoId, it) }
            if (coverFromInline != null) return@suspendCatching coverFromInline
        }

        val targetAlbums = buildList {
            album?.takeIf { it.isNotBlank() }?.let(::add)
            ranked.take(3).mapNotNull { it.attrs.str("albumName")?.takeIf { n -> n.isNotBlank() } }.forEach(::add)
        }.distinct()
        findCoverInAlbums(videoId, searchAlbums, artist, targetAlbums)?.let { return@suspendCatching it }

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
            val response = http.getTextWithCode(url, mapOf(
                "Authorization" to "Bearer $jwt",
                "Origin" to "https://music.apple.com",
                "Referer" to "https://music.apple.com/",
            )) ?: return null
            when (response.first) {
                in 200..299 -> return response.second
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
        if (existing != null && nowWall < jwtExpiresAtMs - JWT_MARGIN_MS) return@withLock existing
        if (monotonicClock() < scrapeBackoffUntilMs) return@withLock null

        val scraped = scrapeToken(nowWall)
        if (scraped != null) {
            cachedJwt = scraped.first
            jwtExpiresAtMs = scraped.second
            return@withLock scraped.first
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
        val html = http.getText("$base/us/search")?.takeIf { APPLE_SCRIPT_REGEX.containsMatchIn(it) }
            ?: http.getText("$base/us/browse")
            ?: return null
        val scripts = APPLE_SCRIPT_REGEX.findAll(html)
            .map { it.value }
            .distinct()
            .take(MAX_APPLE_SCRIPTS)
            .toList()
        for (scriptPath in scripts) {
            val js = http.getText("$base$scriptPath", maxBytes = APPLE_SCRIPT_MAX_BYTES) ?: continue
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
            mimeType = ANIMATED_MIME_HLS,
        )
    }

    private fun editorialVideoUrl(editorialVideo: JsonObject, key: String): String? {
        val url = editorialVideo.obj(key)?.str("video")?.trim() ?: return null
        return url.takeIf { it.isNotEmpty() && isAllowedAnimatedArtworkUrl(it, allowLoopbackForTests) }
    }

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

/** Cookie-free TIDAL search; only a validated `videoCover` UUID becomes a URL on `resources.tidal.com`. */
internal class TidalArtworkProvider(
    private val http: AnimatedArtworkHttp = animatedArtworkHttpClient,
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

        val response = http.getTextWithCode(searchUrl, mapOf("X-Tidal-Token" to TIDAL_PUBLIC_TOKEN))
            ?: return@suspendCatching null
        if (response.first in setOf(401, 403, 429)) {
            rateLimitUntilMs = monotonicClock() + RATE_LIMIT_BACKOFF_MS
            return@suspendCatching null
        }
        if (response.first !in 200..299) return@suspendCatching null

        val items = parseJsonObject(response.second)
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
                mimeType = ANIMATED_MIME_MP4,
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

private suspend fun <T> suspendCatching(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancel: kotlinx.coroutines.CancellationException) {
    throw cancel
} catch (error: Throwable) {
    Result.failure(error)
}

private fun decodeBase64Url(segment: String): String? = runCatching {
    String(Base64.getUrlDecoder().decode(segment), StandardCharsets.UTF_8)
}.getOrNull()

private fun parseJsonObject(raw: String): JsonObject? = runCatching {
    animatedArtworkJson.parseToJsonElement(raw).jsonObject
}.getOrNull()

private fun JsonObject.obj(key: String): JsonObject? = runCatching { this[key]?.jsonObject }.getOrNull()
private fun JsonObject.arr(key: String): JsonArray? = runCatching { this[key]?.jsonArray }.getOrNull()
private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
