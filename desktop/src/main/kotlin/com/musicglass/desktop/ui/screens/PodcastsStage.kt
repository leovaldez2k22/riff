package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable internal fun PodcastsStage(feed:com.musicglass.data.PageState<ProviderHomeSection>,dispatch:HostCommandSink,modifier:Modifier=Modifier,personalized:Boolean=false,owner:String="guest") {
    LaunchedEffect(Unit){if(feed==com.musicglass.data.PageState.Empty)dispatch(DesktopCommand.LoadPublicFeed(true))}
    PublicFeedStage("Podcasts",feed,dispatch,DesktopCommand.LoadPublicFeed(true),modifier,owner) {
        if(feed is com.musicglass.data.PageState.Unsupported)DataAction("Search public podcast videos"){dispatch(DesktopCommand.BrowseProvider(query="podcast"))}
        RiffText(if(personalized)"Shows and episodes for your YouTube Music account."else"Public shows and episodes. Connect your account for personalised recommendations.",color=RiffColors.muted,maxLines=3)
    }
}
