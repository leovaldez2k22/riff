package com.musicglass.personal

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Target clip bounds (30–45 s) for Wrapped category soundtrack previews (review 1.6). */
internal const val TOYBOX_CLIP_MIN_MS = 30_000L
internal const val TOYBOX_CLIP_MAX_MS = 45_000L
private const val TOYBOX_CLIP_TARGET_MS = 38_000L
/** Where a song without an analysed peak starts: a third in, past an intro but before the body. */
internal const val TOYBOX_CUE_FRACTION = .33
/** Two decks, one song each: the incoming song takes this long to arrive as the old one leaves. */
internal const val TOYBOX_CROSSFADE_MS = 2_000L
/** A pause, a share or leaving the story dips out over this long (600–1000 ms, owner's audio overhaul). */
internal const val TOYBOX_FADE_MS = 400L
private const val TOYBOX_FADE_TICK_MS = 25L
/** A song holds for three or four scenes before the story moves on to the next one. */
internal const val TOYBOX_RUN_MIN = 3
internal const val TOYBOX_RUN_MAX = 4
/** The window of Automix analysis averaged to find a song's loudest segment. */
internal const val TOYBOX_PEAK_WINDOW_MS = 5_000L

/** Ordered story categories in Toybox (`CAT[id].s` in assets/toybox/ui.js). */
internal val TOYBOX_CATEGORIES = listOf("open", "min", "song", "art", "who", "true", "quirk", "gift", "card")

private val TOYBOX_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** Extracts a playable 11-character YouTube video ID from an Encore song key, or null. */
internal fun extractPlayableVideoId(encoreKey: String): String? =
    encoreKey.removePrefix("yt:").takeIf { TOYBOX_VIDEO_ID.matches(it) }

/**
 * Assigns one different top song per Wrapped category (review 1.6, owner answer #2).
 * Kept for the page's older per-category messages and as the fallback when no scene list arrives; the story itself
 * now uses [planToyboxScenes], which holds a song across a run of scenes instead of changing it at every category.
 */
internal fun assignCategorySongs(categories: List<String>, songKeys: List<String>): Map<String, String> {
    val ids = songKeys.mapNotNull(::extractPlayableVideoId).distinct()
    if (ids.isEmpty()) return emptyMap()
    val result = LinkedHashMap<String, String>()
    if ("song" in categories) result["song"] = ids.first()
    var nextIndex = if ("song" in result && ids.size > 1) 1 else 0
    for (category in categories) {
        if (category in result) continue
        result[category] = ids[nextIndex % ids.size]
        nextIndex++
    }
    return result
}

/** The hold length of one run: three or four scenes, varying with the story's seed so no two nights feel the same. */
internal fun toyboxRunLength(seed: Int, at: Int): Int =
    TOYBOX_RUN_MIN + Math.floorMod(seed + at, TOYBOX_RUN_MAX - TOYBOX_RUN_MIN + 1)

/**
 * The soundtrack of a whole story: one song for each scene, in order.
 *
 * A song holds for a run of three or four scenes, so swiping through the story does not swap the music at every
 * scene. The exceptions are scenes of the "song" category, which put the year's #1 song on screen: those always play
 * that song, and the run starts again from there. The story opens on the second top song so the #1 song arrives as a
 * highlight rather than as the wallpaper. Null when there is no playable song at all.
 */
internal fun planToyboxScenes(sceneCategories: List<String>, songKeys: List<String>, seed: Int = 0): List<String?> {
    if (sceneCategories.isEmpty()) return emptyList()
    val ids = songKeys.mapNotNull(::extractPlayableVideoId).distinct()
    if (ids.isEmpty()) return List(sceneCategories.size) { null }
    if (ids.size == 1) return List(sceneCategories.size) { ids[0] }
    val plan = ArrayList<String?>(sceneCategories.size)
    var current = ids[1]
    var pick = 1
    var left = toyboxRunLength(seed, 0)
    sceneCategories.forEachIndexed { index, category ->
        if (category == "song") {
            current = ids[0]
            left = toyboxRunLength(seed, index + 1)
        } else if (index > 0 && left <= 0) {
            pick = (pick + 1) % ids.size
            if (ids[pick] == current) pick = (pick + 1) % ids.size
            current = ids[pick]
            left = toyboxRunLength(seed, index)
        }
        plan += current
        left--
    }
    return plan
}

/**
 * Chooses a 30–45 s audio-only clip window inside [durationMs]. A [peakMs] from Automix's analysis starts the clip
 * at the song's loudest segment; without one the clip starts a third in, and its own fade-in covers the entry.
 */
internal fun toyboxClipWindow(durationMs: Long, peakMs: Long? = null): Pair<Long, Long> {
    if (durationMs <= 0L) return 0L to TOYBOX_CLIP_TARGET_MS
    if (durationMs <= TOYBOX_CLIP_TARGET_MS) return 0L to durationMs
    val latest = (durationMs - TOYBOX_CLIP_TARGET_MS).coerceAtLeast(0L)
    val start = if (peakMs != null) {
        peakMs.coerceIn(0L, latest)
    } else {
        (durationMs * TOYBOX_CUE_FRACTION).toLong().coerceIn(0L, latest)
    }
    return start to (start + TOYBOX_CLIP_TARGET_MS).coerceAtMost(durationMs)
}

/**
 * The start of the loudest [windowMs] of [loudnessDb], which begins at [startMs] in the song and holds one block per
 * [blockMs]. This is the cue Automix's analysis gives the story; null when the stretch has no sound at all.
 */
internal fun toyboxLoudestCueMs(
    loudnessDb: FloatArray,
    startMs: Long = 0L,
    blockMs: Long = ENVELOPE_BLOCK_MS.toLong(),
    windowMs: Long = TOYBOX_PEAK_WINDOW_MS,
): Long? {
    if (loudnessDb.isEmpty() || blockMs <= 0L) return null
    val window = (windowMs / blockMs).toInt().coerceIn(1, loudnessDb.size)
    var best = Double.NEGATIVE_INFINITY
    var at = -1
    var sum = 0.0
    for (i in loudnessDb.indices) {
        sum += maxOf(loudnessDb[i], AUDIBLE_DBFS).toDouble()
        if (i >= window) sum -= maxOf(loudnessDb[i - window], AUDIBLE_DBFS).toDouble()
        if (i >= window - 1) {
            val mean = sum / window
            if (mean > best) {
                best = mean
                at = i - window + 1
            }
        }
    }
    if (at < 0 || best <= AUDIBLE_DBFS) return null
    return startMs + at * blockMs
}

/** Equal-power gain along a fade: 0→1 rising, 1→0 falling, both by the same curve so the join is seamless. */
internal fun toyboxFadeGain(progress: Float, rising: Boolean): Float {
    val p = progress.coerceIn(0f, 1f)
    return if (rising) sin(p * (PI / 2)).toFloat() else cos(p * (PI / 2)).toFloat()
}

/** One scene the page names: its place in the story and its category ("song", "art", "quirk"…). */
internal data class ToyboxScene(val index: Int, val category: String)

/** Reads the page's `scene` message: "3|song" is scene 3 of the song category; "open" is an older category-only word. */
internal fun toyboxSceneMessage(text: String): ToyboxScene? {
    if (text.isBlank()) return null
    val parts = text.split('|', limit = 2)
    if (parts.size == 1) return ToyboxScene(-1, parts[0].trim().take(20))
    val index = parts[0].trim().toIntOrNull()?.takeIf { it in 0..999 } ?: return null
    return ToyboxScene(index, parts[1].trim().take(20))
}

/**
 * Where the clip for [videoId] should start, from the Automix analysis already on the phone: the loudest 5 s of the
 * song's head (or its tail when no head was kept). Null when the song has never been analysed.
 */
internal fun toyboxCueMs(context: Context, videoId: String): Long? {
    if (videoId.isBlank()) return null
    val mediaId = if (videoId.startsWith("yt:")) videoId else "yt:$videoId"
    val store = AnalysisStore.get(context)
    val envelope = runCatching { store.read("$mediaId:head", beatModel = false) }.getOrNull()
        ?: runCatching { store.read("$mediaId:tail", beatModel = false) }.getOrNull()
        ?: return null
    val lane = envelope.kDb?.takeIf { it.size == envelope.loudnessDb.size } ?: envelope.loudnessDb
    return toyboxLoudestCueMs(lane, envelope.startMs)
}

/** Lightweight audio-only clip player seam for [ToyboxSoundtrackController]. */
internal interface ToyboxAudioEngine {
    /** Plays [stream] from [startMs] to [endMs], crossfading from whatever is playing now. */
    fun play(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit)
    /** Buffers [stream] on the spare deck so the next [play] of it starts at once; optional for test engines. */
    fun preload(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit) {}
    fun pause()
    fun resume()
    fun stop()
    fun release()
}

/**
 * Dedicated Media3 player pair for Wrapped previews: audio-only, completely separate from [MusicPlaybackService] and
 * [EncoreTracker] so previews never count as plays in listening history and never touch the user's queue.
 *
 * One deck plays while the other is prepared with the next song. A change is an equal-power crossfade of
 * [TOYBOX_CROSSFADE_MS]; a pause, a share or leaving fades out over [TOYBOX_FADE_MS] and a resume fades back in.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class ExoToyboxAudioEngine(context: Context) : ToyboxAudioEngine {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val players = arrayOfNulls<ExoPlayer>(2)
    private val keys = arrayOfNulls<String>(2)
    private val errors = arrayOfNulls<() -> Unit>(2)
    private var active = -1
    private var preloaded = -1
    private var fade: Runnable? = null
    /** A preload asked for while a fade still owns the spare deck; run when that fade ends. */
    private var pendingPreload: Pair<String, () -> Unit>? = null
    private var closing = false
    private var released = false

    private fun keyOf(stream: ProviderStream): String = stream.sourceVideoId?.takeIf { it.isNotBlank() } ?: stream.url

    private fun ensure(index: Int): ExoPlayer = players[index] ?: run {
        val exo = ExoPlayer.Builder(appContext).build()
        exo.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            false,
        )
        exo.repeatMode = Player.REPEAT_MODE_ONE
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                errors[index]?.invoke()
            }
        })
        players[index] = exo
        exo
    }

    private fun prepare(index: Int, stream: ProviderStream, startMs: Long, endMs: Long) {
        val exo = ensure(index)
        val dataFactory = DefaultHttpDataSource.Factory().apply {
            if (stream.headers.isNotEmpty()) setDefaultRequestProperties(stream.headers)
        }
        val mediaItem = MediaItem.Builder()
            .setUri(stream.url)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs.coerceAtLeast(0L))
                    .setEndPositionMs(endMs.coerceAtLeast(startMs + 1_000L))
                    .build()
            )
            .build()
        exo.setMediaSource(DefaultMediaSourceFactory(dataFactory).createMediaSource(mediaItem))
        exo.prepare()
        keys[index] = keyOf(stream)
    }

    override fun play(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit) {
        if (released || closing) return
        val key = keyOf(stream)
        if (pendingPreload?.first == key) pendingPreload = null
        val now = active
        if (now >= 0 && keys[now] == key) {
            val same = players[now]
            if (same != null && same.playbackState != Player.STATE_IDLE) {
                errors[now] = onError
                cancelFade()
                same.volume = 1f
                same.playWhenReady = true
                return
            }
        }
        cancelFade()
        val target = if (preloaded >= 0 && keys[preloaded] == key && players[preloaded]?.playbackState != Player.STATE_IDLE) {
            preloaded.also { preloaded = -1 }
        } else {
            if (now == 0) 1 else 0
        }
        errors[target] = onError
        val player = ensure(target)
        val ready = keys[target] == key && player.playbackState != Player.STATE_IDLE
        if (!ready) prepare(target, stream, startMs, endMs)
        if (now < 0 || now == target) {
            active = target
            player.playWhenReady = true
            ramp(TOYBOX_FADE_MS) { p -> player.volume = toyboxFadeGain(p, rising = true) }
            return
        }
        val old = players[now]
        if (old == null) {
            active = target
            player.volume = 1f
            player.playWhenReady = true
            return
        }
        val outFrom = old.volume
        val inFrom = player.volume
        player.playWhenReady = true
        active = target
        ramp(TOYBOX_CROSSFADE_MS, work = { p ->
            old.volume = outFrom * toyboxFadeGain(p, rising = false)
            player.volume = inFrom + (1f - inFrom) * toyboxFadeGain(p, rising = true)
        }, done = {
            old.volume = 0f
            old.pause()
            old.stop()
            old.clearMediaItems()
            keys[now] = null
            errors[now] = null
        })
    }

    override fun preload(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit) {
        if (released || closing) return
        val key = keyOf(stream)
        if (fade != null) {
            pendingPreload = key to { preload(stream, startMs, endMs, onError) }
            return
        }
        pendingPreload = null
        if (active >= 0 && keys[active] == key) return
        if (preloaded >= 0 && keys[preloaded] == key) {
            errors[preloaded] = onError
            return
        }
        val target = if (active == 0) 1 else 0
        errors[target] = onError
        prepare(target, stream, startMs, endMs)
        val player = ensure(target)
        player.volume = 0f
        player.playWhenReady = false
        preloaded = target
    }

    override fun pause() {
        if (released || closing) return
        val index = active
        val player = if (index >= 0) players[index] else null
        if (player == null || !player.playWhenReady) return
        cancelFade()
        silenceSpare(index)
        val from = player.volume
        ramp(TOYBOX_FADE_MS, work = { p -> player.volume = from * toyboxFadeGain(p, rising = false) }, done = {
            player.playWhenReady = false
            player.volume = 1f
        })
    }

    override fun resume() {
        if (released || closing) return
        val index = active
        val player = (if (index >= 0) players[index] else null) ?: return
        if (player.playWhenReady && player.volume >= 1f) return
        cancelFade()
        if (!player.playWhenReady) {
            player.volume = 0f
            player.playWhenReady = true
            ramp(TOYBOX_FADE_MS) { p -> player.volume = toyboxFadeGain(p, rising = true) }
        } else {
            val from = player.volume
            ramp(TOYBOX_FADE_MS) { p -> player.volume = from + (1f - from) * toyboxFadeGain(p, rising = true) }
        }
    }

    override fun stop() {
        if (released || closing) return
        cancelFade()
        pendingPreload = null
        preloaded = -1
        val index = active
        val player = if (index >= 0) players[index] else null
        silenceSpare(index)
        if (player == null || !player.playWhenReady) {
            stopAll()
            return
        }
        val from = player.volume
        ramp(TOYBOX_FADE_MS, work = { p -> player.volume = from * toyboxFadeGain(p, rising = false) }, done = {
            stopAll()
        })
    }

    override fun release() {
        if (released || closing) return
        closing = true
        cancelFade()
        pendingPreload = null
        val index = active
        val player = if (index >= 0) players[index] else null
        silenceSpare(index)
        if (player != null && player.playWhenReady) {
            val from = player.volume
            ramp(TOYBOX_FADE_MS, work = { p -> player.volume = from * toyboxFadeGain(p, rising = false) }, done = {
                releaseAll()
            })
        } else {
            releaseAll()
        }
    }

    private fun silenceSpare(keep: Int) {
        for (i in players.indices) {
            if (i == keep || i == preloaded) continue
            val player = players[i] ?: continue
            player.pause()
            player.stop()
            player.clearMediaItems()
            player.volume = 0f
            keys[i] = null
            errors[i] = null
        }
    }

    private fun stopAll() {
        for (i in players.indices) {
            players[i]?.let { player ->
                player.pause()
                player.stop()
                player.clearMediaItems()
                player.volume = 0f
            }
            keys[i] = null
            errors[i] = null
        }
        active = -1
        preloaded = -1
    }

    private fun releaseAll() {
        for (i in players.indices) {
            players[i]?.release()
            players[i] = null
            keys[i] = null
            errors[i] = null
        }
        active = -1
        preloaded = -1
        closing = false
        released = true
    }

    private fun cancelFade() {
        fade?.let(handler::removeCallbacks)
        fade = null
    }

    private fun ramp(ms: Long, done: () -> Unit = {}, work: (Float) -> Unit) {
        cancelFade()
        val began = SystemClock.uptimeMillis()
        val run = object : Runnable {
            override fun run() {
                if (released) return
                val progress = if (ms <= 0L) 1f else ((SystemClock.uptimeMillis() - began).toFloat() / ms).coerceIn(0f, 1f)
                runCatching { work(progress) }
                if (progress < 1f) {
                    handler.postDelayed(this, TOYBOX_FADE_TICK_MS)
                } else {
                    fade = null
                    runCatching { done() }
                    pendingPreload?.let { (_, run) -> pendingPreload = null; if (!released && !closing) run() }
                }
            }
        }
        fade = run
        handler.post(run)
    }
}

/**
 * Coordinates the story's soundtrack: one song held across a run of scenes (see [planToyboxScenes]), the next
 * song resolved and buffered during the scene before it is needed, a two-second crossfade at each change, a cue at
 * the song's analysed peak (or a third in), and gentle fades on pause, share and leaving.
 *
 * The page's own WebAudio loop is the fallback only while no external song is playing: a failed change keeps the
 * song already playing rather than dropping into the synth.
 */
internal class ToyboxSoundtrackController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val songKeys: List<String>,
    private val resolveAudio: suspend (String) -> Result<ProviderStream>,
    private val engine: ToyboxAudioEngine,
    private val onExternalSound: (Boolean) -> Unit,
    private val seed: Int = 0,
    private val peakCue: (String, Long) -> Long? = { _, _ -> null },
) {
    private var soundOn = false
    private var holdPaused = false
    private var released = false
    private var sceneIndex: Int? = null
    private var sceneCategory = ""
    private var categories: List<String> = emptyList()
    private var sceneSongs: List<String?> = emptyList()
    private val fallbackSongs = assignCategorySongs(TOYBOX_CATEGORIES, songKeys)
    private var playingVideoId: String? = null
    private var activeExternal = false
    private var resolveJob: Job? = null
    private var preloadJob: Job? = null
    private var preloadedId: String? = null
    private var preloadedStream: ProviderStream? = null
    private var preloadedWindow: Pair<Long, Long>? = null

    /** The story's scenes, in order, as categories ("open", "song", "quirk"…); the per-scene plan is made from them. */
    fun onSceneList(sceneCategories: List<String>) {
        if (released) return
        val clean = sceneCategories.map { it.trim().ifBlank { "quirk" } }
        if (clean.isEmpty() || clean == categories) return
        categories = clean
        sceneSongs = planToyboxScenes(clean, songKeys, seed)
        if (soundOn && !holdPaused) {
            val index = sceneIndex ?: return
            playScene(index, sceneCategory)
        }
    }

    /** One scene, as the page names it: its index and category (see [toyboxSceneMessage]). */
    fun onScene(text: String) {
        if (released) return
        val scene = toyboxSceneMessage(text) ?: return
        if (scene.index >= 0) sceneIndex = scene.index
        sceneCategory = scene.category
        if (soundOn && !holdPaused) playScene(scene.index, scene.category)
    }

    fun onSoundEnabled(enabled: Boolean) {
        if (released) return
        soundOn = enabled
        if (!enabled) {
            resolveJob?.cancel()
            preloadJob?.cancel()
            playingVideoId = null
            clearPreloaded()
            engine.stop()
            setExternal(false)
        } else if (!holdPaused) {
            playScene(sceneIndex ?: -1, sceneCategory)
        }
    }

    fun onHoldPaused(paused: Boolean) {
        if (released) return
        holdPaused = paused
        if (!soundOn) return
        if (paused) {
            if (activeExternal) engine.pause()
        } else {
            if (activeExternal) engine.resume() else playScene(sceneIndex ?: -1, sceneCategory)
        }
    }

    /** Share: the song dips out, but stays where it is so [onShareFinished] can bring it back. */
    fun onShareStarted() {
        if (released) return
        resolveJob?.cancel()
        if (activeExternal) engine.pause()
    }

    fun onShareFinished() {
        if (released || !soundOn || holdPaused) return
        if (activeExternal) engine.resume() else playScene(sceneIndex ?: -1, sceneCategory)
    }

    fun release() {
        if (released) return
        released = true
        resolveJob?.cancel()
        preloadJob?.cancel()
        playingVideoId = null
        clearPreloaded()
        engine.release()
        setExternal(false)
    }

    private fun playScene(index: Int, category: String) {
        val target = targetFor(index, category)
        if (target == null) {
            resolveJob?.cancel()
            preloadJob?.cancel()
            playingVideoId = null
            clearPreloaded()
            engine.stop()
            setExternal(false)
            return
        }
        if (target == playingVideoId && activeExternal) {
            // The run holds its song; the scene before the next change still buffers it.
            preloadNext(index, target)
            return
        }
        val stream = preloadedStream
        val window = preloadedWindow
        if (target == preloadedId && stream != null && window != null) {
            clearPreloaded()
            resolveJob?.cancel()
            preloadJob?.cancel()
            startTrack(target, stream, window)
            preloadNext(index, target)
            return
        }
        preloadJob?.cancel()
        resolveJob?.cancel()
        resolveJob = scope.launch {
            val resolved = withContext(io) { suspendCatching { resolveAudio(target) }.getOrElse { Result.failure(it) } }
            val stream = resolved.getOrNull()
            if (stream == null) {
                // No fallback tune: a song already playing stays; only a first failure leaves the page's own loop.
                if (!released && playingVideoId == null) setExternal(false)
                return@launch
            }
            val peak = withContext(io) { runCatching { peakCue(target, stream.durationMs ?: 0L) }.getOrNull() }
            if (!stillWanted(index, target)) return@launch
            startTrack(target, stream, toyboxClipWindow(stream.durationMs ?: 0L, peak))
            preloadNext(index, target)
        }
    }

    private fun startTrack(videoId: String, stream: ProviderStream, window: Pair<Long, Long>) {
        playingVideoId = videoId
        setExternal(true)
        engine.play(stream, window.first, window.second) {
            if (!released && playingVideoId == videoId) {
                playingVideoId = null
                setExternal(false)
            }
        }
        if (holdPaused) engine.pause()
    }

    /** The song after this scene's, resolved and buffered now so the next change has no wait. */
    private fun preloadNext(index: Int, current: String) {
        if (index < 0) return
        val next = sceneSongs.getOrNull(index + 1) ?: return
        if (next == current || next == preloadedId) return
        preloadJob?.cancel()
        preloadJob = scope.launch {
            val resolved = withContext(io) { suspendCatching { resolveAudio(next) }.getOrElse { Result.failure(it) } }
            val stream = resolved.getOrNull() ?: return@launch
            val peak = withContext(io) { runCatching { peakCue(next, stream.durationMs ?: 0L) }.getOrNull() }
            val window = toyboxClipWindow(stream.durationMs ?: 0L, peak)
            if (released || !soundOn || sceneIndex != index || sceneSongs.getOrNull(index + 1) != next) return@launch
            if (playingVideoId == next) return@launch
            preloadedId = next
            preloadedStream = stream
            preloadedWindow = window
            engine.preload(stream, window.first, window.second) {
                if (preloadedId == next) clearPreloaded()
            }
        }
    }

    private fun stillWanted(index: Int, videoId: String): Boolean {
        if (released || !soundOn) return false
        if (index >= 0 && sceneIndex != null && sceneIndex != index) return false
        return targetFor(index, sceneCategory) == videoId
    }

    private fun targetFor(index: Int, category: String): String? {
        if (index >= 0) sceneSongs.getOrNull(index)?.let { return it }
        return fallbackSongs[category] ?: fallbackSongs.values.firstOrNull()
    }

    private fun clearPreloaded() {
        preloadedId = null
        preloadedStream = null
        preloadedWindow = null
    }

    private fun setExternal(on: Boolean) {
        if (activeExternal != on) {
            activeExternal = on
            onExternalSound(on)
        }
    }
}
