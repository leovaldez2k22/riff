package com.musicglass.desktop

import com.musicglass.data.PageState

internal data class CollectionScreenState(val id:String,val kind:String,val title:String,val subtitle:String,val tracks:List<SongItem>,val page:PageState<SongItem>,val offset:Long,val count:Long)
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
        PageState.Loading->{StageStateView("Loading collection…","Reading local tracks");return true}
        PageState.NotFound,PageState.Empty->{StageStateView("Collection unavailable","This collection is no longer in the local library.");return true}
        is PageState.Failed->{androidx.compose.foundation.layout.Column{RiffText(page.message,color=RiffColors.muted,maxLines=3);RiffButton("Retry",{dispatch(DesktopCommand.LocalCollectionPage(state.offset))})};return true}
        is PageState.Unsupported->{StageStateView("Collection unavailable",page.reason);return true}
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
