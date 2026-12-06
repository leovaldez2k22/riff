package com.musicglass.desktop

import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrFormatId
import com.musicglass.data.SqliteLibraryRepository
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave D (0.50.0) route-switch, Sing verification, persistent-block and live-station regressions. No audio device, no
 * native code, no network: every edge is a fake or a temporary file.
 */
class WaveDRouteSingBlocksLiveTest {
    @get:Rule val temporary = TemporaryFolder()

    // ---- AUDIO-11 ------------------------------------------------------------------------------------------------

    private class FakeSink(val name: String) : PcmOutput {
        override val sampleRate = 48000; override val channels = 2
        @Volatile var lost = false
        @Volatile var running = false
        @Volatile var presented = 0L
        @Volatile var closed = false
        @Volatile var written = 0L
        private fun check() { if (lost) throw AudioDeviceLostException(IOException("AUDCLNT_E_DEVICE_INVALIDATED")) }
        override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int { check(); written += frames; return frames }
        override fun setPlaying(playing: Boolean) { check(); running = playing }
        override fun reset() { check(); presented = 0 }
        override fun presentedFrames(): Long { check(); return presented }
        override fun close() { closed = true }
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!condition()) {
            assertTrue(System.nanoTime() < deadline, "timed out waiting for $what")
            Thread.sleep(5)
        }
    }

    /** AUDIO-11: a two-second endpoint open happens on the swap thread; `write()` stays prompt. */
    @Test fun aSlowRouteSwitchDoesNotBlockTheMixerWrite() {
        val sinks = CopyOnWriteArrayList<FakeSink>()
        val opens = AtomicInteger()
        val default = AtomicReference("speakers")
        val output = DefaultFollowingOutput(
            open = {
                if (opens.getAndIncrement() == 0) FakeSink("speakers").also { sinks += it }
                else { Thread.sleep(2_000); FakeSink(default.get()).also { sinks += it } }
            },
            defaultId = { default.get() },
            active = { true },
            settleMs = 2_000,
            pause = {},
        )
        try {
            output.setPlaying(true)
            default.set("headphones")
            sinks[0].lost = true
            val started = System.nanoTime()
            val written = output.write(FloatArray(8192), 0, 1000)
            val elapsed = (System.nanoTime() - started) / 1_000_000
            assertEquals(0, written, "a write during a slow route open is backpressure, not a stall")
            assertTrue(elapsed < 100, "the mixer thread waited ${elapsed}ms for the endpoint open")
            await("the replacement sink") { output.switches == 1 }
            assertEquals(2, sinks.size)
            assertEquals("headphones", sinks[1].name)
            await("the old sink's close") { sinks[0].closed }
            assertEquals(1000, output.write(FloatArray(8192), 0, 1000), "the next write lands on the replacement")
            assertEquals(1000L, sinks[1].written)
            assertTrue(sinks[0].closed, "the old sink is closed once the replacement owns the output")
        } finally {
            output.close()
        }
    }

    /** AUDIO-11: retries that run out are remembered, and the mixer sees AUDIO_DEVICE_LOST. */
    @Test fun aRouteSwitchThatRunsOutOfRetriesReportsDeviceLost() {
        val first = AtomicBoolean(true)
        val sinks = CopyOnWriteArrayList<FakeSink>()
        val output = DefaultFollowingOutput(
            open = { if (first.getAndSet(false)) FakeSink("speakers").also { sinks += it } else throw AudioDeviceLostException(IOException("endpoint gone")) },
            defaultId = { "speakers" },
            active = { true },
            settleMs = 200,
            pause = {},
        )
        try {
            output.setPlaying(true)
            sinks[0].lost = true
            val error = assertFailsWith<AudioDeviceLostException> { output.write(FloatArray(8192), 0, 1000) }
            assertEquals("AUDIO_DEVICE_LOST", error.code)
            assertEquals(1, sinks.size, "no replacement was opened")
            assertFailsWith<AudioDeviceLostException> { output.presentedFrames() }
        } finally {
            output.close()
        }
    }

    /** AUDIO-11: an endpoint that opens after close closes itself; no replacement sink is leaked. */
    @Test fun closingWhileARouteSwitchOpensClosesTheLateReplacement() {
        val sinks = CopyOnWriteArrayList<FakeSink>()
        val opens = AtomicInteger()
        val output = DefaultFollowingOutput(
            open = {
                if (opens.getAndIncrement() == 0) FakeSink("speakers").also { sinks += it }
                else {
                    // Ignore close()'s interrupt: this is the slow WASAPI open finishing after close.
                    val until = System.nanoTime() + 400_000_000L
                    while (System.nanoTime() < until) runCatching { Thread.sleep(10) }
                    FakeSink("headphones").also { sinks += it }
                }
            },
            defaultId = { "headphones" },
            active = { true },
            settleMs = 500,
            pause = {},
        )
        // The first default read is "headphones", so the constructor's sink is already the replacement's name.
        sinks[0].lost = true
        assertEquals(0, output.write(FloatArray(8192), 0, 1000))
        output.close()
        await("the late replacement") { sinks.size == 2 }
        assertTrue(sinks[1].closed, "a sink opened after close must be closed by the swap")
    }

    // ---- AUDIO-22 ------------------------------------------------------------------------------------------------

    private fun seedInstrumental(store: SingStore, id: String, frames: Int = 64) {
        assertTrue(store.put(id, 48000, 2, "a".repeat(64)) { out ->
            val pcm = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
            repeat(frames) { frame -> repeat(2) { channel -> pcm.putShort((frame + channel).toShort()) } }
            out.write(pcm.array())
            frames.toLong()
        })
    }

    /** Adds one valid stereo frame, updates the header's count and recomputes the footer SHA-256. */
    private fun growInstrumentalByOneFrame(file: File): Long {
        val bytes = file.readBytes()
        val header = bytes.copyOfRange(0, 88)
        val order = ByteOrder.LITTLE_ENDIAN
        val frames = ByteBuffer.wrap(header, 16, 8).order(order).long
        val channels = ByteBuffer.wrap(header, 12, 4).order(order).int
        val updated = header.copyOf().also { ByteBuffer.wrap(it).order(order).putLong(16, frames + 1) }
        val pcm = bytes.copyOfRange(88, bytes.size - 32)
        val body = updated + pcm + ByteArray(channels * 2)
        file.writeBytes(body + MessageDigest.getInstance("SHA-256").digest(body))
        return frames + 1
    }

    /** AUDIO-22: the full SHA-256 is paid once per unchanged file; a length or timestamp change pays it again. */
    @Test fun anInstrumentalIsHashedOnceUntilItsTimestampOrLengthChanges() {
        val store = SingStore(temporary.newFolder(), keepFree = 0)
        seedInstrumental(store, "song")
        SingVerificationCache.resetHashPassesForTest()
        store.open("song")!!.use { assertEquals(64L, it.frames) }
        assertEquals(1, SingVerificationCache.hashPasses(), "the first open is a full SHA-256 check")
        store.open("song")!!.use { assertEquals(64L, it.frames) }
        assertEquals(1, SingVerificationCache.hashPasses(), "an unchanged instrumental was re-hashed")
        val file = store.file("song")
        assertTrue(file.setLastModified(file.lastModified() + 5_000))
        store.open("song")!!.use {}
        assertEquals(2, SingVerificationCache.hashPasses(), "a changed last-modified stamp forces a fresh check")
        val grown = growInstrumentalByOneFrame(file)
        store.open("song")!!.use { assertEquals(grown, it.frames) }
        assertEquals(3, SingVerificationCache.hashPasses(), "a changed length forces a fresh check")
    }

    /** AUDIO-22: the cache never hides bytes edited after the recorded timestamp. */
    @Test fun aCorruptInstrumentalIsRejectedEvenAfterItsTimestampChanges() {
        val store = SingStore(temporary.newFolder(), keepFree = 0)
        seedInstrumental(store, "song")
        store.open("song")!!.use {}
        val file = store.file("song")
        java.io.RandomAccessFile(file, "rw").use { handle -> handle.seek(100); handle.write(handle.read() xor 1) }
        file.setLastModified(file.lastModified() + 1_000)
        assertNull(store.open("song"), "a cached verification accepted changed bytes")
        assertFalse(file.exists(), "a corrupt instrumental is removed")
    }

    // ---- AUDIO-05 ------------------------------------------------------------------------------------------------

    /** AUDIO-05: a torn or changed block fails SHA-256 cleanly, and crash-left `*.tmp` files are swept on startup. */
    @Test fun aTornBlockFailsVerificationAndOrphanTemporariesAreSweptOnStartup() {
        val root = temporary.newFolder()
        val representation = "wave-d-blocks"
        val directory = File(root, SqliteLibraryRepository.digest(representation)).apply { mkdirs() }
        val orphan = File(directory, "orphan.tmp").apply { writeBytes(ByteArray(9)) }
        PersistentAudioBlocks(root, representation).use { cache ->
            assertFalse(orphan.exists(), "an orphan temporary survived startup")
            val payload = ByteArray(262144) { (it * 7).toByte() }
            cache.write(0, 262144, payload)
            assertContentEquals(payload, cache.read(0)!!.bytes)
            val stored = File(directory, "0.block")
            val corrupt = stored.readBytes()
            corrupt[corrupt.lastIndex] = (corrupt.last().toInt() xor 1).toByte()
            stored.writeBytes(corrupt)
            assertNull(cache.read(0), "a changed block must not authenticate")
            assertFalse(stored.exists())
            // A crash mid-write leaves a short, unauthenticated block and a temporary; neither is playable.
            File(directory, "1.block").writeBytes(ByteArray(140))
            assertNull(cache.read(1))
            assertFalse(File(directory, "1.block").exists())
            File(directory, "crashed.tmp").writeBytes(ByteArray(7))
        }
        PersistentAudioBlocks(root, representation).use {
            assertFalse(File(directory, "crashed.tmp").exists(), "the next startup did not sweep the orphan temporary")
        }
    }

    // ---- T9.6: live edge, DVR window, seekToLive ----------------------------------------------------------------

    private val liveBase = URI("https://r1.googlevideo.com/live/index.m3u8")

    private fun liveMediaPlaylist(from: Int, count: Int): String = buildString {
        append("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:").append(from).append('\n')
        append("#EXT-X-MAP:URI=\"init.mp4\"\n")
        for (sequence in from until from + count) append("#EXTINF:1.0,\nseg/").append(sequence).append(".m4s\n")
    }

    @Test fun livePlaybackStartsAtTheLiveEdgeTracksDvrAndSeeksBackToLive() {
        val segmentUris = (0..7).associate { index ->
            URI("https://r1.googlevideo.com/live/seg/$index.m4s") to ByteArray(100) { index.toByte() }
        }
        val init = URI("https://r1.googlevideo.com/live/init.mp4")
        val source = LiveHlsByteSource(liveBase, fetch = { uri, _ ->
            when (uri) {
                liveBase -> liveMediaPlaylist(0, 4).toByteArray()
                init -> ByteArray(0)
                else -> segmentUris.getValue(uri)
            }
        }, stallMs = 5_000)
        source.use { live ->
            val first = ByteArray(1)
            assertEquals(1, live.readAt(0, first, 0, 1))
            assertEquals(1.toByte(), first[0], "the first audio is segment 1 (the trailing live window), not segment 0")
            assertEquals(4_000L, live.dvrWindowMs, "the playlist's four one-second segments are the DVR window")
            await("the three live-window segments") { live.liveEdgeOffset >= 300 }
            assertTrue(live.behindLiveMs > 0, "the read position trails the newest segment")
            assertTrue(live.behindLiveMs <= 3_000, "behind-live cannot exceed the buffered window")
            val liveEdge = live.seekToLive()
            assertEquals(0L, liveEdge, "the source is rebased so a fresh decoder starts at the live edge")
            assertEquals(100L, live.liveEdgeOffset, "only the newest buffered segment remains after the jump")
            val newest = ByteArray(100)
            assertEquals(100, live.readAt(0, newest, 0, 100))
            assertTrue(newest.all { it == 3.toByte() }, "the jump landed on the newest segment")
            assertTrue(live.behindLiveMs <= 1_000, "after seeking to live, the position is within a target window")
        }
    }

    // ---- T9.6: sound-only preference, seven-day refusal memory -----------------------------------------------------

    @Test fun audioOnlyIsPreferredSignedInAndAMuxedFallbackFollowsARefusal() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.4d401e,mp4a.40.2"
            muxed/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS="mp4a.40.2"
            audio/index.m3u8
        """.trimIndent()
        val choices = livePlaylistChoices(liveBase, master)
        assertEquals(liveBase.resolve("audio/index.m3u8"),
            chooseLivePlaylist(choices, signedOut = false, audioOnlyRefused = false, saveData = false).first().uri,
            "a signed-in station prefers its sound-only variant")
        val fallback = chooseLivePlaylist(choices, signedOut = false, audioOnlyRefused = true, saveData = false)
        assertEquals(liveBase.resolve("muxed/index.m3u8"), fallback.first().uri, "a refused sound-only variant falls back to muxed")
        assertTrue(fallback.none { it.audioOnly }, "a remembered refusal skips every audio-only choice")
        assertEquals(liveBase.resolve("audio/index.m3u8"), pickLiveAudioPlaylist(liveBase, master), "the older single choice is unchanged")
    }

    @Test fun signedOutPicksTheLowestOverheadPlayableVariant() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.4d401e,mp4a.40.2"
            high/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=300000,CODECS="avc1.42c00b,mp4a.40.5"
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=50000,CODECS="avc1.42c00b"
            silent/index.m3u8
        """.trimIndent()
        val choices = livePlaylistChoices(liveBase, master)
        assertEquals(liveBase.resolve("low/index.m3u8"),
            chooseLivePlaylist(choices, signedOut = true, audioOnlyRefused = false, saveData = false).first().uri,
            "signed out, the cheapest variant that carries audio wins")
        assertEquals(liveBase.resolve("low/index.m3u8"), pickLiveAudioPlaylist(liveBase, master, signedOut = true))
        assertEquals(liveBase.resolve("high/index.m3u8"), pickLiveAudioPlaylist(liveBase, master),
            "the signed-in 0.45 choice (AAC-LC) is unchanged")
    }

    @Test fun anAudioOnlyRefusalLastsSevenDaysPerStationAndScopeAndStoresOnlyDigests() {
        val file = File(temporary.newFolder(), "live-audio-refusals.properties")
        var clock = 1_700_000_000_000L
        val refusals = LiveAudioRefusals(file, now = { clock })
        refusals.record("guest", "abcdefghijk")
        assertTrue(refusals.refused("guest", "abcdefghijk"))
        assertFalse(refusals.refused("guest", "zzzzzzzzzzz"), "the memory is per station")
        assertFalse(refusals.refused("account-other", "abcdefghijk"), "the memory is per account scope")
        clock += LIVE_AUDIO_ONLY_REFUSAL_MS - 1
        assertTrue(refusals.refused("guest", "abcdefghijk"), "still refused just inside seven days")
        clock += 1
        assertFalse(refusals.refused("guest", "abcdefghijk"), "the refusal expires after seven days")
        refusals.record("guest", "abcdefghijk")
        val text = file.readText()
        assertFalse(text.contains("abcdefghijk"), "no station id is written to disk")
        assertFalse(text.contains("googlevideo", ignoreCase = true), "no address is written to disk")
        val reloaded = LiveAudioRefusals(file, now = { clock })
        assertTrue(reloaded.refused("guest", "abcdefghijk"), "the refusal survives a restart as a digest")
    }

    // ---- AUDIO-23: signed-out SABR parameter cache ----------------------------------------------------------------

    private fun sabrStream(videoId: String, expiresMs: Long): ExtractedStream {
        val address = "https://rr1---sn-test.googlevideo.com/videoplayback?expire=${expiresMs / 1000}&sig=fixture"
        val bootstrap = SabrBootstrap(
            videoId = videoId,
            serverAbrStreamingUrl = address,
            videoPlaybackUstreamerConfig = byteArrayOf(1, 2, 3, 4),
            clientName = 67,
            clientVersion = "1.2026",
            audioFormat = SabrFormatId(itag = 251, lastModified = 1L, xtags = null),
            discardVideoFormat = SabrFormatId(itag = 160, lastModified = 1L, xtags = null),
            discardVideoHeight = 144,
            durationMs = 180_000L,
            contentLengthBytes = 4_000_000L,
            mimeType = "audio/webm",
            poToken = byteArrayOf(9),
            requestUserAgent = "fixture",
            requestOrigin = "https://www.youtube.com",
        )
        return ExtractedStream(
            videoId = videoId,
            audioUrl = address,
            headers = emptyMap(),
            contentLengthBytes = 4_000_000L,
            itag = 251,
            mimeType = "audio/webm",
            codecs = "opus",
            bitrate = 128000,
            loudnessDb = null,
            expiresAt = kotlin.time.Instant.fromEpochMilliseconds(expiresMs),
            sampleRate = 48000,
            clientName = "test",
            profileId = "test",
            requireBoundedRange = false,
            rangeChunkSizeBytes = 0,
            sabrBootstrap = bootstrap,
        )
    }

    @Test fun signedOutSabrParametersAreReusedInMemoryUntilTheyExpire() = runBlocking {
        val root = temporary.newFolder()
        var clock = 1_700_000_000_000L
        val expires = clock + 3_600_000
        val lookups = AtomicInteger()
        DesktopProvider(root, policy = { DesktopStreamingPolicy() }, networkCost = { WindowsNetworkCost.Result(null) },
            extractOverride = { id, _ -> lookups.incrementAndGet(); sabrStream(id, expires) }, now = { clock }).use { provider ->
            val first = provider.lookUpForTest("abcdefghijk", AudioQuality.HIGH)
            val second = provider.lookUpForTest("abcdefghijk", AudioQuality.HIGH)
            assertEquals(1, lookups.get(), "a second signed-out open reused the in-memory SABR parameters")
            assertEquals(1, provider.lookupCount.get(), "the redundant second /player lookup was avoided")
            assertNotSame(first.sabrBootstrap, second.sabrBootstrap, "every open gets a fresh one-shot bootstrap")
            assertEquals(first.sabrBootstrap!!.serverAbrStreamingUrl, second.sabrBootstrap!!.serverAbrStreamingUrl)
            clock = expires + 1
            provider.lookUpForTest("abcdefghijk", AudioQuality.HIGH)
            assertEquals(2, lookups.get(), "an expired entry is resolved again")
            assertEquals(2, provider.lookupCount.get())
        }
    }

    @Test fun theSabrParameterCacheIsScopedBoundedAndStrictAboutExpiry() {
        var clock = 1_000L
        val cache = SabrParameterCache(maximumEntries = 2, now = { clock })
        val stream = sabrStream("abcdefghijk", 10_000)
        cache.put("scope-a", "abcdefghijk", "HIGH", false, stream, 10_000)
        assertTrue(cache.take("scope-a", "abcdefghijk", "HIGH", false) != null)
        assertNull(cache.take("scope-b", "abcdefghijk", "HIGH", false), "another account scope must not see the parameters")
        clock = 10_000
        assertNull(cache.take("scope-a", "abcdefghijk", "HIGH", false), "an expired entry is never used")
        clock = 20_000
        repeat(3) { index -> cache.put("scope-a", "abcdefghij$index", "HIGH", false, stream, 30_000) }
        assertTrue(cache.size() <= 2, "the cache is bounded")
    }
}
