package com.musicglass.desktop

import androidx.compose.runtime.Composable

@Composable internal fun UndoNotices(playlist:Boolean,download:Boolean,dispatch:HostCommandSink) {
    if(playlist)DataAction("Undo playlist edit"){dispatch(DesktopCommand.UndoPlaylistEdit)}
    if(download)DataAction("Undo download removal"){dispatch(DesktopCommand.UndoDownloadRemoval)}
}
