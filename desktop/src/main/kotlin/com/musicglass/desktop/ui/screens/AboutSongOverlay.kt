package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable internal fun AboutSongOverlay(track:SongItem,dispatch:HostCommandSink,expanded:Boolean=true) {
    RiffGlassPopup(expanded,{dispatch(DesktopCommand.CloseSongBackground)},anchor=null,veil=true,
        width=RiffDesktop.historyWidth,paneTitle="About this song") {
        Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight).padding(RiffSpace.block)) {SongBackgroundPanel(track)}
        RiffGlassMenuRow("Close",RiffIcons.Close){dispatch(DesktopCommand.CloseSongBackground)}
    }
}
