package com.musicglass.personal

import android.media.AudioTimestamp
import android.media.AudioTrack
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/*
 * Automix plan 4.2, shape C of docs/automix-mixer-design-note-2026-11-20.md (owner's choice, 20 November 2026): one
 * output for both songs of a blend, in every build since the owner's word of 22 November 2026 ([DECK_MIX]).
 *
 * The main player keeps the session and the queue. Deck B (the tail, the outgoing song, as today) plays silently and a
 * [DeckTap] at the end of its stages keeps what it renders in a [DeckRing], each frame under its place in the song. Media3
 * 1.11 releases a player's AudioTrack at every seek and asks for a new one, so the main player's track is a [DeckTrack]:
 * while a blend is armed ([DeckOutput.arm]), the release of the seek to the incoming song is not done. The real track
 * keeps playing, fed from deck B's ring where the main player's frames stopped (no gap), and is handed back to Media3 as
 * the "new" track, its frame counts shifted so that Media3 sees a fresh one. The incoming song's first frame is placed
 * at the output frame the plan gives it, and from then on each frame written is the sum of the two songs: the songs
 * meet by count of frames, not by two clocks.
 */

/**
 * Blends go through one output (owner, 20 Nov: debug builds first; 22 Nov: release builds too, once G2 passed). Where
 * it cannot (another speed, silence skipping, a format the track cannot hold) the two players' handover remains.
 */
internal val DECK_MIX: Boolean = true
/** Both players resample to this rate before their taps, so a blend's two songs share one track whatever their rates. */
internal const val DECK_RATE = 48_000
/** How many flushes a tap remembers: the main player's place is read by the last one before a frame. */
private const val MARKS_KEPT = 16
/** Deck B's ring: enough for its lead over the main player's written frames and its own track's buffer. */
internal const val DECK_RING_SECONDS = 6

/** Before a tap: mono made stereo, then a resampler to [DECK_RATE] (each inactive when there is nothing to do). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun deckStages(): List<AudioProcessor> = listOf(DeckStereo(), DeckResampler())

/**
 * Sonic resampling to [DECK_RATE]. Sonic's reset forgets its output rate, and Media3 resets a sink's stages at every
 * stop, so the rate is set again after each reset (the phone's first run: the blend after a stop had a 16 kHz track).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class DeckResampler(private val sonic: androidx.media3.common.audio.SonicAudioProcessor =
    androidx.media3.common.audio.SonicAudioProcessor()) : AudioProcessor by sonic {
    init { sonic.setOutputSampleRateHz(DECK_RATE) }
    override fun reset() { sonic.reset(); sonic.setOutputSampleRateHz(DECK_RATE) }
    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) = sonic.flush(streamMetadata)
    @Suppress("DEPRECATION") override fun flush() = sonic.flush()
    override fun getDurationAfterProcessorApplied(durationUs: Long) = sonic.getDurationAfterProcessorApplied(durationUs)
}

/** Mono 16-bit PCM as stereo, so a mono song can share the track; any other layout passes untouched. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class DeckStereo : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.channelCount == 1 && inputAudioFormat.encoding == C.ENCODING_PCM_16BIT)
            AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT) else AudioProcessor.AudioFormat.NOT_SET
    override fun queueInput(inputBuffer: ByteBuffer) {
        val output = replaceOutputBuffer(inputBuffer.remaining() * 2)
        while (inputBuffer.remaining() >= 2) { val b0 = inputBuffer.get(); val b1 = inputBuffer.get(); output.put(b0).put(b1).put(b0).put(b1) }
        output.flip()
    }
}

/** A blend in song time: the outgoing song from [startOutUs] to [endOutUs] under the incoming one from [entryUs]. */
internal data class DeckBlend(val startOutUs: Long, val entryUs: Long, val endOutUs: Long)

internal fun usToFrames(us: Long, rate: Int): Long = Math.floorDiv(us * rate + 500_000, 1_000_000L)

/**
 * The output frame at which the incoming song's first written frame [firstIn] goes, given that output frame [holdAt]
 * carries the outgoing song's frame [outAtHold]: the incoming [entry] meets the outgoing [startOut]. All in frames.
 */
internal fun incomingPlace(holdAt: Long, outAtHold: Long, startOut: Long, entry: Long, firstIn: Long): Long =
    holdAt + (startOut - outAtHold) + (firstIn - entry)

/** How much of the outgoing song before the hold the level check compares: 100 ms at [DECK_RATE]. */
internal const val LEVEL_FRAMES = DECK_RATE / 10

/** The level of [count] samples of [samples] from [from], in dB below full scale; null for silence. */
internal fun levelDb(samples: ShortArray, from: Int, count: Int): Double? {
    var sum = 0.0
    for (i in from until from + count) { val v = samples[i] / 32768.0; sum += v * v }
    return if (count == 0 || sum == 0.0) null else 10 * kotlin.math.log10(sum / count)
}

/** Adds [deck] into [main] (16-bit samples), held at full scale. */
internal fun mixInto(main: ShortArray, deck: ShortArray, samples: Int) {
    for (i in 0 until samples) main[i] = (main[i] + deck[i]).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
}

/**
 * Frames of one song by their place in it: the last [capacity] frames written since the last [restart]. Written on deck
 * B's playback thread, read on the main player's; a read of frames it does not hold gives silence and counts them.
 */
internal class DeckRing(private val capacity: Int, val channels: Int) {
    private val data = ShortArray(capacity * channels)
    private var start = 0L
    private var end = 0L
    var missing = 0L; private set
    @Synchronized fun restart(songFrame: Long) { start = songFrame; end = songFrame }
    @Synchronized fun held(): LongRange = start until end
    @Synchronized fun put(samples: ShortArray, frames: Int) {
        for (f in 0 until frames) {
            val slot = Math.floorMod(end + f, capacity.toLong()).toInt() * channels
            System.arraycopy(samples, f * channels, data, slot, channels)
        }
        end += frames
        if (end - start > capacity) start = end - capacity
    }
    /** Frames from the song's frame [from] into [into]; frames not held are silent. Returns how many were not held. */
    @Synchronized fun read(from: Long, frames: Int, into: ShortArray): Int {
        var absent = 0
        for (f in 0 until frames) {
            val at = from + f
            if (at in start until end) {
                System.arraycopy(data, Math.floorMod(at, capacity.toLong()).toInt() * channels, into, f * channels, channels)
            } else {
                java.util.Arrays.fill(into, f * channels, (f + 1) * channels, 0); absent++
            }
        }
        return absent
    }
    /** [frames] silent frames reached the output (a read may be retried when the track is full, so it counts nothing). */
    @Synchronized fun countMissing(frames: Int) { missing += frames }
}

/**
 * The last stage of a player's chain: passes its frames on and knows the song's place of the next one after each flush.
 * With a [ring] (deck B) it also keeps them there. 16-bit PCM only, as the app's sinks give.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class DeckTap(private val ring: DeckRing?) : BaseAudioProcessor() {
    @Volatile var flushUs = 0L; private set
    @Volatile var rate = 0; private set
    @Volatile var channels = 0; private set
    private var scratch = ShortArray(0)
    /** Frames this stage has passed on, in all; and at each flush (outFrames, the song's frame of the next one). */
    @Volatile var outFrames = 0L; private set
    private val marks = ArrayDeque<LongArray>()
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }
    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        rate = inputAudioFormat.sampleRate; channels = inputAudioFormat.channelCount
        if (streamMetadata.positionOffsetUs != C.TIME_UNSET) flushUs = streamMetadata.positionOffsetUs
        ring?.restart(usToFrames(flushUs, rate))
        synchronized(marks) { marks.addLast(longArrayOf(outFrames, flushFrame())); while (marks.size > MARKS_KEPT) marks.removeFirst() }
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        if (ring != null && inputAudioFormat.channelCount == ring.channels) {
            val samples = inputBuffer.remaining() / 2
            if (scratch.size < samples) scratch = ShortArray(samples)
            inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(scratch, 0, samples)
            ring.put(scratch, samples / inputAudioFormat.channelCount)
        }
        outFrames += inputBuffer.remaining() / (2 * inputAudioFormat.channelCount)
        val output = replaceOutputBuffer(inputBuffer.remaining()); output.put(inputBuffer).flip()
    }
    /** The song's frame of the first frame after the last flush. */
    fun flushFrame(): Long = usToFrames(flushUs, rate)
    /** [outFrames] at the last flush: where the stream after it starts, in this stage's count. */
    fun lastFlushOut(): Long = synchronized(marks) { marks.lastOrNull()?.get(0) ?: 0L }
    /**
     * The song's frame of the frame this stage passed on as its [out]th, by the last flush before it. Media3 drains
     * and flushes the stages when the next song follows on the same track, so each song starts a mark.
     */
    fun songAt(out: Long): Long? = synchronized(marks) { marks.lastOrNull { it[0] <= out }?.let { it[1] + (out - it[0]) } }
}

/** The blend while it is armed or playing, in output frames once held. */
internal class DeckPlan(val blend: DeckBlend, val ring: DeckRing) {
    var holdAt = 0L; var outAtHold = 0L; var endAt = Long.MAX_VALUE
    /** The ring's count when this blend was armed: the ring lives across blends, its count with it. */
    val missingBefore = ring.missing
    fun deckFrame(index: Long) = outAtHold + (index - holdAt)
}

/**
 * The main player's output: its [provider] gives Media3 [DeckTrack]s; [mainTap] goes last in its stages. [arm] before
 * the main player's seek to the incoming song; [log] gets one line per event; [written] sees every frame as it goes to
 * the real track (a measuring hook for the device test).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class DeckOutput(val log: (String) -> Unit = {}) {
    val mainTap = DeckTap(null)
    @Volatile var written: ((ShortArray, Int, Long) -> Unit)? = null
    internal val lock = Any()
    internal var plan: DeckPlan? = null
    @Volatile internal var armed: DeckPlan? = null
    private var held: DeckTrack? = null
    /** The track Media3 last got. */
    @Volatile var track: DeckTrack? = null; private set

    /** The next release of the main player's track is the handover to [blend]; deck B's frames are in [ring]. */
    fun arm(blend: DeckBlend, ring: DeckRing) = synchronized(lock) { armed = DeckPlan(blend, ring) }
    fun disarm() = synchronized(lock) { armed = null }
    /** True while deck B is being added to the output. */
    val mixing: Boolean get() = synchronized(lock) { plan != null }

    val provider = DefaultAudioSink.AudioTrackProvider { config, attributes, session, context ->
        // Offload, tunneling and encoded audio are Media3's own tracks; a held one is let go.
        if (config.encoding != C.ENCODING_PCM_16BIT || config.offload || config.tunneling) {
            abandon()
            return@AudioTrackProvider DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config, attributes, session, context).also { track = null }
        }
        synchronized(lock) {
            val keep = held
            held = null
            if (keep != null) {
                if (keep.matches(config)) { keep.reissue(); track = keep; return@AudioTrackProvider keep }
                log("deck_mix_abandoned reason=format"); plan = null; keep.realRelease()
            }
        }
        DeckTrack(attributes.getPlatformAudioAttributes(), Util.getAudioFormat(config.sampleRate, config.channelConfig, config.encoding),
            config, session, this).also { track = it }
    }

    /** The blend is given up (the player stopped or failed while a track was held): the held track is released. */
    fun abandon() {
        val keep = synchronized(lock) {
            armed = null; plan = null; track?.cancelFeed()
            held.also { held = null }
        } ?: return
        log("deck_mix_abandoned reason=released"); keep.realRelease()
    }

    internal fun hold(track: DeckTrack) { held = track }
    internal fun released(track: DeckTrack) { if (held === track) held = null }
}

/**
 * Media3's AudioTrack for the main player. Normal until a blend is armed; then the release that follows the seek is
 * held ([Mode.HELD]): the real track goes on, fed from deck B, until Media3 asks for a track again and gets this one
 * ([Mode.REISSUED]), whose head position, timestamp and state are shown as a fresh track's.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class DeckTrack(attributes: android.media.AudioAttributes, format: android.media.AudioFormat,
    private val config: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig, session: Int, private val output: DeckOutput)
    : AudioTrack(attributes, format, config.bufferSize, MODE_STREAM, session) {
    enum class Mode { NORMAL, HELD, REISSUED }
    private val lock get() = output.lock
    private val channels = Integer.bitCount(config.channelConfig)
    private val frameBytes = 2 * channels
    @Volatile var mode = Mode.NORMAL; private set
    /** Frames written to the real track since it was made. */
    var realWritten = 0L; private set
    // The stream Media3 is writing: its first frame went to output frame streamBase and is the song's frame streamSong.
    private var streamStarted = false
    private var streamBase = 0L
    private var streamSong = 0L
    /** The main tap's count of the stream's first frame: written frame w is the tap's streamTapBase + (w - streamBase). */
    private var streamTapBase = 0L
    private var dropping = 0L
    private var mediaPlaying = false
    private var mediaPaused = false
    private var underrunBase = 0
    private var staleFlushes = 0
    private var staleReleases = 0
    private var feeder: Thread? = null
    private var mix = ShortArray(0)
    private var deck = ShortArray(0)
    /** The last [LEVEL_FRAMES] frames Media3 wrote straight through, ending at [recentEnd], for the level check at the hold. */
    private val recent = ShortArray(LEVEL_FRAMES * channels)
    private var recentEnd = 0L
    private var recentFrames = 0

    val rate: Int get() = config.sampleRate
    /** The song's frame the next written frame carries, while Media3 writes an ordinary stream; null otherwise. */
    fun songFrameWritten(): Long? = synchronized(lock) {
        if (mode == Mode.HELD || !streamStarted || output.plan != null || dropping > 0 || realWritten < streamBase) null
        else songAt(realWritten)
    }
    /** The song's frame written frame [w] carries, by the main tap's flushes (a reissued track plays on into later songs). */
    private fun songAt(w: Long): Long? = output.mainTap.songAt(streamTapBase + (w - streamBase))

    fun matches(c: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig) =
        c.sampleRate == config.sampleRate && c.channelConfig == config.channelConfig && c.encoding == C.ENCODING_PCM_16BIT &&
            config.encoding == C.ENCODING_PCM_16BIT && !c.tunneling && !c.offload

    // ---- Media3's calls ----

    override fun write(audioData: ByteBuffer, sizeInBytes: Int, writeMode: Int): Int = synchronized(lock) {
        if (!streamStarted) startStream()
        // Outside a blend: straight through, counted.
        if (mode != Mode.HELD && output.plan == null && output.written == null && dropping == 0L && realWritten >= streamBase) {
            val copy = audioData.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val n = super.write(audioData, sizeInBytes, writeMode)
            if (n > 0) { keepRecent(copy, n / frameBytes); realWritten += n / frameBytes }
            return n
        }
        var consumed = 0
        if (dropping > 0) {
            val skip = minOf(dropping * frameBytes, sizeInBytes.toLong()).toInt()
            audioData.position(audioData.position() + skip); dropping -= skip / frameBytes; consumed += skip
            if (consumed == sizeInBytes) return consumed
        }
        // Before the incoming song's place the feeder fills the track with deck B alone.
        if (realWritten < streamBase) return consumed
        val frames = (sizeInBytes - consumed) / frameBytes
        if (frames == 0) return consumed
        val samples = frames * channels
        if (mix.size < samples) mix = ShortArray(samples)
        audioData.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(mix, 0, samples)
        val absent = addDeck(mix, frames)
        val wrote = superWrite(mix, frames, WRITE_NON_BLOCKING)
        deckWritten(absent, frames, wrote)
        audioData.position(audioData.position() + wrote * frameBytes)
        consumed + wrote * frameBytes
    }

    override fun play() = synchronized(lock) {
        mediaPlaying = true; mediaPaused = false
        if (super.getPlayState() != PLAYSTATE_PLAYING) super.play()
    }

    override fun pause() = synchronized(lock) {
        if (mode == Mode.HELD) return
        if (output.armed != null) { beginHold(flushes = 1, releases = 1); return }
        mediaPaused = true; mediaPlaying = false
        super.pause()
    }

    override fun flush() = synchronized(lock) {
        if (staleFlushes > 0) { staleFlushes--; return }
        if (mode == Mode.HELD) return
        if (output.armed != null) { beginHold(flushes = 0, releases = 1); return }
        super.flush()
    }

    override fun stop() = synchronized(lock) {
        if (mode == Mode.HELD) return
        super.stop()
    }

    override fun release() = synchronized(lock) {
        if (staleReleases > 0) { staleReleases--; return }
        if (mode == Mode.HELD) return
        if (output.armed != null) { beginHold(flushes = 0, releases = 0); return }
        realRelease()
    }

    override fun getPlaybackHeadPosition(): Int = synchronized(lock) {
        val real = super.getPlaybackHeadPosition()
        if (mode != Mode.REISSUED) return real
        if (!streamStarted) return 0
        (real.toLong() and 0xffffffffL).minus(streamBase).coerceAtLeast(0).toInt()
    }

    override fun getTimestamp(timestamp: AudioTimestamp): Boolean = synchronized(lock) {
        if (!super.getTimestamp(timestamp)) return false
        if (mode != Mode.REISSUED) return true
        if (!streamStarted || timestamp.framePosition < streamBase) return false
        timestamp.framePosition -= streamBase
        true
    }

    override fun getPlayState(): Int = synchronized(lock) {
        if (mode != Mode.REISSUED) return super.getPlayState()
        when { mediaPlaying -> PLAYSTATE_PLAYING; mediaPaused -> PLAYSTATE_PAUSED; else -> PLAYSTATE_STOPPED }
    }

    override fun getUnderrunCount(): Int = super.getUnderrunCount() - underrunBase

    // ---- The blend ----

    /** Media3 let the track go while a blend is armed: keep it playing on deck B from where the main player stopped. */
    private fun beginHold(flushes: Int, releases: Int) {
        val plan = output.armed ?: return
        output.armed = null
        staleFlushes = flushes; staleReleases = releases
        val rate = config.sampleRate
        plan.holdAt = realWritten
        plan.outAtHold = songAt(realWritten) ?: (streamSong + (realWritten - streamBase))
        plan.endAt = plan.holdAt + (usToFrames(plan.blend.endOutUs, rate) - plan.outAtHold)
        output.plan = plan
        mode = Mode.HELD
        output.hold(this)
        if (super.getPlayState() != PLAYSTATE_PLAYING) super.play()
        output.log("deck_mix_hold at=${plan.holdAt} out_frame=${plan.outAtHold} end_at=${plan.endAt} ring_first=${plan.ring.held().first} ring_last=${plan.ring.held().last}")
        logLevelStep(plan)
        startFeeder()
    }

    /** Media3 asked for a track and gets this one back: from now on it sees a fresh track. */
    fun reissue() {
        mode = Mode.REISSUED
        streamStarted = false; mediaPlaying = false; mediaPaused = false
        underrunBase = super.getUnderrunCount()
    }

    /** Media3's first write to this track's current stream: where the stream's first frame goes. */
    private fun startStream() {
        streamStarted = true
        streamTapBase = output.mainTap.lastFlushOut()
        val first = output.mainTap.flushFrame()
        val plan = output.plan
        if (mode != Mode.REISSUED || plan == null) { streamBase = realWritten; streamSong = first; return }
        val rate = config.sampleRate
        val place = incomingPlace(plan.holdAt, plan.outAtHold, usToFrames(plan.blend.startOutUs, rate),
            usToFrames(plan.blend.entryUs, rate), first)
        streamSong = first
        if (place < realWritten) {
            // Late: start the incoming song further in, so it still meets the outgoing one where planned.
            dropping = realWritten - place
        }
        streamBase = place
        output.log("deck_mix_place first_frame=$first place=$place written=$realWritten late_frames=$dropping")
    }

    /** Keeps the [frames] frames just written from [bytes] as the newest of [recent]. */
    private fun keepRecent(bytes: ByteBuffer, frames: Int) {
        val shorts = bytes.asShortBuffer()
        val keep = minOf(frames, LEVEL_FRAMES)
        // The newest of the frames already kept, if they run on into these, move back to make room.
        val kept = if (recentEnd == realWritten) minOf(recentFrames, LEVEL_FRAMES - keep) else 0
        System.arraycopy(recent, (LEVEL_FRAMES - kept) * channels, recent, (LEVEL_FRAMES - kept - keep) * channels, kept * channels)
        shorts.position((frames - keep) * channels); shorts.get(recent, (LEVEL_FRAMES - keep) * channels, keep * channels)
        recentEnd = realWritten + frames; recentFrames = kept + keep
    }

    /**
     * G2's level step: the outgoing song's last [LEVEL_FRAMES] frames as the main player wrote them, against the same
     * frames of the song as deck B rendered them. From the hold on the outgoing song is deck B's, so their difference
     * is the step heard at the handover, whatever the music.
     */
    private fun logLevelStep(plan: DeckPlan) {
        val from = plan.outAtHold - LEVEL_FRAMES
        val why = when {
            recentEnd != plan.holdAt || recentFrames < LEVEL_FRAMES -> "short"
            songAt(plan.holdAt - LEVEL_FRAMES) != from -> "flush"
            from < plan.ring.held().first -> "ring"
            else -> null
        }
        if (why != null) { output.log("deck_mix_level why=$why"); return }
        val theirs = ShortArray(LEVEL_FRAMES * channels)
        plan.ring.read(from, LEVEL_FRAMES, theirs)
        val main = levelDb(recent, 0, recent.size); val deck = levelDb(theirs, 0, theirs.size)
        if (main == null || deck == null) { output.log("deck_mix_level why=silent"); return }
        output.log("deck_mix_level main_db=${"%.2f".format(java.util.Locale.ROOT, main)} deck_db=${"%.2f".format(java.util.Locale.ROOT, deck)} step_db=${"%.2f".format(java.util.Locale.ROOT, deck - main)}")
    }

    /** Deck B's frames for the next [frames] output frames, added into [into]; returns how many deck B did not have. */
    private fun addDeck(into: ShortArray, frames: Int): Int {
        val plan = output.plan ?: return 0
        val count = (plan.endAt - realWritten).coerceIn(0, frames.toLong()).toInt()
        if (count == 0) return 0
        if (deck.size < count * channels) deck = ShortArray(count * channels)
        val absent = plan.ring.read(plan.deckFrame(realWritten), count, deck)
        mixInto(into, deck, count * channels)
        return absent
    }

    /** After a write of [wrote] of [frames] mixed frames: deck B's missing frames count once they are out; the blend ends at its end. */
    private fun deckWritten(absent: Int, frames: Int, wrote: Int) {
        val plan = output.plan ?: return
        if (absent > 0 && wrote > 0) plan.ring.countMissing(if (wrote == frames) absent else minOf(absent, wrote))
        if (realWritten >= plan.endAt) {
            output.log("deck_mix_done at=${plan.endAt} missing_frames=${plan.ring.missing - plan.missingBefore}")
            output.plan = null
        }
    }

    private fun superWrite(samples: ShortArray, frames: Int, writeMode: Int): Int {
        val bytes = ByteBuffer.allocate(frames * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asShortBuffer().put(samples, 0, frames * channels)
        val n = super.write(bytes, frames * frameBytes, writeMode)
        if (n <= 0) return 0
        val wrote = n / frameBytes
        output.written?.invoke(samples, wrote, realWritten)
        realWritten += wrote
        return wrote
    }

    /** Called under [lock] by [DeckOutput.abandon]: stops any pending deck-feeder silence before [streamBase]. */
    fun cancelFeed() { if (mode == Mode.REISSUED && realWritten < streamBase) streamBase = realWritten; dropping = 0L }

    /** While held, and until the incoming song's place, deck B alone keeps the track fed, 5 ms at a time. */
    private fun startFeeder() {
        if (feeder?.isAlive == true) return
        feeder = Thread({
            val step = config.sampleRate / 200
            val chunk = ShortArray(step * channels)
            while (true) {
                val wrote = synchronized(lock) {
                    val feeding = output.plan != null && (mode == Mode.HELD || (mode == Mode.REISSUED && (!streamStarted || realWritten < streamBase)))
                    if (!feeding) return@Thread
                    val frames = if (mode == Mode.REISSUED && streamStarted) minOf(step.toLong(), streamBase - realWritten).toInt() else step
                    java.util.Arrays.fill(chunk, 0, frames * channels, 0)
                    val absent = addDeck(chunk, frames)
                    superWrite(chunk, frames, WRITE_NON_BLOCKING).also { deckWritten(absent, frames, it) }
                }
                if (wrote == 0) Thread.sleep(2)
            }
        }, "deck-feeder").apply { isDaemon = true; start() }
    }

    fun realRelease() {
        synchronized(lock) { mode = Mode.NORMAL; output.released(this) }
        super.release()
    }
}

/**
 * What the Crossfader holds of shape C: the main player's [output] and deck B's [ring]. Each tail player gets a fresh
 * tap from [newTap].
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class DeckMixer(val output: DeckOutput, val ring: DeckRing = DeckRing(DECK_RATE * DECK_RING_SECONDS, 2)) {
    @Volatile private var tap: DeckTap? = null
    fun newTap() = DeckTap(ring).also { tap = it }
    /**
     * Null when a blend can be held now, else why not: the main player's track writes 16-bit stereo at deck B's rate,
     * and deck B's ring holds the main player's next frame and [aheadMs] after it.
     */
    fun notReady(aheadMs: Long): String? {
        val track = output.track ?: return "no_track"
        val tap = tap ?: return "no_tap"
        if (track.channelCount != ring.channels || tap.channels != ring.channels) return "channels"
        if (tap.rate != track.rate) return "rate tap_rate=${tap.rate} track_rate=${track.rate}"
        val next = track.songFrameWritten() ?: return "stream"
        val held = ring.held()
        return if (next in held && held.last >= next + usToFrames(aheadMs * 1_000, track.rate)) null
            else "ring next=$next ring_first=${held.first} ring_last=${held.last}"
    }
    fun arm(blend: DeckBlend) = output.arm(blend, ring)
    fun abandon() = output.abandon()
}
