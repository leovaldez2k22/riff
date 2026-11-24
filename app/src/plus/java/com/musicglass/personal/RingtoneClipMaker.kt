package com.musicglass.personal

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Phase 2.4 (Riff+, feature 20): Ringtone and clip maker, extending [RingtoneDialog] (Phase 0) with:
 * - Chorus-first default cut (from [SongStructure] cues or else most repeated synced lyric lines).
 * - Draggable two-handle waveform bar replacing the plain range slider.
 * - Optional fade in & out (1.5 s raised-cosine, re-encoded to AAC-LC as M4A export does).
 * - "Save a clip" via SAF (`CreateDocument`), without changing the phone's ringtone.
 */
internal const val CLIP_FADE_MS = 1_500L

/**
 * Picks a chorus-first start time for a ringtone/clip of [durationMs]:
 * 1. Highest-scoring positive-energy cue in [structure] inside `[15%, 70%]` of the song.
 * 2. Else the first start time of the most repeated normalized lyric line in synced [lyrics].
 * 3. Else null (caller falls back to [ringtoneFirstCut]).
 */
internal fun pickChorusStartMs(durationMs: Long, structure: SongStructure?, lyrics: LyricsDocument?): Long? {
    if (durationMs < RINGTONE_MIN_MS) return null
    val minStart = (durationMs * 0.15).toLong()
    val maxStart = (durationMs * 0.70).toLong().coerceAtLeast(minStart)

    structure?.cues
        ?.filter { it.atMs in minStart..maxStart && it.changeDb >= 0f }
        ?.maxByOrNull { it.score + (it.changeDb / 12f).coerceIn(0f, 0.5f) }
        ?.let { return it.atMs }

    val timed = lyrics?.lines?.filter { it.startMs in minStart..maxStart && it.text.trim().length >= 8 }.orEmpty()
    if (timed.isNotEmpty()) {
        val grouped = timed.groupBy { line ->
            line.text.lowercase().replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ").trim()
        }.filterKeys { it.length >= 8 }
        val repeated = grouped.values.filter { it.size >= 2 }
            .maxWithOrNull(compareBy<List<LyricLine>> { it.size }.thenBy { -it.first().startMs })
        repeated?.firstOrNull()?.let { return it.startMs }
    }
    return null
}

/** Builds a chorus-first [RingtoneCut] (30 s long), falling back to [ringtoneFirstCut]. */
internal fun chorusRingtoneCut(durationMs: Long, structure: SongStructure?, lyrics: LyricsDocument?): RingtoneCut? {
    val start = pickChorusStartMs(durationMs, structure, lyrics) ?: return ringtoneFirstCut(durationMs)
    return ringtoneCut(durationMs, start, start + 30_000L)
}

/**
 * Pure raised-cosine fade-in / fade-out envelope applied to interleaved 16-bit PCM [samples].
 * [fadeFrames] at both ends transitions smoothly from 0 to 1 (and 1 to 0) with zero clicks.
 */
internal fun applyClipFadePcm(samples: ShortArray, frames: Int, channels: Int, fadeFrames: Int) {
    if (frames <= 0 || channels <= 0 || fadeFrames <= 0) return
    val span = minOf(fadeFrames, frames / 2)
    if (span <= 0) return
    for (f in 0 until span) {
        val gainIn = (0.5 * (1.0 - cos(PI * f / span))).toFloat()
        val inBase = f * channels
        val outFrame = frames - 1 - f
        val outBase = outFrame * channels
        for (c in 0 until channels) {
            samples[inBase + c] = (samples[inBase + c] * gainIn).roundToInt().coerceIn(-32768, 32767).toShort()
            samples[outBase + c] = (samples[outBase + c] * gainIn).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

/** Downsamples raw audio file [source] into [bars] normalized amplitude bars (`0.05..1f`) for the waveform picker. */
internal fun computeWaveformPeaks(source: File, bars: Int = 64): FloatArray {
    val fallback = FloatArray(bars) { i -> 0.25f + 0.55f * abs(kotlin.math.sin(i * 0.37)).toFloat() }
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    return try {
        extractor.setDataSource(source.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return fallback
        val format = extractor.getTrackFormat(track)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return fallback
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else return fallback
        if (durationUs <= 0L) return fallback
        extractor.selectTrack(track)
        decoder = MediaCodec.createDecoderByType(mime).apply { configure(format, null, null, 0); start() }
        val peaks = FloatArray(bars)
        val info = MediaCodec.BufferInfo()
        // Sample 1 short packet near each bar position for fast (<150 ms) waveform rendering.
        for (b in 0 until bars) {
            val targetUs = durationUs * b / bars
            extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            decoder.flush()
            var barPeak = 0f
            var tries = 0
            while (tries++ < 4) {
                val inIdx = decoder.dequeueInputBuffer(5_000)
                if (inIdx >= 0) {
                    val buf = decoder.getInputBuffer(inIdx)!!
                    buf.clear()
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) break
                    decoder.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
                val outIdx = decoder.dequeueOutputBuffer(info, 5_000)
                if (outIdx >= 0) {
                    val out = decoder.getOutputBuffer(outIdx)!!
                    out.order(ByteOrder.LITTLE_ENDIAN)
                    out.position(info.offset)
                    val shorts = info.size / 2
                    for (s in 0 until shorts step 4) {
                        val v = abs(out.getShort(info.offset + s * 2) / 32768f)
                        if (v > barPeak) barPeak = v
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if (barPeak > 0f) break
                }
            }
            peaks[b] = barPeak
        }
        val max = peaks.maxOrNull()?.takeIf { it > 0.01f } ?: return fallback
        FloatArray(bars) { i -> (peaks[i] / max).coerceIn(0.08f, 1f) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        fallback
    } finally {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        extractor.release()
    }
}

/**
 * Cuts [cut] from [source], applies [fadeMs] raised-cosine fade-in/out to PCM, and encodes to AAC-LC MP4 (`audio/mp4`).
 * Mirrors [M4aExport]'s encoder setup so the output plays on every Android phone and ringtone picker.
 */
internal fun cutAudioWithFadeToAac(source: File, output: File, cut: RingtoneCut?, fadeMs: Long = CLIP_FADE_MS): String {
    output.delete()
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    var encoder: MediaCodec? = null
    var muxer: MediaMuxer? = null
    try {
        extractor.setDataSource(source.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw RingtoneException(RingtoneFailure.Unreadable)
        val inputFmt = extractor.getTrackFormat(track)
        val mime = inputFmt.getString(MediaFormat.KEY_MIME) ?: throw RingtoneException(RingtoneFailure.Unreadable)
        extractor.selectTrack(track)
        if (cut != null) extractor.seekTo(cut.startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        decoder = MediaCodec.createDecoderByType(mime).apply { configure(inputFmt, null, null, 0); start() }

        var rate = inputFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = inputFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val pcmOut = java.io.ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false
        while (!outDone) {
            if (!inDone) {
                val inIdx = decoder.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val buf = decoder.getInputBuffer(inIdx)!!
                    buf.clear()
                    val size = extractor.readSampleData(buf, 0)
                    val pts = extractor.sampleTime
                    if (size < 0 || (cut != null && pts > cut.endMs * 1000L)) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inDone = true
                    } else {
                        decoder.queueInputBuffer(inIdx, 0, size, pts, 0)
                        extractor.advance()
                    }
                }
            }
            val outIdx = decoder.dequeueOutputBuffer(info, 10_000)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val f = decoder.outputFormat
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
                outIdx >= 0 -> {
                    if (info.size > 0 && (cut == null || info.presentationTimeUs >= cut.startMs * 1000L)) {
                        val buf = decoder.getOutputBuffer(outIdx)!!
                        val bytes = ByteArray(info.size)
                        buf.position(info.offset); buf.get(bytes)
                        pcmOut.write(bytes)
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
        }
        val raw = pcmOut.toByteArray()
        val sampleCount = raw.size / 2
        val frames = sampleCount / channels
        if (frames <= 0) throw RingtoneException(RingtoneFailure.Unreadable)
        val samples = ShortArray(sampleCount)
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        applyClipFadePcm(samples, frames, channels, (rate * fadeMs / 1_000L).toInt())

        val encFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, M4A_CONVERT_BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
        encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start()
        }
        muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val pcmBytes = ByteArray(samples.size * 2)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)
        val frameBytes = 2 * channels
        var offset = 0
        var fedFrames = 0L
        var eosQueued = false
        var muxTrack = -1
        var muxStarted = false
        var encDone = false
        while (!encDone) {
            if (!eosQueued) {
                val inIdx = encoder.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val buf = encoder.getInputBuffer(inIdx)!!
                    buf.clear()
                    val left = pcmBytes.size - offset
                    if (left <= 0) {
                        encoder.queueInputBuffer(inIdx, 0, 0, fedFrames * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosQueued = true
                    } else {
                        val take = (minOf(buf.capacity(), left) / frameBytes) * frameBytes
                        buf.put(pcmBytes, offset, take)
                        encoder.queueInputBuffer(inIdx, 0, take, fedFrames * 1_000_000L / rate, 0)
                        offset += take
                        fedFrames += take / frameBytes
                    }
                }
            }
            val outIdx = encoder.dequeueOutputBuffer(info, 10_000)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    muxTrack = muxer.addTrack(encoder.outputFormat)
                    muxer.start(); muxStarted = true
                }
                outIdx >= 0 -> {
                    val outBuf = encoder.getOutputBuffer(outIdx)!!
                    if (muxStarted && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        outBuf.position(info.offset); outBuf.limit(info.offset + info.size)
                        muxer.writeSampleData(muxTrack, outBuf, info)
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encDone = true
                }
            }
        }
        if (muxStarted) muxer.stop()
        return "audio/mp4"
    } catch (e: RingtoneException) { throw e }
    catch (e: Exception) { throw RingtoneException(RingtoneFailure.Unreadable, e) }
    finally {
        runCatching { decoder?.stop() }; runCatching { decoder?.release() }
        runCatching { encoder?.stop() }; runCatching { encoder?.release() }
        runCatching { muxer?.release() }
        extractor.release()
    }
}

/** Interactive two-handle waveform bar for choosing [cut] inside [durationMs]. */
@Composable internal fun WaveformRangeBar(
    peaks: FloatArray,
    durationMs: Long,
    cut: RingtoneCut,
    onCutChange: (RingtoneCut) -> Unit,
    onDragFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draggingStart by remember { mutableStateOf<Boolean?>(null) }
    Box(
        modifier
            .fillMaxWidth()
            .height(RiffRingtone.waveformHeight)
            .testTag("ringtone_waveform")
            .pointerInput(durationMs, cut) {
                detectHorizontalDragGestures(
                    onDragStart = { pos ->
                        val startX = (cut.startMs.toFloat() / durationMs.coerceAtLeast(1L)) * size.width
                        val endX = (cut.endMs.toFloat() / durationMs.coerceAtLeast(1L)) * size.width
                        draggingStart = abs(pos.x - startX) <= abs(pos.x - endX)
                    },
                    onDragEnd = { draggingStart = null; onDragFinished() },
                    onDragCancel = { draggingStart = null; onDragFinished() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val ms = ((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * durationMs).toLong()
                        val updated = if (draggingStart == true) {
                            ringtoneCut(durationMs, ms, cut.endMs.coerceIn(ms + RINGTONE_MIN_MS, ms + RINGTONE_MAX_PART_MS))
                        } else {
                            ringtoneCut(durationMs, cut.startMs.coerceIn(ms - RINGTONE_MAX_PART_MS, ms - RINGTONE_MIN_MS), ms)
                        }
                        if (updated != null) onCutChange(updated)
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val count = peaks.size.coerceAtLeast(1)
            val gap = RiffRingtone.barGap.toPx()
            val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
            val startFrac = (cut.startMs.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val endFrac = (cut.endMs.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(startFrac, 1f)
            for (i in 0 until count) {
                val frac = (i + 0.5f) / count
                val inside = frac in startFrac..endFrac
                val h = (peaks[i] * size.height * 0.84f).coerceAtLeast(4f)
                val x = i * (barW + gap)
                val y = (size.height - h) / 2f
                drawRoundRect(
                    color = if (inside) Pink else White.copy(alpha = 0.28f),
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
            val handleW = RiffRingtone.handleWidth.toPx()
            val sx = (startFrac * size.width).coerceIn(0f, size.width - handleW)
            val ex = (endFrac * size.width).coerceIn(0f, size.width - handleW)
            drawRoundRect(White, Offset(sx, 0f), Size(handleW, size.height), CornerRadius(handleW / 2f, handleW / 2f))
            drawRoundRect(White, Offset(ex, 0f), Size(handleW, size.height), CornerRadius(handleW / 2f, handleW / 2f))
        }
    }
}

/**
 * Riff+ ringtone & clip maker dialog (Phase 2.4): starts on the chorus, shows a two-handle waveform, offers
 * optional fade-in/out (AAC), and supports both Set as ringtone and Save a clip.
 */
@Composable internal fun PlusRingtoneDialog(track: ProviderTrack, scopeKey: String, durationMs: Long,
    onDismiss: () -> Unit, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialCut = remember(track.videoId, durationMs) {
        val structure = SongStructureStore.get(context).read("yt:${track.videoId}")
        chorusRingtoneCut(durationMs, structure, lyrics = null)
    }
    var whole by remember { mutableStateOf(initialCut == null) }
    var cut by remember { mutableStateOf(initialCut) }
    var fade by remember { mutableStateOf(false) }
    var peaks by remember(track.videoId) { mutableStateOf(FloatArray(64) { 0.4f }) }
    var busy by remember { mutableStateOf(false) }
    var waitingForAccess by remember { mutableStateOf(false) }
    val preview = remember { mutableStateOf<MediaPlayer?>(null) }
    fun stopPreview() { preview.value?.let { runCatching { it.stop() }; it.release() }; preview.value = null }
    DisposableEffect(Unit) { onDispose { stopPreview() } }

    LaunchedEffect(track.videoId, scopeKey) {
        val loaded = withContext(Dispatchers.IO) {
            val file = OfflineMusicStore.get(context).audio(scopeKey, track.videoId) ?: return@withContext null
            computeWaveformPeaks(file)
        }
        if (loaded != null) peaks = loaded
    }

    val saveClipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { destUri: Uri? ->
        if (destUri == null) return@rememberLauncherForActivityResult
        busy = true; stopPreview()
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val source = OfflineMusicStore.get(context).audio(scopeKey, track.videoId) ?: return@withContext false
                val staged = File(context.cacheDir, "clip.part")
                try {
                    val chosenCut = if (whole) null else cut
                    if (fade) cutAudioWithFadeToAac(source, staged, chosenCut) else cutAudio(source, staged, chosenCut)
                    context.contentResolver.openOutputStream(destUri, "w")?.use { out ->
                        staged.inputStream().use { it.copyTo(out) }
                    } != null
                } catch (_: Exception) { false } finally { staged.delete() }
            }
            busy = false
            uiHaptic(if (ok) HapticCue.Confirm else HapticCue.Reject)
            onNotice(string(if (ok) R.string.clip_saved else R.string.clip_save_failed))
            if (ok) onDismiss()
        }
    }

    fun setRingtone() {
        if (!canSetRingtone(context)) { waitingForAccess = true; return }
        busy = true; stopPreview()
        scope.launch {
            var failure: RingtoneFailure? = null
            val result = try {
                val chosenCut = if (whole) null else cut
                val uri = if (fade) {
                    withContext(Dispatchers.IO) {
                        val source = OfflineMusicStore.get(context).audio(scopeKey, track.videoId)
                            ?: throw RingtoneException(RingtoneFailure.NotDownloaded)
                        val staged = File(context.cacheDir, "ringtone_fade.part")
                        try {
                            cutAudioWithFadeToAac(source, staged, chosenCut)
                            insertStagedRingtone(context, staged, track, chosenCut, "audio/mp4")
                        } finally { staged.delete() }
                    }
                } else ringtoneCopy(context, scopeKey, track, chosenCut)
                applyRingtone(context, uri)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val reason = ringtoneFailureOf(e)
                failure = reason
                runCatching { PlaybackEventLog(context).append("ringtone_failed reason=${reason.wire}") }
                null
            }
            busy = false
            when (result) {
                true -> { uiHaptic(HapticCue.Confirm); onNotice(string(R.string.ringtone_set, track.title)); onDismiss() }
                false -> { uiHaptic(HapticCue.Reject); onNotice(string(R.string.ringtone_not_set)) }
                null -> { uiHaptic(HapticCue.Reject); onNotice(string(ringtoneFailureMessage(failure ?: RingtoneFailure.NotWritable))) }
            }
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && waitingForAccess && canSetRingtone(context)) {
                waitingForAccess = false; setRingtone()
            }
        }
        lifecycle.addObserver(observer); onDispose { lifecycle.removeObserver(observer) }
    }

    FrostedAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(string(R.string.ringtone_title)) },
        text = {
            Column(Modifier.testTag("ringtone_dialog"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                if (waitingForAccess) {
                    Text(string(R.string.ringtone_access_needed))
                    TextButton({ runCatching { context.startActivity(ringtoneAccessIntent(context)) } },
                        modifier = Modifier.testTag("ringtone_open_access")) { Text(string(R.string.ringtone_open_access)) }
                    return@Column
                }
                if (initialCut != null) {
                    GlassSegmented(listOf(string(R.string.ringtone_whole), string(R.string.ringtone_part)), if (whole) 0 else 1,
                        { whole = it == 0; stopPreview() }, "ringtone_choice")
                }
                if (!whole) cut?.let { c ->
                    Text(string(R.string.ringtone_part_range, clipClock(c.startMs), clipClock(c.endMs), c.lengthMs / 1000),
                        color = Muted, modifier = Modifier.testTag("ringtone_range"))
                    WaveformRangeBar(peaks, durationMs, c, onCutChange = { cut = it }, onDragFinished = { stopPreview() })
                    Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        TextButton(enabled = !busy, modifier = Modifier.testTag("ringtone_preview"), onClick = {
                            if (preview.value != null) { stopPreview(); return@TextButton }
                            scope.launch {
                                val mp = withContext(Dispatchers.IO) {
                                    val file = OfflineMusicStore.get(context).audio(scopeKey, track.videoId) ?: return@withContext null
                                    val player = MediaPlayer()
                                    try {
                                        player.setDataSource(file.absolutePath); player.prepare(); player.seekTo(c.startMs.toInt()); player.start(); player
                                    } catch (_: Exception) { runCatching { player.release() }; null }
                                } ?: return@launch
                                if (busy || whole) { runCatching { mp.stop() }; runCatching { mp.release() }; return@launch }
                                stopPreview(); preview.value = mp
                                kotlinx.coroutines.delay(c.lengthMs)
                                if (preview.value === mp) stopPreview()
                            }
                        }) { Text(string(if (preview.value != null) R.string.ringtone_stop_preview else R.string.ringtone_preview)) }
                    }
                }
                SettingsToggleRow(string(R.string.clip_fade_toggle), fade, { fade = it }, Icons.Rounded.GraphicEq, "ringtone_fade_toggle")
                if (fade) Text(string(R.string.clip_fade_note), color = Muted, fontSize = RiffType.detail)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                TextButton(enabled = !busy && !waitingForAccess, modifier = Modifier.testTag("ringtone_save_clip"), onClick = {
                    uiHaptic()
                    val name = ringtoneFileName(track.title, track.artist, if (whole) null else cut, "m4a")
                    saveClipLauncher.launch(name)
                }) { Text(string(R.string.clip_save_button)) }
                TextButton(enabled = !busy && !waitingForAccess, modifier = Modifier.testTag("ringtone_set"),
                    onClick = { uiHaptic(); setRingtone() }) { Text(string(R.string.ringtone_set_button), color = Pink) }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(string(R.string.cancel)) } },
    )
}

private fun insertStagedRingtone(context: Context, staged: File, track: ProviderTrack, cut: RingtoneCut?, mime: String): Uri {
    val resolver = context.contentResolver
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, ringtoneFileName(track.title, track.artist, cut, ringtoneExtension(mime)))
        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_RINGTONES + "/Riff")
        put(android.provider.MediaStore.Audio.AudioColumns.IS_RINGTONE, 1)
        put(android.provider.MediaStore.Audio.AudioColumns.IS_MUSIC, 0)
        put(android.provider.MediaStore.MediaColumns.TITLE, track.title.take(200))
        put(android.provider.MediaStore.Audio.AudioColumns.ARTIST, track.artist.take(200))
        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        ?: throw RingtoneException(RingtoneFailure.RefusedByAndroid)
    try {
        val out = resolver.openOutputStream(uri, "w") ?: throw RingtoneException(RingtoneFailure.NotWritable)
        out.use { stream -> staged.inputStream().use { it.copyTo(stream) } }
        resolver.update(uri, android.content.ContentValues().apply { put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw if (e is RingtoneException) e else RingtoneException(ringtoneFailureOf(e), e)
    }
    return uri
}

private fun clipClock(ms: Long) = "${ms / 60000}:${((ms / 1000) % 60).toString().padStart(2, '0')}"
