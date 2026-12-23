package com.musicglass.personal.watch

import android.content.Context
import android.net.Uri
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

/** The video in the middle of Home moves without a sound. One small player of its own does it, so nothing that plays is touched. */
@OptIn(UnstableApi::class) @kotlin.OptIn(ExperimentalSabrApi::class)
@Stable internal class WatchPreview(private val context: Context, private val provider: YouTubeMusicProvider, private val scope: CoroutineScope) {
    /** The video it is for, and whether its picture is there yet. */
    var of by mutableStateOf<String?>(null); private set
    var moves by mutableStateOf(false); private set
    var ratio by mutableFloatStateOf(16f / 9); private set
    private var job: Job? = null; private var piece: String? = null
    private val http by lazy { OkHttpStreamDataSource.client() }; private val sabr = lazy { HttpClient(OkHttp) { engine { sharePlaybackConnections() } } }
    private val made = lazy { ExoPlayer.Builder(context).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 10_000, 500, 1_500).build()).build().apply {
        volume = 0f; repeatMode = Player.REPEAT_MODE_ONE; trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        addListener(object : Player.Listener { override fun onRenderedFirstFrame() { moves = of != null }
            override fun onVideoSizeChanged(size: VideoSize) { if (size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height }
            override fun onPlayerError(error: PlaybackException) = stop() }) } }

    fun show(id: String?) { if (id == of) return; stop(); of = id ?: return
        job = scope.launch {
            val stream = provider.resolve(id, video = true, maxVideoHeight = LINES).getOrNull(); val source = stream?.let(::source); if (of != id || source == null) { if (of == id) of = null; return@launch }
            made.value.apply { setMediaSource(source); prepare(); play() }
            // It invites, it does not replace: after a while the still is back.
            delay(LONG_MS); stop() } }
    fun stop() { job?.cancel(); job = null; of = null; moves = false; if (made.isInitialized()) made.value.apply { stop(); clearMediaItems() }
        // Pieces are kept under the stream's name, so each stream has its own and lets go of it.
        piece?.let { SabrAcquisitions.close("sabrvideo:$it") }; piece = null }
    fun onto(view: TextureView) = made.value.setVideoTextureView(view)
    fun off(view: TextureView) { if (made.isInitialized()) made.value.clearVideoTextureView(view) }
    fun close() { stop(); if (made.isInitialized()) made.value.release(); if (sabr.isInitialized()) sabr.value.close() }

    /** The picture alone; a video whose picture comes only in a playlist stays still. */
    private fun source(stream: ProviderStream): MediaSource? {
        if (stream.mimeType?.contains("mpegurl", true) == true) return null
        val part = stream.sabrVideoBootstrap
        val uri = if (part != null) Uri.parse("sabrvideo://${UUID.randomUUID()}".also { piece = it.removePrefix("sabrvideo://") }) else Uri.parse(stream.videoUrl ?: stream.url.takeIf { stream.includesVideo } ?: return null)
        val from = DataSource.Factory { ProviderMediaDataSource(MediaHttpTransport.createDataSource(context, http, stream.headers), sabr.value, { part }, {}) }
        return if (part != null) SabrJumps.sources(from).createMediaSource(MediaItem.fromUri(uri)) else DefaultMediaSourceFactory(DataSource.Factory { ChunkedStreamDataSource(from.createDataSource()) }).createMediaSource(MediaItem.fromUri(uri))
    }
    private companion object { const val LINES = 480; const val LONG_MS = 60_000L }
}
