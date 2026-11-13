package com.musicglass.desktop
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.musicglass.data.PageState

@Composable internal fun AccountLibraryStage(state:AccountLibraryView,dispatch:HostCommandSink,modifier:Modifier=Modifier,available:Boolean=state.owner!=null){
    var kind by remember{mutableStateOf(AccountLibraryKind.Playlists)}
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffDesktop.screenHorizontalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        item{RiffText("YouTube Music library",style=RiffText.largeTitle)}
        if(state.owner==null){item{if(available)RiffText("Loading account library…")else{RiffText("Connect your account to view its library.");DataAction("Account"){dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))}}}}
        else{
            item{if(state.connected)DataAction("Refresh account library"){dispatch(DesktopCommand.RefreshAccountLibrary)}else DataAction("Reconnect account"){dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))}}
            item{RiffLazyRow(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){AccountLibraryKind.entries.forEach{k->item{DataAction(k.label,selected=k==kind){kind=k}}}}}
            if(state.refreshing)item{RiffText("Refreshing account library…",color=RiffColors.muted)}
            state.message?.let{item{RiffText(it,color=RiffColors.muted,maxLines=4)}}
            when(val page=state.pages[kind]?:PageState.Loading){
                PageState.Loading->item{RiffText("Loading ${kind.label.lowercase()}…")}
                PageState.Empty,PageState.NotFound->item{RiffText("No ${kind.label.lowercase()} on this account.")}
                is PageState.Failed->item{RiffText(page.message);DataAction("Retry account library"){dispatch(DesktopCommand.RefreshAccountLibrary)}}
                is PageState.Unsupported->item{RiffText(page.reason)}
                is PageState.Ready->{
                    if(page.cached)item{RiffText("Showing saved account library",color=RiffColors.muted)}
                    itemsIndexed(page.items,key={_,card->card.key()}){_,card->
                        if(card.videoId!=null)TrackListRow(card.song(state.owner)){dispatch(DesktopCommand.PlayTrack(card.song(state.owner)))}
                        else ProviderTile(card,false,dispatch,compact=true,owner=state.owner)
                    }
                }
            }
        }
    }
}
