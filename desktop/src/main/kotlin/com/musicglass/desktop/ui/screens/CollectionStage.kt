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

@Composable internal fun AlbumDetailStage(state:CollectionScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    ImmersiveCollection(state.title,state.subtitle,state.tracks,{dispatch(DesktopCommand.PlayTrack(it))},{tracks,index->dispatch(DesktopCommand.PlayCollection(tracks,index))},{dispatch(DesktopCommand.NavigateBack)},modifier,listKey=state.kind to state.id,occurrenceOffset=state.offset,dispatch=dispatch,status={CollectionStatus(state,dispatch)}){CollectionPaging(state,dispatch)}
}

@Composable
internal fun PlaylistDetailStage(playlist:PlaylistItem?,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    if(playlist==null){StageStateView("Playlist unavailable","This playlist is no longer in the local library.");return}
    val onPlayTrack:(SongItem)->Unit={dispatch(DesktopCommand.PlayTrack(it))}
    val onBack:()->Unit={dispatch(DesktopCommand.NavigateBack)}
    val keys=playlist.tracks.mapIndexed{index,song->playlist.entryIds.getOrNull(index)?:songSelectionKey(song)+":"+index}
    RiffTrackSelectionScope(keys,keys.zip(playlist.tracks).toMap(),listKey=playlist.id,dispatch=dispatch) {
    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = RiffDesktop.screenHorizontalInset, vertical = RiffDesktop.screenVerticalInset),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.screenEdge)
    ) {
        item {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(RiffDesktop.smallRadius))
                    .riffClickable(role = Role.Button, onClick = onBack)
                    .padding(vertical = RiffSpace.tight, horizontal = RiffSpace.item)
            ) {
                RiffText("Back", style=RiffText.body, color=RiffColors.pink)
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(RiffDesktop.panelRadius))
                    .background(RiffColors.white.copy(alpha = RiffOpacity.faint))
                    .padding(RiffSpace.screenEdge),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(RiffDesktop.collectionArtworkCompact)
                        .clip(RoundedCornerShape(RiffRadius.card))
                        .trackArtwork(playlist.tracks.firstOrNull()?:EmptyDesktopTrack)
                )
                Spacer(Modifier.width(RiffDesktop.screenVerticalInset))
                Column(Modifier.weight(1f)) {
                    RiffText("PLAYLIST", style=RiffText.subtitle, color=RiffColors.muted)
                    Spacer(Modifier.height(RiffSpace.tight))
                    RiffText(playlist.name, style=RiffText.headline, color=RiffColors.white)
                    Spacer(Modifier.height(RiffSpace.tight))
                    RiffText(playlist.description, style=RiffText.body, color=RiffColors.muted, maxLines=3)
                    Spacer(Modifier.height(RiffDesktop.compactInset))

                    Row(horizontalArrangement = Arrangement.spacedBy(RiffDesktop.cardInset)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(RiffDesktop.largeArtworkRadius))
                                .background(RiffColors.pink)
                                .riffClickable { dispatch(if(playlist.trackCount<=5000)DesktopCommand.PlayPlaylist(playlist.id)else DesktopCommand.PlayCollection(playlist.tracks)) }
                                .padding(horizontal = RiffDesktop.buttonInset, vertical = RiffSpace.item)
                        ) {
                            RiffText(if(playlist.trackCount>5000)"Play loaded page"else"Play All", style=RiffText.body, color=RiffColors.white)
                        }
                    }
                }
            }
        }

        item {
            PlaylistEditTools(playlist,dispatch)
            PlaylistPagingTools(playlist,dispatch)
            Spacer(Modifier.height(RiffSpace.rowGap))
            RiffText("PLAYLIST SONGS (${playlist.trackCount})", style=RiffText.subtitle, color=RiffColors.muted)
        }

        itemsIndexed(playlist.tracks) { index,track ->
            Column {
                TrackListRow(track = track, selectionKey=playlist.entryIds.getOrNull(index)?:songSelectionKey(track)+":"+index, onClick = { onPlayTrack(track) })
                PlaylistOccurrenceTools(playlist,index,dispatch)
            }
        }
    }
    }
}
