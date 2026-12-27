package com.musicglass.personal.watch

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.musicglass.personal.R

/** Plays the film into [motion]: says when its first picture is up, and with every picture how far it is. It has no sound and takes none away. */
@OptIn(UnstableApi::class)
internal fun filmPlayer(context: Context, motion: ChooserMotion): ExoPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
    trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
    setVideoFrameMetadataListener { at, shown, _, _ -> motion.filmAt = at; motion.filmShown = shown }
    addListener(object : Player.Listener {
        override fun onRenderedFirstFrame() { motion.filmed = true }
        override fun onPlayerError(error: PlaybackException) { motion.filmless = true }
    })
    setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://${context.packageName}/${R.raw.intro_film}"))); prepare()
}
/** Letting go of a player holds up the screen for a moment, so that waits until the chooser stands. */
internal fun ExoPlayer.goesLater() { playWhenReady = false; Handler(Looper.getMainLooper()).postDelayed(::release, GOES_MS) }
private const val GOES_MS = 900L
/** Notes how evenly the film ran on this phone. */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.tells() { videoDecoderCounters?.let { it.ensureUpdated(); Log.i("RiffLights", "intro film: ${it.renderedOutputBufferCount} pictures shown, ${it.droppedBufferCount} dropped") } }
