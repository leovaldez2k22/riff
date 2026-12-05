package com.musicglass.personal

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.HttpUtil
import io.ktor.client.engine.okhttp.OkHttpConfig
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Streams over OkHttp (Q18-057). A seek outside the buffer abandons the open response; Android's own
 * HttpURLConnection then drops the connection, so every seek paid for a new TCP and TLS handshake. OkHttp
 * speaks HTTP/2 to the stream hosts and resets only the abandoned stream, so the next range request reuses
 * the connection. One [client] is shared by every source so its pool lasts across songs.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class OkHttpStreamDataSource(private val client: OkHttpClient, private val defaults: Map<String, String>) :
    BaseDataSource(true), HttpDataSource {
    private val properties = HttpDataSource.RequestProperties()
    private var spec: DataSpec? = null
    private var response: Response? = null
    private var stream: InputStream? = null
    private var opened = false
    private var bytesToRead = 0L
    private var bytesRead = 0L
    private var firstByte = false

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec; bytesRead = 0; bytesToRead = 0; firstByte = false
        transferInitializing(dataSpec)
        val request = Request.Builder().url(dataSpec.uri.toString()).apply {
            // HttpURLConnection's agent unless the stream asked for its own, as before.
            System.getProperty("http.agent")?.let { header("User-Agent", it) }
            (defaults + properties.snapshot + dataSpec.httpRequestHeaders).forEach { (name, value) -> header(name, value) }
            HttpUtil.buildRangeRequestHeader(dataSpec.position, dataSpec.length)?.let { header("Range", it) }
            if (!dataSpec.isFlagSet(DataSpec.FLAG_ALLOW_GZIP)) header("Accept-Encoding", "identity")
            val body = dataSpec.httpBody?.toRequestBody() ?: if (dataSpec.httpMethod == DataSpec.HTTP_METHOD_POST) ByteArray(0).toRequestBody() else null
            method(dataSpec.httpMethodString, body)
        }.build()
        val answer = try { client.newCall(request).execute() }
            catch (error: IOException) { throw HttpDataSourceException.createForIOException(error, dataSpec, HttpDataSourceException.TYPE_OPEN) }
        response = answer
        stream = answer.body.byteStream()
        val code = answer.code
        if (code !in 200..299) {
            if (code == 416 && dataSpec.position == HttpUtil.getDocumentSize(answer.header("Content-Range"))) {
                // Asked for the bytes after the last one: nothing is left.
                opened = true; transferStarted(dataSpec)
                return if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else 0
            }
            // Only the start of an error body: a host can answer an error with a body of any size.
            val body = try { stream?.let { readAtMost(it, MAX_ERROR_BODY_BYTES) } ?: ByteArray(0) } catch (_: IOException) { ByteArray(0) }
            val headers = answer.headers.toMultimap()
            closeResponse()
            val cause = if (code == 416) DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) else null
            throw InvalidResponseCodeException(code, answer.message, cause, headers, dataSpec, body)
        }
        // A server that ignored the range sent the whole file: skip to the position asked for.
        val skip = if (code == 200 && dataSpec.position != 0L) dataSpec.position else 0L
        bytesToRead = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length
            else answer.body.contentLength().let { if (it != -1L) it - skip else C.LENGTH_UNSET.toLong() }
        opened = true
        transferStarted(dataSpec)
        try { skipFully(skip, dataSpec) } catch (error: HttpDataSourceException) { closeResponse(); throw error }
        return bytesToRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        var wanted = length
        if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val left = bytesToRead - bytesRead
            if (left == 0L) return C.RESULT_END_OF_INPUT
            wanted = minOf(wanted.toLong(), left).toInt()
        }
        val count = try { checkNotNull(stream).read(buffer, offset, wanted) }
            catch (error: IOException) { throw HttpDataSourceException.createForIOException(error, checkNotNull(spec), HttpDataSourceException.TYPE_READ) }
        if (count == -1) return C.RESULT_END_OF_INPUT
        if (!firstByte && count > 0) { firstByte = true; StartupDiagnostics.point(StartupDiagnostics.Stage.FirstByte, StartupDiagnostics.Kind.Media) }
        bytesRead += count
        bytesTransferred(count)
        return count
    }

    private fun skipFully(count: Long, dataSpec: DataSpec) {
        if (count == 0L) return
        val scratch = ByteArray(4096)
        var left = count
        while (left > 0) {
            val read = try { checkNotNull(stream).read(scratch, 0, minOf(left, scratch.size.toLong()).toInt()) }
                catch (error: IOException) { throw HttpDataSourceException.createForIOException(error, dataSpec, HttpDataSourceException.TYPE_OPEN) }
            if (Thread.currentThread().isInterrupted) throw HttpDataSourceException(java.io.InterruptedIOException(), dataSpec,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED, HttpDataSourceException.TYPE_OPEN)
            if (read == -1) throw HttpDataSourceException(dataSpec, PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, HttpDataSourceException.TYPE_OPEN)
            left -= read
            bytesTransferred(read)
        }
    }

    override fun getUri(): Uri? = response?.request?.url?.toString()?.let(Uri::parse) ?: spec?.uri
    override fun getResponseCode(): Int = response?.code ?: -1
    override fun getResponseHeaders(): Map<String, List<String>> = response?.headers?.toMultimap().orEmpty()
    override fun setRequestProperty(name: String, value: String) = properties.set(name, value)
    override fun clearRequestProperty(name: String) = properties.remove(name)
    override fun clearAllRequestProperties() = properties.clear()

    override fun close() {
        if (opened) { opened = false; transferEnded() }
        closeResponse()
        spec = null
    }

    private fun closeResponse() { response?.close(); response = null; stream = null }

    companion object {
        /** The same limits as Media3's default HTTP source. */
        private val shared by lazy { PlaybackHttp.base.newBuilder().eventListenerFactory(StartupDiagnostics.httpEvents(StartupDiagnostics.Kind.Media)).connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build() }
        fun client(): OkHttpClient = shared
    }
}

/** Process-owned transport resources; clients keep separate headers, cookies and interceptors. */
internal object PlaybackHttp {
    val base: OkHttpClient by lazy {
        val pool = ConnectionPool()
        val quiet = QuietConnections(android.os.SystemClock::elapsedRealtime)
        OkHttpClient.Builder().connectionPool(pool).addInterceptor { chain ->
            if (quiet.afterLongQuiet()) pool.evictAll() // Idle connections only: a song being read keeps its own.
            chain.proceed(chain.request())
        }.build()
    }
}

/**
 * A Ktor client on the shared connections, with a dispatcher of its own. Closing a client shuts down its dispatcher, and
 * Ktor only makes a new one when nothing is preconfigured. Sharing [PlaybackHttp.base]'s would mean that the service's
 * onDestroy stops every provider request in a process that lives on ("executor rejected").
 */
internal fun OkHttpConfig.sharePlaybackConnections() {
    preconfigured = PlaybackHttp.base
    config { dispatcher(Dispatcher()) }
}

/** No new request for this long: an idle connection may have been dropped by the network without a word. */
internal const val QUIET_CONNECTIONS_MS = 2 * 60_000L

/** How much of an error answer's body is kept for diagnostics. */
internal const val MAX_ERROR_BODY_BYTES = 64 * 1024

/** Up to [limit] bytes from [input]; the rest is left unread. */
internal fun readAtMost(input: InputStream, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(minOf(limit, 8 * 1024)); val buffer = ByteArray(8 * 1024)
    var left = limit
    while (left > 0) {
        val count = input.read(buffer, 0, minOf(buffer.size, left))
        if (count < 0) break
        out.write(buffer, 0, count); left -= count
    }
    return out.toByteArray()
}

/**
 * OkHttp's five-minute keep-alive runs on System.nanoTime, which stops in deep sleep, and it does not probe a connection
 * before a GET. So after the phone has slept, a GET can go out on a dead socket and wait out the 8 s read limit. A new
 * handshake costs far less. [now] must count sleep, as elapsedRealtime does. Not yet measured on the phone.
 */
internal class QuietConnections(private val now: () -> Long, private val quietMs: Long = QUIET_CONNECTIONS_MS) {
    private val lastRequest = AtomicLong(-1)
    fun afterLongQuiet(): Boolean {
        val at = now()
        val before = lastRequest.getAndSet(at)
        return before >= 0 && at - before >= quietMs
    }
}

/**
 * Phase 3: zero-audio-byte DNS and TLS/HTTP connection warm-up for a resolved direct googlevideo CDN host.
 * Sends no signed URL, cookies, or audio bytes; never throws, never blocks resolution, and never logs host names.
 */
internal object MediaHostPrewarm {
    internal const val COOLDOWN_MS = 60_000L
    private const val MAX_HOSTS = 16
    private val lock = Any()
    private val warmed = LinkedHashMap<String, Long>()

    /** Returns the validated googlevideo host eligible for pre-warming, or null when gated off. */
    fun eligibleHost(stream: ProviderStream?, dataSaver: Boolean, online: Boolean): String? {
        if (!online || dataSaver || stream == null) return null
        val url = stream.url.toHttpUrlOrNull() ?: return null
        if (!isDirectAudio(stream, url.scheme, live = false)) return null
        val host = url.host.lowercase()
        if (host != "googlevideo.com" && !host.endsWith(".googlevideo.com")) return null
        return host
    }

    /** Returns all validated googlevideo CDN hosts (audio + separate direct video) eligible for pre-warming. */
    fun eligibleHosts(stream: ProviderStream?, dataSaver: Boolean, online: Boolean): List<String> {
        if (!online || dataSaver || stream == null) return emptyList()
        val out = ArrayList<String>(2)
        fun addIfDirect(rawUrl: String?, mimeType: String?, sabr: Boolean) {
            if (sabr || rawUrl == null) return
            if (mimeType?.contains("mpegurl", ignoreCase = true) == true) return
            val url = rawUrl.toHttpUrlOrNull() ?: return
            if (url.scheme != "https") return
            val host = url.host.lowercase()
            if (host == "googlevideo.com" || host.endsWith(".googlevideo.com")) {
                if (host !in out) out += host
            }
        }
        addIfDirect(stream.url, stream.mimeType, stream.sabrBootstrap != null)
        addIfDirect(stream.videoUrl, stream.videoMimeType, stream.sabrVideoBootstrap != null)
        return out
    }

    /** Atomically claims a cooldown window for [host] so repeated resolutions do not re-probe the same CDN node. */
    fun claimHost(host: String, nowMs: Long): Boolean = synchronized(lock) {
        val last = warmed[host]
        if (last != null && nowMs - last < COOLDOWN_MS) return false
        warmed.remove(host)
        warmed[host] = nowMs
        while (warmed.size > MAX_HOSTS) warmed.remove(warmed.keys.first())
        true
    }

    fun clearForTests() = synchronized(lock) { warmed.clear() }

    /** Resolves DNS and warms the transport connection to [host] on an I/O thread; all errors are swallowed. */
    fun warmHost(
        host: String,
        dns: (String) -> Unit = { java.net.InetAddress.getAllByName(it) },
        preconnect: (String) -> Unit = { okHttpPreconnect(it) },
    ) {
        runCatching { dns(host) }
        runCatching { preconnect(host) }
    }

    /** Warms the shared OkHttp HTTP/2 pool via a zero-body `/generate_204` request (no signed path or cookies). */
    fun okHttpPreconnect(host: String, client: OkHttpClient = OkHttpStreamDataSource.client()) {
        val request = Request.Builder()
            .url("https://$host/generate_204")
            .header("Accept-Encoding", "identity")
            .build()
        client.newCall(request).execute().use { /* zero-byte 204 returns socket to shared pool */ }
    }
}
