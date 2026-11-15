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
            .height(RiffDesktop.shelfRowHeight)
            .clip(RoundedCornerShape(RiffRadius.card))
            .background(RiffColors.white.copy(alpha = RiffOpacity.card))
            .border(RiffDesktop.hairline, RiffColors.white.copy(alpha = RiffOpacity.hover), RoundedCornerShape(RiffRadius.card))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(RiffSpace.item),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(RiffSpace.touch)
                .clip(RoundedCornerShape(RiffDesktop.controlRadius))
                .trackArtwork(track)
        )
        Spacer(Modifier.width(RiffSpace.rowGap))
        Column(Modifier.weight(1f)) {
            RiffText(track.title, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(RiffDesktop.detailGap))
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
            .width(RiffDesktop.providerTileWidth)
            .clip(RoundedCornerShape(RiffRadius.card))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(RiffSpace.chipGap)
    ) {
        Box(
            modifier = Modifier
                .size(RiffDesktop.tileArtwork)
                .clip(RoundedCornerShape(RiffRadius.artwork))
                .trackArtwork(album.tracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.height(RiffSpace.item))
        RiffText(album.title, style=RiffText.body, color=RiffColors.white)
        Spacer(Modifier.height(RiffDesktop.detailGap))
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
            .width(RiffDesktop.artistTileWidth)
            .clip(RoundedCornerShape(RiffRadius.card))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(RiffSpace.chipGap),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(RiffDesktop.artistTileArtwork)
                .clip(CircleShape)
                .trackArtwork(artist.topTracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.height(RiffSpace.item))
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
            .height(RiffDesktop.shelfRowHeight)
            .clip(RoundedCornerShape(RiffRadius.artwork))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.chipGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(RiffSpace.touch)
                .clip(RoundedCornerShape(RiffDesktop.controlRadius))
                .trackArtwork(playlist.tracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.width(RiffSpace.block))
        Column(Modifier.weight(1f)) {
            RiffText(playlist.name, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(RiffDesktop.detailGap))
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
            .height(RiffDesktop.shelfRowHeight)
            .clip(RoundedCornerShape(RiffRadius.artwork))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.chipGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(RiffSpace.touch)
                .clip(CircleShape)
                .trackArtwork(artist.topTracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.width(RiffSpace.block))
        Column(Modifier.weight(1f)) {
            RiffText(artist.name, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(RiffDesktop.detailGap))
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
            .height(RiffSpace.listRow)
            .clip(RoundedCornerShape(RiffRadius.artwork))
            .riffSelectableSong(selectionKey){if(track.available)onClick()}.riffSongDragSource(track)
            .padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.chipGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SelectionCheckbox(selectionKey)
        Box(
            modifier = Modifier
                .size(RiffDesktop.transportCompact)
                .clip(RoundedCornerShape(RiffDesktop.smallRadius))
                .trackArtwork(track)
        )
        Spacer(Modifier.width(RiffDesktop.listArtworkGap))
        Column(Modifier.weight(1f)) {
            RiffText(track.title, style=RiffText.body, color=if(track.available)RiffColors.white else RiffColors.muted)
            Spacer(Modifier.height(RiffDesktop.detailGap))
            RiffText(if(track.available)track.artist else "File unavailable · ${track.artist}", style=RiffText.subtitle, color=RiffColors.muted)
        }
        if (offline) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(RiffDesktop.chipRadius))
                    .background(RiffColors.white.copy(alpha = RiffOpacity.hover))
                    .padding(horizontal = RiffSpace.chipGap, vertical = RiffDesktop.detailGap)
            ) {
                RiffText("Offline", style=RiffText.subtitle, color=RiffColors.pink)
            }
            Spacer(Modifier.width(RiffSpace.rowGap))
        }
        TrackPlaylistAction(track)
        Spacer(Modifier.width(RiffSpace.item))
        RiffText(formatDuration(track.durationMs), style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}

@Composable
internal fun StageStateView(title: String, message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = RiffSpace.touch),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RiffText(title, style=RiffMenu.title, color=RiffColors.white)
            Spacer(Modifier.height(RiffSpace.chipGap))
            RiffText(message, style=RiffText.body, color=RiffColors.muted, maxLines=3)
        }
    }
}
