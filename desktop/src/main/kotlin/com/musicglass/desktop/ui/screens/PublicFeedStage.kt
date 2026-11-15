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
            PageState.Loading->item{RiffText("Loading…",color=RiffColors.muted)}
            PageState.Empty->item{RiffText("No items are available yet",color=RiffColors.muted);RiffButton("Refresh",{dispatch(retry)})}
            PageState.NotFound->item{RiffText("This feed is unavailable",color=RiffColors.muted)}
            is PageState.Failed->item{RiffText(state.message,color=RiffColors.muted);RiffButton("Retry",{dispatch(retry)})}
            is PageState.Unsupported->item{RiffText(state.reason,color=RiffColors.muted,maxLines=3);RiffButton("Retry",{dispatch(retry)})}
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
