package com.musicglass.desktop

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** Night Stage 3C: the update client joined to Task 11.4's transport, off by default, against a local server only. */
class DesktopUpdatePipelineTest {
    private val requests = AtomicInteger()
    private var envelope = ByteArray(0)
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/feed") { ex -> ex.use { requests.incrementAndGet(); it.sendResponseHeaders(200, envelope.size.toLong()); it.responseBody.write(envelope) } }
        start()
    }
    private val dir = Files.createTempDirectory("riff-update-pipeline").toFile()
    private val policy = UpdateRoutePolicy(setOf("localhost"), port = server.address.port, development = true, resolver = { listOf(InetAddress.getLoopbackAddress()) })
    private val http = UpdateHttpClient(policy, connectTimeoutMs = 2_000, readTimeoutMs = 2_000)
    private val staging = VerifiedStagingStore(File(dir, "staging"))
    private val feed = URI("http://localhost:${server.address.port}/feed")
    private val f = UpdatePolicyFixture
    private fun client() = DesktopUpdateClient(UpdateTrustRegistry(listOf(UpdateTrustKey("test-rfc8032-01",
        javaClass.getResourceAsStream("/update-v1/public-key.der")!!.use { it.readBytes() },
        setOf(f.scope.appId), setOf("preview"), setOf("windows-x64"))), allowTestKeys = true), f.config(), MemoryUpdateFreshnessStore(), f.clock()) { f.version("0.1.0") }
    private var verified = 0
    private fun pipeline(enabled: Boolean, client: DesktopUpdateClient = client(), feed: URI? = this.feed) =
        DesktopUpdatePipeline(client, UpdateHttpCollector(http), BoundedArtifactDownloader(http, staging), staging,
            { verified++; error("never reached in these tests") }, feed, enabled)

    @After fun stop() { server.stop(0); dir.deleteRecursively() }

    @Test fun offByDefaultNothingIsFetched() = runBlocking {
        envelope = SignedUpdatePayloadFixture.envelope(SignedUpdatePayloadFixture.validJson().toByteArray())
        val default = DesktopUpdatePipeline(client(), UpdateHttpCollector(http), BoundedArtifactDownloader(http, staging), staging, { error("no") }, feed)
        assertEquals(UpdatePipelineResult.Disabled, default.checkAndStage())
        assertEquals(UpdatePipelineResult.Disabled, pipeline(enabled = true, feed = null).checkAndStage())
        assertEquals(0, requests.get(), "a disabled pipeline never contacts the feed")
        // Enabled but the client has no trust configuration: fetched once, then refused as disabled.
        assertEquals(UpdatePipelineResult.Disabled, pipeline(enabled = true, client = DesktopUpdateClient()).checkAndStage())
        assertEquals(1, requests.get())
    }

    @Test fun onlyTheClientDecidesAndARejectedEnvelopeStagesNothing() = runBlocking {
        envelope = "not an update".toByteArray()
        val result = assertIs<UpdatePipelineResult.NotOffered>(pipeline(enabled = true).checkAndStage())
        assertIs<UpdateCheckResult.Rejected>(result.check)
        assertTrue(staging.directory.listFiles().orEmpty().isEmpty()); assertEquals(0, verified)
    }

    @Test fun anEligibleOfferOnAHostOutsideTheRouteIsRefusedBeforeAnyDownload() = runBlocking {
        envelope = SignedUpdatePayloadFixture.envelope(SignedUpdatePayloadFixture.validJson().toByteArray())
        val result = pipeline(enabled = true).checkAndStage()
        assertEquals(UpdatePipelineResult.TransportFailed(UpdateTransportError.HOST_NOT_ALLOWED), result)
        assertEquals(1, requests.get(), "only the feed was fetched; the fixture's releases.example.invalid was never contacted")
        assertTrue(staging.directory.listFiles().orEmpty().isEmpty()); assertEquals(0, verified)
    }
}
