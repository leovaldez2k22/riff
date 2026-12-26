package com.musicglass.personal.watch

import androidx.media3.exoplayer.hls.HlsMediaSource
import com.metrolist.innertubex.sabr.SabrBootstrap
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.common.AudioAttributes
import androidx.compose.runtime.mutableLongStateOf
import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.musicglass.personal.ChunkedStreamDataSource
import com.musicglass.personal.MediaHttpTransport
import com.musicglass.personal.OkHttpStreamDataSource
import com.musicglass.personal.ProviderMediaDataSource
import com.musicglass.personal.ProviderStream
import com.musicglass.personal.SabrAcquisitions
import com.musicglass.personal.SabrJumps
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.sharePlaybackConnections
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The video in the middle of Home moves, without a sound until it is asked for one. One small player of its own does it, so nothing that plays is touched. */
@OptIn(UnstableApi::class) @kotlin.OptIn(ExperimentalSabrApi::class)
@Stable internal class WatchPreview(private val context: Context, private val provider: YouTubeMusicProvider, private val scope: CoroutineScope,
    /** It stands beside a video that plays: it goes on until it is closed, and never asks for the sound of the phone alone. */
    private val beside: Boolean = false) {
    /** The video it is for, and whether its picture is there yet. */
    var of by mutableStateOf<String?>(null); private set
    var moves by mutableStateOf(false); private set
    var ratio by mutableFloatStateOf(16f / 9); private set
    /** Whether it says nothing; kept for the next ones too. */
    var quiet by mutableStateOf(beside || prefs(context).getBoolean(QUIET, true)); private set
    /** Where it is and how long it is, for the line under it; what is live has neither, and opens at what goes on now. */
    var atMs by mutableLongStateOf(0L); private set
    var lengthMs by mutableLongStateOf(0L); private set
    /** Someone listens to it or moved it: it goes on, and its page begins where it is. */
    private var touched = false
    private var job: Job? = null; private var piece: String? = null
    private val http by lazy { OkHttpStreamDataSource.client() }; private val sabr = lazy { HttpClient(OkHttp) { engine { sharePlaybackConnections() } } }
    private val made = lazy { ExoPlayer.Builder(context).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 10_000, 500, 1_500).build()).build().apply {
        repeatMode = if (beside) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE; trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build(); sounds()
        addListener(object : Player.Listener { override fun onRenderedFirstFrame() { moves = of != null }
            override fun onVideoSizeChanged(size: VideoSize) { if (size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height }
            override fun onPlayerError(error: PlaybackException) = stop() }) } }

    /** Only one that is heard asks other apps to be silent. */
    private fun ExoPlayer.sounds() { setAudioAttributes(HEARD, !quiet && !beside); trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, quiet).build() }
    fun hush(on: Boolean) { quiet = on; touched = true; if (!beside) prefs(context).edit().putBoolean(QUIET, on).apply(); if (made.isInitialized()) made.value.sounds() }
    fun seek(ms: Long) { if (!made.isInitialized() || lengthMs <= 0) return; touched = true; atMs = ms.coerceIn(0, lengthMs - 1); made.value.seekTo(atMs) }
    /** Where the page of [id] goes on from: here once it was touched or has gone on for a while, unless it was [begun] before. */
    fun placeOf(id: String, begun: Boolean): Long = if (of != id || !moves || !touched && (begun || atMs < SEEN_MS)) 0L else atMs

    fun show(id: String?, live: Boolean = false) { if (id == of) return; stop(); of = id ?: return; touched = beside
        job = scope.launch {
            val stream = provider.resolve(id, live, video = true, maxVideoHeight = LINES).getOrNull(); val source = stream?.let(::source); if (of != id || source == null) { if (of == id) of = null; return@launch }
            made.value.apply { setMediaSource(source, first); prepare(); if (!stood) play() }; first = 0
            // Whoever goes on looking may well open it: then its page begins at once. A card that is only passed asks once and not twice.
            launch { delay(LOOKS_MS); if (of == id) provider.resolve(id, live, video = true) }
            // It invites, it does not replace: after a while the still is back, unless someone listens or moved it.
            var left = LONG_MS; while (left > 0 || touched || !quiet) { if (!live) made.value.let { atMs = it.currentPosition; lengthMs = it.duration.coerceAtLeast(0) }; delay(TICK_MS); left -= TICK_MS }; stop() } }
    /** Where it begins, told before it has come or after. */
    private var first = 0L; private var stood = false
    fun begin(ms: Long) { if (moves) seek(ms) else first = ms.coerceAtLeast(0) }
    fun stand(on: Boolean) { stood = on; if (made.isInitialized()) made.value.playWhenReady = !on }
    fun stop() { job?.cancel(); job = null; of = null; moves = false; touched = false; atMs = 0; lengthMs = 0; if (made.isInitialized()) made.value.apply { stop(); clearMediaItems() }
        // Pieces are kept under the stream's name, so each stream has its own and lets go of it.
        piece?.let { SabrAcquisitions.close("sabrvideo:$it"); SabrAcquisitions.close("sabr:$it") }; piece = null }
    fun onto(view: TextureView) = made.value.setVideoTextureView(view)
    fun off(view: TextureView) { if (made.isInitialized()) made.value.clearVideoTextureView(view) }
    fun close() { stop(); if (made.isInitialized()) made.value.release(); if (sabr.isInitialized()) sabr.value.close() }

    /** Its picture, and its sound for when that is asked for; what is live comes as a playlist of both. */
    private fun source(stream: ProviderStream): MediaSource? {
        if (stream.mimeType?.contains("mpegurl", true) == true) return HlsMediaSource.Factory(DataSource.Factory { MediaHttpTransport.createDataSource(context, http, stream.headers) }).createMediaSource(MediaItem.fromUri(stream.url))
        val name = UUID.randomUUID().toString(); piece = name
        fun one(part: SabrBootstrap?, scheme: String, url: String?): MediaSource? {
            val from = DataSource.Factory { ProviderMediaDataSource(MediaHttpTransport.createDataSource(context, http, stream.headers), sabr.value, { part }, {}) }
            return if (part != null) SabrJumps.sources(from).createMediaSource(MediaItem.fromUri("$scheme://$name")) else url?.let { DefaultMediaSourceFactory(DataSource.Factory { ChunkedStreamDataSource(from.createDataSource()) }).createMediaSource(MediaItem.fromUri(it)) }
        }
        val picture = one(stream.sabrVideoBootstrap, "sabrvideo", stream.videoUrl ?: stream.url.takeIf { stream.includesVideo }) ?: return null
        val sound = if (stream.sabrVideoBootstrap == null && stream.videoUrl == null) null else one(stream.sabrBootstrap, "sabr", stream.url)
        return if (sound == null) picture else MergingMediaSource(false, true, picture, sound)
    }
    private companion object { const val LINES = 480; const val LONG_MS = 60_000L; const val TICK_MS = 200L; const val LOOKS_MS = 2_500L; const val SEEN_MS = 5_000L; const val QUIET = "preview_quiet"
        val HEARD: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build() }
}
