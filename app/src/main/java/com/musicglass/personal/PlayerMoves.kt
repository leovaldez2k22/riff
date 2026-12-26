package com.musicglass.personal

import androidx.media3.common.Player

/** Play/pause decides on what the user sees. Idle and ended always mean play (Q18-063). */
internal fun toggleShouldPause(isPlaying: Boolean, playWhenReady: Boolean, idle: Boolean, ended: Boolean = false): Boolean =
    !idle && !ended && (isPlaying || playWhenReady)
/** Q18-076: a song waiting for a connection (not one the user paused) shows Pause; the song starts by itself on reconnect. */
internal fun waitingForConnection(recovery: RecoveryReason?, held: Boolean): Boolean = recovery == RecoveryReason.Network && !held
/** F3: once a song has played past this, Previous starts it again instead of going to the song before. */
internal const val PREVIOUS_RESTARTS_AFTER_MS = 10_000L
internal fun previousRestartsSong(positionMs: Long, hasPrevious: Boolean): Boolean = !hasPrevious || positionMs > PREVIOUS_RESTARTS_AFTER_MS
internal fun Player.previousOrRestart() { if (previousRestartsSong(currentPosition, hasPreviousMediaItem())) seekTo(0) else seekToPreviousMediaItem() }
internal fun Player.playFromUser() { if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(); if (playbackState == Player.STATE_IDLE) prepare(); play() }
internal fun Player.previousSong() { if (hasPreviousMediaItem()) seekToPreviousMediaItem() else seekTo(0) }
internal fun removePlaybackQueueItem(player: Player, index: Int) {
    val count = player.mediaItemCount; if (index !in 0 until count) return
    if (count == 1) player.pause()
    else if (index == player.currentMediaItemIndex) {
        val plan = removalPlan(count, index, index, player.nextMediaItemIndex, player.previousMediaItemIndex)
        if (plan is RemovalPlan.SelectBefore) { player.pause(); player.seekTo(plan.index, 0) }
    }
    player.removeMediaItem(index)
}
