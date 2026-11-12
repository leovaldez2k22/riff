package com.musicglass.desktop

import androidx.compose.ui.input.key.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SpeedDialCard(track: SongItem, onClick: () -> Unit) {
    RiffSongContextMenu(track) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(RiffColors.white.copy(alpha = 0.06f))
            .border(1.dp, RiffColors.white.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .trackArtwork(track)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            RiffText(track.title, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(2.dp))
            RiffText(track.artist, style=RiffText.subtitle, color=RiffColors.muted)
        }
    }
}
}

@Composable
internal fun AlbumCard(album: AlbumItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenAlbumDetail(album.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayCollection(album.tracks))})) {
    Column(
        modifier = Modifier
            .width(160.dp)
            .clip(RoundedCornerShape(14.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(12.dp))
                .trackArtwork(album.tracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.height(8.dp))
        RiffText(album.title, style=RiffText.body, color=RiffColors.white)
        Spacer(Modifier.height(2.dp))
        RiffText(album.artist, style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}

@Composable
internal fun ArtistCard(artist: ArtistItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenArtistDetail(artist.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayCollection(artist.topTracks))})) {
    Column(
        modifier = Modifier
            .width(130.dp)
            .clip(RoundedCornerShape(14.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(110.dp)
                .clip(CircleShape)
                .trackArtwork(artist.topTracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.height(8.dp))
        RiffText(artist.name, style=RiffText.body, color=RiffColors.white)
    }
}
}

@Composable
internal fun PlaylistRow(playlist: PlaylistItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenPlaylistDetail(playlist.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayPlaylist(playlist.id))})) {
    Row(
        modifier = Modifier
            .fillMaxWidth().riffSongDropTarget {song->menuHost?.dispatch(DesktopCommand.AddToPlaylist(playlist.id,song))}
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .trackArtwork(playlist.tracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            RiffText(playlist.name, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(2.dp))
            RiffText(playlist.description, style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)
        }
        RiffText("${playlist.trackCount} tracks", style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}

@Composable
internal fun ArtistRow(artist: ArtistItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenArtistDetail(artist.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayCollection(artist.topTracks))})) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .trackArtwork(artist.topTracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            RiffText(artist.name, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(2.dp))
            RiffText(artist.monthlyListeners, style=RiffText.subtitle, color=RiffColors.muted)
        }
    }
}
}

@Composable
internal fun TrackListRow(track: SongItem, isDownloaded: Boolean = false, selectionKey:String=songSelectionKey(track), onClick: () -> Unit) {
    val selection=LocalRowSelection.current
    SideEffect{selection?.rememberSongs(mapOf(selectionKey to track))}
    val offline=isDownloaded||LocalDesktopHost.current?.state?.collectAsState()?.value?.downloads?.any{it.song.id==track.id&&it.job.state==com.musicglass.data.DownloadState.Complete}==true

    RiffSongContextMenu(track,selectionKey=selectionKey) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(12.dp))
            .riffSelectableSong(selectionKey){if(track.available)onClick()}.riffSongDragSource(track)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SelectionCheckbox(selectionKey)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .trackArtwork(track)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            RiffText(track.title, style=RiffText.body, color=if(track.available)RiffColors.white else RiffColors.muted)
            Spacer(Modifier.height(2.dp))
            RiffText(if(track.available)track.artist else "File unavailable · ${track.artist}", style=RiffText.subtitle, color=RiffColors.muted)
        }
        if (offline) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(RiffColors.white.copy(alpha = 0.1f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                RiffText("Offline", style=RiffText.subtitle, color=RiffColors.pink)
            }
            Spacer(Modifier.width(12.dp))
        }
        TrackPlaylistAction(track)
        Spacer(Modifier.width(8.dp))
        RiffText(formatDuration(track.durationMs), style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}

@Composable
internal fun StageStateView(title: String, message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RiffText(title, style=RiffMenu.title, color=RiffColors.white)
            Spacer(Modifier.height(6.dp))
            RiffText(message, style=RiffText.body, color=RiffColors.muted, maxLines=3)
        }
    }
}
