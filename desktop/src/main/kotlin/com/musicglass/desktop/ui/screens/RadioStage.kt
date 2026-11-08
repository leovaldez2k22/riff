package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable internal fun RadioStage(feed:com.musicglass.data.PageState<ProviderHomeSection>,category:String,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    LaunchedEffect(Unit){if(feed==com.musicglass.data.PageState.Empty)dispatch(DesktopCommand.LoadPublicFeed(false,category))}
    PublicFeedStage("Radio",feed,dispatch,DesktopCommand.LoadPublicFeed(false,category),modifier) {
        RiffLazyRow(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            items(radioCategories){value->DataAction(value,selected=category==value){dispatch(DesktopCommand.LoadPublicFeed(false,value))}}
        }
    }
}
