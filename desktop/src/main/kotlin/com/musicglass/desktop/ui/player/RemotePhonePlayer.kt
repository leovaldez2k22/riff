package com.musicglass.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.toDesktopSong
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.RemotePositionSmoother
import com.musicglass.sync.SyncSong
import kotlinx.coroutines.delay

internal data class RemotePhoneSeek(
    val songId: String,
    val positionMs: Long,
    val sentAtNanos: Long,
)

internal data class RemotePhoneOutput(
    val peerId: String,
    val name: String,
    val now: NowPlaying,
    val track: SongItem,
    val receivedAtNanos: Long = 0L,
)

internal fun NowPlaying.phoneTrack() =
    SyncSong(songId, title, artist, artworkUrl, durationMs).toDesktopSong()

internal fun HostSnapshot.remotePhoneOutput(): RemotePhoneOutput? = peerPhoneOutput(remoteTargetPeerId)

internal fun HostSnapshot.projectedPhoneOutput(): RemotePhoneOutput? = peerPhoneOutput(projectedLyricsPeerId)

internal fun HostSnapshot.lyricsPhoneOutput(): RemotePhoneOutput? =
    projectedPhoneOutput()?.takeIf { playerPanel == PlayerPanel.Lyrics } ?: remotePhoneOutput()

private fun HostSnapshot.peerPhoneOutput(peerId: String?): RemotePhoneOutput? {
    val id = peerId ?: return null
    if (id !in wifiSync.connectedPhoneIds) return null
    val now = wifiSync.nowPlayingFor(id) ?: return null
    val track = now.phoneTrack() ?: return null
    val receivedAtNanos = wifiSync.nowPlayingReceivedAtNanos(id)
    return RemotePhoneOutput(id, wifiSync.pairedPhones.firstOrNull { it.id == id }?.name ?: "Phone", now, track, receivedAtNanos)
}

internal fun remotePhonePositionAt(
    output: RemotePhoneOutput,
    seek: RemotePhoneSeek?,
    nowNanos: Long,
    wallNowMs: Long = System.currentTimeMillis(),
): Long = RemotePositionSmoother.targetPositionMs(
    now = output.now,
    receivedAtNanos = output.receivedAtNanos,
    nowNanos = nowNanos,
    pendingSeekSongId = seek?.songId,
    pendingSeekPosMs = seek?.positionMs ?: 0L,
    pendingSeekAtNanos = seek?.sentAtNanos ?: 0L,
    wallNowMs = wallNowMs,
)

@Composable
internal fun rememberRemotePhonePosition(output: RemotePhoneOutput?, seek: RemotePhoneSeek?, local: State<Long>): State<Long> {
    if (output == null) return local
    val latestOutput by rememberUpdatedState(output)
    val latestSeek by rememberUpdatedState(seek)
    val state = remember(output.peerId) {
        mutableLongStateOf(remotePhonePositionAt(output, seek, System.nanoTime()))
    }
    LaunchedEffect(output.peerId, output.now, output.receivedAtNanos, seek) {
        while (true) {
            val nowNanos = System.nanoTime()
            val cur = latestOutput
            val pending = latestSeek
            state.longValue = remotePhonePositionAt(cur, pending, nowNanos)
            val seekPending = pending != null && cur.now.songId == pending.songId && nowNanos - pending.sentAtNanos < 2_000_000_000L
            if (!cur.now.playing && !seekPending) break
            delay(200) // motion: music-timed
        }
    }
    return state
}

@Composable
internal fun RemotePhoneBanner(snapshot: HostSnapshot, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    if (snapshot.remoteTargetPeerId != null || snapshot.playWhenReady || snapshot.isPlaying || snapshot.playerOpen) return
    val phone = snapshot.wifiSync.pairedPhones
        .filter { it.id in snapshot.wifiSync.connectedPhoneIds }
        .mapNotNull { peer -> snapshot.wifiSync.nowPlayingFor(peer.id)?.takeIf { it.playing }?.let { peer to it } }
        .maxByOrNull { (_, now) -> now.sentAt } ?: return
    val (peer, now) = phone
    val track = now.phoneTrack() ?: return
    RiffGlassSurface(RiffGlassRole.Dock, modifier.comesAndGoes(MENU_FROM_END).testTag("linked_phone_banner"),
        RoundedCornerShape(RiffPlayerBar.corner), readPage = true) {
        Row(Modifier.padding(horizontal = RiffSpace.item, vertical = RiffSpace.tight),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Row(Modifier.riffClickable(role = Role.Button, label = "Open player for ${peer.name}") {
                dispatch(DesktopCommand.OpenRemotePlayer(peer.id))
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                Box(Modifier.size(RiffPlayerBar.artwork).clip(RoundedCornerShape(RiffPlayerBar.artworkCorner)).trackArtwork(track))
                Column {
                    RiffText("Playing on ${peer.name}", style = RiffText.subtitle, color = LocalAccent.current, maxLines = 1)
                    RiffText(track.title + track.artist.takeIf(String::isNotBlank)?.let { " \u00b7 $it" }.orEmpty(),
                        modifier = Modifier.widthIn(max = RiffPlayerBar.middleMax), style = RiffText.subtitle, maxLines = 1)
                }
            }
            RiffIconButton(RiffIcons.Pause, "Pause ${peer.name}") {
                dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(peer.id, RemoteCommand.Pause)))
            }
        }
    }
}
