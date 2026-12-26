package com.musicglass.desktop

import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** One HTTP response from [UpdateHttpClient]: status, lower-case headers and a body that never reads past its length. */
internal class UpdateHttpResponse(val uri: URI, val status: Int, val headers: Map<String, String>, val body: InputStream,
    private val socket: Socket) : AutoCloseable {
    val contentLength: Long? get() = headers["content-length"]?.toLongOrNull()
    override fun close() { runCatching { socket.close() }; runCatching { body.close() } } // the socket first: it ends a blocked read
}

/**
 * PLAN.md Task 11.4 (report F2): a deliberately small HTTP/1.1 GET client for update traffic only.
 *
 * The host is resolved once through [UpdateRoutePolicy], and the socket connects to exactly one of those checked
 * addresses, so DNS cannot rebind the route between the check and the connection; the connected peer is checked again.
 * TLS uses the platform's trust store with hostname verification and SNI, and a TLS failure is never retried over HTTP.
 * Redirects (at most three) are followed by hand, each one re-checked. Only identity encoding is accepted, and no
 * cookie or credential header is ever sent.
 */
internal class UpdateHttpClient(
    private val policy: UpdateRoutePolicy,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
    private val userAgent: String = "RiffDesktop/${DesktopBuildIdentity.version() ?: "unknown"}",
    private val tls: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
) {
    companion object {
        const val MAX_REDIRECTS = 3
        private const val MAX_HEADER_BYTES = 32 * 1024
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }

    /** GET [start], following redirects; [headers] (Range, If-Range) go to every hop, as none of them is a credential. */
    fun get(start: URI, headers: Map<String, String> = emptyMap()): UpdateHttpResponse {
        require(headers.keys.none { it.equals("authorization", true) || it.equals("cookie", true) }) { "credential header" }
        var uri = policy.checkUri(start)
        repeat(MAX_REDIRECTS + 1) { hop ->
            val response = once(uri, headers)
            if (response.status !in REDIRECTS) return response
            val location = response.headers["location"]
            response.close()
            if (hop == MAX_REDIRECTS) throw UpdateTransportException(UpdateTransportError.TOO_MANY_REDIRECTS)
            if (location.isNullOrBlank()) throw UpdateTransportException(UpdateTransportError.PROTOCOL, "redirect without Location")
            val next = try { uri.resolve(URI(location.trim())) } catch (error: Exception) {
                throw UpdateTransportException(UpdateTransportError.BAD_URL, "bad redirect", error)
            }
            // A redirect may never step down from HTTPS, even in the development configuration.
            if (uri.scheme.equals("https", true) && !next.scheme.equals("https", true))
                throw UpdateTransportException(UpdateTransportError.BAD_URL, "redirect leaves HTTPS")
            uri = policy.checkUri(next)
        }
        throw UpdateTransportException(UpdateTransportError.TOO_MANY_REDIRECTS)
    }

    private fun once(uri: URI, headers: Map<String, String>): UpdateHttpResponse {
        val host = uri.host
        val port = if (uri.port == -1) (if (uri.scheme.equals("https", true)) 443 else 80) else uri.port
        val addresses = policy.resolve(host)
        var last: IOException? = null
        for (address in addresses) {
            val socket = try { connect(address, host, port, uri.scheme.equals("https", true)) } catch (error: UpdateTransportException) {
                if (error.code == UpdateTransportError.TLS) throw error
                last = error; continue
            }
            try {
                return exchange(socket, uri, host, port, headers)
            } catch (error: Throwable) { runCatching { socket.close() }; throw error }
        }
        throw last ?: UpdateTransportException(UpdateTransportError.NETWORK, "no route to $host")
    }

    private fun connect(address: InetAddress, host: String, port: Int, secure: Boolean): Socket {
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(address, port), connectTimeoutMs)
            plain.soTimeout = readTimeoutMs
            val peer = plain.inetAddress
            if (peer != address) throw UpdateTransportException(UpdateTransportError.ROUTE_CHANGED, "${peer?.hostAddress}")
            policy.checkAddress(peer)
            if (!secure) return plain
            val ssl = tls.createSocket(plain, host, port, true) as SSLSocket
            ssl.sslParameters = ssl.sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
                serverNames = listOf(SNIHostName(host))
            }
            try { ssl.startHandshake() } catch (error: SSLException) {
                runCatching { ssl.close() }
                throw UpdateTransportException(UpdateTransportError.TLS, error.message ?: "TLS failed", error)
            }
            return ssl
        } catch (error: UpdateTransportException) { runCatching { plain.close() }; throw error }
          catch (error: IOException) {
            runCatching { plain.close() }
            throw UpdateTransportException(UpdateTransportError.NETWORK, error.message ?: "connect failed", error)
        }
    }

    private fun exchange(socket: Socket, uri: URI, host: String, port: Int, extra: Map<String, String>): UpdateHttpResponse {
        val path = (uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")
        val hostHeader = if ((port == 443 && uri.scheme.equals("https", true)) || (port == 80 && uri.scheme.equals("http", true))) host else "$host:$port"
        val request = buildString {
            append("GET ").append(path).append(" HTTP/1.1\r\n")
            append("Host: ").append(hostHeader).append("\r\n")
            append("User-Agent: ").append(userAgent).append("\r\n")
            append("Accept-Encoding: identity\r\nConnection: close\r\n")
            for ((key, value) in extra) {
                require(key.none { it == '\r' || it == '\n' || it == ':' } && value.none { it == '\r' || it == '\n' }) { "header" }
                append(key).append(": ").append(value).append("\r\n")
            }
            append("\r\n")
        }
        try {
            socket.getOutputStream().apply { write(request.toByteArray(Charsets.US_ASCII)); flush() }
            val input = BufferedInputStream(socket.getInputStream())
            val statusLine = readLine(input) ?: throw UpdateTransportException(UpdateTransportError.PROTOCOL, "no response")
            val parts = statusLine.split(' ', limit = 3)
            if (parts.size < 2 || !parts[0].startsWith("HTTP/1.")) throw UpdateTransportException(UpdateTransportError.PROTOCOL, "status line")
            val status = parts[1].toIntOrNull() ?: throw UpdateTransportException(UpdateTransportError.PROTOCOL, "status code")
            val headers = LinkedHashMap<String, String>()
            var total = statusLine.length
            while (true) {
                val line = readLine(input) ?: throw UpdateTransportException(UpdateTransportError.PROTOCOL, "headers cut short")
                if (line.isEmpty()) break
                total += line.length
                if (total > MAX_HEADER_BYTES) throw UpdateTransportException(UpdateTransportError.PROTOCOL, "headers too large")
                val colon = line.indexOf(':')
                if (colon <= 0) throw UpdateTransportException(UpdateTransportError.PROTOCOL, "header line")
                val name = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                if (name == "content-length" && headers[name] != null && headers[name] != value)
                    throw UpdateTransportException(UpdateTransportError.PROTOCOL, "conflicting lengths")
                headers[name] = value
            }
            headers["content-encoding"]?.let { if (!it.equals("identity", true)) throw UpdateTransportException(UpdateTransportError.BAD_ENCODING, it) }
            val chunked = headers["transfer-encoding"]?.let { encoding ->
                if (!encoding.equals("chunked", true)) throw UpdateTransportException(UpdateTransportError.BAD_ENCODING, encoding)
                true
            } ?: false
            val length = headers["content-length"]?.let { it.toLongOrNull()?.takeIf { n -> n >= 0 } ?: throw UpdateTransportException(UpdateTransportError.PROTOCOL, "length") }
            val body: InputStream = when {
                chunked -> ChunkedBody(input)
                length != null -> LengthBody(input, length)
                else -> input
            }
            return UpdateHttpResponse(uri, status, headers, NetworkErrors(body), socket)
        } catch (error: UpdateTransportException) { throw error }
          catch (error: SocketTimeoutException) { throw UpdateTransportException(UpdateTransportError.NETWORK, "timed out", error) }
          catch (error: IOException) { throw UpdateTransportException(UpdateTransportError.NETWORK, error.message ?: "I/O", error) }
    }

    private fun readLine(input: InputStream): String? {
        val out = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.isEmpty()) null else out.toString()
            if (b == '\n'.code) return out.toString().removeSuffix("\r")
            if (out.length >= MAX_HEADER_BYTES) throw UpdateTransportException(UpdateTransportError.PROTOCOL, "line too long")
            out.append(b.toChar())
        }
    }

    /** A Content-Length body: ends exactly at its length, and a short body is an error, not a quiet end. */
    private class LengthBody(input: InputStream, private var left: Long) : FilterInputStream(input) {
        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left == 0L) return -1
            val n = `in`.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw UpdateTransportException(UpdateTransportError.NETWORK, "body cut short")
            left -= n; return n
        }
    }

    private class ChunkedBody(input: InputStream) : FilterInputStream(input) {
        private var left = 0L; private var done = false
        private fun line(): String {
            val out = StringBuilder()
            while (true) {
                val c = `in`.read(); if (c < 0) throw UpdateTransportException(UpdateTransportError.NETWORK, "chunk cut short")
                if (c == '\n'.code) return out.toString().removeSuffix("\r")
                if (out.length > 256) throw UpdateTransportException(UpdateTransportError.PROTOCOL, "chunk header")
                out.append(c.toChar())
            }
        }
        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (done) return -1
            if (left == 0L) {
                left = line().substringBefore(';').trim().toLongOrNull(16)?.takeIf { it >= 0 }
                    ?: throw UpdateTransportException(UpdateTransportError.PROTOCOL, "chunk size")
                if (left == 0L) { while (line().isNotEmpty()) Unit; done = true; return -1 }
            }
            val n = `in`.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw UpdateTransportException(UpdateTransportError.NETWORK, "chunk cut short")
            left -= n
            if (left == 0L) line()
            return n
        }
    }

    /** Socket errors while reading the body arrive as [UpdateTransportException]s too. */
    private class NetworkErrors(input: InputStream) : FilterInputStream(input) {
        private inline fun <T> guard(block: () -> T): T = try { block() } catch (error: UpdateTransportException) { throw error }
            catch (error: IOException) { throw UpdateTransportException(UpdateTransportError.NETWORK, error.message ?: "I/O", error) }
        override fun read(): Int = guard { `in`.read() }
        override fun read(b: ByteArray, off: Int, len: Int): Int = guard { `in`.read(b, off, len) }
    }
}

/** Report F1: what the metadata collector returns. Raw bounded bytes and where they came from; nothing parsed. */
internal class CollectedEnvelope(val bytes: ByteArray, val finalUri: URI)

/**
 * Task 11.4, the collector: fetches the signed update envelope, bounded to [VerifiedUpdatePayload.MAX_ENVELOPE_BYTES],
 * and hands the raw bytes to [DesktopUpdateClient.check], which alone decides whether they mean anything.
 */
internal class UpdateHttpCollector(private val http: UpdateHttpClient,
    private val limit: Int = VerifiedUpdatePayload.MAX_ENVELOPE_BYTES) {
    suspend fun collect(uri: URI, headers: Map<String, String> = emptyMap()): CollectedEnvelope = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        http.get(uri, headers).use { response ->
            if (response.status != 200) throw UpdateTransportException(UpdateTransportError.HTTP_STATUS, "HTTP ${response.status}")
            response.contentLength?.let { if (it > limit) throw UpdateTransportException(UpdateTransportError.SIZE_LIMIT) }
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                ensureActive()
                val n = response.body.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > limit) throw UpdateTransportException(UpdateTransportError.SIZE_LIMIT)
            }
            CollectedEnvelope(out.toByteArray(), response.uri)
        }
    }
}
