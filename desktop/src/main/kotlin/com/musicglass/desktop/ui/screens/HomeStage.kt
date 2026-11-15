package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.musicglass.data.PageState

internal data class HomeScreenState(val feed:PageState<ProviderHomeSection>,val moods:List<HomeMood>,val mood:HomeMood?,
    val pins:List<ProviderHomeCard>,val filters:Boolean,val localTracks:List<SongItem>,val owner:String="guest",val mixes:List<EncoreMix> = emptyList(),val mixOwner:String=owner,val initialized:Boolean=true,val offline:Boolean=false)

@Composable internal fun HomeStage(state:HomeScreenState,dispatch:HostCommandSink,photos:DailyMoodPhotos?,modifier:Modifier=Modifier) {
    recompositionProbe("stage")
    LaunchedEffect(state.mixOwner,state.initialized){if(state.initialized)dispatch(DesktopCommand.LoadEncoreMixes)}
    LaunchedEffect(Unit){if(state.feed==PageState.Empty)dispatch(DesktopCommand.LoadHome())}
    val shelves=(state.feed as? PageState.Ready)?.items.orEmpty()
    val speed=withSpeedDialPins(state.pins,homeSpeedDialCandidates(emptyList(),shelves))
    RiffLazyColumn(modifier.fillMaxSize().padding(horizontal=RiffDesktop.screenHorizontalInset,vertical=RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item {Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            RiffText("Home",style=RiffText.largeTitle)
            RiffButton("Refresh",{dispatch(DesktopCommand.LoadHome())})
        }}
        if(state.filters&&state.moods.isNotEmpty())item {HomeMoods(state.moods,state.mood,dispatch)}
        if(state.filters&&state.mood!=null&&photos!=null)item {MoodPhotograph(state.mood.title,photos)}
        when(val feed=state.feed) {
            PageState.Loading->item{RiffText("Loading Home…",color=RiffColors.muted)}
            is PageState.Ready->if(feed.cached)item{RiffText("Showing cached Home",color=RiffColors.muted)}
            is PageState.Failed->item{Column {RiffText(feed.message,color=RiffColors.muted,maxLines=3);RiffButton("Retry",{dispatch(DesktopCommand.LoadHome())});if(offlineDownloadsShortcut(feed.message,state.offline))RiffLink("Go to Downloads",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))})}}
            is PageState.Unsupported->item{RiffText(feed.reason,color=RiffColors.muted,maxLines=3)}
            PageState.Empty,PageState.NotFound->item{RiffText("No Home recommendations are available.",color=RiffColors.muted)}
        }
        if(speed.isNotEmpty())item{SpeedDial(speed,state.pins,dispatch,state.owner)}
        if(state.mixes.isNotEmpty())item{EncoreMixShelf(state.mixes,dispatch)}
        homeDiscoveryShelves(shelves).forEach {shelf->
            item(key="header:${shelf.title}") {Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                RiffText(shelf.title,style=RiffText.sectionHeading,modifier=Modifier.weight(1f))
                shelf.more?.let{more->RiffLink("See all",{dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,accountScope=state.owner.takeIf{it.startsWith("account_")}))})}
            }}
            item(key="shelf:${shelf.title}") {
                RiffLazyRow(Modifier.fillMaxWidth().height(RiffDesktop.homeShelfHeight),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    items(shelf.cards,key={it.key()}){card->ProviderTile(card,state.pins.any{it.key()==card.key()},dispatch,owner=state.owner)}
                }
            }
        }
        if(state.localTracks.isNotEmpty()) {
            item{RiffText("On this device",style=RiffText.sectionHeading)}
            items(state.localTracks.take(12),key={songSelectionKey(it)}){song->TrackListRow(song){dispatch(DesktopCommand.PlayTrack(song))}}
        }else if(shelves.isEmpty())item{RiffText("Use Ctrl+O to import audio, or Ctrl+K to search.",color=RiffColors.muted)}
        (state.feed as? PageState.Ready)?.cursor?.let{cursor->item{RiffButton("Load more",{dispatch(DesktopCommand.LoadHome(cursor))})}}
    }
}
