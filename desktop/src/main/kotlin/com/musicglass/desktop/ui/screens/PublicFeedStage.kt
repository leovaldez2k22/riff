package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.musicglass.data.PageState

@Composable internal fun PublicFeedStage(title:String,state:PageState<ProviderHomeSection>,dispatch:HostCommandSink,retry:DesktopCommand,modifier:Modifier=Modifier,owner:String="guest",header:@Composable ()->Unit={}) {
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        item{RiffText(title,style=RiffText.largeTitle);header()}
        when(state) {
            PageState.Loading->item{CatalogSkeleton()}
            PageState.Empty->item{RiffEmptyState(RiffIcons.Search,"Nothing here yet","Try again in a moment.","Refresh",{dispatch(retry)})}
            PageState.NotFound->item{RiffFailedState(title,false,{dispatch(retry)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})}
            is PageState.Failed->item{RiffFailedPage(state,title,{dispatch(retry)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})}
            is PageState.Unsupported->item{RiffFailedState(title,false,{dispatch(retry)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})}
            is PageState.Ready->{
                if(state.cached)item{RiffText("Showing cached feed",color=RiffColors.muted)}
                state.items.forEach{shelf->
                    item{RiffShelf(shelf.title,height=RiffDesktop.homeShelfHeight,trailing={shelf.more?.let{more->RiffLink("See all",{dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,accountScope=owner.takeIf{it.startsWith("account_")}))})}}){
                        items(shelf.cards,key={it.key()}){ProviderTile(it,false,dispatch,owner=owner)}
                    }}
                }
            }
        }
    }
}
