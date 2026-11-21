package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** R4.15: the album page on the shared colour layout. The artist line comes from `state.subtitle`. */
@Composable internal fun AlbumDetailStage(state:CollectionScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val keys=state.tracks.indices.map{"${songSelectionKey(state.tracks[it])}:${state.offset+it}"}
    RiffTrackSelectionScope(keys,keys.zip(state.tracks).toMap(),listKey=state.kind to state.id,dispatch=dispatch) {
    // Owner, 21 November 2026: the album fades in from its loading state. The fade sits inside the selection, so loading
    // the next page keeps the songs already picked.
    RiffSwap(state,{it.kind to it.id to it.page::class},Modifier,"album page"){shown->
        if(!CollectionStatus(shown,dispatch)) {
            val shownKeys=shown.tracks.indices.map{"${songSelectionKey(shown.tracks[it])}:${shown.offset+it}"}
            // Owner, 21 November 2026 (collection markup, change 6): the artist's other albums in this library.
            val catalog=LocalDesktopCatalog.current
            val more=androidx.compose.runtime.remember(catalog,shown.subtitle,shown.id){moreByArtist(catalog,shown.subtitle,shown.id,shown.title)}
            CollectionPage(CollectionPageModel(kind="album",title=shown.title,subtitle=shown.subtitle,tracks=shown.tracks,
                description="",color=shown.tracks.firstOrNull()?.dominantColor?:RiffColors.raised,count=shown.count,
                ownPlaylist=false,keys=shownKeys,moreTitle="More by ${shown.subtitle}",more=more,
                onOpenMore={dispatch(DesktopCommand.OpenAlbumDetail(it.key))}),dispatch,
                onPlay={dispatch(DesktopCommand.PlayTrack(it))},
                onPlayCollection={tracks,index->dispatch(DesktopCommand.PlayCollection(tracks,index))},
                onBack={dispatch(DesktopCommand.NavigateBack)},modifier=modifier)
        }
    }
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

/** The artist's other albums in the library, by name; none when the artist line is blank. */
internal fun moreByArtist(catalog:DesktopCatalog,artist:String,albumId:String,title:String):List<LibraryTile> =
    if(artist.isBlank())emptyList() else albumTiles(catalog).zip(catalog.albums)
        .filter{(_,album)->album.artist.equals(artist,ignoreCase=true)&&album.id!=albumId&&album.title!=title}.map{it.first}
