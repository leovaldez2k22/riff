package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Automix plan 0.1: the start of each `automix_plan` line, so a blend that fell back says why. [tail] and [head]: where
 * each analysis came from (store, file, cache), null when there was none; beats: whose, when both songs have a grid.
 */
/** Automix plan 1.5: a read of a song's analysis that failed [tries] times, the last at [atMs]. */
internal data class AnalysisFailure(val tries: Int, val atMs: Long)
/** How long after a failed read it is tried again, and how many times. */
internal const val ANALYSIS_RETRY_MS = 60_000L
internal const val ANALYSIS_RETRIES = 2

/** Whether a read that failed as [failure] is tried again at [nowMs]: a minute on, two retries at most. */
internal fun analysisRetryDue(failure: AnalysisFailure?, nowMs: Long): Boolean =
    failure != null && failure.tries <= ANALYSIS_RETRIES && failure.atMs != Long.MAX_VALUE && nowMs - failure.atMs >= ANALYSIS_RETRY_MS

internal fun automixInputs(tail: String?, head: String?, tailBeats: BeatGrid?, headBeats: BeatGrid?, model: Boolean): String =
    "tail=${tail ?: "none"} head=${head ?: "none"} beats=${if (tailBeats == null || headBeats == null) "none" else if (model) "model" else "light"}"

/**
 * Automix plan 0.1/1.9: what a plan chose, after [automixInputs]. Every key is in [DiagnosticEvent]'s list with the
 * shape of its value, or the event log would keep it as `<redacted>` (as it did until 14 November).
 */
internal fun automixPlanFields(plan: SmartPlan, songOut: Boolean, songIn: Boolean): String =
    " why=${plan.why} blend_ms=${plan.blendMs} on_beat=${if (plan.onBeat) 1 else 0} phrase=${if (plan.phrase) 1 else 0}" +
        " swap=${plan.swap?.let { if (it.lengthMs == 0L) "hard" else "beat" } ?: "mid"} echo=${if (plan.echo != null) 1 else 0}" +
        // Automix plan 2.8: whose whole-song structure the planner had (outgoing, incoming).
        " song=${if (songOut) 1 else 0}${if (songIn) 1 else 0}" +
        (plan.vocalBeats?.let { " vocal_beats=${"%.1f".format(java.util.Locale.ROOT, it)}" } ?: "") +
        (plan.trimDb?.let { trim -> " trim_low_db=${"%.1f".format(java.util.Locale.ROOT, trim.minOrNull() ?: 0f)} trim_high_db=${"%.1f".format(java.util.Locale.ROOT, trim.maxOrNull() ?: 0f)}" } ?: "")

/** How often, in silence-watch turns (250 ms while playing), a stream's cached tail is looked for. */
private const val CACHED_TAIL_EVERY = 8
/** How many quarters of a second pass at once while nobody wants silence skipped. */
private const val SELDOM_STEPS = 4
/** How far a cached file's length may be from the player's before its tail is not trusted. */
private const val CACHED_LENGTH_SLACK_MS = 2_000L

/**
 * The level of what is heard: the booster, each track's normalization gain, and the crossfade with its second
 * player. Owned by the playback service and released with it. The main player's own volume is left to the
 * crossfade and the sleep timer; nothing here starts, stops or reorders playback.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class, androidx.media3.common.util.ExperimentalApi::class])
internal class AudioTransitionCoordinator(private val context: Context, private val scope: CoroutineScope,
    private val runtime: RuntimeDependencies, private val events: PlaybackEventLog, private val player: () -> Player?) {
    private val volumeBoost = VolumeBoostProcessor()
    private val audioEffects = AudioSessionEffects(context, volumeBoost.boost) { events.append(it) }
    private val boostPrefs = context.getSharedPreferences(AUDIO_BOOST_PREFS, Context.MODE_PRIVATE)
    private val boostListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> updateBoost() }
    private val editionAudio = Edition.audioEffects(context)
    /** Feature 9: watches for the silence at the end of a song; the main player only. */
    private val silenceWatch = SilenceWatchProcessor()
    private var silenceMonitor: kotlinx.coroutines.Job? = null
    /** Where the last seek landed, in which song: silence the user sought into is left alone. */
    private var sought: Pair<String, Long>? = null
    /** Automix stage 1: analysed ends ("id:tail") and starts ("id:head") of songs on the phone; null when unreadable. */
    private val envelopes = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, TrackEnvelope?>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TrackEnvelope?>?) = size > 24
    })
    /** Automix plan 0.1: where each analysis in [envelopes] came from (store, file or cache), for the plan line. */
    private val origins = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, String>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 48
    })
    private val crossfadePrefs = context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
    /** Automix plan 1.5: reads that failed, by key, so they are tried again later. */
    private val failures = java.util.concurrent.ConcurrentHashMap<String, AnalysisFailure>()
    private fun failed(key: String) { failures[key] = AnalysisFailure((failures[key]?.tries ?: 0) + 1, runtime.clocks.monotonicMillis()) }
    /** Automix plan 2.1: how many bytes of each stream's start its partial head was last read from. */
    private val partialBytes = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Long>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 48
    })
    /** A song's head: the whole one, or (2.1) one read from what is cached of its start. */
    private fun headKey(mediaId: String) = "$mediaId:head".let { if (envelopes[it] == null && envelopes["$it$PARTIAL_KEY_SUFFIX"] != null) "$it$PARTIAL_KEY_SUFFIX" else it }
    private fun headOf(mediaId: String) = envelopes[headKey(mediaId)]
    /**
     * Automix plan 2.1: a stream that has not played to its end has its head read from the run of its start the player
     * has cached (30 s ahead in Smart and Automix on free data), again each time that run has grown by a quarter.
     * Kept in memory only, and dropped once the whole head is read.
     */
    private fun readPartialHead(item: MediaItem, model: Boolean, beats: Boolean) {
        val key = "${item.mediaId}:head$PARTIAL_KEY_SUFFIX"
        val bytes = TrackAnalysis.cachedPrefixBytes(context, item)
        if (!partialHeadDue(bytes, partialBytes[item.mediaId], envelopes[key]?.let { it.loudnessDb.size.toLong() * ENVELOPE_BLOCK_MS })) return
        partialBytes[item.mediaId] = bytes
        val began = runtime.clocks.monotonicMillis()
        // Run heavy decode/ML analysis at background priority so it never starves audio/UI threads.
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        val envelope = try {
            TrackAnalysis.cachedPrefix(context, item, bytes)?.let {
                TrackAnalysis.envelope(context, it, item.mediaMetadata.durationMs?.takeIf { d -> d > 0 }, head = true, beatModel = model, beats = beats, partial = true,
                    mediaId = item.mediaId)
            }?.let(::partialHead)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        if (envelope != null) { envelopes[key] = envelope; origins[key] = "prefix" }
        events.append("automix_analysis part=head found=${if (envelope == null) 0 else 1} source=prefix ms=${runtime.clocks.monotonicMillis() - began}")
    }
    /** Whether [envelopes] were read for Automix, with the beat model. */
    @Volatile private var envelopesWithModel: Boolean? = null
    /** Bumped on mode switch so in-flight Smart analyses never poison Automix's cache (M3 M5). */
    @Volatile private var analysisEpoch = 0
    /** Each song's analysis, kept on the phone so it is decoded once (engine report, stage A). */
    private val analysisStore = AnalysisStore.get(context)
    /** Automix plan 2.8 (Riff+, Automix): each song's whole-song structure, read with its analysis; absent where none is kept. */
    private val songs = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, SongStructure>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SongStructure>?) = size > 64
    })
    /** Songs whose artists Encore's genres call classical: they blend plainly. */
    private val classical = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Boolean>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 64
    })
    /**
     * Reads [item]'s [part] once. A streamed song's tail is read from the cache when all of it is there, so until then
     * its key is left unset and the silence watch asks again; [playerDurationMs] checks the cached file is that song.
     */
    private fun analyse(item: MediaItem?, part: String, playerDurationMs: Long = C.TIME_UNSET) {
        item ?: return
        val key = "${item.mediaId}:$part"
        // Feature 9's Path A reads the same tail, for where the sound ends.
        val mode = effectiveBlendMode(crossfadePrefs)
        val smart = mode != BlendMode.Crossfade
        // The beat model runs only for Automix; Smart and the silence skip never use the beats (owner, 31 Oct). On a
        // change of mode the songs read without the model are read again, from the store when it has the model's.
        val model = mode == BlendMode.Automix && Edition.plus
        // Automix plan 1.8: only Automix reads beats; Smart and the silence skip build no onsets.
        val beats = mode == BlendMode.Automix
        if (model != envelopesWithModel) { analysisEpoch++; envelopes.clear(); failures.clear(); partialBytes.clear(); envelopesWithModel = model }
        val epoch = analysisEpoch
        val wanted = smart || part == "tail" && boostPrefs.getBoolean(SKIP_END_SILENCE_KEY, false)
        if (!wanted) return
        // Automix plan 1.5: a read that failed is tried again a minute later, twice.
        val failed = failures[key]
        if (envelopes.containsKey(key) && !analysisRetryDue(failed, runtime.clocks.monotonicMillis())) return
        failed?.let { failures[key] = it.copy(atMs = Long.MAX_VALUE) }
        envelopes[key] = null
        scope.launch(runtime.dispatchers.io) {
            if (epoch != analysisEpoch) return@launch
            if (smart && item.mediaId !in classical) classical[item.mediaId] =
                AppContainer.get(context).encoreGenres.cached(artistNames(item.mediaMetadata.artist?.toString())).values.any(::classicalGenres)
            if (model && item.mediaId !in songs) Edition.songStructure(context, item.mediaId)?.let { songs[item.mediaId] = it }
            val known = playerDurationMs.takeIf { it > 0 }
            val onPhone = TrackAnalysis.localSource(context, item) != null
            // Read on an earlier play: a stream's tail stays known after the cache has let it go. A song on the phone
            // whose tail was read before the longer window (report 1.7) is read again.
            analysisStore.read(key, model)?.takeIf { known == null || kotlin.math.abs(it.durationMs - known) <= CACHED_LENGTH_SLACK_MS }
                ?.takeIf { part == "head" || !onPhone || !shortLocalTail(it) }
                // Automix plan 2.6: read again once Sing has kept the song's instrumental, for where it is sung.
                ?.takeIf { it.vocalDb != null || !Edition.hasVocals(context, item.mediaId) }?.let {
                if (epoch != analysisEpoch) return@launch
                envelopes[key] = it; origins[key] = "store"; envelopes.remove("$key$PARTIAL_KEY_SUFFIX")
                events.append("automix_analysis part=$part found=1 source=store"); return@launch
            }
            val local = TrackAnalysis.localSource(context, item)
            // Report 1.4: a download keeps its lyrics; read here, off the player's thread, once.
            if (smart && item.mediaId !in vocals && item.mediaId.startsWith("yt:")) OfflineMusicStore.get(context).let { store ->
                store.lyrics(store.currentScope, item.mediaId.removePrefix("yt:"))?.let(::spansOf)?.let { vocals[item.mediaId] = it } }
            val cached = try { if (local == null && known != null) (if (part == "tail") TrackAnalysis.cachedSource(context, item, known) else TrackAnalysis.cachedHead(context, item, known)) else null }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) {
                    // Left marked as read, so a stream whose cache cannot be copied is not tried every 2 s; 1.5 tries a minute on.
                    failed(key)
                    events.append("automix_analysis part=$part found=0 source=cache failure=${e::class.simpleName ?: "error"}"); return@launch
                }
            if (local == null && cached == null) {
                // Not on the phone and not cached yet: a tail is asked for again. A song is often asked for before its
                // stream is resolved, when it has no cache key yet, so the silence watch decides what is worth asking.
                // A stream's head meanwhile from what the preload has cached of its start (2.1).
                if (part == "head" && smart && local == null) readPartialHead(item, model, beats)
                envelopes.remove(key)
                return@launch
            }
            val began = runtime.clocks.monotonicMillis()
            // Run heavy decode/ML analysis at background priority so it never starves audio/UI threads.
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            // Why a cached tail was not used: it could not be decoded, or its end is not where the player's is.
            var refused = ""
            val envelope = when {
                cached != null -> TrackAnalysis.envelope(context, cached, known, head = part == "head", beatModel = model, beats = beats, mediaId = item.mediaId)
                    .also { if (it == null) refused = " reason=decode" }
                    // A file whose end is not where the player's is would cut the song in the wrong place.
                    ?.takeIf { (known != null && kotlin.math.abs(it.durationMs - known) <= CACHED_LENGTH_SLACK_MS && (part == "head" || kotlin.math.abs(it.endMs - known) <= CACHED_LENGTH_SLACK_MS))
                        .also { fits -> if (!fits) refused = " reason=length delta=${(it.endMs - (known ?: 0)) / 100 * 100}" } }
                part == "tail" -> TrackAnalysis.envelope(context, local!!, -ANALYSIS_LOCAL_TAIL_MS, ANALYSIS_LOCAL_TAIL_MS, model, beats, item.mediaId)
                else -> TrackAnalysis.envelope(context, local!!, 0, ANALYSIS_HEAD_MS, model, beats, item.mediaId)
            }
            if (epoch != analysisEpoch) return@launch
            envelopes[key] = envelope
            if (envelope == null) failed(key) else failures.remove(key)
            if (envelope != null) { origins[key] = if (cached != null) "cache" else "file"; envelopes.remove("$key$PARTIAL_KEY_SUFFIX") }
            envelope?.let { analysisStore.write(key, it, model) }
            val beats = envelope?.beats
            events.append("automix_analysis part=$part found=${if (envelope == null) 0 else 1} source=${if (cached != null) "cache" else "file"} ms=${runtime.clocks.monotonicMillis() - began}$refused" +
                if (beats == null) "" else " bpm=${beats.bpm.toInt()} beat=${"%.2f".format(java.util.Locale.ROOT, beats.confidence)} downbeat=${"%.2f".format(java.util.Locale.ROOT, beats.downbeatConfidence)}")
        }
    }
    private fun analyseAround(main: Player) {
        analyse(main.currentMediaItem, "tail", main.duration)
        main.nextMediaItemIndex.takeIf { it >= 0 }?.let { analyse(main.getMediaItemAt(it), "head") }
    }
    /** The smart blend between two songs, or null where Automix leaves the plain crossfade: an album played in order. */
    private fun smartBlend(outgoing: MediaItem, incoming: MediaItem): SmartBlend? {
        val a = outgoing.mediaMetadata; val b = incoming.mediaMetadata
        if (albumInOrder(a.albumTitle?.toString(), a.trackNumber, b.albumTitle?.toString(), b.trackNumber)) return null
        if (classical[outgoing.mediaId] == true || classical[incoming.mediaId] == true) return null
        val tail = envelopes["${outgoing.mediaId}:tail"]; val head = headOf(incoming.mediaId)
        val onBeat = effectiveBlendMode(crossfadePrefs) == BlendMode.Automix
        val vocalsOut = vocalsOf(outgoing); val vocalsIn = vocalsOf(incoming)
        val gainOut = gainDb(normalizationFor(outgoing)); val gainIn = gainDb(normalizationFor(incoming))
        // 1.4: planned again only when one of these changed.
        val shelved = editionAudio.shelfLanes != null
        val songOut = songs[outgoing.mediaId]?.takeIf { onBeat }; val songIn = songs[incoming.mediaId]?.takeIf { onBeat }
        val plan = planMemo.plan(listOf(outgoing.mediaId, incoming.mediaId, tail?.let(::Same), head?.let(::Same), vocalsOut, vocalsIn, gainOut, gainIn, onBeat, shelved,
            songOut?.let(::Same), songIn?.let(::Same))) {
            planSmartTransition(tail, head, onBeat = onBeat, outgoingVocals = vocalsOut, incomingVocals = vocalsIn,
                outgoingGainDb = gainOut, incomingGainDb = gainIn, shelved = shelved, outgoingSong = songOut, incomingSong = songIn)
        }
        plan?.let { notePlan(outgoing, incoming, it); if (onBeat) stemsAhead(outgoing, incoming, it) }
        return SmartBlend(plan)
    }
    /** Automix plan 4.4 (Riff+): a clash the plan could not avoid has its two windows separated, a minute ahead. */
    private fun stemsAhead(outgoing: MediaItem, incoming: MediaItem, plan: SmartPlan) {
        if ((plan.vocalBeats ?: 0.0) <= VOCAL_CLASH_BEATS || plan.echo != null) return
        val main = player() ?: return
        if (main.currentMediaItem?.mediaId != outgoing.mediaId || plan.startMs - main.currentPosition !in 0..STEMS_AHEAD_MS) return
        editionAudio.prepareStems(outgoing, main.duration, incoming, plan) { events.append(it) }
    }
    private val planMemo = PlanMemo()
    /**
     * Automix plan 1.11: two songs of one album that run into each other, by their analyses: no blend at all. Without
     * both analyses (as in Crossfade, which reads none), today's blend.
     */
    private fun plainJoin(outgoing: MediaItem, incoming: MediaItem): Boolean {
        if (!sameAlbum(outgoing.mediaMetadata.albumTitle?.toString(), incoming.mediaMetadata.albumTitle?.toString())) return false
        val tail = envelopes["${outgoing.mediaId}:tail"] ?: return false; val head = headOf(incoming.mediaId) ?: return false
        return gaplessJoin(tail, head, oneAlbum = true).also { if (it && joinedPlainly != outgoing.mediaId) { joinedPlainly = outgoing.mediaId; events.append("crossfade_skipped reason=gapless") } }
    }
    /** The last song written as joined without a blend, so the monitor's asks write one line. */
    @Volatile private var joinedPlainly: String? = null
    /** Compares by identity, for [PlanMemo]'s inputs. */
    private class Same(val value: Any) { override fun equals(other: Any?) = other is Same && other.value === value; override fun hashCode() = System.identityHashCode(value) }
    /** 1.4: the stats panel shows the blend that played, set when one starts. */
    private fun blendStarted(plan: SmartPlan?) { lastBlend = plan?.let { AutomixNote(effectiveBlendMode(crossfadePrefs), it.blendMs, it.onBeat) } }
    /** Automix plan 0.1: where [item] plays from now: a file on the phone, its start in the music cache, or the network. */
    private suspend fun playSource(item: MediaItem): String = kotlinx.coroutines.withContext(runtime.dispatchers.io) {
        if (TrackAnalysis.localSource(context, item) != null) "file"
        else if (item.localConfiguration?.customCacheKey?.let { MusicDiskCache.get(context).isCached(it, 0, CACHED_HEAD_BYTES) } == true) "cache"
        else "network"
    }
    private fun gainDb(gain: Float) = if (gain > 0f) (20 * kotlin.math.log10(gain)) else 0f
    /** Research report 31 Oct, 1.4: where each song is sung, from its synced lyrics; null when it has none. */
    private val vocals = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, List<LongRange>>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LongRange>>?) = size > 64
    })
    /**
     * A download's own lyrics (read with its analysis), or those loaded in this session (2.6: the next song's too, on free
     * data); else (2.6, Riff+) where its analysed windows are sung, from Sing's kept instrumental. Nothing is fetched here.
     */
    private fun vocalsOf(item: MediaItem): List<LongRange>? = vocals[item.mediaId]
        ?: LyricsRepository.heard(item.mediaId)?.let { spansOf(it) }?.also { vocals[item.mediaId] = it }
        ?: listOfNotNull(envelopes["${item.mediaId}:tail"]?.sungSpans(), headOf(item.mediaId)?.sungSpans()).takeIf { it.isNotEmpty() }?.flatten()
    private fun spansOf(document: LyricsDocument): List<LongRange>? = document.takeIf { it.timed }?.let { vocalSpans(it.lines) }?.takeIf { it.isNotEmpty() }
    /** The plan last written to the event log, so each blend's says once what it chose. */
    private var notedPlan: String? = null
    private fun notePlan(outgoing: MediaItem, incoming: MediaItem, plan: SmartPlan) {
        val tailKey = "${outgoing.mediaId}:tail"; val headKey = headKey(incoming.mediaId)
        val tail = envelopes[tailKey]; val head = envelopes[headKey]
        val line = automixInputs(tail?.let { origins[tailKey] }, head?.let { origins[headKey] }, tail?.beats, head?.beats,
            envelopesWithModel == true) + automixPlanFields(plan, outgoing.mediaId in songs, incoming.mediaId in songs)
        val key = "${outgoing.mediaId} $line"
        if (key == notedPlan) return
        notedPlan = key; events.append("automix_plan $line")
    }
    /** The last smart blend that played, for the stats panel. */
    @Volatile var lastBlend: AutomixNote? = null; private set
    private var crossfader: Crossfader? = null
    /** Automix 4.2, shape C: both songs of a blend through the main player's one track. */
    private val deck = if (DECK_MIX) DeckMixer(DeckOutput { events.append(it) }) else null
    private var tailAudioEffects: AudioSessionEffects? = null
    private var tailNormalization: Pair<Player, PcmVolumeBoost>? = null
    private var loggedNormalization = 1f
    /** Q18-077: the entry and loudness last written as loudness_track, so each track says once what it had. */
    private var loggedTrack: Pair<String, Double?>? = null
    /** Provider loudness by queue entry, learned when an entry's stream or download is opened. Durable values only. */
    private val entryLoudness = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Double>(64, .75f, true) {
        // Most recently used last; the playing entry is read at every change, so it is never the one dropped.
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>?) = size > 2048
    })
    /** Q18-106: entries whose stream or download was opened without a usable loudness, so their line can be written. */
    private val openedWithoutLoudness = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Unit>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > 2048
    })

    /** Path A: where [item]'s sound ends, when its tail has been read and the switch is on. */
    private fun audibleEnd(item: MediaItem): Long? = if (!boostPrefs.getBoolean(SKIP_END_SILENCE_KEY, false)) null
        else envelopes["${item.mediaId}:tail"]?.audibleEndMs()
    /** The song whose unread stream tail was last written to the event log, so each says it once. */
    private var notedTail: String? = null
    /** Near the end of a stream whose tail was never read, what the cache held of it: why Path B was left to do it. */
    private fun noteMissingTail(main: Player, item: MediaItem) {
        if (!boostPrefs.getBoolean(SKIP_END_SILENCE_KEY, false) || item.localConfiguration?.customCacheKey == null) return
        val duration = main.duration
        if (duration <= 0 || duration - main.currentPosition > ANALYSIS_TAIL_MS / 2 || envelopes["${item.mediaId}:tail"] != null) return
        val key = silenceKey(main)
        if (notedTail == key) return
        notedTail = key
        scope.launch(runtime.dispatchers.io) {
            val state = TrackAnalysis.cachedState(context, item, duration) ?: return@launch
            events.append("stream_tail_unread known=${state.known} init=${state.head} cached=${state.tail} ms=${state.tailMs}")
        }
    }
    private fun silenceKey(main: Player) = "${main.currentMediaItemIndex}:${main.currentMediaItem?.mediaId}"
    private fun followSkipAll(main: ExoPlayer) {
        val skipAll = if (PlaybackModes.watches(main.currentMediaItem)) PlaybackModes.watchSkipsSilence else boostPrefs.getBoolean(SKIP_ALL_SILENCE_KEY, false)
        if (main.skipSilenceEnabled != skipAll) main.skipSilenceEnabled = skipAll
    }
    private fun watchSilence(main: ExoPlayer) {
        analyseAround(main)
        main.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { followSkipAll(main); analyseAround(main) }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = analyseAround(main)
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) sought = silenceKey(main) to newPosition.positionMs
            }
        })
        silenceMonitor?.cancel()
        silenceMonitor = scope.launch {
            var ticks = 0
            while (true) {
                // Four times a second only while the end of a song is listened for; the rest is as well looked at once.
                val steps = if (boostPrefs.getBoolean(SKIP_END_SILENCE_KEY, false)) 1 else SELDOM_STEPS
                runtime.wait(if (main.isPlaying) 250L * steps else 2_000L)
                followSkipAll(main)
                val skipEnd = boostPrefs.getBoolean(SKIP_END_SILENCE_KEY, false)
                silenceWatch.enabled = skipEnd
                if (!main.isPlaying) continue
                val item = main.currentMediaItem ?: continue
                // A stream's tail, once the player has cached it to the end (about 50 s ahead of what is heard).
                val round = ticks / CACHED_TAIL_EVERY; ticks += steps
                if (ticks / CACHED_TAIL_EVERY != round && item.localConfiguration?.customCacheKey != null) {
                    analyse(item, "tail", main.duration)
                    // Its start too, once it has played to the end, kept for the next time it comes up next.
                    if (main.duration > 0 && main.duration - main.currentPosition < ANALYSIS_TAIL_MS) analyse(item, "head", main.duration)
                    // The next song's start, as its preload grows (2.1).
                    main.nextMediaItemIndex.takeIf { it >= 0 }?.let { analyse(main.getMediaItemAt(it), "head") }
                }
                if (!skipEnd) continue
                noteMissingTail(main, item)
                val quiet = silenceWatch.meter.quietMs
                if (SongCrossfadeState.active != null) continue
                val end = audibleEnd(item)
                if (shouldSkipSilence(true, quiet, main.currentPosition, main.duration, main.isPlaying,
                        main.hasNextMediaItem(), main.repeatMode == Player.REPEAT_MODE_ONE, crossfadeSkipsItem(item),
                        sought?.takeIf { it.first == silenceKey(main) }?.second, end)) {
                    events.append("silence_skip at=${main.currentPosition} quiet_ms=$quiet path=${if (end == null) "b" else "a"}")
                    val nextIndex = main.nextMediaItemIndex
                    if (nextIndex >= 0) markAutoAdvance("$nextIndex:${main.getMediaItemAt(nextIndex).mediaId}")
                    main.seekToNextMediaItem()
                }
            }
        }
    }
    private fun currentBoostGain() = maxOf(boostGain(boostPrefs.getBoolean("enabled", false), boostPrefs.getInt("percent", 200)), screenGain.value)
    private fun updateBoost() {
        audioEffects.setGain(currentBoostGain())
        tailAudioEffects?.setGain(currentBoostGain())
        update()
    }
    private fun normalizationFor(item: MediaItem?) = (if (PlaybackModes.watches(item)) screenTrim.value else 1f) * normalizationGain(if (PlaybackModes.watches(item)) PlaybackModes.watchEvens else boostPrefs.getBoolean(NORMALIZE_KEY, false), item?.entryId()?.let(entryLoudness::get))

    /** May be called from a loader thread, usually before the entry's first audio is decoded. */
    fun learnLoudness(item: MediaItem, loudnessDb: Double?) {
        val entry = item.entryId(); val value = validLoudnessDb(loudnessDb)
        if (entry.isEmpty()) return
        if (value == null) { if (openedWithoutLoudness.put(entry, Unit) == null) scope.launch { update() }; return }
        if (entryLoudness.put(entry, value) == value) return
        scope.launch { update() }
    }
    /**
     * Normalize volume: each player's own static gain for the track it is playing, applied in its PCM stage. The
     * player's level stays with crossfade and the sleep timer; the booster keeps its own gain.
     */
    fun update() {
        player()?.let {
            val gain = normalizationFor(it.currentMediaItem); volumeBoost.boost.trim = gain
            if (gain != loggedNormalization) { loggedNormalization = gain; events.append("normalize gain_db=${normalizationDecibels(gain)}") }
            val entry = it.currentMediaItem?.entryId().orEmpty()
            val track = entry to entryLoudness[entry]
            if (loudnessTrackDue(entry, track.second, openedWithoutLoudness.containsKey(entry), loggedTrack)) {
                loggedTrack = track
                events.append(loudnessTrackEvent(boostPrefs.getBoolean(NORMALIZE_KEY, false), track.second, gain))
            }
        }
        tailNormalization?.let { (tail, stage) -> stage.trim = normalizationFor(tail.currentMediaItem) }
    }

    /** Reads the saved settings and follows later changes to them. Before the players exist. */
    fun start() {
        updateBoost()
        boostPrefs.registerOnSharedPreferenceChangeListener(boostListener)
        scope.launch { screenGain.drop(1).collect { updateBoost() } }; scope.launch { screenTrim.drop(1).collect { update() } }
        editionAudio.start()
    }
    /** The main player's renderers, with the equalizer and then the booster in its PCM stage. */
    fun renderers() = riffAudioRenderers(context, volumeBoost, silenceWatch, *editionAudio.beforeBoost.toTypedArray(),
        after = deck?.let { deckStages() + it.output.mainTap } ?: emptyList(), provider = deck?.output?.provider)
    /**
     * Builds the crossfade. The outgoing song plays on a second player made here on demand: same sources and
     * loudness, no audio focus and no session of its own.
     */
    fun createCrossfade(mediaFactory: MediaSource.Factory, sleepActive: () -> Boolean, tailItem: (MediaItem) -> MediaItem,
        tailReleased: (MediaItem) -> Unit = {}) {
        val audioAttributes = AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build()
        val pcmOnly = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build()
        crossfader = Crossfader(context, scope, createTail = {
            // Match the main player's frequent position updates for muted synchronization.
            val processor = VolumeBoostProcessor()
            val tailStages = editionAudio.createTail()
            val tail = ExoPlayer.Builder(context, riffAudioRenderers(context, processor, *tailStages.processors.toTypedArray(),
                after = deck?.let { deckStages() + it.newTap() } ?: emptyList())).setMediaSourceFactory(mediaFactory).setLoadControl(riffLoadControl())
                .experimentalSetDynamicSchedulingEnabled(false).build()
            tail.setAudioAttributes(audioAttributes, false)
            tail.trackSelectionParameters = tail.trackSelectionParameters.buildUpon().setAudioOffloadPreferences(pcmOnly).build()
            val effects = AudioSessionEffects(context, processor.boost)
            tailAudioEffects = effects
            effects.setGain(currentBoostGain()); effects.attach(tail.audioSessionId)
            tailNormalization = tail to processor.boost
            tail.addListener(object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) = effects.attach(audioSessionId)
                // The outgoing song keeps its own gain to the end of the blend.
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val gain = normalizationFor(mediaItem); processor.boost.trim = gain
                    if (gain != 1f) events.append("normalize_outgoing gain_db=${normalizationDecibels(gain)}")
                }
            })
            tail to { tailStages.release(); if (tailAudioEffects === effects) tailAudioEffects = null; if (tailNormalization?.first === tail) tailNormalization = null; effects.release() }
        }, sleepActive = sleepActive, tailItem = tailItem, tailReleased = tailReleased,
            onBlend = { SongCrossfadeState.active = it }, clock = runtime.clocks::monotonicMillis, wait = runtime.wait,
            smart = ::smartBlend, audibleEnd = ::audibleEnd, shelved = editionAudio.shelfLanes != null,
            echo = editionAudio.echo, source = ::playSource, started = ::blendStarted,
            // 3.1: the tail's lane applies at once; the main player's waits for the seek to its new song.
            // 4.2: while shape C is armed the main player's frames before its seek are heard, so its lane waits unsilenced.
            lanes = { out, inc -> tailNormalization?.second?.lane = out; volumeBoost.boost.arm(inc, silent = deck?.output?.armed == null)
                editionAudio.shelfLanes?.invoke(out, inc) },
            mainLane = { volumeBoost.boost.lane = it }, onBluetooth = { mediaOnBluetooth(context) },
            boostGain = ::currentBoostGain, deck = deck,
            skipBlend = ::plainJoin, onAutoAdvance = ::markAutoAdvance) { events.append(it) }
    }
    /** M3 H3/H4: tracks an automatic seek initiated by Crossfade, Automix, or Skip End Silence so it counts as finished. */
    @Volatile private var pendingAutoAdvance: String? = null
    internal fun markAutoAdvance(target: String) { pendingAutoAdvance = target }
    internal fun consumeAutoAdvance(index: Int, mediaId: String?): Boolean {
        val expected = pendingAutoAdvance ?: return false
        pendingAutoAdvance = null
        return mediaId != null && expected == "$index:$mediaId"
    }
    /** Called while the main player is being built, once it has an audio session. */
    fun attach(main: ExoPlayer) { audioEffects.attach(main.audioSessionId); crossfader?.start(main); watchSilence(main) }
    fun audioSessionChanged(audioSessionId: Int) = audioEffects.attach(audioSessionId)
    /** Ends a blend in progress at once: the queue is being replaced, or a sleep timer was set. */
    fun cancelBlend() { pendingAutoAdvance = null; crossfader?.cancel() }
    fun release() {
        boostPrefs.unregisterOnSharedPreferenceChangeListener(boostListener)
        editionAudio.release()
        silenceMonitor?.cancel()
        crossfader?.release()
        audioEffects.release()
    }
}
