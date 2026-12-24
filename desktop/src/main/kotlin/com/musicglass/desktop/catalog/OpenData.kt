package com.musicglass.desktop

import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private const val OPEN_DATA_LIMIT = 4 * 1024 * 1024
private val STATION_SERVER = Regex("[a-z0-9-]{1,40}\\.api\\.radio-browser\\.info")
internal fun isArchiveHost(host: String?) = host == "coverartarchive.org" || host == "archive.org" || host?.endsWith(".archive.org") == true
/** The open lists Riff reads with no account: SponsorBlock, radio-browser.info and the Cover Art Archive. */
internal fun openDataDestination(uri: URI): Boolean = uri.scheme == "https" && uri.userInfo == null && uri.port == -1 && uri.toString().length <= 4096 && uri.host.let { host ->
    host == "sponsor.ajay.app" && uri.rawPath.startsWith("/api/skipSegments/") || host != null && STATION_SERVER.matches(host) && uri.rawPath.startsWith("/json/") || isArchiveHost(host)
}
internal fun riffAgent() = "RiffDesktop/${DesktopBuildIdentity.version() ?: "0"} (https://github.com/leovaldez2k22/riff)"

/** One GET at a time to those three services: no cookies, no account, a small answer. Null means "nothing there" (404). */
internal class OpenData(private val exchange: (suspend (URI) -> MetadataReply)? = null) : AutoCloseable {
    private val client = lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build() }
    suspend fun read(address: String): String? {
        var uri = URI(address)
        repeat(5) {
            require(openDataDestination(uri)) { "Unapproved destination" }
            val reply = exchange?.invoke(uri) ?: runInterruptible(Dispatchers.IO) {
                val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("Accept", "application/json").header("User-Agent", riffAgent()).GET().build()
                val future = client.value.sendAsync(request, HttpResponse.BodyHandler<ByteArray> { BoundedMediaBody(OPEN_DATA_LIMIT.toLong()) })
                // A redirect's target takes the place of its body.
                try { future.get(25, TimeUnit.SECONDS).let { r -> MetadataReply(r.statusCode(), if (r.statusCode() in 300..399) r.headers().firstValue("Location").orElse("").toByteArray() else r.body()) } }
                finally { if (!future.isDone) future.cancel(true) }
            }
            if (reply.status == 404) return null
            if (reply.status in 300..399) {
                val next = uri.resolve(reply.body.toString(Charsets.UTF_8))
                uri = if (next.scheme == "http" && isArchiveHost(next.host)) URI("https" + next.toString().removePrefix("http")) else next
                return@repeat
            }
            check(reply.status == 200) { "HTTP ${reply.status}" }
            return reply.body.toString(Charsets.UTF_8)
        }
        error("Too many redirects")
    }
    override fun close() { if (client.isInitialized()) client.value.shutdownNow() }
}

/** The station list runs on several servers; its own rules ask a program to look them up and not to lean on one. */
internal object StationServers {
    @Volatile private var known: List<String> = emptyList()
    fun all(): List<String> = known.ifEmpty {
        val found = runCatching { InetAddress.getAllByName("all.api.radio-browser.info").map { it.canonicalHostName.lowercase() }.filter(STATION_SERVER::matches).distinct().shuffled() }.getOrDefault(emptyList())
        if (found.isNotEmpty()) known = found
        found.ifEmpty { listOf("de1.api.radio-browser.info") }
    }
}
