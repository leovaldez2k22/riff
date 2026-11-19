package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.abs

/** A late decoder must never replay an earlier part of the outgoing song after handoff. */
internal fun crossfadeTailAligned(mainPosition: Long, tailPosition: Long): Boolean =
    abs(mainPosition - tailPosition) <= 120L

/** Align well inside the audible cutoff, leaving room for decoder timestamp jitter at handoff. */
internal class CrossfadeTailSynchronizer {
    private var direction=0
    private var alignedSince:Long?=null
    fun update(difference:Long,now:Long,settled:Boolean,playing:Boolean):Float {
        if(!settled || !playing) {direction=0;alignedSince=null;return 1f}
        if(direction==1 && difference<=20 || direction == -1 && difference>=-20) direction=0
        if(direction==0 && abs(difference)>80) direction=if(difference>0) 1 else -1
        if(direction==0 && abs(difference)<=80) {
            if(alignedSince==null) alignedSince=now
        } else alignedSince=null
        // AudioTrack may already hold hundreds of milliseconds at the previous speed.
        // Gentle correction keeps that delayed response inside the alignment margin.
        return when(direction) {1->1.05f;-1->.95f;else->1f}
    }
    fun ready(now:Long):Boolean=alignedSince?.let {now-it>=200}==true
}

/** Once the audible tail loses continuity, it stays silent for the rest of this blend. */
internal class CrossfadeTailContinuity {
    var ended = false; private set
    fun audible(playing: Boolean): Boolean {
        if (!playing) ended = true
        return !ended
    }
}

/**
 * The handover from the main player's copy of the outgoing song to the tail's. Each volume reaches its AudioTrack on its
 * own player's thread, so a swap in one step could leave both copies audible for a moment, the song 6 dB louder, when
 * the tail's landed first (owner, 31 Oct: the previous song jumped in volume during Automix, whose beat model loads the
 * CPU). In [HANDOFF_STEPS] linear steps the two always add up to the level, and a late write is off by one step at most.
 */
internal const val HANDOFF_STEPS = 6
internal const val HANDOFF_STEP_MS = 16L
/** (main, tail) after [step] of [HANDOFF_STEPS]: the same audio on both, so the gains sum linearly to [base]. */
internal fun handoffLevels(step: Int, base: Float): Pair<Float, Float> {
    val x = step.coerceIn(0, HANDOFF_STEPS).toFloat() / HANDOFF_STEPS
    return base * (1 - x) to base * x
}

internal const val CROSSFADE_PREFS = "crossfade"
internal fun crossfadeSeconds(value: Int) = value.coerceIn(1, 12)
/** Automix stage 1 before the choice below: the "Smart crossfade" switch. Still read, for settings saved then. */
internal const val SMART_CROSSFADE_KEY = "smart"

/**
 * How songs blend once Crossfade is on (plan, Feature 20: Settings → Sound → Crossfade / Smart / Automix (beta)).
 * Smart is stage 1, from each song's own end and start; Automix adds stage 2, the blend lined up on the beat.
 */
internal enum class BlendMode(val wire: String) { Crossfade("crossfade"), Smart("smart"), Automix("automix") }
internal const val BLEND_MODE_KEY = "mode"

/** The stored choice; before it existed the "Smart crossfade" switch was the choice between the first two. */
internal fun blendMode(wire: String?, smart: Boolean): BlendMode =
    BlendMode.entries.firstOrNull { it.wire == wire } ?: if (smart) BlendMode.Smart else BlendMode.Crossfade
internal fun blendMode(prefs: SharedPreferences): BlendMode = blendMode(prefs.getString(BLEND_MODE_KEY, null), prefs.getBoolean(SMART_CROSSFADE_KEY, false))

/** Interpret a stored choice without changing it, so returning to Plus restores Automix. */
internal fun effectiveBlendMode(stored: BlendMode): BlendMode =
    if (stored in Edition.blendModes) stored else BlendMode.Smart
internal fun effectiveBlendMode(prefs: SharedPreferences): BlendMode = effectiveBlendMode(blendMode(prefs))

internal fun crossfadeSkipsItem(item:MediaItem):Boolean {
    val extras=item.mediaMetadata.extras
    // Audio items also carry videoUri=null. Presence of the key does not mean there is a video.
    return extras?.getBoolean("live")==true || extras?.getBoolean("video")==true ||
        !extras?.getString("videoUri").isNullOrBlank() || extras?.getBoolean("music",true)==false ||
        !(item.mediaId.startsWith("yt:") || item.mediaId.startsWith("local:"))
}

/** Settings → Audio → Crossfade. Off by default. */
internal class CrossfadeSettings(private val context: Context) {
    companion object {
        @Volatile private var instance:CrossfadeSettings?=null
        fun get(context:Context)=instance?:synchronized(this) {instance?:CrossfadeSettings(context.applicationContext).also {instance=it}}
    }
    private val prefs = context.applicationContext.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
    var enabled by mutableStateOf(prefs.getBoolean("enabled", false)); private set
    var seconds by mutableIntStateOf(crossfadeSeconds(prefs.getInt("seconds", 6))); private set
    fun updateEnabled(value: Boolean) { enabled = value; prefs.edit { putBoolean("enabled", value) }; AnalysisAhead.schedule(context) }
    fun updateSeconds(value: Int) { seconds = crossfadeSeconds(value); prefs.edit { putInt("seconds", seconds) } }
    private var storedMode by mutableStateOf(blendMode(prefs))
    val mode: BlendMode get() = effectiveBlendMode(storedMode)
    fun updateMode(value: BlendMode) { storedMode = value; prefs.edit { putString(BLEND_MODE_KEY, value.wire) }; AnalysisAhead.schedule(context) }
    /** Automix plan 2.7: downloads analysed while the phone is idle; on by default (owner, section 9 Q4). */
    var analyseAhead by mutableStateOf(prefs.getBoolean(ANALYSIS_AHEAD_KEY, true)); private set
    fun updateAnalyseAhead(value: Boolean) { analyseAhead = value; prefs.edit { putBoolean(ANALYSIS_AHEAD_KEY, value) }; AnalysisAhead.schedule(context) }
    /** Reads the stored values again, after an import wrote them. */
    fun reload() {
        enabled = prefs.getBoolean("enabled", false); seconds = crossfadeSeconds(prefs.getInt("seconds", 6)); storedMode = blendMode(prefs)
        analyseAhead = prefs.getBoolean(ANALYSIS_AHEAD_KEY, true); AnalysisAhead.schedule(context)
    }
}

/** Equal-power curves keep the blend about as loud as either song: (outgoing, incoming). */
internal fun crossfadeGains(progress: Float): Pair<Float, Float> {
    val t = progress.coerceIn(0f, 1f) * (PI / 2).toFloat()
    // Rounding puts the cosine of a quarter turn just below zero; a level is never negative.
    return cos(t).coerceIn(0f, 1f) to sin(t).coerceIn(0f, 1f)
}

/** Automix plan 1.5: how far ahead a plan that comes during the wait must still start, to be used. */
internal const val LATE_PLAN_LEAD_MS = 13_000L

/**
 * Automix plan 1.5: whether a plan that arrived while the blend waited may replace the slider's length and end: it
 * fits the song and starts at least [LATE_PLAN_LEAD_MS] from [positionMs], so the tail is aligned before it.
 */
internal fun adoptLatePlan(plan: SmartPlan, positionMs: Long, durationMs: Long): Boolean =
    durationMs > 0 && plan.endMs <= durationMs && plan.startMs - positionMs >= LATE_PLAN_LEAD_MS

/** How long the incoming song takes to come in at an echo-out's cut: short enough to land on its downbeat, without a click. */
internal const val ECHO_ENTRY_MS = 30L

/**
 * Report 1.5, an echo-out: the outgoing player stays at its level (its echo stage cuts the song and lets the echoes
 * ring), and the incoming one comes in at [cut], over [ramp], both as shares of the blend.
 */
internal fun echoGains(progress: Float, cut: Float, ramp: Float): Pair<Float, Float> =
    1f to ((progress - cut) / ramp.coerceAtLeast(1e-4f)).coerceIn(0f, 1f)

/** A single smooth clock for both gains and the visuals, independent of decoder timestamps. */
internal class CrossfadeEnvelope(durationMs:Long,startedMs:Long) {
    private val duration=durationMs.coerceAtLeast(1)
    private var lastTick=startedMs
    private var elapsed=0L
    val progress:Float get()=(elapsed.toDouble()/duration).toFloat().coerceIn(0f,1f)
    fun advance(nowMs:Long,playing:Boolean):Float {
        // A delayed callback must not turn either volume into a large, single-step change.
        val delta=(nowMs-lastTick).coerceIn(0,50)
        lastTick=maxOf(lastTick,nowMs)
        if(playing) elapsed=(elapsed+delta).coerceAtMost(duration)
        return progress
    }
}

/**
 * Automix plan 0.1: how long the incoming song took to be heard after the seek that starts it, in ms. Nothing measured
 * this before, so "the downbeats meet" was true on paper only. The player's position is extrapolated from its audio
 * timestamp, so the first look that finds it playing past [targetMs] can tell when the sound began, whatever the poll's
 * own period: that long before now.
 */
internal class SeekToSound(private val seekAtMs: Long, private val targetMs: Long) {
    var soundMs: Long? = null; private set
    /** One look at the incoming player: the delay, once, the first time it plays past the target. */
    fun observe(nowMs: Long, playing: Boolean, positionMs: Long): Long? {
        if (soundMs != null || !playing || positionMs <= targetMs) return null
        return (nowMs - seekAtMs - (positionMs - targetMs)).coerceAtLeast(0).also { soundMs = it }
    }
}

/** Automix plan 3.4: the seek delay assumed for a source with no blends yet (0.1's lines on the owner's phone). */
internal const val SEEK_LEAD_SEED_MS = 120L
/** 3.4: how many of a source's last delays the median is taken over. */
internal const val SEEK_LEAD_KEEP = 10
/** 3.4: no lead is longer than this, whatever a stalled network once took. */
internal const val SEEK_LEAD_MAX_MS = 1_000L

/**
 * Automix plan 3.4 (AM-27): the usual delay from a blend's seek to its incoming song's sound, per source kind (file,
 * cache, network): the median of the last [SEEK_LEAD_KEEP], or [SEEK_LEAD_SEED_MS] before there are any. In memory.
 */
internal class SeekLead {
    private val recent = HashMap<String, ArrayDeque<Long>>()
    @Synchronized fun note(source: String, delayMs: Long) {
        val delays = recent.getOrPut(source) { ArrayDeque() }
        delays.addLast(delayMs.coerceIn(0, SEEK_LEAD_MAX_MS))
        while (delays.size > SEEK_LEAD_KEEP) delays.removeFirst()
    }
    @Synchronized fun leadMs(source: String): Long {
        val sorted = recent[source]?.sorted()?.takeIf { it.isNotEmpty() } ?: return SEEK_LEAD_SEED_MS
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }
}

/** 3.4: how long the handover takes on the clock before its seek ([HANDOFF_STEPS] levels, a step apart). */
internal const val HANDOFF_MS = (HANDOFF_STEPS - 1) * HANDOFF_STEP_MS

/**
 * 3.4: whether the handover is due, [remainingMs] of song before the blend's end: [fadeMs] before it, and earlier by
 * [leadMs] of the clock (the seek's usual delay and the handover's own steps), in song time at [speed], so the incoming
 * song is heard when its blend is planned to start and not that much later.
 */
internal fun handoverDue(remainingMs: Long, fadeMs: Long, leadMs: Long, speed: Float): Boolean =
    remainingMs <= fadeMs + (leadMs * (if (speed.isFinite() && speed > 0f) speed else 1f)).toLong()

/**
 * Automix plan 0.1: one line per blend. [handoverDeltaMs]: main minus tail position when the handover began;
 * [seekToSoundMs]: [SeekToSound], null when the blend ended first; [source]: where the incoming song's start came from.
 */
internal fun crossfadeTimingLine(handoverDeltaMs: Long, seekToSoundMs: Long?, source: String, leadMs: Long? = null, why: String? = null, meetMs: Long? = null) =
    "crossfade_timing handover_delta_ms=$handoverDeltaMs seek_to_sound_ms=${seekToSoundMs ?: "none"} source=$source" +
        (leadMs?.let { " lead_ms=$it" } ?: "") + (why?.let { " why=$it" } ?: "") + (meetMs?.let { " meet_ms=$it" } ?: "")

/**
 * 3.4's acceptance: how far the incoming song is ahead (+) or behind (-) of its planned meeting with the outgoing one,
 * from their reported places: its [entryMs] was to meet the outgoing song's [startMs].
 */
internal fun meetErrorMs(incomingMs: Long, entryMs: Long, outgoingMs: Long, startMs: Long) = (incomingMs - entryMs) - (outgoingMs - startMs)

/**
 * Automix plan 1.3: how long a blend of [overlapMs] of song takes on the clock at [speed]. The blend's clock runs on
 * real time while the songs run at the player's speed, so at 1.25x a 6 s fade of song time is over in 4.8 s and ends
 * with the song's sound, not 1.2 s of song after it. A speed that is not a positive number counts as 1.
 */
internal fun blendClockMs(overlapMs: Long, speed: Float): Long =
    (overlapMs / (if (speed.isFinite() && speed > 0f) speed else 1f)).toLong().coerceAtLeast(1)

/** Player levels for one moment of a blend. Both already include the level the player had before it. */
internal data class CrossfadeLevels(val outgoing: Float, val incoming: Float, val progress: Float)

/**
 * The one holder of the player's level during a blend (I07): which entries are blending, how far, for how
 * long, and the level to put back afterwards. [release] hands that level out once; any later release
 * returns nothing, so the cleanup of a cancelled blend cannot write over a level set since by someone else.
 *
 * Early end: once the outgoing copy stops playing it is silent for the rest of the blend, and the
 * incoming song keeps its own curve. From then on the two no longer add up to constant power.
 */
internal class CrossfadeOwner {
    class Grant internal constructor(val outgoingId: String, val incomingId: String, val durationMs: Long,
        val base: Float, startedMs: Long,
        /** Report 1.5: an echo-out, cut at this share of the blend; null for the equal-power fade. */
        private val echoCut: Float? = null) {
        private val envelope = CrossfadeEnvelope(durationMs, startedMs)
        private val continuity = CrossfadeTailContinuity()
        val progress: Float get() = envelope.progress
        val outgoingEnded: Boolean get() = continuity.ended
        internal fun levels(nowMs: Long, incomingPlaying: Boolean, outgoingPlaying: Boolean): CrossfadeLevels {
            // Decoder startup or buffering pauses the ramp; it never compresses the selected fade.
            val progress = envelope.advance(nowMs, incomingPlaying)
            val (out, incoming) = echoCut?.let { echoGains(progress, it, ECHO_ENTRY_MS.toFloat() / durationMs) } ?: crossfadeGains(progress)
            // A buffered or ended copy cannot become audible again over the next song.
            return CrossfadeLevels(if (continuity.audible(outgoingPlaying)) base * out else 0f, base * incoming, progress)
        }
    }

    var active: Grant? = null; private set

    /** Starts a blend from [base], the player's level now. Refused while another blend holds the level. */
    fun take(outgoingId: String, incomingId: String, durationMs: Long, base: Float, nowMs: Long, echoCut: Float? = null): Grant? {
        if (active != null || !base.isFinite() || durationMs <= 0) return null
        return Grant(outgoingId, incomingId, durationMs, base.coerceIn(0f, 1f), nowMs, echoCut).also { active = it }
    }

    /** The levels to apply now, or null when [grant] no longer holds the level. */
    fun levels(grant: Grant, nowMs: Long, incomingPlaying: Boolean, outgoingPlaying: Boolean): CrossfadeLevels? =
        if (active === grant) grant.levels(nowMs, incomingPlaying, outgoingPlaying) else null

    /** Ends the blend held by [grant] (default: whichever is active) and returns the level to put back, once. */
    fun release(grant: Grant? = active): Float? {
        val held = active ?: return null
        if (grant !== held) return null
        active = null
        return held.base
    }
}

/**
 * Only automatic song changes are blended: not the last song, repeat-one, live radio, videos, songs too
 * short to fade, or while the sleep timer runs (it owns the player volume then).
 */
internal fun shouldStartCrossfade(fadeMs: Long, positionMs: Long, durationMs: Long, playing: Boolean, hasNext: Boolean,
    repeatOne: Boolean, skipItem: Boolean, sleepActive: Boolean): Boolean {
    if (!playing || !hasNext || repeatOne || skipItem || sleepActive || durationMs <= 0) return false
    if (durationMs < fadeMs * 2 + 10_000) return false
    val remaining = durationMs - positionMs
    return remaining in minOf(1_500L,fadeMs/2)..fadeMs
}

internal fun shouldPrepareCrossfade(fadeMs:Long,positionMs:Long,durationMs:Long,playing:Boolean,hasNext:Boolean,
    repeatOne:Boolean,skipItem:Boolean,sleepActive:Boolean):Boolean =
    durationMs-positionMs<=fadeMs+30_000 && shouldStartCrossfade(fadeMs,maxOf(positionMs,durationMs-fadeMs),durationMs,
        playing,hasNext,repeatOne,skipItem,sleepActive)

/** 4.6.1 (D12): with crossfade off, enough of the next song to open its stream and read its header before it is due. */
internal const val NEXT_SONG_PRELOAD_US = 4_000_000L
private const val CROSSFADE_PRELOAD_US = 12_000_000L
/**
 * Automix plan 2.1 (owner, section 9 Q2): in Smart and Automix on free data, 30 s, so the next song's head can be
 * read from what the player has cached of it before it has ever played.
 */
internal const val SMART_PRELOAD_US = 30_000_000L

/**
 * How much of the next song the player loads ahead, in microseconds; 0 is Media3's default (nothing ahead).
 * Crossfade needs 12 s as before; Smart and Automix 30 s on free data on a phone not short of RAM ([SMART_PRELOAD_US]). Without it a small 4 s start, so a song change does not wait for a connection,
 * but none on paid data (Data Saver or a metered network) and none on a low-RAM phone. D8 (13 Nov): playback holds
 * 65-67 MB of native heap; 4 s of a 160 kbit/s stream is about 80 kB, read through the same cache as the song itself.
 */
internal fun nextSongPreloadUs(crossfade: Boolean, dataSaver: Boolean, metered: Boolean, lowRam: Boolean, smart: Boolean = false): Long = when {
    crossfade && smart && !dataSaver && !metered && !lowRam -> SMART_PRELOAD_US
    crossfade -> CROSSFADE_PRELOAD_US
    dataSaver || metered || lowRam -> 0L
    else -> NEXT_SONG_PRELOAD_US
}

/**
 * Blends songs with a second, short-lived player: it picks up the end of the current song at the same
 * position, the main player moves on to the next song, and their volumes cross over. The main player
 * (and its media session, queue and notification) is never paused or rebuilt.
 */
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
internal class Crossfader(private val context: Context, private val scope: CoroutineScope,
    private val createTail: () -> Pair<ExoPlayer, () -> Unit>, private val sleepActive: () -> Boolean,
    private val tailItem:(MediaItem)->MediaItem={it},private val tailReleased:(MediaItem)->Unit={},private val onBlend:(SongCrossfade?)->Unit={},
    private val clock:()->Long=AndroidAppClocks::monotonicMillis,
    private val wait:suspend (Long)->Unit={delay(it)},
    /** Automix stage 1: the smart blend from the outgoing song to the next, or null for the plain crossfade. */
    private val smart:(MediaItem,MediaItem)->SmartBlend?={_,_->null},
    /** Feature 9, Path A: where the outgoing song's sound ends, so the plain blend finishes there and not in its silence. */
    private val audibleEnd:(MediaItem)->Long?={null},
    /** Whether the edition has the bass-swap shelves (Riff+): the smart blend without an echo then swaps the bass. */
    private val shelved:Boolean=false,
    /** Report 1.5: arms (or, with null, disarms) the outgoing (tail) player's echo-out. */
    private val echo:((EchoOut?)->Unit)?=null,
    /** Automix plan 0.1: where the incoming song plays from (file, cache or network), for the timing line. Off the player's thread. */
    private val source:suspend (MediaItem)->String={"unknown"},
    /** Automix plan 1.4: a blend began, with its plan (null for the plain one), so the stats panel shows what played. */
    private val started:(SmartPlan?)->Unit={},
    /**
     * Automix plan 3.1: the blend's lanes, in each song's own time: the outgoing (tail) player's at once, the incoming
     * (main) player's armed for the seek that starts its song; (null, null) when no blend is playing. They carry the
     * gain law, the loudness trim (1.2) and, with [shelved], the shelves, so this loop writes no volume during a blend.
     */
    private val lanes:(BlendLanes?,BlendLanes?)->Unit={_,_->},
    /** Automix plan 3.2: the booster's gain now, so the headroom of the blend's sum allows for it. */
    private val boostGain:()->Float={1f},
    /** Automix plan 1.11: two songs of one album that run into each other play without a blend, in every mode. */
    private val skipBlend:(MediaItem,MediaItem)->Boolean={_,_->false},private val log: (String) -> Unit) {
    private val prefs = context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
    private val dataSaver = context.getSharedPreferences(DATA_SAVER_PREFS, Context.MODE_PRIVATE)
    private val lowRam = context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true
    private var monitor: Job? = null
    private var fade: Job? = null
    private var handledKey: String? = null
    private var mainPlayer:ExoPlayer?=null
    private var handoff=false
    internal val owner=CrossfadeOwner()
    private var visualBlend:SongCrossfade?=null
    private var activeTail:ExoPlayer?=null
    private var expectedTransition:String?=null
    private var expectedSeek:String?=null
    /** Automix plan 3.4: each source's usual seek delay, from this service's blends. */
    internal val seekLead=SeekLead()
    private val preferenceListener=android.content.SharedPreferences.OnSharedPreferenceChangeListener {_,key->
        if(key=="enabled" && !prefs.getBoolean("enabled",false)) cancel()
        // Duration may change after the outgoing decoder has already been prepared.
        if(key=="seconds" && visualBlend==null) {cancel();handledKey=null}
    }
    private val listener=object:Player.Listener {
        override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int) {
            val expected = expectedTransition
            if (expected != null && mainPlayer?.let(::itemKey) == expected &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) expectedTransition = null
            else if(!handoff) cancel()
            handledKey=null
        }
        override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int) {
            if(!playWhenReady) {cancel();handledKey=null}
        }
        override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int) {
            val target="${newPosition.mediaItemIndex}:${newPosition.mediaItem?.mediaId}"
            if(reason==Player.DISCONTINUITY_REASON_SEEK && expectedSeek==target) expectedSeek=null
            else if(reason==Player.DISCONTINUITY_REASON_SEEK && !handoff) {cancel();handledKey=null}
        }
    }

    private fun itemKey(player: Player) = "${player.currentMediaItemIndex}:${player.currentMediaItem?.mediaId}"

    fun start(main: ExoPlayer) {
        monitor?.cancel()
        mainPlayer?.removeListener(listener)
        mainPlayer=main;main.addListener(listener)
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
        monitor = scope.launch {
            var preloadingUs:Long?=null
            while (isActive) {
                wait(if (main.isPlaying) 200 else 1_000)
                val enabled=prefs.getBoolean("enabled",false)
                val wantedUs=nextSongPreloadUs(enabled,dataSaver.getBoolean("enabled",false),MeteredNetwork.metered(context),lowRam,
                    effectiveBlendMode(prefs)!=BlendMode.Crossfade)
                if(preloadingUs!=wantedUs) {
                    main.setPreloadConfiguration(if(wantedUs>0) ExoPlayer.PreloadConfiguration(wantedUs) else ExoPlayer.PreloadConfiguration.DEFAULT)
                    preloadingUs=wantedUs
                }
                // Qualify the member: CoroutineScope.cancel() would kill this monitor forever.
                if(!enabled) {this@Crossfader.cancel();handledKey=null;continue}
                if (fade?.isActive == true) {
                    continue
                }
                val item = main.currentMediaItem ?: continue
                val key = itemKey(main)
                if (key == handledKey) {
                    continue
                }
                val nextIndex=main.nextMediaItemIndex
                val nextItem=if(nextIndex>=0) main.getMediaItemAt(nextIndex) else null
                val skipNext=nextItem==null || crossfadeSkipsItem(nextItem) || skipBlend(item,nextItem)
                // Automix stage 1: the analysed end and outro move the blend; without them it is the plain one, with the bass swap.
                val blend=if(nextIndex>=0 && !skipNext && effectiveBlendMode(prefs)!=BlendMode.Crossfade) smart(item,main.getMediaItemAt(nextIndex)) else null
                val plan=blend?.plan?.takeIf {main.duration>0 && it.endMs<=main.duration}
                val fadeMs = plan?.blendMs ?: (crossfadeSeconds(prefs.getInt("seconds", 6)) * 1_000L)
                val endMs = plan?.endMs ?: audibleEnd(item)?.takeIf {main.duration>0 && it<=main.duration} ?: main.duration
                if (shouldPrepareCrossfade(fadeMs, main.currentPosition, endMs, main.isPlaying, main.hasNextMediaItem(),
                        main.repeatMode == Player.REPEAT_MODE_ONE, crossfadeSkipsItem(item) || skipNext, sleepActive())) {
                    handledKey = key
                    // Automix plan 1.5: a smart blend that began without its plan asks again while it waits.
                    val late:(()->SmartPlan?)?=if(blend!=null && plan==null && nextItem!=null) ({ smart(item,nextItem)?.plan }) else null
                    fade = launch { blend(main, item, key, fadeMs, endMs, blend != null, plan, late) }
                }
            }
        }
    }

    /**
     * [endMs] is where the outgoing song's sound ends; [smart] adds the bass swap; [plan], when there is one, says where
     * the next song enters, where the swap goes, the loudness trim and any echo-out.
     */
    private suspend fun blend(main: ExoPlayer, item: MediaItem, key: String, firstFadeMs: Long, firstEndMs: Long = main.duration,
        smart: Boolean = false, firstPlan: SmartPlan? = null,
        /** Automix plan 1.5: asked each second of the wait while there is no plan; one that comes in time is used. */
        latePlan: (() -> SmartPlan?)? = null) {
        var plan = firstPlan; var fadeMs = firstFadeMs; var endMs = firstEndMs
        var entryMs = plan?.incomingStartMs ?: 0L
        // A copy that cannot be built is a skipped blend, not a failure of the service that plays.
        val (tail, releaseTail) = try { createTail() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { log("crossfade_skipped reason=tail_unavailable type=${e::class.simpleName}"); return }
        activeTail=tail
        log("crossfade_tail_created")
        // Asked again at every step up to the handoff: the user may turn repeat-one or the sleep timer on at any time.
        fun abandoned()=itemKey(main)!=key || !main.playWhenReady || sleepActive() || main.repeatMode==Player.REPEAT_MODE_ONE
        var grant:CrossfadeOwner.Grant?=null
        try {
            tail.volume = 0f
            tail.setSeekParameters(SeekParameters.EXACT)
            tail.playbackParameters=main.playbackParameters
            tail.setMediaItem(tailItem(item), main.currentPosition)
            tail.playWhenReady = false
            tail.prepare()
            if (withTimeoutOrNull(25_000) {
                    while (tail.playbackState != Player.STATE_READY) {
                        if(abandoned() || tail.playerError!=null) return@withTimeoutOrNull false
                        wait(20)
                    }
                    true
                } != true) {
                log("crossfade_skipped reason=tail_not_ready"); return
            }
            log("crossfade_prepared")
            // Armed now, in the song's own time: the player processes its audio well ahead of what is heard, so arming
            // it at the blend would miss the start of the send.
            plan?.echo?.let { echo?.invoke(it) }
            var bufferedSince:Long?=null
            var askedAt=clock()
            while(endMs-main.currentPosition>fadeMs+12_000 || !main.isPlaying) {
                if(plan==null && latePlan!=null && clock()-askedAt>=1_000) {
                    askedAt=clock()
                    latePlan()?.takeIf { adoptLatePlan(it,main.currentPosition,main.duration) }?.let { p ->
                        plan=p;fadeMs=p.blendMs;endMs=p.endMs;entryMs=p.incomingStartMs
                        p.echo?.let { echo?.invoke(it) }
                        log("crossfade_late_plan ahead_ms=${p.startMs-main.currentPosition} ms=${p.blendMs}")
                    }
                }
                if(abandoned() || main.playerError!=null || main.playbackState==Player.STATE_ENDED) {log("crossfade_skipped reason=left_before_warmup");return}
                // A short network stall is not a user pause. Keep the prepared, muted copy;
                // abandoning it here marks this song handled and loses its eventual crossfade.
                if(!main.isPlaying) {
                    val now=clock()
                    if(bufferedSince==null) {bufferedSince=now;log("crossfade_waiting reason=main_buffering")}
                    if(now-bufferedSince>=15_000) {log("crossfade_skipped reason=main_stalled_before_warmup");return}
                } else bufferedSince=null
                wait(50)
            }
            if (abandoned() || !main.isPlaying) {log("crossfade_skipped reason=not_playing_before_alignment");return}
            // Seek ahead while muted and paused, giving the decoder time to finish the seek.
            // A seek followed immediately by play can report old READY state before it buffers.
            val target=main.currentPosition+750
            tail.seekTo(target)
            if(withTimeoutOrNull(3_000) {
                    while(main.currentPosition<target || tail.playbackState!=Player.STATE_READY) {
                        if(abandoned() || tail.playerError!=null) return@withTimeoutOrNull false
                        wait(10)
                    }
                    true
                } != true) {
                log("crossfade_skipped reason=tail_seek_not_ready ahead=${target-main.currentPosition} tailState=${tail.playbackState} mainState=${main.playbackState}");return
            }
            tail.play()
            // 3.4: where the incoming song will come from decides how early the handover starts.
            val leadKind=runCatching { source(main.getMediaItemAt(main.nextMediaItemIndex)) }.getOrDefault("unknown")
            val leadMs=seekLead.leadMs(leadKind)+HANDOFF_MS
            // READY/isPlaying may initially use the software clock before AudioTrack timestamps
            // settle. Warm up muted before checking alignment against the playing decoder.
            val clockStarted=clock()
            var lastSyncLog=0L
            if (withTimeoutOrNull(14_000) {
                    var synchronizer=CrossfadeTailSynchronizer()
                    var coarseAligned=false
                    var lagReference:Long?=null
                    var lagSince=0L
                    var settleUntil=clockStarted+2_000
                    while(true) {
                        if(abandoned() || tail.playerError!=null) return@withTimeoutOrNull false
                        val now=clock()
                        val difference=main.currentPosition-tail.currentPosition
                        val parameters=main.playbackParameters
                        // A compressed stream can start hundreds of milliseconds late. Small speed
                        // corrections alone cannot recover that lag after a seek near the end.
                        // Measure a stable startup lag, then seek the still-muted copy ahead once.
                        // Include that lag in the target to compensate for its queued audio.
                        val bothPlaying=main.isPlaying && tail.isPlaying
                        if(!coarseAligned && now-clockStarted>=1_000 && bothPlaying && difference>120 &&
                            main.duration-main.currentPosition>difference+500) {
                            if(lagReference==null || abs(difference-lagReference!!)>20) {
                                lagReference=difference;lagSince=now
                            } else if(now-lagSince>=200) {
                                coarseAligned=true
                                tail.playbackParameters=parameters
                                // Center post-seek timestamp variation inside the 80 ms target.
                                tail.seekTo(main.currentPosition+difference+40)
                                synchronizer=CrossfadeTailSynchronizer()
                                settleUntil=now+1_000
                                log("crossfade_align_seek ahead_ms=$difference")
                                continue
                            }
                        } else {lagReference=null;lagSince=now}
                        val settled=now>=settleUntil
                        val correction=synchronizer.update(difference,now,settled,main.isPlaying && tail.isPlaying)
                        if(BuildConfig.DEBUG && now-lastSyncLog>=250) {
                            log("crossfade_sync elapsed=${now-clockStarted} remaining=${main.duration-main.currentPosition} delta=$difference speed=${tail.playbackParameters.speed} playing=${tail.isPlaying}")
                            lastSyncLog=now
                        }
                        val desired=if(correction==1f) parameters
                            else PlaybackParameters(parameters.speed*correction,parameters.pitch)
                        if(tail.playbackParameters!=desired) tail.playbackParameters=desired
                        if(handoverDue(endMs-main.currentPosition,fadeMs,leadMs,main.playbackParameters.speed) && synchronizer.ready(now))
                            return@withTimeoutOrNull true
                        wait(10)
                    }
                    @Suppress("UNREACHABLE_CODE") false
                } != true) {
                log("crossfade_skipped reason=tail_not_aligned delta=${main.currentPosition-tail.currentPosition} state=${tail.playbackState} playing=${tail.isPlaying} speed=${tail.playbackParameters.speed} mainState=${main.playbackState} mainPlaying=${main.isPlaying} wants=${main.playWhenReady} suppression=${main.playbackSuppressionReason}"); return
            }
            tail.playbackParameters=main.playbackParameters
            if (abandoned() || !main.isPlaying) {log("crossfade_skipped reason=not_playing_at_handoff");return}
            val handoverDelta=main.currentPosition-tail.currentPosition
            if(!tail.isPlaying || !crossfadeTailAligned(main.currentPosition,tail.currentPosition)) {
                log("crossfade_skipped reason=handoff_drift delta=$handoverDelta");return
            }
            // Muted preparation prevents two copies of the outgoing song doubling its volume.
            val tailDuration=tail.duration.takeIf {it>0}?:main.duration
            val overlap = minOf(endMs-main.currentPosition,tailDuration-tail.currentPosition,fadeMs)
            if(overlap<500) {log("crossfade_skipped reason=too_little_left ms=$overlap");return}
            val incomingId=main.getMediaItemAt(main.nextMediaItemIndex).mediaId
            // The level is read at the moment it is taken, not when preparation began.
            // Report 1.5: an echo-out cuts where its plan says, wherever in it the blend began.
            val echoOut=plan?.echo
            val echoCut=echoOut?.let {((it.cutMs-(endMs-overlap)).toFloat()/overlap).coerceIn(0f,1f)}
            // 1.3: the overlap is song time; the blend's clock is real time. The echo's cut is a share of either.
            // 3.4: the handover starts early by the lead; the blend's clock covers it, so its end is the songs' end.
            val earlyMs=(endMs-main.currentPosition-overlap).coerceAtLeast(0)
            val clockMs=blendClockMs(overlap+earlyMs,main.playbackParameters.speed)
            val held=owner.take(item.mediaId,incomingId,clockMs,main.volume,clock(),echoCut)
            if(held==null) {log("crossfade_skipped reason=level_owned");return}
            grant=held
            val base=held.base
            for(step in 1..HANDOFF_STEPS) {
                val (mainLevel,tailLevel)=handoffLevels(step,base)
                // Down first: a write that lands late leaves a dip, never the two copies together.
                main.volume = mainLevel
                tail.volume = tailLevel
                if(step<HANDOFF_STEPS) wait(HANDOFF_STEP_MS)
            }
            // 3.1: the whole blend, in each song's time, before the seek, so the incoming song's first frame has its level.
            val pair=blendLanes(endMs,overlap,entryMs,plan,smart && shelved,boostGain())
            lanes(pair.outgoing,pair.incoming)
            val visual=SongCrossfade(songPresentation(item),incomingId,clockMs)
            visualBlend=visual;onBlend(visual)
            expectedTransition="${main.nextMediaItemIndex}:${main.getMediaItemAt(main.nextMediaItemIndex).mediaId}"
            expectedSeek=expectedTransition
            // 0.1: looked up off this thread while the blend runs; the line is written once the song is heard.
            val incomingItem=main.getMediaItemAt(main.nextMediaItemIndex)
            var sourceKind="pending"
            val sourceLookup=scope.launch { sourceKind=runCatching { source(incomingItem) }.getOrDefault("unknown") }
            handoff=true
            val sound=SeekToSound(clock(),entryMs)
            try {if(entryMs>0) main.seekTo(main.nextMediaItemIndex,entryMs) else main.seekToNextMediaItem()} finally {handoff=false}
            // The incoming player's lane holds it silent until its new song's first frame, and then sets its level.
            main.volume = base
            val next = itemKey(main)
            log("crossfade_start ms=$overlap smart=$smart${if(echoOut!=null) " echo=1" else ""}")
            started(plan)
            var stalledSince:Long?=null; var heardAt:Long?=null; var timed=false
            while (true) {
                wait(16)
                if (itemKey(main) != next || !main.playWhenReady || sleepActive() ||
                    main.playbackSuppressionReason!=Player.PLAYBACK_SUPPRESSION_REASON_NONE || main.playerError!=null) break
                val now=clock()
                if(main.isPlaying) stalledSince=null
                else {
                    if(stalledSince==null) stalledSince=now
                    if(now-stalledSince>=15_000) {log("crossfade_cancelled reason=incoming_stalled");break}
                }
                sound.observe(now,main.isPlaying,main.currentPosition)?.let {
                    heardAt=now
                    // 3.4: the next blend from this source starts by what this one took.
                    seekLead.note(sourceKind.takeUnless { k -> k=="pending" } ?: leadKind,it)
                }
                // 3.4: where the songs meet, half a second after the incoming one is heard, when a new player's place has settled.
                if(!timed && heardAt!=null && now-heardAt!!>=500 && tail.isPlaying) {
                    timed=true
                    log(crossfadeTimingLine(handoverDelta,sound.soundMs,sourceKind,leadMs,plan?.why?.ifEmpty {null},meetErrorMs(main.currentPosition,entryMs,tail.currentPosition,endMs-overlap)))
                }
                // Someone else ended the blend and has the level back: write nothing more.
                val levels=owner.levels(held,clock(),main.isPlaying,tail.isPlaying)?:break
                // 3.1: the levels are the lanes' now; the clock keeps only the visuals and the end. An outgoing song
                // whose copy has run out stays silent.
                if(held.outgoingEnded) tail.volume = 0f
                // Full player, mini player and queue all draw from this one value.
                visual.progress=levels.progress
                if (levels.progress>=1f) break
            }
            if(!timed) log(crossfadeTimingLine(handoverDelta,sound.soundMs,sourceKind,leadMs,plan?.why?.ifEmpty {null}))
            sourceLookup.cancel()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { log("crossfade_failed type=${e::class.simpleName}") }
        finally {
            runCatching { tail.volume=0f }
            lanes(null,null)
            if(plan?.echo!=null) echo?.invoke(null)
            // Only a blend that still holds the level puts it back; cancel() may already have, once.
            owner.release(grant)?.let {clearVisualBlend();main.volume=it}
            if(activeTail===tail) activeTail=null
            expectedTransition=null
            expectedSeek=null
            runCatching { tail.stop() }
            runCatching { releaseTail() }
            runCatching { tail.release() }
            // The copy's stream keys go now, not at the next new queue (4.2).
            runCatching { tailReleased(item) }
            log("crossfade_tail_released")
        }
    }

    /** Ends any blend at once: used when the user pauses, skips or the service stops. */
    fun cancel() {
        // Coroutine cleanup runs later: mute and pause now so user actions cannot leave overlap.
        activeTail?.let {it.volume=0f;it.pause()}
        lanes(null,null)
        echo?.invoke(null)
        expectedTransition=null
        expectedSeek=null
        // Restore synchronously before a sleep timer or another volume owner captures the level.
        owner.release()?.let {mainPlayer?.volume=it}
        clearVisualBlend()
        if(fade?.isActive==true) log("crossfade_cancelled reason=ended_from_outside")
        fade?.cancel()
    }

    private fun clearVisualBlend() {
        if(visualBlend!=null) {visualBlend=null;onBlend(null)}
    }
    fun release() { cancel(); monitor?.cancel();mainPlayer?.removeListener(listener);mainPlayer=null
        prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener) }
}
