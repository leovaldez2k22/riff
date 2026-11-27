package com.musicglass.desktop

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.*
import org.junit.Test

/** Owner, 27 November 2026: songs over about two hours (a 10-hour mix) failed at the old 128 MiB stream limit. */
class LongStreamTest {
    private fun byteAt(position: Long): Byte = ((position * 31 + 7) % 251).toByte()

    @Test fun aStreamLargerThanTheOld128MiBLimitOpensAndReadsItsEnd() {
        val total = 300L * 1024 * 1024
        val root = Files.createTempDirectory("riff-long-stream-").toFile()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media") { exchange ->
            val values = Regex("""bytes=(\d+)-(\d+)""").matchEntire(exchange.requestHeaders.getFirst("Range"))!!
            val start = values.groupValues[1].toLong(); val end = minOf(values.groupValues[2].toLong(), total - 1)
            exchange.responseHeaders.add("Content-Range", "bytes $start-$end/$total"); exchange.responseHeaders.add("ETag", "\"stable\"")
            exchange.sendResponseHeaders(206, end - start + 1)
            exchange.responseBody.use { out -> out.write(ByteArray((end - start + 1).toInt()) { byteAt(start + it) }) }
        }
        server.start()
        try {
            HttpRangeByteSource(java.net.URI("http://127.0.0.1:${server.address.port}/media"), emptyMap(), root, durationMs = 10L * 60 * 60 * 1000).use { source ->
                assertEquals(total, source.length())
                val near = total - 4096
                val buffer = ByteArray(4096)
                assertEquals(4096, source.readAt(near, buffer, 0, buffer.size))
                assertContentEquals(ByteArray(4096) { byteAt(near + it) }, buffer, "the end of a long stream reads back intact")
            }
        } finally { server.stop(0); root.deleteRecursively() }
    }

    @Test fun theStreamLimitIsTwoGibibytesInWholeBlocks() {
        assertEquals(2L * 1024 * 1024 * 1024, MAX_STREAM_BYTES)
        assertEquals(MAX_STREAM_BYTES, MAX_STREAM_BLOCKS * 262144)
    }
}
