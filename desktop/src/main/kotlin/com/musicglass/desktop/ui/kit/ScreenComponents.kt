package com.musicglass.desktop

import androidx.compose.ui.input.key.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

@Composable
internal fun TrackListRow(track: SongItem, isDownloaded: Boolean = false, selectionKey:String=songSelectionKey(track), onClick: () -> Unit) {
    val selection=LocalRowSelection.current
    SideEffect{selection?.rememberSongs(mapOf(selectionKey to track))}
    val offline=isDownloaded||collectHostSlice(track.id,false){s->s.downloads.any{it.song.id==track.id&&it.job.state==com.musicglass.data.DownloadState.Complete}}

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
                RiffText("Offline", style=RiffText.subtitle, color=LocalAccent.current)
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
