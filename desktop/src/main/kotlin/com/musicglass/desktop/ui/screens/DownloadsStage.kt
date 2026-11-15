package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import javax.swing.JFileChooser

@Composable internal fun DownloadsStage(rows:List<DesktopDownloadItem>,pending:Pair<String,String>?,folder:String,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        item{RiffText("Downloads",style=RiffText.largeTitle);RiffText("New downloads folder: $folder",color=RiffColors.muted,maxLines=3)
            RiffButton("Choose folder",{java.awt.EventQueue.invokeLater{val chooser=JFileChooser(folder);chooser.fileSelectionMode=JFileChooser.DIRECTORIES_ONLY;if(chooser.showOpenDialog(null)==JFileChooser.APPROVE_OPTION)dispatch(DesktopCommand.SetDownloadFolder(chooser.selectedFile))}})
            RiffText("Existing downloads remain in their original folders.",color=RiffColors.muted)
        }
        if(pending!=null)item{RiffButton("Undo removal",{dispatch(DesktopCommand.UndoDownloadRemoval)})}
        val visible=rows.filter{it.job.scope to it.job.trackId!=pending}
        if(visible.isEmpty())item{RiffText("No downloads. Use a song’s menu to save it offline.",color=RiffColors.muted)}
        items(visible,key={it.job.scope+":"+it.job.trackId}){item->DownloadLibraryRow(item,dispatch){dispatch(DesktopCommand.PlayTrack(it))}}
    }
}
