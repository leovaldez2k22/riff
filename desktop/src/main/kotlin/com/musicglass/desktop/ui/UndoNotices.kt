package com.musicglass.desktop

import androidx.compose.runtime.Composable

@Composable internal fun UndoNotices(playlist:Boolean,download:Boolean,dispatch:HostCommandSink,dj:Boolean=false) {
    if(dj)RiffButton("Undo DJ order",{dispatch(DesktopCommand.Dj(DjAction.Undo))})
    if(playlist)RiffButton("Undo playlist edit",{dispatch(DesktopCommand.UndoPlaylistEdit)})
    if(download)RiffButton("Undo download removal",{dispatch(DesktopCommand.UndoDownloadRemoval)})
}
