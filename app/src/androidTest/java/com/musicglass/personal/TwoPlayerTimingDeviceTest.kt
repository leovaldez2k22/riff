package com.musicglass.personal

import android.content.Context
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automix plan 4.1, section 8.2's measures 1 and 3 (debug only, nothing ships). Two players built like the app's (the
 * booster, then the sink) play the same click track, the main one's clicks on the left and the tail's on the right (see
 * [clickTrack]), so a recording of the phone's output (measure 2, the owner's loopback) can be laid against this log.
 *
 * Each player's AudioTrack is a [ProbeTrack] that counts the frames written to it; a stage before Sonic marks, at each
 * flush (a seek, or a speed change, which Media3 1.11 applies by draining and flushing the stages), how many frames
 * had been written and where in the song the next one is. The track's own timestamp (frame at a time, ±1 ms by the
 * CDD) then says which song place is being heard at any moment, without the player's position estimate. Every 100 ms
 * the log has the true offset between the players and the one their reported positions give.
 *
 * Arguments: `-e minutes 10`; `-e steer true` (section 8.2's measure 3: a proportional controller on the tail's speed,
 * ±0.5 % at most, once a second); `-e seeks true` (every 8 s the main player seeks to the tail's reported place, as a
 * blend's handover does, and the reported and the true offset 500 ms after it plays are compared: 3.4's spread);
 * `-e audible true` lets it play at a volume above 0, only for the owner's loopback. `-e zero_ok true` accepts volume 0
 * without Android's mute flag (owner, 20 Nov: this phone does not set it at 0). Results in `files/sync-probe.txt`.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class, androidx.media3.common.util.ExperimentalApi::class])
class TwoPlayerTimingDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val out = File(context.filesDir, "sync-probe.txt")
    private fun log(line: String) { Log.i("SyncProbe", line); out.appendText(line + "\n") }

    @Test fun measure() = runBlocking {
        val minutes = args.getString("minutes")?.toDoubleOrNull() ?: 10.0
        val steer = args.getString("steer") == "true"
        val seeks = args.getString("seeks") == "true"
        val audio = context.getSystemService(AudioManager::class.java)
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC); val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        // Media stays at 0 and muted unless the owner has set up the loopback and asked for sound.
        assertTrue("media volume $volume muted $muted: set it to 0 and muted first", args.getString("audible") == "true" || (volume == 0 && (muted || args.getString("zero_ok") == "true")))
        val activity = instrumentation.startActivitySync(android.content.Intent(context, FeatureTestActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.runOnMainSync { activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        out.delete()
        val lengthS = (minutes * 60 + 40).toInt()
        val left = clickTrack(File(context.cacheDir, "timing-left2k-$lengthS.wav"), lengthS, 0)
        val right = clickTrack(File(context.cacheDir, "timing-right6k-$lengthS.wav"), lengthS, 1)
        val mainProbe = OutputProbe(); val tailProbe = OutputProbe()
        lateinit var main: ExoPlayer; lateinit var tail: ExoPlayer
        withContext(Dispatchers.Main) {
            main = probedPlayer(mainProbe); tail = probedPlayer(tailProbe)
            main.setMediaItem(MediaItem.fromUri(left.toURI().toString())); tail.setMediaItem(MediaItem.fromUri(right.toURI().toString()))
            main.prepare(); tail.prepare()
        }
        suspend fun onMain(block: () -> Unit) = withContext(Dispatchers.Main) { block() }
        val samples = ArrayList<Sample>()
        val seekErrors = ArrayList<LongArray>()
        try {
            withTimeout(30_000) { while (withContext(Dispatchers.Main) { main.playbackState != Player.STATE_READY || tail.playbackState != Player.STATE_READY }) delay(20) }
            onMain { main.play(); tail.play() }
            log("sync_probe_start minutes=$minutes steer=$steer seeks=$seeks volume=$volume muted=$muted rate=$CLICK_RATE")
            delay(3_000)
            // Coarse alignment by seeks on the true offset, as the app's alignment does by its reported one.
            repeat(4) {
                val now = read(main, tail, mainProbe, tailProbe) ?: return@repeat
                log("sync_probe_align offset_us=${now.trueUs} reported_us=${now.reportedUs}")
                if (abs(now.trueUs) < 20_000) return@repeat
                onMain { tail.seekTo(tail.currentPosition + now.trueUs / 1_000) }
                delay(2_500)
            }
            val started = System.nanoTime(); var nextSteer = started; var nextSeek = started + 8_000_000_000L
            var speed = 1f
            while (System.nanoTime() - started < (minutes * 60e9).toLong()) {
                val now = read(main, tail, mainProbe, tailProbe)
                if (now != null) {
                    samples += now
                    log("sync_probe t_ms=${(System.nanoTime() - started) / 1_000_000} offset_us=${now.trueUs} reported_us=${now.reportedUs} " +
                        "main_ts_age_ms=${now.mainAgeMs} tail_ts_age_ms=${now.tailAgeMs} speed=$speed")
                }
                if (steer && now != null && System.nanoTime() >= nextSteer) {
                    nextSteer += 1_000_000_000L
                    // Positive: the main player is ahead, so the tail speeds up.
                    speed = (1 + (STEER_GAIN_PER_MS * now.trueUs / 1_000.0).coerceIn(-STEER_MAX, STEER_MAX)).toFloat()
                    tailProbe.speed = speed
                    onMain { tail.playbackParameters = PlaybackParameters(speed) }
                }
                if (seeks && System.nanoTime() >= nextSeek) {
                    nextSeek += 8_000_000_000L
                    onMain { main.seekTo(tail.currentPosition) }
                    withTimeout(5_000) { while (withContext(Dispatchers.Main) { !main.isPlaying }) delay(5) }
                    delay(500)
                    read(main, tail, mainProbe, tailProbe)?.let {
                        seekErrors += longArrayOf(it.trueUs, it.reportedUs)
                        log("seek_probe true_us=${it.trueUs} reported_us=${it.reportedUs} err_us=${it.reportedUs - it.trueUs}")
                    }
                    // A seek is no sample of steady playback: the controller and the windows skip the next second.
                    delay(1_000); nextSteer = System.nanoTime(); continue
                }
                delay(100)
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { main.release(); tail.release() }
            instrumentation.runOnMainSync { activity.finish() }
        }
        summarise(samples, seekErrors)
        log("sync_probe_tracks main_flushes=${mainProbe.flushes} tail_flushes=${tailProbe.flushes} main_marks=${mainProbe.marksSeen} tail_marks=${tailProbe.marksSeen}")
        assertTrue("the probe read no timestamps (${samples.size} samples)", samples.size > minutes * 60 * 5)
    }

    private fun summarise(samples: List<Sample>, seekErrors: List<LongArray>) {
        fun pct(values: List<Long>, p: Double) = values.sorted().let { if (it.isEmpty()) 0 else it[((it.size - 1) * p).roundToLong().toInt()] }
        val trueMs = samples.map { abs(it.trueUs) / 1_000 }
        val noise = samples.map { (it.reportedUs - it.trueUs) / 1_000 }
        // Gate G1: within 15 ms for 95 % of every 16 s window.
        val windows = samples.groupBy { it.atNs / 16_000_000_000L }.values.filter { it.size >= 100 }
        val passing = windows.count { w -> w.count { abs(it.trueUs) <= 15_000 } >= .95 * w.size }
        log("sync_probe_summary samples=${samples.size} true_abs_ms_p50=${pct(trueMs, .5)} p95=${pct(trueMs, .95)} max=${trueMs.maxOrNull()} " +
            "windows_16s=${windows.size} within_15ms_95pct=$passing reported_minus_true_ms_p5=${pct(noise, .05)} p25=${pct(noise, .25)} " +
            "p50=${pct(noise, .5)} p75=${pct(noise, .75)} p95=${pct(noise, .95)}")
        if (seekErrors.isNotEmpty()) {
            val err = seekErrors.map { (it[1] - it[0]) / 1_000 }; val real = seekErrors.map { it[0] / 1_000 }
            log("seek_probe_summary seeks=${seekErrors.size} reported_minus_true_ms_p5=${pct(err, .05)} p25=${pct(err, .25)} p50=${pct(err, .5)} " +
                "p75=${pct(err, .75)} p95=${pct(err, .95)} true_ms_p25=${pct(real, .25)} p50=${pct(real, .5)} p75=${pct(real, .75)}")
        }
    }

    private class Sample(val atNs: Long, val trueUs: Long, val reportedUs: Long, val mainAgeMs: Long, val tailAgeMs: Long)

    /** Both players' heard places at one moment, and their reported positions read on the player's thread. */
    private suspend fun read(main: ExoPlayer, tail: ExoPlayer, mainProbe: OutputProbe, tailProbe: OutputProbe): Sample? =
        withContext(Dispatchers.Main) {
            val at = System.nanoTime()
            val reported = (main.currentPosition - tail.currentPosition) * 1_000
            val m = mainProbe.heardUs(at) ?: return@withContext null
            val t = tailProbe.heardUs(at) ?: return@withContext null
            Sample(at, m.first - t.first, reported, m.second, t.second)
        }

    private fun probedPlayer(probe: OutputProbe): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(VolumeBoostProcessor(), probe.stage))
                    .setEnableFloatOutput(false)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioTrackProvider(probe.provider).build()
        }
        return ExoPlayer.Builder(context, renderers).experimentalSetDynamicSchedulingEnabled(false).build()
    }
}

/**
 * A 16-bit stereo WAV with a 3 ms tone burst every 500 ms in one channel, made once and kept in the cache. The main
 * player's bursts are 2 kHz on the left, the tail's 6 kHz on the right, so a cable (by channel) or a microphone
 * (by pitch) can tell them apart.
 */
internal fun clickTrack(file: File, seconds: Int, channel: Int): File {
    val frames = CLICK_RATE * seconds; val bytes = frames * 4
    if (file.length() == 44L + bytes) return file
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2)
        .putInt(CLICK_RATE).putInt(CLICK_RATE * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(bytes)
    file.outputStream().buffered(1 shl 20).use { stream ->
        stream.write(header.array())
        val second = ByteBuffer.allocate(CLICK_RATE * 4).order(ByteOrder.LITTLE_ENDIAN)
        val burst = CLICK_RATE * 3 / 1_000; val hz = if (channel == 0) 2_000.0 else 6_000.0
        for (i in 0 until CLICK_RATE) {
            val k = i % (CLICK_RATE / 2)
            val value = if (k >= burst) 0 else (16_000 * Math.sin(2 * Math.PI * hz * k / CLICK_RATE) *
                .5 * (1 - Math.cos(2 * Math.PI * k / burst))).toInt().toShort()
            second.putShort(if (channel == 0) value else 0).putShort(if (channel == 1) value else 0)
        }
        repeat(seconds) { stream.write(second.array()) }
    }
    return file
}

/** Sample [k] after a burst's start in [channel]'s click track: 3 ms of 2 kHz (left) or 6 kHz (right) under a Hann window. */
internal fun clickSample(k: Int, channel: Int): Short {
    val burst = CLICK_RATE * 3 / 1_000; val hz = if (channel == 0) 2_000.0 else 6_000.0
    if (k >= burst) return 0
    return (16_000 * Math.sin(2 * Math.PI * hz * k / CLICK_RATE) * .5 * (1 - Math.cos(2 * Math.PI * k / burst))).toInt().toShort()
}

/** Frames written to the track; flushes, which reset its frame count, are reported to the probe. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
private class ProbeTrack(attributes: android.media.AudioAttributes, format: android.media.AudioFormat, size: Int, session: Int,
    val frameBytes: Int, val rate: Int, private val probe: OutputProbe) : AudioTrack(attributes, format, size, MODE_STREAM, session) {
    @Volatile var written = 0L
    override fun write(audioData: ByteBuffer, sizeInBytes: Int, writeMode: Int): Int =
        super.write(audioData, sizeInBytes, writeMode).also { if (it > 0) written += it / frameBytes }
    override fun write(audioData: ByteBuffer, sizeInBytes: Int, writeMode: Int, timestamp: Long): Int =
        super.write(audioData, sizeInBytes, writeMode, timestamp).also { if (it > 0) written += it / frameBytes }
    override fun flush() { super.flush(); probe.trackFlushed(this) }
}

/**
 * One player's heard place. A mark is (frames written when the stages were flushed, the song's place of the next frame,
 * the speed after the flush); the track's timestamp gives the frame being heard now, and the last mark before it its
 * place in the song.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
private class OutputProbe {
    @Volatile var track: ProbeTrack? = null
    @Volatile var speed = 1f
    @Volatile var flushes = 0; @Volatile var marksSeen = 0
    private val marks = ArrayList<DoubleArray>()
    private val stamp = AudioTimestamp()

    val provider = DefaultAudioSink.AudioTrackProvider { config, attributes, session, _ ->
        val bytes = Util.getPcmFrameSize(config.encoding, Integer.bitCount(config.channelConfig))
        ProbeTrack(attributes.getPlatformAudioAttributes(), Util.getAudioFormat(config.sampleRate, config.channelConfig, config.encoding),
            config.bufferSize, session, bytes, config.sampleRate, this).also { synchronized(this) { newTrack(it) } }
    }

    val stage = object : BaseAudioProcessor() {
        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat) = inputAudioFormat
        override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) { mark(streamMetadata.positionOffsetUs) }
        override fun queueInput(inputBuffer: ByteBuffer) {
            if (!inputBuffer.hasRemaining()) return
            val output = replaceOutputBuffer(inputBuffer.remaining()); output.put(inputBuffer).flip()
        }
    }

    @Synchronized fun mark(songUs: Long) {
        val t = track ?: return
        if (songUs == C.TIME_UNSET) return
        marksSeen++
        marks += doubleArrayOf(t.written.toDouble(), songUs.toDouble(), speed.toDouble())
        if (marks.size > 64) marks.removeAt(0)
    }

    /**
     * Media3 1.11 releases the track at a seek and makes the next one at its next write, so the seek's mark is taken
     * against the old track: marks after the old track's last frame carry over to the new one's frame 0.
     */
    @Synchronized private fun newTrack(t: ProbeTrack) {
        val old = track
        val kept = if (old == null) emptyList() else marks.filter { it[0] >= old.written }.map { doubleArrayOf(0.0, it[1], it[2]) }
        marks.clear(); marks += kept
        track = t
    }

    /** The track's count went back to 0: marks with frames written after them are gone; later ones start at 0. */
    @Synchronized fun trackFlushed(t: ProbeTrack) {
        if (t !== track) return // an old track flushed on its way out (release)
        flushes++
        val at = t.written.toDouble()
        val kept = marks.filter { it[0] >= at }.map { doubleArrayOf(0.0, it[1], it[2]) }
        marks.clear(); marks += kept
        t.written = 0
    }

    /** The song's place heard at [atNs] (System.nanoTime), in µs, and how old the timestamp is, in ms. */
    @Synchronized fun heardUs(atNs: Long): Pair<Long, Long>? {
        val t = track ?: return null
        if (t.playState != AudioTrack.PLAYSTATE_PLAYING || !t.getTimestamp(stamp)) return null
        val frame = stamp.framePosition + (atNs - stamp.nanoTime) * t.rate / 1e9
        val mark = marks.lastOrNull { it[0] <= frame } ?: return null
        val us = mark[1] + (frame - mark[0]) * 1e6 / t.rate * mark[2]
        return us.roundToLong() to (atNs - stamp.nanoTime) / 1_000_000
    }
}

internal const val CLICK_RATE = 24_000
/** Measure 3's controller: the tail's speed moves 0.03 % for each millisecond it is behind, at most 0.5 % either way. */
private const val STEER_GAIN_PER_MS = .0003
private const val STEER_MAX = .005
