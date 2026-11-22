package com.musicglass.desktop

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assume
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * PLAN.md Task 11.4: the update transport against a local test server (the development route configuration) and test
 * bytes only. No real update host, key or installer is contacted or run.
 */
class UpdateTransportTest {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        .apply { executor = java.util.concurrent.Executors.newCachedThreadPool(); start() }
    private val port get() = server.address.port
    private val dir = Files.createTempDirectory("riff-update").toFile()
    private val policy get() = UpdateRoutePolicy(setOf("localhost"), port = port, development = true,
        resolver = { listOf(InetAddress.getLoopbackAddress()) })
    private val http get() = UpdateHttpClient(policy, connectTimeoutMs = 2_000, readTimeoutMs = 2_000)
    private fun url(path: String) = URI("http://localhost:$port$path")
    private val payload = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }

    @After fun stop() { server.stop(0); dir.deleteRecursively() }

    private fun route(path: String, handler: (HttpExchange) -> Unit) { server.createContext(path) { ex -> ex.use { handler(it) } } }
    /** [length] 0 sends a chunked body (the JDK server's convention); an empty body sends none. */
    private fun HttpExchange.send(status: Int, body: ByteArray, headers: Map<String, String> = emptyMap(),
        length: Long = if (body.isEmpty()) -1 else body.size.toLong()) {
        headers.forEach { (k, v) -> responseHeaders.add(k, v) }
        sendResponseHeaders(status, length)
        if (body.isNotEmpty()) responseBody.write(body)
    }
    private fun failure(code: UpdateTransportError, block: suspend () -> Unit) {
        val error = assertFailsWith<UpdateTransportException> { runBlocking { block() } }
        assertEquals(code, error.code, error.message)
    }

    @Test fun theRouteAllowsOnlyHttpsToAnAllowListedPublicHost() {
        val strict = UpdateRoutePolicy(setOf("updates.example.org"), resolver = { listOf(InetAddress.getByName("93.184.216.34")) })
        strict.checkUri(URI("https://updates.example.org/riff/0.40.0.msi"))
        for ((bad, code) in listOf("http://updates.example.org/a" to UpdateTransportError.BAD_URL,
            "https://user:pw@updates.example.org/a" to UpdateTransportError.BAD_URL,
            "https://updates.example.org/a#x" to UpdateTransportError.BAD_URL,
            "https://updates.example.org:8443/a" to UpdateTransportError.BAD_URL,
            "https://evil.example.org/a" to UpdateTransportError.HOST_NOT_ALLOWED,
            "https://updates.example.org/" + "a".repeat(3000) to UpdateTransportError.BAD_URL)) {
            assertEquals(code, assertFailsWith<UpdateTransportException>(bad.take(60)) { strict.checkUri(URI(bad)) }.code, bad.take(60))
        }
        for (address in listOf("10.0.0.1", "192.168.1.1", "172.20.0.1", "169.254.1.1", "127.0.0.1", "0.0.0.0", "100.64.0.1",
            "::1", "fc00::1", "fe80::1", "::ffff:10.0.0.1", "::ffff:127.0.0.1", "224.0.0.1")) {
            assertEquals(UpdateTransportError.PRIVATE_ADDRESS,
                assertFailsWith<UpdateTransportException>(address) { strict.checkAddress(InetAddress.getByName(address)) }.code, address)
        }
        strict.checkAddress(InetAddress.getByName("93.184.216.34")); strict.checkAddress(InetAddress.getByName("2606:4700::1111"))
        val rebinding = UpdateRoutePolicy(setOf("updates.example.org"),
            resolver = { listOf(InetAddress.getByName("93.184.216.34"), InetAddress.getByName("10.1.2.3")) })
        assertEquals(UpdateTransportError.PRIVATE_ADDRESS,
            assertFailsWith<UpdateTransportException> { rebinding.resolve("updates.example.org") }.code, "any private answer fails the host")
        val dev = UpdateRoutePolicy(setOf("localhost"), port = 8080, development = true)
        dev.checkAddress(InetAddress.getLoopbackAddress())
        assertEquals(UpdateTransportError.PRIVATE_ADDRESS,
            assertFailsWith<UpdateTransportException> { dev.checkAddress(InetAddress.getByName("192.168.0.2")) }.code, "development never allows the LAN")
    }

    @Test fun theCollectorReturnsRawBoundedBytesAndFollowsAtMostThreeRedirects() {
        route("/envelope") { it.send(200, "signed".toByteArray()) }
        route("/hop1") { it.send(302, ByteArray(0), mapOf("Location" to "/hop2")) }
        route("/hop2") { it.send(301, ByteArray(0), mapOf("Location" to url("/envelope").toString())) }
        val collector = UpdateHttpCollector(http)
        val got = runBlocking { collector.collect(url("/hop1")) }
        assertContentEquals("signed".toByteArray(), got.bytes); assertEquals("/envelope", got.finalUri.path)
        val loops = AtomicInteger()
        route("/loop") { loops.incrementAndGet(); it.send(307, ByteArray(0), mapOf("Location" to "/loop")) }
        failure(UpdateTransportError.TOO_MANY_REDIRECTS) { collector.collect(url("/loop")) }
        assertEquals(4, loops.get(), "the first request and three redirects, no more")
        route("/away") { it.send(302, ByteArray(0), mapOf("Location" to "http://elsewhere.example/x")) }
        failure(UpdateTransportError.HOST_NOT_ALLOWED) { collector.collect(url("/away")) }
        route("/gzip") { it.send(200, byteArrayOf(31, -117), mapOf("Content-Encoding" to "gzip")) }
        failure(UpdateTransportError.BAD_ENCODING) { collector.collect(url("/gzip")) }
        route("/big") { it.send(200, ByteArray(5000)) }
        failure(UpdateTransportError.SIZE_LIMIT) { UpdateHttpCollector(http, limit = 4096).collect(url("/big")) }
        route("/chunked") { it.send(200, ByteArray(5000), length = 0) }
        failure(UpdateTransportError.SIZE_LIMIT) { UpdateHttpCollector(http, limit = 4096).collect(url("/chunked")) }
        assertEquals(5000, runBlocking { UpdateHttpCollector(http, limit = 8192).collect(url("/chunked")) }.bytes.size, "chunked bodies read whole")
        route("/missing") { it.send(404, "no".toByteArray()) }
        failure(UpdateTransportError.HTTP_STATUS) { collector.collect(url("/missing")) }
    }

    @Test fun theDownloaderStagesExactlyTheSignedBytes() {
        route("/riff.msi") { it.send(200, payload, mapOf("ETag" to "\"v1\"")) }
        val staging = VerifiedStagingStore(File(dir, "staging"))
        val progress = MutableStateFlow(DownloadProgress())
        val staged = runBlocking { BoundedArtifactDownloader(http, staging).stage(url("/riff.msi"), payload.size.toLong(), sha, "offer-1", progress) }
        assertContentEquals(payload, staged.file.readBytes()); assertEquals(sha, staged.sha256)
        assertEquals(DownloadProgress(payload.size.toLong(), payload.size.toLong()), progress.value)
        assertTrue(staged.file.name.matches(Regex("[0-9a-f-]{36}\\.msi")), "a random name, never one from the URL")
        staging.revalidate(staged)
        staged.file.appendBytes(byteArrayOf(1))
        assertEquals(UpdateTransportError.STAGE_CHANGED, assertFailsWith<UpdateTransportException> { staging.revalidate(staged) }.code)
    }

    @Test fun aFullDiskPartWayRemovesThePartialFileAndSaysSo() {
        route("/riff.msi") { it.send(200, payload, mapOf("ETag" to "\"v1\"")) }
        val staging = VerifiedStagingStore(File(dir, "staging"))
        val progress = MutableStateFlow(DownloadProgress())
        // Windows' ERROR_DISK_FULL text once 128 KiB are on disk, as a nearly full drive would answer.
        val downloader = BoundedArtifactDownloader(http, staging) { out, bytes, count, written ->
            if (written >= 128 * 1024) throw java.io.IOException("There is not enough space on the disk")
            out.write(bytes, 0, count)
        }
        failure(UpdateTransportError.DISK_FULL) { downloader.stage(url("/riff.msi"), payload.size.toLong(), sha, "offer-1", progress) }
        assertTrue(progress.value.received in 128L * 1024 until payload.size.toLong(), "it stopped part way: ${progress.value}")
        assertTrue(staging.directory.listFiles().orEmpty().isEmpty(), "no partial file or sidecar kept: ${staging.directory.list()?.toList()}")
        // Space freed: the next attempt starts from zero and stages the signed bytes.
        val staged = runBlocking { BoundedArtifactDownloader(http, staging).stage(url("/riff.msi"), payload.size.toLong(), sha, "offer-1", MutableStateFlow(DownloadProgress())) }
        assertContentEquals(payload, staged.file.readBytes())
    }

    @Test fun aWrongHashOrSizeIsNeverKept() {
        val tampered = payload.copyOf().also { it[1000] = (it[1000] + 1).toByte() }
        route("/tampered.msi") { it.send(200, tampered) }
        route("/long.msi") { it.send(200, payload + ByteArray(10)) }
        val staging = VerifiedStagingStore(File(dir, "staging"))
        val downloader = BoundedArtifactDownloader(http, staging)
        failure(UpdateTransportError.HASH_MISMATCH) { downloader.stage(url("/tampered.msi"), payload.size.toLong(), sha, "o", MutableStateFlow(DownloadProgress())) }
        failure(UpdateTransportError.SIZE_MISMATCH) { downloader.stage(url("/long.msi"), payload.size.toLong(), sha, "o", MutableStateFlow(DownloadProgress())) }
        assertTrue(staging.directory.listFiles().orEmpty().isEmpty(), "nothing left in staging: ${staging.directory.list()?.toList()}")
    }

    @Test fun anInterruptedDownloadResumesOnlyIntoTheSameSignedFile() {
        val calls = AtomicInteger()
        val stall = java.util.concurrent.CountDownLatch(1)
        route("/riff.msi") { ex ->
            val range = ex.requestHeaders.getFirst("Range")
            when (calls.incrementAndGet()) {
                1 -> { ex.responseHeaders.add("ETag", "\"v1\""); ex.sendResponseHeaders(200, payload.size.toLong())
                       ex.responseBody.write(payload, 0, 100_000); ex.responseBody.flush()
                       stall.await(5, java.util.concurrent.TimeUnit.SECONDS) } // the link stalls mid-file
                else -> {
                    val from = Regex("bytes=(\\d+)-").find(range ?: "")!!.groupValues[1].toInt()
                    assertEquals("\"v1\"", ex.requestHeaders.getFirst("If-Range"))
                    ex.send(206, payload.copyOfRange(from, payload.size),
                        mapOf("Content-Range" to "bytes $from-${payload.size - 1}/${payload.size}", "ETag" to "\"v1\""))
                }
            }
        }
        val staging = VerifiedStagingStore(File(dir, "staging"))
        val downloader = BoundedArtifactDownloader(http, staging)
        failure(UpdateTransportError.NETWORK) {
            BoundedArtifactDownloader(UpdateHttpClient(policy, readTimeoutMs = 400), staging)
                .stage(url("/riff.msi"), payload.size.toLong(), sha, "offer-1", MutableStateFlow(DownloadProgress()))
        }
        stall.countDown()
        assertEquals(100_000L, staging.partialFor("offer-1", payload.size.toLong(), sha)?.file?.length(), "the partial file waits for a resume")
        assertEquals(null, staging.partialFor("offer-2", payload.size.toLong(), sha), "another offer never resumes it")
        val staged = runBlocking { downloader.stage(url("/riff.msi"), payload.size.toLong(), sha, "offer-1", MutableStateFlow(DownloadProgress())) }
        assertContentEquals(payload, staged.file.readBytes())
        assertEquals(2, calls.get())
    }

    @Test fun aFullResponseToAResumeStartsAgainFromZero() {
        val calls = AtomicInteger()
        val stall = java.util.concurrent.CountDownLatch(1)
        route("/riff.msi") { ex ->
            if (calls.incrementAndGet() == 1) { ex.responseHeaders.add("ETag", "\"v1\""); ex.sendResponseHeaders(200, payload.size.toLong())
                ex.responseBody.write(payload, 0, 50_000); ex.responseBody.flush(); stall.await(5, java.util.concurrent.TimeUnit.SECONDS) }
            else ex.send(200, payload, mapOf("ETag" to "\"v2\"")) // the server ignored the range: a fresh file
        }
        val staging = VerifiedStagingStore(File(dir, "staging"))
        val downloader = BoundedArtifactDownloader(http, staging)
        failure(UpdateTransportError.NETWORK) {
            BoundedArtifactDownloader(UpdateHttpClient(policy, readTimeoutMs = 400), staging)
                .stage(url("/riff.msi"), payload.size.toLong(), sha, "o", MutableStateFlow(DownloadProgress()))
        }
        stall.countDown()
        val staged = runBlocking { downloader.stage(url("/riff.msi"), payload.size.toLong(), sha, "o", MutableStateFlow(DownloadProgress())) }
        assertContentEquals(payload, staged.file.readBytes(), "the old partial bytes were not mixed in")
    }

    @Test fun cancellingRemovesThePartialFile() {
        val gate = java.util.concurrent.CountDownLatch(1)
        route("/slow.msi") { ex ->
            ex.sendResponseHeaders(200, payload.size.toLong()); ex.responseBody.write(payload, 0, 1000); ex.responseBody.flush()
            gate.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }
        val staging = VerifiedStagingStore(File(dir, "staging"))
        val progress = MutableStateFlow(DownloadProgress())
        runBlocking {
            val job = async(kotlinx.coroutines.Dispatchers.IO) {
                BoundedArtifactDownloader(UpdateHttpClient(policy, readTimeoutMs = 30_000), staging)
                    .stage(url("/slow.msi"), payload.size.toLong(), sha, "o", progress)
            }
            withTimeout(5_000) { while (progress.value.received < 1000) kotlinx.coroutines.delay(10) }
            val started = System.nanoTime()
            job.cancel()
            assertTrue(runCatching { job.await() }.exceptionOrNull() is CancellationException)
            assertTrue(System.nanoTime() - started < 3_000_000_000L, "cancel closes the connection, not the read timeout")
        }
        gate.countDown()
        assertEquals(null, staging.partialFor("o", payload.size.toLong(), sha), "cancel leaves no partial behind")
    }

    @Test fun authenticodeRejectsUnsignedAndTamperedFilesAndPinsThePublisher() {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        val staging = VerifiedStagingStore(File(dir, "staging"))
        fun stage(bytes: ByteArray): StagedArtifact {
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val partial = staging.newPartial("o", bytes.size.toLong(), sha, null).also { it.file.writeBytes(bytes) }
            return staging.finish(partial, "o", bytes.size.toLong(), sha)
        }
        val anyPin = PublisherPin("test", "0".repeat(64))
        val unsigned = stage(ByteArray(4096) { 7 })
        assertEquals(UpdateTransportError.NOT_SIGNED, assertFailsWith<UpdateTransportException> {
            WindowsAuthenticodeVerifier(staging, setOf(anyPin), RevocationPolicy.None).verify(unsigned) }.code)
        // A file Windows can verify offline: the build's own Temurin java.exe carries an embedded signature.
        val signedSource = listOf(File(System.getProperty("java.home"), "bin/java.exe")).firstOrNull { it.isFile }
        Assume.assumeTrue("no embedded-signed file to check against", signedSource != null)
        val signer = runCatching { Authenticode.verify(signedSource!!, RevocationPolicy.None) }.getOrNull()
        Assume.assumeTrue("the local JDK is not Authenticode-signed", signer != null)
        val signed = stage(signedSource!!.readBytes())
        val pin = PublisherPin("JDK publisher", signer!!.sha256)
        val installer = WindowsAuthenticodeVerifier(staging, setOf(anyPin, pin), RevocationPolicy.None).verify(signed)
        assertEquals(pin, installer.publisher, "the matching pin of a rotation set is the one recorded")
        assertEquals(UpdateTransportError.PUBLISHER_MISMATCH, assertFailsWith<UpdateTransportException> {
            WindowsAuthenticodeVerifier(staging, setOf(anyPin), RevocationPolicy.None).verify(signed) }.code)
        val bytes = signedSource.readBytes().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        val tampered = stage(bytes)
        val code = assertFailsWith<UpdateTransportException> {
            WindowsAuthenticodeVerifier(staging, setOf(pin), RevocationPolicy.None).verify(tampered) }.code
        assertTrue(code == UpdateTransportError.BAD_SIGNATURE, "a one-byte change breaks the signature ($code)")
        assertFalse(UpdateHttpClient.MAX_REDIRECTS > 3)
    }
}
