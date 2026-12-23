package com.musicglass.personal

import kotlin.math.pow

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The one place a player's samples are scaled: the booster's gain (1 to 3) times the track's normalization
 * gain ([trim], at most 1), each change ramped over 30 ms, times a blend's [lane] (Automix plan 3.1: the gain law and
 * the loudness trim, read at the song's own position). Both channels use the same gain for each PCM frame.
 *
 * Q18-092: a boosted frame that would pass full scale is turned down just enough by a limiter, which lets go over
 * 100 ms; everything below full scale is scaled exactly. (Before, a soft knee bent every peak above 80 % of full
 * scale, which audibly changed loud music.) The samples stay 16-bit: with float output on, Media3 1.11.1's audio sink
 * leaves the app's processors out of the chain for high-resolution PCM, so Boost and Normalize would stop working.
 */
internal class PcmVolumeBoost {
    @Volatile var targetGain = 1f
        set(value) { field = if (value.isFinite()) value.coerceIn(1f, 3f) else 1f }
    /** Normalize volume: a static gain for the track this player is playing. Only ever turns down. */
    @Volatile var trim = 1f
        set(value) { field = if (value.isFinite()) value.coerceIn(NORMALIZE_MIN_GAIN, 1f) else 1f }
    /**
     * Automix plan 3.1: this player's blend lane, read now, at the position counted from the last flush; null outside
     * a blend. Taken away, the gain it had glides back to 1 over the usual 30 ms.
     */
    @Volatile var lane: BlendLanes? = null
    /**
     * 3.1: a lane for the song a seek is about to start (the incoming one): it takes over at the next flush, where the
     * position is that song's. Until then this player is silent, so nothing of what it played before is heard with
     * the new song's level; if no flush comes within [ARMED_SILENCE_S], the lane starts as if one had, at its start.
     */
    @Volatile private var armed: BlendLanes? = null
    /** 4.2: with one output the frames before the seek's flush are the outgoing song's, still heard: not silenced. */
    @Volatile private var armedSilent = true
    fun arm(lane: BlendLanes?, silent: Boolean = true) { armedSilent = silent; armed = lane; if (lane == null) this.lane = null }
    private var gain = 1f
    /** The limiter's own gain: 1 when it is not acting. */
    private var limit = 1f
    /** Where the next frame is in the song, from the position the last flush gave. */
    private var positionUs = 0.0
    /** The lane read last, and the gain it gave: folded into [gain] when the lane goes, so nothing jumps. */
    private var applied: BlendLanes? = null
    private var laneGain = 1f
    private var armedFrames = 0
    /** At a flush: [positionUs] is where in the song the next frame is (the sink's `positionOffsetUs`). */
    fun reset(positionUs: Long = 0) {
        armed?.let { lane = it; armed = null }
        gain = targetGain * trim; limit = 1f; this.positionUs = positionUs.toDouble(); armedFrames = 0
        applied = lane; laneGain = 1f
    }
    fun process(input: ByteBuffer, output: ByteBuffer, sampleRate: Int, channels: Int) {
        require(sampleRate > 0 && channels > 0 && input.remaining() % (2 * channels) == 0)
        if (!input.hasRemaining()) return
        input.order(ByteOrder.LITTLE_ENDIAN); output.order(ByteOrder.LITTLE_ENDIAN)
        val frameUs = 1e6 / sampleRate
        val frames = input.remaining() / (2 * channels)
        armed?.let { waiting ->
            armedFrames += frames
            if (armedFrames < sampleRate * ARMED_SILENCE_S) {
                if (armedSilent) {
                    repeat(input.remaining() / 2) { output.putShort(0) }
                    input.position(input.limit()); positionUs += frames * frameUs; return
                }
            } else { lane = waiting; armed = null; positionUs = waiting.startUs.toDouble() }
        }
        val target = targetGain * trim
        val l = lane
        if (l !== applied) {
            // A lane taken away leaves its last gain with the ramp, which carries it to the target over 30 ms.
            if (l == null) gain *= laneGain
            laneGain = 1f; applied = l
        }
        if (l == null && gain == 1f && target == 1f) { output.put(input); positionUs += frames * frameUs; return }
        val step = 2f / (sampleRate * .03f)
        val release = 1f / (sampleRate * LIMITER_RELEASE_S)
        while (input.hasRemaining()) {
            gain += (target - gain).coerceIn(-step, step)
            if (l != null) laneGain = l.gainAt(positionUs)
            val total = gain * laneGain
            if (total > 1f) {
                // The loudest channel of the frame decides, so every channel keeps the same gain.
                val at = input.position()
                var peak = 0
                for (channel in 0 until channels) peak = maxOf(peak, abs(input.getShort(at + 2 * channel).toInt()))
                val boosted = peak / 32768f * total
                limit = minOf(1f, limit + release).let { if (boosted * it > LIMITER_CEILING) LIMITER_CEILING / boosted else it }
            } else limit = 1f
            repeat(channels) {
                val sample = input.short
                val value = if (total == 1f) sample.toInt()
                // Turning down cannot leave the PCM range, so nothing is limited and quiet tracks keep their shape.
                else if (total < 1f) (sample * total).roundToInt()
                else (sample * total * limit).roundToInt().coerceIn(-32768, 32767)
                output.putShort(value.toShort())
            }
            positionUs += frameUs
        }
    }
}

/** 3.1: the longest an armed lane keeps its player silent waiting for the flush of the seek it was armed for. */
private const val ARMED_SILENCE_S = .5f

/** The highest a boosted sample may reach: full scale in 16-bit PCM. */
private const val LIMITER_CEILING = 32767f / 32768f
/** How long the limiter takes to let go of a peak. */
private const val LIMITER_RELEASE_S = .1f

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class VolumeBoostProcessor : BaseAudioProcessor() {
    val boost = PcmVolumeBoost()
    @Volatile var processedFrames = 0L; private set
    private var format = AudioProcessor.AudioFormat.NOT_SET
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT)
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat // Remain in the PCM chain at 100% so live settings changes work.
    }
    // positionOffsetUs is where in the song the first frame after this flush is (DefaultAudioSink, Media3 1.11).
    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) { format = inputAudioFormat; boost.reset(streamMetadata.positionOffsetUs) }
    override fun queueInput(inputBuffer: ByteBuffer) {
        // The pipeline sends EMPTY_BUFFER between stages and at stream boundaries.
        // Input and output can then be the same shared empty instance; never copy it onto itself.
        if (!inputBuffer.hasRemaining()) return
        processedFrames += inputBuffer.remaining() / (2 * format.channelCount)
        val output = replaceOutputBuffer(inputBuffer.remaining())
        boost.process(inputBuffer, output, format.sampleRate, format.channelCount)
        output.flip()
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun riffAudioRenderers(context: android.content.Context, processor: VolumeBoostProcessor,
    /** Stages that run before the booster, in order: the silence watch, then the equalizer. */
    vararg before: androidx.media3.common.audio.AudioProcessor,
    /** Automix 4.2 (debug): stages after the booster (the resampler and the deck's tap) and the deck's track provider. */
    after: List<androidx.media3.common.audio.AudioProcessor> = emptyList(),
    provider: androidx.media3.exoplayer.audio.DefaultAudioSink.AudioTrackProvider? = null) =
    object : androidx.media3.exoplayer.DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean,
            enableAudioOutputPlaybackParams: Boolean): androidx.media3.exoplayer.audio.AudioSink =
            androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(*before, processor, *after.toTypedArray()))
                .setEnableFloatOutput(false)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioTrackBufferSizeProvider(
                    androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                        .setMinPcmBufferDurationUs(80_000)
                        .setTargetPcmBufferDurationUs(100_000)
                        .setMaxPcmBufferDurationUs(150_000)
                        .build()
                )
                .apply { provider?.let(::setAudioTrackProvider) }.build()
        // As the factory's own, but its picture can be held back a little ([PlaybackModes.pictureLateUs]).
        override fun buildVideoRenderers(context: android.content.Context, extensionRendererMode: Int, mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector, enableDecoderFallback: Boolean,
            eventHandler: android.os.Handler, eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener, allowedVideoJoiningTimeMs: Long, out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>) {
            out += LatePicture(androidx.media3.exoplayer.video.MediaCodecVideoRenderer.Builder(context).setCodecAdapterFactory(codecAdapterFactory).setMediaCodecSelector(mediaCodecSelector).setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs)
                .setEnableDecoderFallback(enableDecoderFallback).setEventHandler(eventHandler).setEventListener(eventListener).setMaxDroppedFramesToNotify(MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY))
        }
    }

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private class LatePicture(builder: Builder) : androidx.media3.exoplayer.video.MediaCodecVideoRenderer(builder) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) = super.render(positionUs - PlaybackModes.pictureLateUs, elapsedRealtimeUs)
}

/** How much already-played audio a player keeps: enough to seek back to the start of most songs without fetching it again. */
internal const val RIFF_BACK_BUFFER_MS = 5*60_000
/**
 * Media3's default load control keeps no back buffer, so every seek back in a streamed song threw away and downloaded
 * again what had just played (Q18-005). Five minutes of compressed audio is a few megabytes, inside the default
 * audio target. Starting needs 0.5 s of audio and restarting after a stall 1.5 s (Media3 1.11.1's own are 1 s and 2 s).
 * On the phone a fresh address reaches `playing` in about 0.3 s, so this is a small gain; the wait is in the lookup.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun riffLoadControl(): androidx.media3.exoplayer.DefaultLoadControl =
    androidx.media3.exoplayer.DefaultLoadControl.Builder()
        .setBufferDurationsMs(30_000, 60_000, 500, 1_500)
        .setBackBuffer(RIFF_BACK_BUFFER_MS, true).build()

/**
 * How far ahead the main player loads in memory (owner, 9 November 2026): to the end of nearly every song, so a jump
 * anywhere in it is instant and the whole song lands in the music cache. Starting is unchanged (0.5 s, as above): only
 * the loading after that goes on. The byte target stops a video long before its end.
 */
internal const val RIFF_AHEAD_MAX_MS = 15 * 60_000
/** 16 MiB holds ~8–10 minutes of 256 kbps Opus in RAM for instant seeks while avoiding 48 MiB Dalvik .LOS spikes. */
internal const val RIFF_AHEAD_BYTES = 16 * 1024 * 1024
/** Under Data saver, no further ahead than one minute (Phase 1b removed the mobile-data cap). */
internal const val RIFF_AHEAD_SAVER_MS = 60_000

/** Whether a song may load past one minute ahead: Data saver off, on both Wi-Fi and mobile data. */
internal fun wholeSongAllowed(dataSaver: Boolean): Boolean = !dataSaver

/** True while loading may go on, given how much is loaded and Data saver, read per decision. */
internal fun wholeSongMayLoad(bufferedUs: Long, dataSaver: Boolean): Boolean =
    wholeSongAllowed(dataSaver) || bufferedUs < RIFF_AHEAD_SAVER_MS * 1000L

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun riffWholeSongLoadControl(context: android.content.Context): androidx.media3.exoplayer.LoadControl {
    val prefs = context.applicationContext.getSharedPreferences(DATA_SAVER_PREFS, android.content.Context.MODE_PRIVATE)
    val cachedSaver = java.util.concurrent.atomic.AtomicBoolean(prefs.getBoolean("enabled", false))
    // Keep a strong reference via closure in the load control so the listener stays registered without locking prefs per load tick.
    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == null || key == "enabled") cachedSaver.set(sp.getBoolean("enabled", false))
    }
    prefs.registerOnSharedPreferenceChangeListener(listener)
    val inner = androidx.media3.exoplayer.DefaultLoadControl.Builder()
        .setBufferDurationsMs(30_000, RIFF_AHEAD_MAX_MS, 500, 1_500)
        .setTargetBufferBytes(RIFF_AHEAD_BYTES)
        .setBackBuffer(RIFF_BACK_BUFFER_MS, true).build()
    return WholeSongLoadControl(inner) { listener.hashCode(); cachedSaver.get() }
}

/**
 * The main player's load control: [inner] in every respect but how far it loads. Each of LoadControl's default methods
 * is passed on by hand: Kotlin's delegation skips Java's default methods, and Media3 throws from the ones left unset.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
internal class WholeSongLoadControl(private val inner: androidx.media3.exoplayer.DefaultLoadControl, private val dataSaver: () -> Boolean) :
    androidx.media3.exoplayer.LoadControl {
    private fun more(load: Boolean, bufferedUs: Long): Boolean {
        val saver = dataSaver()
        // Stage 4b: the memory buffer is full while whole songs may load, so a long song's rest is fetched to disk.
        if (!load && wholeSongAllowed(saver)) memoryFullAtMs = android.os.SystemClock.elapsedRealtime()
        return load && wholeSongMayLoad(bufferedUs, saver)
    }
    /** Slow internet: a video waits for ten seconds of itself, and goes on loading past the usual memory. */
    private fun ready(ready: Boolean, bufferedUs: Long) = ready && (!PlaybackModes.watchAhead || bufferedUs >= AHEAD_FIRST_US)
    private fun further(load: Boolean, playerId: androidx.media3.exoplayer.analytics.PlayerId, bufferedUs: Long) = load || PlaybackModes.watchAhead && bufferedUs < AHEAD_US && inner.getAllocator(playerId).totalBytesAllocated < AHEAD_BYTES
    companion object {
        private const val AHEAD_FIRST_US = 10_000_000L; private const val AHEAD_US = 240_000_000L; private const val AHEAD_BYTES = 48 * 1024 * 1024
        /** When the main player's memory buffer last filled with whole songs allowed (elapsed realtime), for [LongSongFetch]. */
        @Volatile var memoryFullAtMs = 0L
    }
    override fun onPrepared(playerId: androidx.media3.exoplayer.analytics.PlayerId) = inner.onPrepared(playerId)
    override fun onPrepared() = inner.onPrepared()
    override fun onTracksSelected(parameters: androidx.media3.exoplayer.LoadControl.Parameters, trackGroups: androidx.media3.exoplayer.source.TrackGroupArray,
        trackSelections: Array<out androidx.media3.exoplayer.trackselection.ExoTrackSelection?>) = inner.onTracksSelected(parameters, trackGroups, trackSelections)
    override fun onTracksSelected(playerId: androidx.media3.exoplayer.analytics.PlayerId, timeline: androidx.media3.common.Timeline,
        mediaPeriodId: androidx.media3.exoplayer.source.MediaSource.MediaPeriodId, renderers: Array<out androidx.media3.exoplayer.Renderer>,
        trackGroups: androidx.media3.exoplayer.source.TrackGroupArray, trackSelections: Array<out androidx.media3.exoplayer.trackselection.ExoTrackSelection?>) =
        inner.onTracksSelected(playerId, timeline, mediaPeriodId, renderers, trackGroups, trackSelections)
    override fun onTracksSelected(timeline: androidx.media3.common.Timeline, mediaPeriodId: androidx.media3.exoplayer.source.MediaSource.MediaPeriodId,
        renderers: Array<out androidx.media3.exoplayer.Renderer>, trackGroups: androidx.media3.exoplayer.source.TrackGroupArray,
        trackSelections: Array<out androidx.media3.exoplayer.trackselection.ExoTrackSelection?>) = inner.onTracksSelected(timeline, mediaPeriodId, renderers, trackGroups, trackSelections)
    override fun onTracksSelected(renderers: Array<out androidx.media3.exoplayer.Renderer>, trackGroups: androidx.media3.exoplayer.source.TrackGroupArray,
        trackSelections: Array<out androidx.media3.exoplayer.trackselection.ExoTrackSelection?>) = inner.onTracksSelected(renderers, trackGroups, trackSelections)
    override fun onStopped(playerId: androidx.media3.exoplayer.analytics.PlayerId) = inner.onStopped(playerId)
    override fun onStopped() = inner.onStopped()
    override fun onReleased(playerId: androidx.media3.exoplayer.analytics.PlayerId) = inner.onReleased(playerId)
    override fun onReleased() = inner.onReleased()
    override fun getAllocator(playerId: androidx.media3.exoplayer.analytics.PlayerId) = inner.getAllocator(playerId)
    override fun getBackBufferDurationUs(playerId: androidx.media3.exoplayer.analytics.PlayerId) = inner.getBackBufferDurationUs(playerId)
    override fun getBackBufferDurationUs() = inner.backBufferDurationUs
    override fun retainBackBufferFromKeyframe(playerId: androidx.media3.exoplayer.analytics.PlayerId) = inner.retainBackBufferFromKeyframe(playerId)
    override fun retainBackBufferFromKeyframe() = inner.retainBackBufferFromKeyframe()
    override fun shouldContinueLoading(parameters: androidx.media3.exoplayer.LoadControl.Parameters) =
        more(further(inner.shouldContinueLoading(parameters), parameters.playerId, parameters.bufferedDurationUs), parameters.bufferedDurationUs)
    override fun shouldContinueLoading(playbackPositionUs: Long, bufferedDurationUs: Long, playbackSpeed: Float) =
        more(inner.shouldContinueLoading(playbackPositionUs, bufferedDurationUs, playbackSpeed), bufferedDurationUs)
    override fun shouldContinuePreloading(playerId: androidx.media3.exoplayer.analytics.PlayerId, timeline: androidx.media3.common.Timeline,
        mediaPeriodId: androidx.media3.exoplayer.source.MediaSource.MediaPeriodId, bufferedDurationUs: Long) =
        inner.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)
    override fun shouldStartPlayback(parameters: androidx.media3.exoplayer.LoadControl.Parameters) = ready(inner.shouldStartPlayback(parameters), parameters.bufferedDurationUs)
    override fun shouldStartPlayback(timeline: androidx.media3.common.Timeline, mediaPeriodId: androidx.media3.exoplayer.source.MediaSource.MediaPeriodId,
        bufferedDurationUs: Long, playbackSpeed: Float, rebuffering: Boolean, targetLiveOffsetUs: Long) =
        inner.shouldStartPlayback(timeline, mediaPeriodId, bufferedDurationUs, playbackSpeed, rebuffering, targetLiveOffsetUs)
    override fun shouldStartPlayback(bufferedDurationUs: Long, playbackSpeed: Float, rebuffering: Boolean, targetLiveOffsetUs: Long) =
        inner.shouldStartPlayback(bufferedDurationUs, playbackSpeed, rebuffering, targetLiveOffsetUs)
}

/** Convert decibels for shared blend gain and edition effects. */
internal fun dbToGain(db: Float): Float = 10.0.pow(db / 20.0).toFloat()
