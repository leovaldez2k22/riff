package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.musicglass.data.PageState

internal data class CollectionScreenState(val id:String,val kind:String,val title:String,val subtitle:String,val tracks:List<SongItem>,val page:PageState<SongItem>,val count:Long,val artwork:SongItem?=null,val shelves:List<ProviderHomeSection> = emptyList(),val onLoadMore:(()->Unit)?=null,val owner:String=tracks.firstOrNull()?.scope?:"guest")
internal fun collectionScreenState(snapshot:HostSnapshot,catalog:DesktopCatalog,kind:String,id:String):CollectionScreenState {
    val album=catalog.albums.firstOrNull{kind=="album"&&it.id==id}
    val artist=catalog.artists.firstOrNull{kind=="artist"&&it.id==id}
    val fallback=album?.tracks?:artist?.topTracks.orEmpty()
    val current=snapshot.collectionId==id&&snapshot.collectionKind==kind
    val header=snapshot.collectionHeader.takeIf{current}
    return CollectionScreenState(id,kind,header?.title?:album?.title?:artist?.name.orEmpty(),header?.subtitle?:album?.artist?:artist?.monthlyListeners.orEmpty(),
        if(current)snapshot.collectionTracks else fallback,if(current)snapshot.collectionState else if(fallback.isEmpty())PageState.NotFound else PageState.Ready(fallback),if(current)snapshot.collectionCount else fallback.size.toLong())
}
@androidx.compose.runtime.Composable internal fun CollectionStatus(state:CollectionScreenState,dispatch:HostCommandSink):Boolean {
    when(val page=state.page) {
        PageState.Loading->{CollectionSkeleton();return true}
        PageState.NotFound,PageState.Empty->{
            // It stood against the window's top edge.
            Box(Modifier.fillMaxSize().padding(start=LocalSidebarClearance.current,bottom=LocalPageBottomClearance.current),contentAlignment=Alignment.Center) {
                RiffEmptyState(RiffIcons.Library,"This collection is empty","Songs added to it appear here.","Open Library",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))})
            }
            return true}
        is PageState.Failed->{RiffFailedPage(page,"this collection",{dispatch(DesktopCommand.ReloadLocalCollection)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))});return true}
        is PageState.Unsupported->{RiffFailedState("this collection",false,{dispatch(DesktopCommand.ReloadLocalCollection)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))});return true}
        is PageState.Ready->return false
    }
}
