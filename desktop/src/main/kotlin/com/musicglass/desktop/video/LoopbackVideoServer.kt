package com.musicglass.desktop

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Owner, 9 December 2026 ("add the ability to stream videos in Riff"): a picture that arrives as SABR is one ordered
 * byte flow, as the phone's `SabrAudioDataSource(video = true)` reads it. It is written here as it comes; a reader
 * asking for bytes not yet written waits for them, as the phone's acquisition does, instead of meeting an early end.
 */
internal class GrowingVideoFile(
    val file: File,
    @Volatile var expectedBytes: Long?,
    /** What the bytes are, for Media Foundation's choice of reader: an MP4 picture told it is WebM is not opened. */
    val mime: String = "video/webm",
) : AutoCloseable {
    private val lock = Object()
    private val out = RandomAccessFile(file, "rw")
    @Volatile var written = 0L
        private set
    @Volatile var finished = false
        private set
    @Volatile var failure: Throwable? = null
        private set
    @Volatile var closed = false
        private set

    fun append(bytes: ByteArray) {
        if (closed) return
        synchronized(out) { out.seek(written); out.write(bytes) }
        synchronized(lock) { written += bytes.size; lock.notifyAll() }
    }

    fun finish(error: Throwable? = null) = synchronized(lock) { failure = error; finished = true; lock.notifyAll() }

    /** The length a reader is told: the declared size, or what was written once the flow ended. */
    val length: Long? get() = if (finished && failure == null) written else expectedBytes ?: if (finished) written else null

    /**
     * Waits until [position] is written, the flow ended or [timeoutMs] passed. Returns how many bytes can be read
     * there now, or -1 when none will come.
     */
    fun awaitReadable(position: Long, timeoutMs: Long): Long = synchronized(lock) {
        val until = System.currentTimeMillis() + timeoutMs
        while (!closed && position >= written && !finished) {
            val left = until - System.currentTimeMillis()
            if (left <= 0L) return -1L
            lock.wait(left)
        }
        if (closed || position >= written) -1L else written - position
    }

    fun read(position: Long, into: ByteArray, count: Int): Int = synchronized(out) { out.seek(position); out.read(into, 0, count) }

    override fun close() {
        synchronized(lock) { closed = true; lock.notifyAll() }
        runCatching { synchronized(out) { out.close() } }
        file.delete()
    }
}

/**
 * Serves [GrowingVideoFile]s to Media Foundation on 127.0.0.1 only, each under a random path that is withdrawn when
 * its picture closes. Ranges are honoured, so the decoder can seek; a range not yet downloaded waits for it.
 */
internal object LoopbackVideoServer {
    private val files = ConcurrentHashMap<String, GrowingVideoFile>()
    private val server: HttpServer by lazy {
        // The JDK server's dispatcher thread takes its daemon flag from the thread that starts it; started from a
        // daemon thread, it never keeps the app (or a probe) alive after quit.
        var made: HttpServer? = null
        val starter = Thread {
            made = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
                executor = Executors.newCachedThreadPool { task -> Thread(task, "RiffVideoServe").apply { isDaemon = true } }
                createContext("/v/") { exchange -> runCatching { serve(exchange) }; exchange.close() }
                start()
            }
        }.apply { isDaemon = true; start() }
        starter.join()
        checkNotNull(made) { "Picture server did not start" }
    }

    fun publish(file: GrowingVideoFile): String {
        val token = UUID.randomUUID().toString().replace("-", "")
        files[token] = file
        return "http://127.0.0.1:${server.address.port}/v/$token"
    }

    fun withdraw(url: String) { files.remove(url.substringAfterLast('/')) }

    private fun serve(exchange: HttpExchange) {
        val method = exchange.requestMethod
        val file = files[exchange.requestURI.path.removePrefix("/v/")]
        if (file == null || (method != "GET" && method != "HEAD")) { exchange.sendResponseHeaders(404, -1); return }
        // Media Foundation asks for the length first; it is the declared size, which may need a moment to be known.
        if (file.length == null) file.awaitReadable(0L, FIRST_BYTES_WAIT_MS)
        val total = file.length ?: run { exchange.sendResponseHeaders(503, -1); return }
        val range = parseByteRange(exchange.requestHeaders.getFirst("Range"), total)
        val headers = exchange.responseHeaders
        headers.add("Content-Type", file.mime)
        headers.add("Accept-Ranges", "bytes")
        if (range == null && exchange.requestHeaders.getFirst("Range") != null) {
            headers.add("Content-Range", "bytes */$total"); exchange.sendResponseHeaders(416, -1); return
        }
        val (start, end) = range ?: (0L to total - 1)
        val count = end - start + 1
        if (range != null) headers.add("Content-Range", "bytes $start-$end/$total")
        if (method == "HEAD") { exchange.sendResponseHeaders(if (range != null) 206 else 200, -1); return }
        exchange.sendResponseHeaders(if (range != null) 206 else 200, count)
        val buffer = ByteArray(CHUNK)
        var at = start
        exchange.responseBody.use { body ->
            while (at <= end) {
                val ready = file.awaitReadable(at, STALL_MS)
                if (ready <= 0L) throw IOException("Picture stalled")
                val n = file.read(at, buffer, minOf(ready, end - at + 1, CHUNK.toLong()).toInt())
                if (n <= 0) throw IOException("Picture stalled")
                body.write(buffer, 0, n)
                at += n
            }
        }
    }

    private const val CHUNK = 64 * 1024
    private const val STALL_MS = 60_000L
    private const val FIRST_BYTES_WAIT_MS = 15_000L
}

/** `bytes=a-b`, `bytes=a-` or `bytes=-n` within [total]; null for none or an unsatisfiable range. */
internal fun parseByteRange(header: String?, total: Long): Pair<Long, Long>? {
    val spec = header?.trim()?.removePrefix("bytes=")?.substringBefore(',')?.trim() ?: return null
    if (total <= 0L || !spec.contains('-')) return null
    val (a, b) = spec.split('-', limit = 2).map(String::trim)
    return when {
        a.isEmpty() -> b.toLongOrNull()?.takeIf { it > 0 }?.let { maxOf(0L, total - it) to total - 1 }
        else -> {
            val start = a.toLongOrNull() ?: return null
            val end = if (b.isEmpty()) total - 1 else (b.toLongOrNull() ?: return null).coerceAtMost(total - 1)
            if (start < 0 || start >= total || end < start) null else start to end
        }
    }
}

/**
 * Owner, 10 December 2026 (no picture in Watch or the video player): a direct picture address is fetched by Riff, in
 * ranges and with the headers its lookup gave, as the sound is; Media Foundation asked for it bare and was refused.
 * Stops when [into] closes.
 */
internal fun fetchRangedVideo(url: String, headers: Map<String, String>, into: GrowingVideoFile) {
    var at = 0L
    var total: Long? = null
    val buffer = ByteArray(64 * 1024)
    while (!into.closed && (total == null || at < total)) {
        val request = java.net.http.HttpRequest.newBuilder(java.net.URI(url)).timeout(java.time.Duration.ofSeconds(30))
            .header("Range", "bytes=$at-${at + VIDEO_RANGE_BYTES - 1}")
            .apply { headers.forEach { (name, value) -> if (name.lowercase() !in RESTRICTED_HEADERS) header(name, value) } }
            .GET().build()
        val response = DesktopMediaHttp.client.send(request, java.net.http.HttpResponse.BodyHandlers.ofInputStream())
        val status = response.statusCode()
        if (status != 200 && status != 206) { response.body().close(); throw IOException("Picture refused: HTTP $status") }
        if (total == null) {
            total = if (status == 206) response.headers().firstValue("Content-Range").orElse(null)?.substringAfter('/')?.toLongOrNull()
                else response.headers().firstValueAsLong("Content-Length").let { if (it.isPresent) it.asLong else null }
            into.expectedBytes = total
        }
        val before = at
        response.body().use { body ->
            while (!into.closed) {
                val n = body.read(buffer)
                if (n < 0) break
                if (n > 0) { into.append(buffer.copyOf(n)); at += n }
            }
        }
        if (status == 200 || at == before) break
    }
}

private const val VIDEO_RANGE_BYTES = 8L * 1024 * 1024
private val RESTRICTED_HEADERS = setOf("host", "connection", "content-length", "expect", "upgrade", "range")
