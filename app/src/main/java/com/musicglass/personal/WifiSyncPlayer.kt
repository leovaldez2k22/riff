package com.musicglass.personal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.RemotePositionSmoother
import kotlinx.coroutines.delay

internal fun NowPlaying.toggleCommand() = if (playing) RemoteCommand.Pause else RemoteCommand.Play

/** The presentation consumes the same playback interface as the local player and lyrics. */
internal class LaptopPlayer(private val link: WifiSyncLink, private val local: PlaybackGateway,
    private val allowProjected: Boolean = false) : PlaybackGateway by local {
    private data class PendingSeek(val song: String, val position: Long, val sentAtNanos: Long)

    var nowNanos by mutableLongStateOf(System.nanoTime())
    private var seek by mutableStateOf<PendingSeek?>(null)
    private val smoother = RemotePositionSmoother()
    private val now get() = link.handler.laptopPlaying.takeIf { link.controllingLaptop || (allowProjected && link.projectedLyrics) }
    private fun send(command: RemoteCommand) { if (now != null && link.controllingLaptop) link.remote(command) }

    override val state: PlaybackUiState get() = now?.let {
        PlaybackUiState(ready = true, mediaId = "yt:" + it.songId, source = "YouTube Music",
            title = it.title, artist = it.artist, artworkUrl = it.artworkUrl.takeIf(String::isNotBlank),
            playing = it.playing, wantsPlayback = it.playing, durationMs = it.durationMs,
            shuffle = it.shuffle, repeat = playerRepeat(it.repeat), sleepDeadlineMs = local.state.sleepDeadlineMs)
    } ?: PlaybackUiState()

    override val positionMs: Long get() {
        val playing = now ?: return 0L
        val pending = seek
        return RemotePositionSmoother.targetPositionMs(
            now = playing,
            receivedAtNanos = link.handler.laptopPlayingReceivedAtNanos,
            nowNanos = nowNanos,
            pendingSeekSongId = pending?.song,
            pendingSeekPosMs = pending?.position ?: 0L,
            pendingSeekAtNanos = pending?.sentAtNanos ?: 0L,
        )
    }

    override fun currentPositionMs(): Long {
        val playing = now ?: return 0L
        val pending = seek
        return smoother.sampleMs(
            now = playing,
            receivedAtNanos = link.handler.laptopPlayingReceivedAtNanos,
            nowNanos = System.nanoTime(),
            pendingSeekSongId = pending?.song,
            pendingSeekPosMs = pending?.position ?: 0L,
            pendingSeekAtNanos = pending?.sentAtNanos ?: 0L,
        )
    }
    override val bufferedMs: Long get() = 0
    override fun toggle() { now?.let { send(it.toggleCommand()) } }
    override fun resume() = send(RemoteCommand.Play)
    override fun pause() = send(RemoteCommand.Pause)
    override fun next() = send(RemoteCommand.Next)
    override fun previous() = send(RemoteCommand.Previous)
    override fun previousSong() = previous()
    override fun toggleShuffle() = send(RemoteCommand.ToggleShuffle)
    override fun cycleRepeat() = send(RemoteCommand.CycleRepeat)
    override fun seekTo(positionMs: Long) {
        if (!link.controllingLaptop) return
        val playing = now ?: return
        val target = positionMs.coerceIn(0, playing.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
        nowNanos = System.nanoTime()
        seek = PendingSeek(playing.songId, target, nowNanos)
        send(RemoteCommand.Seek(target))
    }

    // The existing link mirrors the local timer and acknowledges the peer's deadline.
    override fun setSleepTimer(minutes: Int) = local.setSleepTimer(minutes)
    override fun setSleepTimerSongs(songs: Int) = Unit

    val lastSeekAtNanos get() = seek?.sentAtNanos ?: 0L
}

@Composable
internal fun rememberPlayerOutput(local: PlaybackGateway): PlaybackGateway {
    val link = wifiSyncLink?.takeIf { it.controllingLaptop && it.connected != null && it.handler.laptopPlaying != null }
        ?: return local
    val remote = remember(link, local) { LaptopPlayer(link, local) }
    val playing = link.handler.laptopPlaying?.playing == true
    val lastSeekAtNanos = remote.lastSeekAtNanos
    // Tick while playing or until a paused seek has time to settle.
    LaunchedEffect(remote, playing, lastSeekAtNanos) {
        do {
            remote.nowNanos = System.nanoTime()
            if (!playing && remote.nowNanos - lastSeekAtNanos >= 2_000_000_000L) break
            delay(200)
        } while (true)
    }
    return remote
}

@Composable
internal fun rememberProjectedLyricsOutput(playerOutput: PlaybackGateway, local: PlaybackGateway): PlaybackGateway {
    val link = wifiSyncLink?.takeIf { it.projectedLyrics && !it.controllingLaptop && it.connected != null && it.handler.laptopPlaying != null }
        ?: return playerOutput
    val projected = remember(link, local) { LaptopPlayer(link, local, allowProjected = true) }
    val playing = link.handler.laptopPlaying?.playing == true
    LaunchedEffect(projected, playing) {
        while (true) {
            projected.nowNanos = System.nanoTime()
            if (!playing) break
            delay(200)
        }
    }
    return projected
}

@Composable
internal fun LinkedLaptopBanner(local: PlaybackGateway, onOpen: () -> Unit) {
    val link = wifiSyncLink?.takeUnless { it.controllingLaptop || local.state.playing } ?: return
    val laptop = link.connected ?: return
    val now = link.handler.laptopPlaying?.takeIf { it.playing } ?: return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffShell.linkedPlaybackCorner)).riffGlass(GlassRole.Bar, kyant = true)
        .testTag("linked_laptop_banner").padding(start = RiffSpace.item, end = RiffSpace.tight),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.weight(1f).clickable(onClick = hapticClick {
            link.controlLaptop(true)
            onOpen()
        }).padding(vertical = RiffShell.linkedPlaybackVerticalPadding), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            CatalogArtwork(now.artworkUrl.ifBlank { null }, "yt:${now.songId}", Modifier.size(RiffShell.linkedPlaybackArtwork)
                .clip(RoundedCornerShape(RiffShell.linkedPlaybackArtworkCorner)))
            Column(Modifier.weight(1f)) {
                Text(string(R.string.wifi_sync_continued_on, laptop.name), color = Pink, style = RiffText.subtitle,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(string(R.string.wifi_sync_player_track, now.title, now.artist), color = White, style = RiffText.subtitle,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = hapticClick { link.remote(now.toggleCommand()) }) {
            Icon(if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                string(if (now.playing) R.string.pause else R.string.play), tint = White)
        }
    }
}
