package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

/** Feature 9 (owner, Q9) & Phase 0: cut bounds, file names, MediaStore-accepted MIME table, and failure mapping. */
class RingtoneTest {
    @Test fun aPartStaysInsideTheSongAndIsFiveToSixtySeconds() {
        assertNull(ringtoneCut(4_000, 0, 4_000))
        assertEquals(RingtoneCut(0, 5_000), ringtoneCut(5_000, 0, 1_000))
        assertEquals(RingtoneCut(10_000, 70_000), ringtoneCut(200_000, 10_000, 190_000))
        assertEquals(RingtoneCut(195_000, 200_000), ringtoneCut(200_000, 199_000, 400_000))
        assertEquals(RingtoneCut(0, 5_000), ringtoneCut(200_000, -50, 10))
        assertEquals(RingtoneCut(30_000, 60_000), ringtoneFirstCut(200_000))
        assertEquals(RingtoneCut(0, 30_000), ringtoneFirstCut(40_000))
        assertEquals(RingtoneCut(0, 20_000), ringtoneFirstCut(20_000))
    }

    @Test fun theCopyIsNamedAfterTheSongAndUsesOnlyMediaStoreAcceptedTypes() {
        assertEquals("First Light - Fixture Band.m4a", ringtoneFileName("First Light", "Fixture Band", null, "m4a"))
        assertEquals("A B - C (30s).ogg", ringtoneFileName("A/B", "C", RingtoneCut(30_000, 60_000), "ogg"))
        assertEquals("Riff ringtone.m4a", ringtoneFileName("", " ", null, "m4a"))

        // Phase 0: MediaStore.Audio.Media rejects audio/webm; only accepted audio MIME types may be returned.
        val webmMime = ringtoneMime("webm")
        val mp4Mime = ringtoneMime("mp4")
        assertEquals("audio/ogg", webmMime)
        assertEquals("audio/mp4", mp4Mime)
        assertNull(ringtoneMime(null))
        assertTrue(webmMime in RINGTONE_MEDIASTORE_MIMES)
        assertTrue(mp4Mime in RINGTONE_MEDIASTORE_MIMES)
        assertFalse("audio/webm" in RINGTONE_MEDIASTORE_MIMES)
        assertEquals("ogg", ringtoneExtension("audio/ogg"))
        assertEquals("mka", ringtoneExtension("audio/x-matroska"))
        assertEquals("m4a", ringtoneExtension("audio/mp4"))

        val unknown = File.createTempFile("ringtone", ".bin").apply { writeBytes(ByteArray(32)); deleteOnExit() }
        val thrown = assertThrows(RingtoneException::class.java) { cutAudio(unknown, File(unknown.parentFile, "out.part"), null) }
        assertEquals(RingtoneFailure.Unreadable, thrown.reason)
    }

    @Test fun failureMappingUsesFreeSpaceMessageOnlyForRealOutOfSpace() {
        assertEquals(RingtoneFailure.NotDownloaded, ringtoneFailureOf(RingtoneException(RingtoneFailure.NotDownloaded)))
        assertEquals(RingtoneFailure.Unreadable, ringtoneFailureOf(RingtoneException(RingtoneFailure.Unreadable)))
        assertEquals(RingtoneFailure.RefusedByAndroid, ringtoneFailureOf(IllegalArgumentException("Unsupported MIME type audio/webm")))
        assertEquals(RingtoneFailure.RefusedByAndroid, ringtoneFailureOf(SecurityException("denied")))
        assertEquals(RingtoneFailure.NoSpace, ringtoneFailureOf(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(RingtoneFailure.NoSpace, ringtoneFailureOf(IOException("io"), availableBytes = 100L, requiredBytes = 500L))
        assertEquals(RingtoneFailure.NotWritable, ringtoneFailureOf(IOException("stream closed"), availableBytes = 10_000L, requiredBytes = 500L))

        assertEquals(R.string.ringtone_not_copied, ringtoneFailureMessage(RingtoneFailure.NoSpace))
        for (other in RingtoneFailure.entries.filter { it != RingtoneFailure.NoSpace }) {
            assertEquals(other.wire, R.string.ringtone_save_failed, ringtoneFailureMessage(other))
        }
    }
}
