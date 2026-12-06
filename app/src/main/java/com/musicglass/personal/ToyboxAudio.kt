package com.musicglass.personal

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Target clip bounds (30–45 s) for Wrapped category soundtrack previews (review 1.6). */
internal const val TOYBOX_CLIP_MIN_MS = 30_000L
internal const val TOYBOX_CLIP_MAX_MS = 45_000L
private const val TOYBOX_CLIP_TARGET_MS = 38_000L

/** Ordered story categories in Toybox (`CAT[id].s` in assets/toybox/ui.js). */
internal val TOYBOX_CATEGORIES = listOf("open", "min", "song", "art", "who", "true", "quirk", "gift", "card")

private val TOYBOX_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** Extracts a playable 11-character YouTube video ID from an Encore song key, or null. */
internal fun extractPlayableVideoId(encoreKey: String): String? =
    encoreKey.removePrefix("yt:").takeIf { TOYBOX_VIDEO_ID.matches(it) }

/**
 * Assigns one different top song per Wrapped category (review 1.6, owner answer #2).
 * The "song" category gets the user's #1 top song; every other category gets a distinct song from the remaining top list.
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

/** Chooses a 30–45 s audio-only clip window inside [durationMs]. */
internal fun toyboxClipWindow(durationMs: Long): Pair<Long, Long> {
    if (durationMs <= 0L) return 0L to TOYBOX_CLIP_TARGET_MS
    if (durationMs <= TOYBOX_CLIP_TARGET_MS) return 0L to durationMs
    val start = (durationMs * .25).toLong().coerceAtMost(durationMs - TOYBOX_CLIP_TARGET_MS).coerceAtLeast(0L)
    return start to (start + TOYBOX_CLIP_TARGET_MS).coerceAtMost(durationMs)
}

/** Lightweight audio-only clip player seam for [ToyboxSoundtrackController]. */
internal interface ToyboxAudioEngine {
    fun play(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit)
    fun pause()
    fun resume()
    fun stop()
    fun release()
}

/**
 * Dedicated Media3 ExoPlayer for Wrapped previews: audio-only, completely separate from [MusicPlaybackService] and
 * [EncoreTracker] so previews never count as plays in listening history and never touch the user's queue.
 */
internal class ExoToyboxAudioEngine(context: Context) : ToyboxAudioEngine {
    private val appContext = context.applicationContext
    private var player: ExoPlayer? = null
    private var onErrorCallback: (() -> Unit)? = null

    private fun ensurePlayer(): ExoPlayer = player ?: ExoPlayer.Builder(appContext).build().also { exo ->
        exo.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            false,
        )
        exo.repeatMode = Player.REPEAT_MODE_ONE
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                onErrorCallback?.invoke()
            }
        })
        player = exo
    }

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    override fun play(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit) {
        onErrorCallback = onError
        val exo = ensurePlayer()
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
        val source = DefaultMediaSourceFactory(dataFactory).createMediaSource(mediaItem)
        exo.setMediaSource(source)
        exo.prepare()
        exo.playWhenReady = true
    }

    override fun pause() { player?.playWhenReady = false }
    override fun resume() { player?.playWhenReady = true }
    override fun stop() { player?.stop(); player?.clearMediaItems() }
    override fun release() { onErrorCallback = null; player?.release(); player = null }
}

/**
 * Coordinates category-specific top-song clips during Wrapped (review 1.6):
 * - Plays a 30–45 s audio-only stream for each category (mobile data OK, never counted as a play).
 * - Yields to Toybox's built-in WebAudio synth whenever offline, unplayable, or on stream error.
 * - Pauses on hold-pause (1.4), stops on Share (1.5) or mute, and releases cleanly on leave.
 */
internal class ToyboxSoundtrackController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val categorySongs: Map<String, String>,
    private val resolveAudio: suspend (String) -> Result<ProviderStream>,
    private val engine: ToyboxAudioEngine,
    private val onExternalSound: (Boolean) -> Unit,
) {
    private var soundOn = false
    private var holdPaused = false
    private var currentCategory: String? = null
    private var playingVideoId: String? = null
    private var resolveJob: Job? = null
    private var activeExternal = false
    private var released = false

    fun onSoundEnabled(enabled: Boolean) {
        if (released) return
        soundOn = enabled
        if (!enabled) {
            resolveJob?.cancel()
            playingVideoId = null
            engine.stop()
            setExternal(false)
        } else if (!holdPaused) {
            currentCategory?.let(::startForCategory)
        }
    }

    fun onSceneCategory(category: String) {
        if (released || category.isBlank()) return
        val changed = category != currentCategory
        currentCategory = category
        if (soundOn && !holdPaused && (changed || playingVideoId == null)) {
            startForCategory(category)
        }
    }

    fun onHoldPaused(paused: Boolean) {
        if (released) return
        holdPaused = paused
        if (!soundOn) return
        if (paused) {
            if (activeExternal) engine.pause()
        } else {
            if (activeExternal) engine.resume() else currentCategory?.let(::startForCategory)
        }
    }

    fun onShareStarted() {
        if (released) return
        resolveJob?.cancel()
        playingVideoId = null
        engine.stop()
        setExternal(false)
    }

    fun release() {
        if (released) return
        released = true
        resolveJob?.cancel()
        playingVideoId = null
        engine.release()
        setExternal(false)
    }

    private fun startForCategory(category: String) {
        val videoId = categorySongs[category] ?: categorySongs.values.firstOrNull()
        if (videoId == null) {
            playingVideoId = null
            engine.stop()
            setExternal(false)
            return
        }
        if (videoId == playingVideoId && activeExternal) return
        resolveJob?.cancel()
        resolveJob = scope.launch {
            val resolved = withContext(io) { suspendCatching { resolveAudio(videoId) }.getOrElse { Result.failure(it) } }
            if (released || !soundOn || currentCategory != category) return@launch
            resolved.fold(
                onSuccess = { stream ->
                    if (released || !soundOn || currentCategory != category) return@fold
                    val (startMs, endMs) = toyboxClipWindow(stream.durationMs ?: 0L)
                    playingVideoId = videoId
                    setExternal(true)
                    engine.play(stream, startMs, endMs) {
                        if (!released && playingVideoId == videoId) {
                            playingVideoId = null
                            setExternal(false)
                        }
                    }
                    if (holdPaused) engine.pause()
                },
                onFailure = {
                    playingVideoId = null
                    engine.stop()
                    setExternal(false)
                },
            )
        }
    }

    private fun setExternal(on: Boolean) {
        if (activeExternal != on) {
            activeExternal = on
            onExternalSound(on)
        }
    }
}
