package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** R4.15: the album page on the shared colour layout. The artist line comes from `state.subtitle`. */
@Composable internal fun AlbumDetailStage(state:CollectionScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val keys=state.tracks.indices.map{"${songSelectionKey(state.tracks[it])}:${state.offset+it}"}
    RiffTrackSelectionScope(keys,keys.zip(state.tracks).toMap(),listKey=state.kind to state.id,dispatch=dispatch) {
    if(CollectionStatus(state,dispatch))return@RiffTrackSelectionScope
    CollectionPage(CollectionPageModel(kind="album",title=state.title,subtitle=state.subtitle,tracks=state.tracks,
        description="",color=state.tracks.firstOrNull()?.dominantColor?:RiffColors.raised,count=state.count,
        ownPlaylist=false,keys=keys),dispatch,
        onPlay={dispatch(DesktopCommand.PlayTrack(it))},
        onPlayCollection={tracks,index->dispatch(DesktopCommand.PlayCollection(tracks,index))},
        onBack={dispatch(DesktopCommand.NavigateBack)},modifier=modifier)
    }
}

/** R4.15: the playlist page on the same layout; a local playlist is one of the owner's, with Rename and Delete. */
@Composable
internal fun PlaylistDetailStage(playlist:PlaylistItem?,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    if(playlist==null){StageStateView("Playlist unavailable","This playlist is no longer in the local library.");return}
    val keys=playlist.tracks.indices.map{index->playlist.entryIds.getOrNull(index)?:songSelectionKey(playlist.tracks[index])+":"+index}
    RiffTrackSelectionScope(keys,keys.zip(playlist.tracks).toMap(),listKey=playlist.id,dispatch=dispatch) {
    CollectionPage(CollectionPageModel(kind="playlist",title=playlist.name,subtitle="",tracks=playlist.tracks,
        description=playlist.description,color=playlist.dominantColor,count=playlist.trackCount,
        ownPlaylist=playlist.scope=="local",playlistId=playlist.id,keys=keys),dispatch,
        onPlay={dispatch(DesktopCommand.PlayTrack(it))},
        onPlayCollection={tracks,index->dispatch(DesktopCommand.PlayCollection(tracks,index))},
        onBack={dispatch(DesktopCommand.NavigateBack)},modifier=modifier)
    }
}
