package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable internal fun PodcastsStage(feed:com.musicglass.data.PageState<ProviderHomeSection>,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    LaunchedEffect(Unit){if(feed==com.musicglass.data.PageState.Empty)dispatch(DesktopCommand.LoadPublicFeed(true))}
    PublicFeedStage("Podcasts",feed,dispatch,DesktopCommand.LoadPublicFeed(true),modifier) {
        if(feed is com.musicglass.data.PageState.Unsupported)DataAction("Search public podcast videos"){dispatch(DesktopCommand.BrowseProvider(query="podcast"))}
        RiffText("Public shows and episodes. Account subscriptions are unavailable until account integration is supported.",color=RiffColors.muted,maxLines=3)
    }
}
