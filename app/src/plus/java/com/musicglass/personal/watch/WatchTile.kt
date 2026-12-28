package com.musicglass.personal.watch

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.musicglass.personal.MusicPlaybackService
import com.musicglass.personal.R
import com.musicglass.personal.isWatch
import com.musicglass.personal.string
import com.musicglass.personal.tileState

/**
 * Watch in the quick settings. A tap pauses the video that plays or lets it go on; with no video it opens Watch.
 * The name of the video stands under it. It reads the player only while the shade is open.
 */
class WatchTile : TileService() {
    private var controller: ListenableFuture<MediaController>? = null
    private val listener = object : Player.Listener { override fun onEvents(player: Player, events: Player.Events) = show(player) }
    private fun player(): Player? = controller?.takeIf { it.isDone }?.let { runCatching { it.get() }.getOrNull() }
    override fun onStartListening() { super.onStartListening(); val future = MediaController.Builder(this, SessionToken(this, ComponentName(this, MusicPlaybackService::class.java))).buildAsync(); controller = future
        future.addListener({ player()?.let { it.addListener(listener); show(it) } }, mainExecutor) }
    override fun onStopListening() { controller?.let(MediaController::releaseFuture); controller = null; super.onStopListening() }
    override fun onClick() { super.onClick(); val player = player()?.takeIf { isWatch(it.currentMediaItem) }
        if (player == null) opens() else if (player.isPlaying) player.pause() else { if (player.playbackState == Player.STATE_IDLE) player.prepare(); player.play() } }
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private fun opens() { val intent = watchIntent(this, WATCH_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) else @Suppress("DEPRECATION") startActivityAndCollapse(intent) }
    private fun show(player: Player) { val tile = qsTile ?: return; val video = player.currentMediaItem?.takeIf { isWatch(it) }
        tile.state = tileState(video != null, player.isPlaying); tile.label = string(R.string.watch_icon_name)
        tile.subtitle = video?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() } ?: string(R.string.watch_tile_opens)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_launcher_mono_watch); tile.updateTile() }
}
internal const val WATCH_HOME = "https://www.youtube.com/"
