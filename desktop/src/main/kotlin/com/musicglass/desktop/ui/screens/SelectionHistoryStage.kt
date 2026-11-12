package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier

@Composable internal fun SelectionHistoryStage(source:EncoreDataSource,dispatch:HostCommandSink,onBack:()->Unit){
    val host=LocalDesktopHost.current
    val token=host?.accounts?.token?.collectAsState()?.value
    var offset by remember(token){mutableStateOf(0L)}
    var page by remember(token){mutableStateOf<HistorySelectionPage?>(null)}
    var error by remember(token){mutableStateOf<String?>(null)}
    LaunchedEffect(source,offset,token){try{page=source.selectionHistory(offset);error=null}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){error="Listening history could not be read"}}
    val rows=page?.rows.orEmpty()
    RiffTrackSelectionScope(rows.map{it.key},rows.associate{it.key to it.song},listKey="history",dispatch=dispatch){
        RiffLazyColumn(Modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            item{DataAction("Back to Encore",onClick=onBack);RiffText("Listening history",style=RiffText.largeTitle)}
            error?.let{message->item{RiffText(message)}}
            if(page==null)item{RiffText("Reading history…")}
            else if(rows.isEmpty())item{RiffText("No retained listening history")}
            items(rows,key={it.key}){row->TrackListRow(row.song,selectionKey=row.key){dispatch(DesktopCommand.PlayTrack(row.song))}}
            item{Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                if(offset>0)DataAction("Previous history page"){offset=(offset-500).coerceAtLeast(0)}
                if(page?.hasMore==true)DataAction("More history"){offset+=500}
            }}
        }
    }
}
