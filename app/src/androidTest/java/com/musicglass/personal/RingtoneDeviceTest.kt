package com.musicglass.personal

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * Phase 0 device test: verifies `ringtoneCopy()` inserts a real Opus WebM download (whole song + part)
 * and a real AAC MP4 download into `MediaStore.Audio.Media`, reads each back through MediaStore, plays
 * each for 1 s with `MediaPlayer` at volume 0, and deletes all test files afterwards.
 */
@RunWith(AndroidJUnit4::class)
class RingtoneDeviceTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun ringtoneCopyInsertsAndPlaysOpusWholeOpusPartAndAacWhole() = runBlocking {
        val store = OfflineMusicStore.get(context)
        val scope = "ringtone-phase0-device-test"
        val opusTrack = ProviderTrack("fxrtOpus001", "Opus Ringtone Test", "Fixture Artist", null, durationMs = 8_000L)
        val aacTrack = ProviderTrack("fxrtAac0001", "Aac Ringtone Test", "Fixture Artist", null, durationMs = 8_000L)
        val createdUris = mutableListOf<Uri>()
        val opusDir = store.directory(scope, opusTrack.videoId).apply { mkdirs() }
        val aacDir = store.directory(scope, aacTrack.videoId).apply { mkdirs() }
        val prefs = context.getSharedPreferences("ringtone_copies", Context.MODE_PRIVATE)
        try {
            val opusPart = File(opusDir, "source.part")
            encodeOpusWebm(opusPart, durationMs = 8_000L)
            BundleValidator.commit(opusDir, opusPart, loudnessDb = -14.0)

            val aacPart = File(aacDir, "source.part")
            encodeAacMp4(aacPart, durationMs = 8_000L)
            BundleValidator.commit(aacDir, aacPart, loudnessDb = -14.0)

            val opusWhole = ringtoneCopy(context, scope, opusTrack, cut = null).also { createdUris += it }
            verifyMediaStoreAndPlayOneSecond(opusWhole, expectedExt = setOf("ogg", "mka"))

            val opusCut = ringtoneCopy(context, scope, opusTrack, cut = RingtoneCut(1_000L, 6_000L)).also { createdUris += it }
            verifyMediaStoreAndPlayOneSecond(opusCut, expectedExt = setOf("ogg", "mka"))

            val aacWhole = ringtoneCopy(context, scope, aacTrack, cut = null).also { createdUris += it }
            verifyMediaStoreAndPlayOneSecond(aacWhole, expectedExt = setOf("m4a"))
        } finally {
            createdUris.forEach { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            prefs.edit().apply {
                prefs.all.keys.filter { it.startsWith("$scope/") }.forEach(::remove)
            }.commit()
            opusDir.deleteRecursively()
            aacDir.deleteRecursively()
        }
    }

    private fun verifyMediaStoreAndPlayOneSecond(uri: Uri, expectedExt: Set<String>) {
        var displayName: String? = null
        var mimeType: String? = null
        var isRingtone = 0
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.Audio.AudioColumns.IS_RINGTONE),
            null, null, null,
        )?.use { cursor ->
            assertTrue("inserted row must exist in MediaStore: $uri", cursor.moveToFirst())
            displayName = cursor.getString(0)
            mimeType = cursor.getString(1)
            isRingtone = cursor.getInt(2)
        }
        assertNotNull("display name", displayName)
        val ext = displayName!!.substringAfterLast('.', "").lowercase()
        assertTrue("unexpected extension '$ext' for $displayName (mime=$mimeType)", ext in expectedExt)
        assertEquals("is_ringtone flag", 1, isRingtone)

        val mp = MediaPlayer()
        try {
            mp.setDataSource(context, uri)
            mp.setVolume(0f, 0f)
            mp.prepare()
            assertTrue("playable duration > 0 ($displayName, mime=$mimeType)", mp.duration > 0)
            mp.start()
            Thread.sleep(1_000)
            assertTrue("still playing or completed cleanly ($displayName, mime=$mimeType)", mp.isPlaying || mp.currentPosition >= 500)
            mp.stop()
        } catch (e: Exception) {
            throw AssertionError("MediaPlayer failed for $displayName (mime=$mimeType, uri=$uri)", e)
        } finally {
            runCatching { mp.release() }
        }
    }

    private fun encodeOpusWebm(output: File, durationMs: Long) {
        val sampleRate = 48_000
        val channels = 1
        val totalSamples = (sampleRate * durationMs / 1_000L).toInt()
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        var writer: WebmAudioWriter? = null
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val info = MediaCodec.BufferInfo()
            var fed = 0
            var eosSent = false
            var done = false
            val chunkSamples = 960 // 20 ms at 48 kHz
            while (!done) {
                if (!eosSent) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = encoder.getInputBuffer(inIdx)!!
                        buf.clear()
                        if (fed >= totalSamples) {
                            encoder.queueInputBuffer(inIdx, 0, 0, fed * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosSent = true
                        } else {
                            val n = minOf(chunkSamples, totalSamples - fed)
                            val pcm = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until n) {
                                val s = (sin(2.0 * PI * 440.0 * (fed + i) / sampleRate) * 12000.0).toInt().toShort()
                                pcm.putShort(s)
                            }
                            buf.put(pcm.array())
                            encoder.queueInputBuffer(inIdx, 0, n * 2, fed * 1_000_000L / sampleRate, 0)
                            fed += n
                        }
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // Real YouTube WebM files store a raw 19-byte OpusHead in CodecPrivate (not Android's AOPUSHDR wrapper).
                        writer = WebmAudioWriter(output, buildOpusHead(sampleRate, channels), 3_120_000L, 80_000_000L, sampleRate, channels)
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)!!
                        if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            if (writer == null) writer = WebmAudioWriter(output, buildOpusHead(sampleRate, channels), 3_120_000L, 80_000_000L, sampleRate, channels)
                            outBuf.position(info.offset)
                            val bytes = ByteArray(info.size).also { outBuf.get(it) }
                            writer!!.write(bytes, info.size, info.presentationTimeUs)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { writer?.close() }
        }
    }

    private fun buildOpusHead(sampleRate: Int, channels: Int): ByteArray =
        ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
            .put("OpusHead".toByteArray(Charsets.US_ASCII))
            .put(1.toByte())
            .put(channels.toByte())
            .putShort(312.toShort())
            .putInt(sampleRate)
            .putShort(0.toShort())
            .put(0.toByte())
            .array()

    private fun encodeAacMp4(output: File, durationMs: Long) {
        val sampleRate = 44_100
        val channels = 1
        val totalSamples = (sampleRate * durationMs / 1_000L).toInt()
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var started = false
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val info = MediaCodec.BufferInfo()
            var fed = 0
            var eosSent = false
            var done = false
            val chunkSamples = 1024
            while (!done) {
                if (!eosSent) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = encoder.getInputBuffer(inIdx)!!
                        buf.clear()
                        if (fed >= totalSamples) {
                            encoder.queueInputBuffer(inIdx, 0, 0, fed * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosSent = true
                        } else {
                            val n = minOf(chunkSamples, totalSamples - fed)
                            val pcm = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until n) {
                                val s = (sin(2.0 * PI * 440.0 * (fed + i) / sampleRate) * 12000.0).toInt().toShort()
                                pcm.putShort(s)
                            }
                            buf.put(pcm.array())
                            encoder.queueInputBuffer(inIdx, 0, n * 2, fed * 1_000_000L / sampleRate, 0)
                            fed += n
                        }
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(encoder.outputFormat)
                        muxer.start(); started = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)!!
                        if (started && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            outBuf.position(info.offset); outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, outBuf, info)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true
                    }
                }
            }
            if (started) muxer.stop()
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { muxer.release() }
        }
    }
}
