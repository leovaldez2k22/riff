package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.musicglass.data.TrackSort
import kotlinx.coroutines.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable internal fun LibraryTable(source:LibraryPageSource,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    var sort by remember{mutableStateOf(TrackSort.TITLE)}
    var descending by remember{mutableStateOf(false)}
    val revision by source.revisions.collectAsState()
    var ids by remember(source){mutableStateOf<List<String>>(emptyList())}
    var failure by remember(source,sort,descending,revision){mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(source,sort,descending,revision) {
        try{ids=withContext(Dispatchers.IO){source.identities(sort,descending)}}
        catch(cancel:CancellationException){throw cancel}catch(error:Exception){failure=error.message?:"Library unavailable"}
    }
    val pages=remember(source,sort,descending,revision){mutableStateMapOf<Int,List<LibraryTableRecord>>()}
    val loadingPages=remember(pages){mutableSetOf<Int>()}
    val order=remember(ids){ids.map{"local:$it"}}
    RiffTrackSelectionScope(order,listKey=source,retainMissing=false,dispatch=dispatch,modifier=modifier,resolve={keys->withContext(Dispatchers.IO){source.tracks(keys.map{it.removePrefix("local:")})}}) {
        val selection=checkNotNull(LocalRowSelection.current)
        val host=LocalDesktopHost.current
        fun runSelection(clicked:String,play:Boolean) {
            val keys=if("local:$clicked" in selection.selected)selection.picks else listOf("local:$clicked")
            if(keys.isEmpty()||keys.size>5000||busy)return
            val expected=host?.accounts?.token?.value?:AccountToken("guest",0,"offscreen")
            busy=true
            scope.launch {
                try{
                    val songs=withContext(Dispatchers.IO){source.tracks(keys.map{it.removePrefix("local:")})}
                    if(host!=null&&!host.accounts.isCurrent(expected))return@launch
                    if(songs.size!=keys.size)failure="Some selected rows are no longer available"
                    else{dispatch(if(play)DesktopCommand.PlayCollection(songs)else DesktopCommand.QueueSelection(songs,false,expected));selection.clear()}
                }catch(cancel:CancellationException){throw cancel}catch(_:Exception){failure="Selection unavailable"}finally{busy=false}
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val artist=maxWidth>=RiffDesktop.tableArtistThreshold
            val album=maxWidth>=RiffDesktop.tableAlbumThreshold
            val date=maxWidth>=RiffDesktop.tableDateThreshold
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                RiffText("${ids.size} songs · ${selection.selected.size} selected",style=RiffText.sectionHeading)
                if(selection.selected.size>5000)RiffText("Select up to 5,000 songs for queue actions",color=RiffColors.muted)
                failure?.let{RiffText(it,color=RiffColors.muted)}
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                    fun next(value:TrackSort){if(sort==value)descending=!descending else{sort=value;descending=false}}
                    Box(Modifier.weight(1f)){RiffButton("Title"+if(sort==TrackSort.TITLE)if(descending)" ↓"else" ↑"else "",{next(TrackSort.TITLE)})}
                    if(artist)Box(Modifier.weight(1f)){RiffButton("Artist",{next(TrackSort.ARTIST)})}
                    if(album)Box(Modifier.weight(1f)){RiffButton("Album",{next(TrackSort.ALBUM)})}
                    Box(Modifier.width(RiffDesktop.tableDurationWidth)){RiffButton("Time",{next(TrackSort.DURATION)})}
                    if(date)Box(Modifier.width(RiffDesktop.tableDateWidth)){RiffButton("Added",{next(TrackSort.DATE_ADDED)})}
                }
                RiffLazyColumn(Modifier.weight(1f)) {
                    items(ids.size,key={ids[it]}) {index->
                        val page=index/128
                        LaunchedEffect(page,ids,revision,sort,descending,source) {
                            if(page !in pages&&loadingPages.add(page))scope.launch {try {
                                val result=withContext(Dispatchers.IO){source.page(sort,descending,page*128,128)}
                                while(pages.size>=8)pages.remove(pages.keys.first())
                                pages[page]=result
                            }catch(cancel:CancellationException){throw cancel}catch(error:Exception){failure=error.message?:"Page unavailable"}finally{loadingPages.remove(page)}}
                        }
                        val record=pages[page]?.getOrNull(index%128)
                        if(record==null)Box(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight)){RiffText("Loading…",color=RiffColors.muted)}
                        else {
                            val song=record.song
                            val chosen=if(songSelectionKey(song) in selection.selected)selection.selected.size else 1
                            val actions=listOf(
                                MenuAction("select",if(songSelectionKey(song) in selection.selected)"Unselect"else"Select"){selection.toggle(songSelectionKey(song))},
                                MenuAction("play-selection","Play $chosen selected",enabled=chosen<=5000&&!busy){runSelection(song.id,true)},
                                MenuAction("queue-selection","Add $chosen selected to queue",enabled=chosen<=5000&&!busy){runSelection(song.id,false)})
                            RiffContextMenu(actions) {
                                Row(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight)
                                    .riffSelectableSong(songSelectionKey(song)){if(song.available)dispatch(DesktopCommand.PlayTrack(song))}
                                    .padding(horizontal=RiffSpace.item),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                                    SelectionCheckbox(songSelectionKey(song))
                                    RiffText(song.title,modifier=Modifier.weight(1f))
                                    if(artist)RiffText(song.artist,color=RiffColors.muted,modifier=Modifier.weight(1f))
                                    if(album)RiffText(song.album,color=RiffColors.muted,modifier=Modifier.weight(1f))
                                    RiffText(formatDuration(song.durationMs),color=RiffColors.muted,modifier=Modifier.width(RiffDesktop.tableDurationWidth))
                                    if(date)RiffText(DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(record.addedMs).atZone(ZoneId.systemDefault())),color=RiffColors.muted,modifier=Modifier.width(RiffDesktop.tableDateWidth))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
