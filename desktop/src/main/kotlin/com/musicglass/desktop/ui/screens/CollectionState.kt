package com.musicglass.desktop

import com.musicglass.data.PageState

internal data class CollectionScreenState(val id:String,val kind:String,val title:String,val subtitle:String,val tracks:List<SongItem>,val page:PageState<SongItem>,val offset:Long,val count:Long,val artwork:SongItem?=null,val shelves:List<ProviderHomeSection> = emptyList(),val onLoadMore:(()->Unit)?=null,val owner:String=tracks.firstOrNull()?.scope?:"guest")
internal fun collectionScreenState(snapshot:HostSnapshot,catalog:DesktopCatalog,kind:String,id:String):CollectionScreenState {
    val album=catalog.albums.firstOrNull{kind=="album"&&it.id==id}
    val artist=catalog.artists.firstOrNull{kind=="artist"&&it.id==id}
    val fallback=album?.tracks?:artist?.topTracks.orEmpty()
    val current=snapshot.collectionId==id&&snapshot.collectionKind==kind
    val header=snapshot.collectionHeader.takeIf{current}
    return CollectionScreenState(id,kind,header?.title?:album?.title?:artist?.name.orEmpty(),header?.subtitle?:album?.artist?:artist?.monthlyListeners.orEmpty(),
        if(current)snapshot.collectionTracks else fallback,if(current)snapshot.collectionState else if(fallback.isEmpty())PageState.NotFound else PageState.Ready(fallback),if(current)snapshot.collectionOffset else 0,if(current)snapshot.collectionCount else fallback.size.toLong())
}
@androidx.compose.runtime.Composable internal fun CollectionStatus(state:CollectionScreenState,dispatch:HostCommandSink):Boolean {
    when(val page=state.page) {
        PageState.Loading->{CollectionSkeleton();return true}
        PageState.NotFound,PageState.Empty->{RiffEmptyState(RiffIcons.Library,"This collection is empty",
            "Songs added to it appear here.","Open Library",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))});return true}
        is PageState.Failed->{RiffFailedPage(page,"this collection",{dispatch(DesktopCommand.LocalCollectionPage(state.offset))},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))});return true}
        is PageState.Unsupported->{RiffFailedState("this collection",false,{dispatch(DesktopCommand.LocalCollectionPage(state.offset))},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))});return true}
        is PageState.Ready->return false
    }
}
@androidx.compose.runtime.Composable internal fun CollectionPaging(state:CollectionScreenState,dispatch:HostCommandSink) {
    androidx.compose.foundation.layout.Row(horizontalArrangement=androidx.compose.foundation.layout.Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("${state.offset+state.tracks.size}/${state.count} tracks",style=RiffText.subtitle,color=RiffColors.muted)
        if(state.offset>0)RiffButton("Previous 500",{dispatch(DesktopCommand.LocalCollectionPage((state.offset-500).coerceAtLeast(0)))})
        if(state.offset+state.tracks.size<state.count)RiffButton("Next 500",{dispatch(DesktopCommand.LocalCollectionPage(state.offset+500))})
    }
}
