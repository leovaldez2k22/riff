package com.musicglass.personal

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Cache reduction, stage 4b: long songs read in pieces, and the rest fetched into the cache beside the player. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class LongSongFetchTest {
    private val folder = Files.createTempDirectory("long-song").toFile()
    private val cache = SimpleCache(folder, NoOpCacheEvictor(), StandaloneDatabaseProvider(RuntimeEnvironment.getApplication()))
    private val key = "audio:v2:me:sabr:long:251:audio/webm:128000"
    private val spec = DataSpec.Builder().setUri(Uri.parse("sabr://long")).setKey(key).build()
    private val mb = 1024 * 1024
    @After fun tearDown() { cache.release(); folder.deleteRecursively() }

    /** A stream of [data] that, like SABR, does not say its length, and counts what it serves. */
    private class Upstream(private val data: ByteArray) : DataSource {
        var served = 0L; private var at = 0; private var left = 0L; private var uri: Uri? = null
        override fun addTransferListener(transferListener: TransferListener) {}
        override fun open(dataSpec: DataSpec): Long {
            uri = dataSpec.uri; at = dataSpec.position.toInt()
            left = if (dataSpec.length == C.LENGTH_UNSET.toLong()) (data.size - at).toLong() else minOf(dataSpec.length, (data.size - at).toLong())
            return C.LENGTH_UNSET.toLong()
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left <= 0) return C.RESULT_END_OF_INPUT
            val n = minOf(length.toLong(), left).toInt(); data.copyInto(buffer, offset, at, at + n); at += n; left -= n; served += n; return n
        }
        override fun getUri() = uri
        override fun close() { uri = null }
    }

    private fun song(bytes: Int) = ByteArray(bytes) { (it * 31 + it / 7).toByte() }
    private fun DataSource.readSome(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(64 * 1024)
        while (out.size() < limit) { val n = read(buffer, 0, minOf(buffer.size.toLong(), limit - out.size()).toInt()); if (n == C.RESULT_END_OF_INPUT) break; out.write(buffer, 0, n) }
        return out.toByteArray()
    }

    @Test fun `only long cacheable songs are read in pieces, and fetched only when whole songs may load`() {
        assertTrue(longSongPieces(key, LONG_SONG_MS)); assertFalse(longSongPieces(key, LONG_SONG_MS - 1)); assertFalse(longSongPieces(null, 3_600_000))
        assertTrue(longSongFetchWanted(offered = true, playing = true, dataSaver = false, metered = false))
        assertFalse(longSongFetchWanted(offered = true, playing = true, dataSaver = true, metered = false))
        assertFalse(longSongFetchWanted(offered = true, playing = true, dataSaver = false, metered = true))
        assertFalse(longSongFetchWanted(offered = false, playing = true, dataSaver = false, metered = false))
        assertFalse(longSongFetchWanted(offered = true, playing = false, dataSaver = false, metered = false))
    }

    @Test fun `pieces read the whole song in order, and its length is learned at the end, also on a piece boundary`() {
        for (size in listOf(2_500, 3_000)) {
            cache.removeResource(key)
            val data = song(size)
            val reader = PieceReads(CacheDataSource(cache, Upstream(data)), piece = 1_000) { null }
            reader.open(spec)
            assertArrayEquals(data, reader.readSome(Long.MAX_VALUE)); reader.close()
            assertEquals(size.toLong(), ContentMetadata.getContentLength(cache.getContentMetadata(key)))
            assertTrue(cache.isCached(key, 0, size.toLong()))
        }
    }

    @Test fun `the writer skips the piece the player holds, fetches the rest once, and the player then reads it from the cache`() {
        val data = song(9 * mb)
        val playerUpstream = Upstream(data); val writerUpstream = Upstream(data)
        val player = PieceReads(CacheDataSource(cache, playerUpstream), LONG_SONG_PIECE_BYTES) { null }
        player.open(spec)
        val first = player.readSome(512L * 1024)   // the memory buffer is full here, with the first piece still open
        val wrote = fetchRest(cache, key, { CacheDataSource(cache, writerUpstream) }, spec, null, { false })
        assertEquals(8L * mb, wrote); assertEquals(8L * mb, writerUpstream.served)
        assertEquals(9L * mb, ContentMetadata.getContentLength(cache.getContentMetadata(key)))
        val rest = player.readSome(Long.MAX_VALUE); player.close()
        assertArrayEquals(data, first + rest)
        assertEquals("the player downloaded its own piece only", 1L * mb, playerUpstream.served)
        assertTrue(cache.isCached(key, 0, 9L * mb))
    }

    @Test fun `why the player reads in pieces - an open-ended reader locks the cache to the song's end`() {
        val data = song(9 * mb)
        val whole = CacheDataSource(cache, Upstream(data))
        whole.open(spec); whole.readSome(mb.toLong())
        val writerUpstream = Upstream(data)
        assertEquals(0L, fetchRest(cache, key, { CacheDataSource(cache, writerUpstream) }, spec, null, { false }))
        assertEquals(0L, writerUpstream.served)
        whole.close()
    }

    @Test fun `a stopped writer stops`() {
        val upstream = Upstream(song(9 * mb))
        assertEquals(0L, fetchRest(cache, key, { CacheDataSource(cache, upstream) }, spec, null, { true }))
        assertEquals(0L, upstream.served)
    }
}
