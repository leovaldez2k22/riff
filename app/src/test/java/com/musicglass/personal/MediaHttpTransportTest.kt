package com.musicglass.personal

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Phase 5: HttpEngine support detection, safe OkHttp fallback, FirstByte diagnostic wrapper, and error propagation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaHttpTransportTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val payload = ByteArray(4_096) { (it % 239).toByte() }
    private val seenRanges = CopyOnWriteArrayList<String?>()
    private val seenAgents = CopyOnWriteArrayList<String?>()
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val client = OkHttpStreamDataSource.client()

    @Before fun start() {
        MediaHttpTransport.resetForTests()
        Thread {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: Exception) { break }
                Thread { serve(socket) }.start()
            }
        }.apply { isDaemon = true }.start()
    }

    @After fun stop() {
        server.close()
        MediaHttpTransport.resetForTests()
    }

    private fun serve(socket: Socket) = socket.use {
        val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val out = socket.getOutputStream()
        val line = input.readLine() ?: return
        val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }
            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val path = line.split(' ')[1]
        seenRanges += headers["range"]
        seenAgents += headers["user-agent"]
        val (status, extra, body) = when (path) {
            "/e403" -> Triple("403 Forbidden", "", "denied".toByteArray())
            "/e404" -> Triple("404 Not Found", "", "missing".toByteArray())
            "/e410" -> Triple("410 Gone", "", "expired".toByteArray())
            "/e416" -> Triple("416 Range Not Satisfiable", "Content-Range: bytes */${payload.size}\r\n", ByteArray(0))
            else -> {
                val from = headers["range"]?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
                val to = headers["range"]?.removePrefix("bytes=")?.substringAfter('-', "")?.toIntOrNull() ?: (payload.size - 1)
                val slice = payload.copyOfRange(from, (to + 1).coerceAtMost(payload.size))
                val cr = if (headers["range"] != null) "Content-Range: bytes $from-${from + slice.size - 1}/${payload.size}\r\n" else ""
                Triple(if (headers["range"] != null) "206 Partial Content" else "200 OK", cr, slice)
            }
        }
        out.write("HTTP/1.1 $status\r\n${extra}Content-Length: ${body.size}\r\n\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    private fun url(path: String) = Uri.parse("http://127.0.0.1:${server.localPort}$path")

    @Test fun httpEngineSupportMatchesApi34AndApi31To33Extension7() {
        assertTrue(MediaHttpTransport.isHttpEngineSupported(sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, extS = { 0 }))
        assertTrue(MediaHttpTransport.isHttpEngineSupported(sdkInt = Build.VERSION_CODES.S, extS = { 7 }))
        assertTrue(MediaHttpTransport.isHttpEngineSupported(sdkInt = Build.VERSION_CODES.TIRAMISU, extS = { 12 }))
        assertFalse(MediaHttpTransport.isHttpEngineSupported(sdkInt = Build.VERSION_CODES.S, extS = { 6 }))
        assertFalse(MediaHttpTransport.isHttpEngineSupported(sdkInt = Build.VERSION_CODES.TIRAMISU, extS = { 0 }))
        // Android 11 has no HttpEngine even with a new Connectivity module, and its extension is never read there.
        assertFalse(MediaHttpTransport.isHttpEngineSupported(sdkInt = Build.VERSION_CODES.R, extS = { error("not read on Android 11") }))
        assertFalse(MediaHttpTransport.isHttpEngineSupported(sdkInt = Build.VERSION_CODES.R, extS = { 10 }))
    }

    @Test fun fallsBackToOkHttpWhenHttpEngineCreationFailsOrIsDisabled() {
        // When platform HttpEngine creation throws (as on Robolectric or stripped OEMs), fallback is cached and clean.
        var attempts = 0
        assertNull(MediaHttpTransport.getOrCreateEngine(context, supported = true) { attempts++; throw UnsupportedOperationException("unavailable") })
        assertNull(MediaHttpTransport.getOrCreateEngine(context, supported = true) { attempts++; "should-not-retry" })
        assertEquals("Failed creation is attempted once per process", 1, attempts)

        MediaHttpTransport.resetForTests()
        MediaHttpTransport.httpEngineEnabled = false
        val events = PlaybackEventLog(context)
        val source = MediaHttpTransport.createDataSource(context, client, mapOf("User-Agent" to "riff-h3-test"), events)
        assertTrue(source is OkHttpStreamDataSource)
        assertEquals("media_transport transport=okhttp", DiagnosticEvent.parse("media_transport transport=okhttp").text)
        assertEquals("media_transport transport=http3", DiagnosticEvent.parse("media_transport transport=http3").text)
    }

    @Test fun headersAndRangesPassThroughAndFirstByteFiresOncePerOpen() {
        MediaHttpTransport.httpEngineEnabled = false
        var firstBytes = 0
        val wrapped = FirstByteHttpDataSource(
            MediaHttpTransport.createDataSource(context, client, mapOf("User-Agent" to "riff-transport-test")),
            onFirstByte = { firstBytes++ },
        )
        val spec = DataSpec.Builder().setUri(url("/song")).setPosition(100).setLength(512).build()
        assertEquals(512L, wrapped.open(spec))
        val chunk = ByteArray(128)
        val collected = java.io.ByteArrayOutputStream()
        while (true) {
            val n = wrapped.read(chunk, 0, chunk.size)
            if (n == C.RESULT_END_OF_INPUT) break
            collected.write(chunk, 0, n)
        }
        wrapped.close()
        assertEquals(1, firstBytes)
        assertArrayEquals(payload.copyOfRange(100, 612), collected.toByteArray())
        assertEquals(listOf("bytes=100-611"), seenRanges.toList())
        assertEquals(listOf("riff-transport-test"), seenAgents.toList())

        // Opening a second request resets firstByte so each open records its own first byte.
        wrapped.open(DataSpec.Builder().setUri(url("/song")).setPosition(0).setLength(64).build())
        assertTrue(wrapped.read(chunk, 0, 64) > 0)
        wrapped.close()
        assertEquals(2, firstBytes)
    }

    @Test fun invalidResponseCodesPropagateToStreamLoadErrorPolicy() {
        MediaHttpTransport.httpEngineEnabled = false
        val policy = StreamLoadErrorPolicy()
        for ((path, expected) in listOf("/e403" to 403, "/e404" to 404, "/e410" to 410, "/e416" to 416)) {
            val source = FirstByteHttpDataSource(MediaHttpTransport.createDataSource(context, client, emptyMap()))
            val spec = if (expected == 416) DataSpec.Builder().setUri(url(path)).setPosition(9_999).build() else DataSpec(url(path))
            try {
                source.open(spec)
                fail("Expected HTTP $expected to throw")
            } catch (error: HttpDataSource.InvalidResponseCodeException) {
                assertEquals(expected, error.responseCode)
                val info = LoadErrorHandlingPolicy.LoadErrorInfo(
                    LoadEventInfo(1L, spec, 0L),
                    MediaLoadData(C.DATA_TYPE_MEDIA),
                    IOException("wrapped", error),
                    1,
                )
                assertEquals("HTTP $expected must fast-fail in StreamLoadErrorPolicy", C.TIME_UNSET, policy.getRetryDelayMsFor(info))
            } finally {
                source.close()
            }
        }
    }
}
