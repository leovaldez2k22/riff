package com.musicglass.personal

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand

/**
 * Feature 23: Like and Shuffle beside the transport buttons on the notification, the lock screen and the car.
 * Like is offered only for a YouTube Music song while signed in, and changes the like the same way the player does.
 */
internal const val TOGGLE_LIKE = "com.musicglass.personal.TOGGLE_LIKE"
internal const val TOGGLE_SHUFFLE = "com.musicglass.personal.TOGGLE_SHUFFLE"
internal const val EPISODE_BACK = "com.musicglass.personal.EPISODE_BACK"
internal const val EPISODE_FORWARD = "com.musicglass.personal.EPISODE_FORWARD"
internal const val EPISODE_BACK_S = 15
internal const val EPISODE_FORWARD_S = 30

/** What the buttons show; they are sent again only when this changes. */
internal data class MediaButtonState(val likeable: Boolean, val liked: Boolean, val shuffle: Boolean, val episode: Boolean = false)

@UnstableApi
internal fun mediaButtons(state: MediaButtonState): List<CommandButton> = if (state.episode) listOf(
    // An episode is gone back and forward in; the next one is in the queue.
    CommandButton.Builder(CommandButton.ICON_SKIP_BACK_15).setDisplayName(string(R.string.back_n_seconds, EPISODE_BACK_S)).setSessionCommand(SessionCommand(EPISODE_BACK, Bundle.EMPTY)).setSlots(CommandButton.SLOT_BACK, CommandButton.SLOT_OVERFLOW).build(),
    CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30).setDisplayName(string(R.string.forward_n_seconds, EPISODE_FORWARD_S)).setSessionCommand(SessionCommand(EPISODE_FORWARD, Bundle.EMPTY)).setSlots(CommandButton.SLOT_FORWARD, CommandButton.SLOT_OVERFLOW).build())
else buildList {
    add(CommandButton.Builder(if (state.shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
        .setDisplayName(string(R.string.shuffle))
        .setSessionCommand(SessionCommand(TOGGLE_SHUFFLE, Bundle.EMPTY))
        .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW).build())
    if (state.likeable) add(CommandButton.Builder(if (state.liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
        .setDisplayName(string(if (state.liked) R.string.liked else R.string.like_on_youtube_music))
        .setSessionCommand(SessionCommand(TOGGLE_LIKE, Bundle.EMPTY))
        .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW).build())
}

/** Session commands the buttons send, given to every controller that may show them. */
internal val mediaButtonCommands = listOf(TOGGLE_LIKE, TOGGLE_SHUFFLE, EPISODE_BACK, EPISODE_FORWARD)

/** Moves in an episode, never past its ends. */
internal fun skipInEpisode(player: Player, seconds: Int) { val length = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
    player.seekTo((player.currentPosition + seconds * 1000L).coerceIn(0, (length - 1000).coerceAtLeast(0))) }
/** True when [action] was one of the two. */
internal fun episodeSkip(player: Player, action: String): Boolean { when (action) { EPISODE_BACK -> skipInEpisode(player, -EPISODE_BACK_S); EPISODE_FORWARD -> skipInEpisode(player, EPISODE_FORWARD_S); else -> return false }; return true }
/** Previous and next on a headset go 15 seconds back and 30 forward in an episode. True when the key was used here. */
internal fun episodeKey(player: Player, intent: Intent): Boolean {
    if (player.currentMediaItem?.let(::isEpisode) != true) return false
    val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
    val seconds = when (key.keyCode) { KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> -EPISODE_BACK_S; KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> EPISODE_FORWARD_S; else -> return false }
    if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) skipInEpisode(player, seconds)
    return true
}

/**
 * Who may press them: Riff, the system's notification and lock screen, and the car. Other apps may play and pause
 * but not change the account's likes.
 */
@UnstableApi
internal fun mayPressMediaButtons(session: MediaSession, controller: MediaSession.ControllerInfo, own: Boolean): Boolean =
    own || session.isMediaNotificationController(controller) || session.isAutoCompanionController(controller) ||
        session.isAutomotiveController(controller) || controller.packageName == "com.android.systemui"
