package com.musicglass.desktop

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** PLAN.md Task 2.2: a queue sync re-reads a local file only when it may have changed. */
class DurableAudioSourceTest {
    private val directory = Files.createTempDirectory("riff durable source").toFile()
    private val file = File(directory, "song.flac").apply { writeBytes(ByteArray(200_000) { (it % 251).toByte() }) }
    private val opens = AtomicInteger()
    private val counting: (String, DurableAudioSource?) -> DurableAudioSource = { key, prior ->
        describeAudioSource(key, prior) { opens.incrementAndGet(); it.inputStream() }
    }

    @AfterTest fun cleanUp() { directory.deleteRecursively() }

    /** What DesktopHost does for one source on each sync: trusted once this process has hashed it. */
    private fun syncs(count: Int, start: DurableAudioSource?, trustedAtStart: Boolean): DurableAudioSource? {
        var descriptor = start; var trusted = trustedAtStart
        repeat(count) { descriptor = syncedAudioSource(file.path, descriptor, trusted, counting); trusted = true }
        return descriptor
    }

    @Test
    fun aHundredSyncsReadTheFileOnce() {
        val imported = describeAudioSource(file.path) { opens.incrementAndGet(); it.inputStream() }
        assertEquals(1, opens.get())
        assertEquals(imported, syncs(100, imported, trustedAtStart = true))
        assertEquals(1, opens.get(), "unchanged file was read again")
    }

    @Test
    fun touchingTheFileForcesARehashButIsNotAChange() {
        val imported = describeAudioSource(file.path)
        val touched = imported as DurableAudioSource.Local
        assertTrue(file.setLastModified(touched.modified + 60_000))
        val after = syncs(1, imported, trustedAtStart = true) as DurableAudioSource.Local
        assertEquals(1, opens.get(), "a new modified time must re-hash")
        assertEquals(touched.sha256, after.sha256)
        assertEquals(touched.modified + 60_000, after.modified)
        syncs(5, after, trustedAtStart = true)
        assertEquals(1, opens.get(), "after the re-hash the new time is trusted")
    }

    @Test
    fun changingTheSizeRaisesTheExistingError() {
        val imported = describeAudioSource(file.path)
        file.appendBytes(byteArrayOf(1, 2, 3))
        val error = assertFailsWith<IllegalStateException> { syncs(1, imported, trustedAtStart = true) }
        assertEquals("Audio file changed since import; remove and import it again", error.message)
    }

    @Test
    fun sameSizeAndTimeButNewContentIsCaughtWhenNotTrusted() {
        // A restored session's descriptors were not hashed by this process: the first sync verifies in full.
        val imported = describeAudioSource(file.path) as DurableAudioSource.Local
        file.writeBytes(ByteArray(200_000) { (it % 13).toByte() })
        assertTrue(file.setLastModified(imported.modified))
        assertFailsWith<IllegalStateException> { syncs(1, imported, trustedAtStart = false) }
        assertEquals(1, opens.get())
    }

    @Test
    fun untrustedPriorIsHashedEveryTimeUntilVerified() {
        val restored = describeAudioSource(file.path)
        assertEquals(restored, syncs(3, restored, trustedAtStart = false))
        assertEquals(1, opens.get(), "only the first, untrusted sync reads the file")
    }

    @Test
    fun aPriorForAnotherFileIsNotReused() {
        val other = File(directory, "other.flac").apply { writeBytes(file.readBytes()); setLastModified(file.lastModified()) }
        val otherDescriptor = describeAudioSource(other.path)
        val described = describeAudioSource(file.path, otherDescriptor) { opens.incrementAndGet(); it.inputStream() }
        assertEquals(1, opens.get())
        assertEquals(file.canonicalPath, described.key)
    }

    @Test
    fun providerSourcesAreUnchanged() {
        val provider = describeAudioSource("youtube:dQw4w9WgXcQ")
        assertEquals(DurableAudioSource.Provider("youtube:dQw4w9WgXcQ"), provider)
        assertEquals(provider, syncedAudioSource("youtube:dQw4w9WgXcQ", provider, true, counting))
        assertEquals(0, opens.get())
    }
}
