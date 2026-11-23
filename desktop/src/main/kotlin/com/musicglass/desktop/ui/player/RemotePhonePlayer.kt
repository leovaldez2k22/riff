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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.toDesktopSong
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncSong
import kotlinx.coroutines.delay
import kotlin.math.abs

internal data class RemotePhoneSeek(val songId: String, val positionMs: Long, val sentAtMs: Long) {
    fun position(now: NowPlaying, wallNow: Long): Long {
        val live = now.positionAt(wallNow)
        val age = (wallNow - sentAtMs).coerceAtLeast(0)
        if (songId != now.songId || age >= 2_000) return live
        val optimistic = (positionMs + if (now.playing) age else 0L)
            .coerceAtMost(now.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
        return if (abs(live - optimistic) < 500) live else optimistic
    }
}

internal data class RemotePhoneOutput(val peerId: String, val name: String, val now: NowPlaying, val track: SongItem)

internal fun NowPlaying.phoneTrack() =
    SyncSong(songId, title, artist, artworkUrl, durationMs).toDesktopSong()

internal fun HostSnapshot.remotePhoneOutput(): RemotePhoneOutput? {
    val id = remoteTargetPeerId ?: return null
    if (id !in wifiSync.connectedPhoneIds) return null
    val now = wifiSync.nowPlayingFor(id) ?: return null
    val track = now.phoneTrack() ?: return null
    return RemotePhoneOutput(id, wifiSync.pairedPhones.firstOrNull { it.id == id }?.name ?: "Phone", now, track)
}

@Composable
internal fun rememberRemotePhonePosition(output: RemotePhoneOutput?, seek: RemotePhoneSeek?, local: State<Long>): State<Long> {
    if (output == null) return local
    var wallNow by remember(output.peerId) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(output.peerId, output.now.playing, seek) {
        do {
            wallNow = System.currentTimeMillis()
            if (!output.now.playing && (seek == null || wallNow - seek.sentAtMs >= 2_000)) break
            delay(200) // motion: music-timed
        } while (true)
    }
    return androidx.compose.runtime.derivedStateOf {
        val time = maxOf(wallNow, seek?.sentAtMs ?: 0L)
        seek?.position(output.now, time) ?: output.now.positionAt(time)
    }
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
    RiffGlassSurface(RiffGlassRole.Dock, modifier.testTag("linked_phone_banner"),
        RoundedCornerShape(RiffPlayerBar.corner), readPage = true) {
        Row(Modifier.padding(horizontal = RiffSpace.item, vertical = RiffSpace.tight),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Row(Modifier.riffClickable(role = Role.Button, label = "Open player for ${peer.name}") {
                dispatch(DesktopCommand.OpenRemotePlayer(peer.id))
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                Box(Modifier.size(RiffPlayerBar.artwork).clip(RoundedCornerShape(RiffPlayerBar.artworkCorner)).trackArtwork(track))
                Column {
                    RiffText("Playing on ${peer.name}", style = RiffText.subtitle, color = RiffColors.pink, maxLines = 1)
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
