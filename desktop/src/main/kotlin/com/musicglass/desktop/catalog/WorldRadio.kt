package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.json.*

/*
 * Feature 57: real radio stations of the world, from the free list at radio-browser.info (public domain). Only stations
 * the list could reach at its last check, and whose sound Riff can read, are shown. The station itself is played by the
 * same decoder as a live YouTube station, through a ticket of its own; Riff asks the list for the address at each start,
 * which is also how the list counts a listener.
 */
private val STATION_UUID = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
private const val STATION_KEY = "station:"
private const val STATION_TICKET = "riff-station:"
internal fun stationKeyId(value: String): String? = value.takeIf { it.startsWith(STATION_KEY) }?.removePrefix(STATION_KEY)?.takeIf(STATION_UUID::matches)
internal fun stationTicket(id: String): String { require(STATION_UUID.matches(id)) { "Not a station id" }; return STATION_TICKET + id }
internal fun stationTicketId(value: String): String? = value.takeIf { it.startsWith(STATION_TICKET) }?.removePrefix(STATION_TICKET)?.takeIf(STATION_UUID::matches)

@Immutable
internal data class WorldStation(val id: String, val name: String, val country: String, val tags: List<String> = emptyList(), val codec: String = "", val bitrate: Int = 0) {
    val line: String get() = listOf(country, tags.take(3).joinToString(", "), if (bitrate > 0) "$bitrate kbps" else "").filter(String::isNotBlank).joinToString(" \u00b7 ")
    fun song(): SongItem = EmptyDesktopTrack.copy(id = STATION_KEY + id, title = name, artist = country.ifBlank { "Radio" }, scope = com.musicglass.data.Scopes.GUEST, sourcePath = null, isLive = true)
}
@Immutable
internal data class StationQuery(val country: String = "", val genre: String = "", val name: String = "")
internal val STATION_GENRES = listOf("Pop", "Rock", "Jazz", "Classical", "Electronic", "Hip hop", "Bollywood", "Folk", "Country", "Reggae", "Metal", "Ambient", "Oldies", "News", "Talk")
internal const val STATIONS_PER_PAGE = 60

private fun word(value: String) = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")
internal fun stationsPath(query: StationQuery, offset: Int): String = "/json/stations/search?hidebroken=true&order=clickcount&reverse=true&limit=$STATIONS_PER_PAGE&offset=$offset" +
    (if (query.country.isBlank()) "" else "&countrycode=" + word(query.country)) + (if (query.genre.isBlank()) "" else "&tag=" + word(query.genre.lowercase())) +
    (if (query.name.isBlank()) "" else "&name=" + word(query.name.trim().take(80)))
private fun JsonObject.word(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
/** Stations Riff can play: plain MP3, AAC or OGG streams that answered at the list's last check. */
internal fun worldStations(answer: String): List<WorldStation> = (Json.parseToJsonElement(answer) as? JsonArray).orEmpty().mapNotNull { node ->
    val s = node as? JsonObject ?: return@mapNotNull null
    val id = s.word("stationuuid").lowercase().takeIf(STATION_UUID::matches) ?: return@mapNotNull null
    if (s.word("hls") == "1" || s.word("lastcheckok") != "1" || s.word("codec").uppercase() !in setOf("MP3", "AAC", "AAC+", "OGG")) return@mapNotNull null
    val name = s.word("name").replace(Regex("\\s+"), " ").take(120).ifBlank { return@mapNotNull null }
    WorldStation(id, name, s.word("country").removePrefix("The "), s.word("tags").split(',').map(String::trim).filter { it.length in 2..24 }.distinct().take(6), s.word("codec"), s.word("bitrate").toIntOrNull()?.takeIf { it in 8..2000 } ?: 0)
}.distinctBy { it.id }
internal fun stationCountries(answer: String): List<ChartCountryOption> = (Json.parseToJsonElement(answer) as? JsonArray).orEmpty().mapNotNull { node ->
    val c = node as? JsonObject ?: return@mapNotNull null
    val code = c.word("iso_3166_1").uppercase().takeIf { it.matches(Regex("[A-Z]{2}")) } ?: return@mapNotNull null
    ChartCountryOption(code, c.word("name").removePrefix("The ").ifBlank { return@mapNotNull null })
}.distinctBy { it.code }

/** Asks one of the list's servers, and another when that one does not answer. */
internal class WorldRadio(private val read: suspend (String) -> String?, private val servers: () -> List<String> = StationServers::all) {
    private suspend fun ask(path: String): String {
        var failed: Exception? = null
        val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { servers() }
        for (server in list.take(3)) try { read("https://$server$path")?.let { return it } }
        catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (error: Exception) { failed = error }
        throw failed ?: IOException("The station list did not answer")
    }
    @Volatile private var countries: List<ChartCountryOption> = emptyList()
    suspend fun countries(): List<ChartCountryOption> = countries.ifEmpty { stationCountries(ask("/json/countries?hidebroken=true&order=stationcount&reverse=true")).also { countries = it } }
    suspend fun stations(query: StationQuery, offset: Int = 0): List<WorldStation> = worldStations(ask(stationsPath(query, offset)))
    /** The station's own address now; asking for it is what the list counts as one listener. */
    suspend fun address(id: String): String {
        require(STATION_UUID.matches(id))
        val answer = Json.parseToJsonElement(ask("/json/url/$id")) as? JsonObject
        return answer?.word("url")?.takeIf(String::isNotBlank) ?: throw IOException("This station is not answering")
    }
}

/** A stream address anyone may listen to: http or https, and never an address inside the home. */
internal fun checkedStationAddress(value: URI, look: (String) -> Array<InetAddress> = InetAddress::getAllByName): URI {
    require(value.scheme == "http" || value.scheme == "https") { "Unexpected station address" }
    require(value.userInfo == null && !value.host.isNullOrBlank()) { "Unexpected station address" }
    val at = look(value.host)
    require(at.isNotEmpty() && at.none { it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress || it.isSiteLocalAddress || it.isMulticastAddress || it.address.size == 16 && (it.address[0].toInt() and 0xFE) == 0xFC }) { "Unexpected station address" }
    return value
}
/** The first stream named in an M3U or PLS file. */
internal fun streamInPlaylist(text: String): String? = text.lines().map(String::trim)
    .firstNotNullOfOrNull { line -> (if (line.startsWith("File", true)) line.substringAfter('=', "").trim() else line).takeIf { it.startsWith("http://") || it.startsWith("https://") } }

/**
 * A radio station's stream for the decoder. The bytes only ever come; a few MB are kept for the decoder's look back. While
 * Riff is paused the reading stops, and a station that hung up is called again.
 */
internal class StationByteSource(first: URI, private val open: (URI) -> java.io.InputStream = ::openStation, private val stallMs: Long = 30_000) : CachedByteSource(0L) {
    private val guard = java.lang.Object()
    private val chunks = ArrayDeque<Pair<Long, ByteArray>>()
    private var base = 0L
    private var available = 0L
    private var readThrough = 0L
    private var closed = false
    private var failure: Throwable? = null
    @Volatile private var stream: java.io.InputStream? = null
    private val worker = Thread({ run(first) }, "RiffStation").apply { isDaemon = true; start() }

    private fun run(address: URI) {
        var failures = 0
        while (true) {
            try {
                open(address).use { input ->
                    stream = input
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        synchronized(guard) { while (!closed && available - readThrough > AHEAD) guard.wait(500); if (closed) return }
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n > 0) { add(buffer.copyOf(n)); failures = 0 }
                    }
                }
                failures++
            } catch (error: Throwable) {
                failures++
                synchronized(guard) { if (closed) return; if (failures > 4 || available == 0L && failures > 1) { failure = error; guard.notifyAll(); return } }
            }
            synchronized(guard) {
                if (failures > 4) { failure = IOException("The station hung up"); guard.notifyAll(); return }
                guard.wait(500L shl failures); if (closed) return
            }
        }
    }
    private fun add(bytes: ByteArray) = synchronized(guard) {
        chunks.addLast(available to bytes); available += bytes.size
        while (chunks.size > 1 && chunks.first().let { it.first + it.second.size } < readThrough - KEPT) { val gone = chunks.removeFirst(); base = gone.first + gone.second.size }
        guard.notifyAll()
    }
    override fun length(): Long = -1
    override fun readAt(position: Long, target: ByteArray, offset: Int, count: Int): Int = synchronized(guard) {
        require(position >= 0 && offset >= 0 && count >= 0 && offset + count <= target.size)
        if (count == 0) return@synchronized 0
        val until = System.nanoTime() + stallMs * 1_000_000L
        while (position >= available && !closed && failure == null) {
            if (System.nanoTime() >= until) throw IOException("The station is not answering")
            guard.wait(200)
        }
        check(!closed) { "Station closed" }
        if (position >= available) throw IOException("The station is not answering", failure)
        if (position < base) throw IOException("The station's sound fell out of its window")
        var written = 0
        for ((start, bytes) in chunks) {
            if (start + bytes.size <= position + written) continue
            val from = (position + written - start).toInt(); val n = minOf(bytes.size - from, count - written)
            System.arraycopy(bytes, from, target, offset + written, n); written += n
            if (written == count) break
        }
        readThrough = maxOf(readThrough, position + written)
        guard.notifyAll()
        written
    }
    override fun close() {
        synchronized(guard) { closed = true; chunks.clear(); guard.notifyAll() }
        runCatching { stream?.close() }; worker.interrupt()
    }
    private companion object { const val AHEAD = 1024L * 1024; const val KEPT = 1024L * 1024 }
}

private val stationHttp by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build() }
/** Opens a station: redirects and one playlist file are followed, each new address checked like the first. */
internal fun openStation(address: URI): java.io.InputStream {
    var uri = address; var lists = 0
    repeat(8) {
        checkedStationAddress(uri)
        val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).header("User-Agent", riffAgent()).header("Accept", "*/*").GET().build()
        val reply = stationHttp.send(request, HttpResponse.BodyHandlers.ofInputStream())
        val kind = reply.headers().firstValue("Content-Type").orElse("").lowercase()
        when {
            reply.statusCode() in 300..399 -> { reply.body().close(); uri = uri.resolve(reply.headers().firstValue("Location").orElseThrow { IOException("The station moved without saying where") }) }
            reply.statusCode() != 200 -> { reply.body().close(); throw IOException("The station answered ${reply.statusCode()}") }
            "mpegurl" in kind || "scpls" in kind || "pls+xml" in kind -> {
                val text = reply.body().use { it.readNBytes(64 * 1024) }.toString(Charsets.UTF_8)
                if (++lists > 2 || text.contains("#EXTINF") && text.contains("#EXT-X-")) throw IOException("This kind of station cannot be played")
                uri = uri.resolve(streamInPlaylist(text) ?: throw IOException("This station names no stream"))
            }
            kind.startsWith("text/") -> { reply.body().close(); throw IOException("The station sent a page, not sound") }
            else -> return reply.body()
        }
    }
    throw IOException("The station sends Riff from place to place")
}
