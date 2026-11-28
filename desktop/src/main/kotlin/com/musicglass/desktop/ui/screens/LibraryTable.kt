package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.musicglass.data.TrackSort
import java.time.ZonedDateTime
import kotlinx.coroutines.*

/**
 * Recovery R3.7 (finding F3): a real table under a header row of sort cells. Each row carries its cover and a friendly
 * "Added" date, and a hovered row shows Play and More in a fixed end slot so no column moves. Paging is unchanged: the
 * lazy column composes only visible rows, so only visible rows request artwork.
 */
@Composable internal fun LibraryTable(source:LibraryPageSource,dispatch:HostCommandSink,modifier:Modifier=Modifier,hoveredKey:String?=null) {
    var sort by remember{mutableStateOf(TrackSort.TITLE)}
    var descending by remember{mutableStateOf(false)}
    val revision by source.revisions.collectAsState()
    var ids by remember(source){mutableStateOf<List<String>>(emptyList())}
    var failure by remember(source,sort,descending,revision){mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val now=remember{ZonedDateTime.now()}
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
            fun next(value:TrackSort){if(sort==value)descending=!descending else{sort=value;descending=false}}
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                RiffText("${counted(ids.size, "song")} · ${selection.selected.size} selected",style=RiffText.sectionHeading)
                if(selection.selected.size>5000)RiffText("Select up to 5,000 songs for queue actions",color=RiffColors.muted)
                failure?.let{RiffText(it,color=RiffColors.muted)}
                Row(Modifier.fillMaxWidth().height(RiffDesktop.iconTarget).padding(horizontal=RiffSpace.item),
                    horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                    Spacer(Modifier.width(RiffDesktop.iconTarget))
                    Spacer(Modifier.width(RiffDesktop.tableArtwork))
                    HeaderCell("Title",TrackSort.TITLE,sort,descending,{next(TrackSort.TITLE)},Modifier.weight(1f))
                    if(artist)HeaderCell("Artist",TrackSort.ARTIST,sort,descending,{next(TrackSort.ARTIST)},Modifier.weight(1f))
                    if(album)HeaderCell("Album",TrackSort.ALBUM,sort,descending,{next(TrackSort.ALBUM)},Modifier.weight(1f))
                    HeaderCell("Time",TrackSort.DURATION,sort,descending,{next(TrackSort.DURATION)},Modifier.width(RiffDesktop.tableDurationWidth))
                    if(date)HeaderCell("Added",TrackSort.DATE_ADDED,sort,descending,{next(TrackSort.DATE_ADDED)},Modifier.width(RiffDesktop.tableDateWidth))
                    Spacer(Modifier.width(RiffLibrary.actionColumn))
                }
                Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash)))
                RiffLazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),) {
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
                        // Audit A9: the placeholder uses the loaded row's shell, so the title arrives where "Loading…" was.
                        if(record==null)Row(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight).padding(horizontal=RiffSpace.item),
                            horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                            Spacer(Modifier.width(RiffDesktop.iconTarget))
                            Box(Modifier.size(RiffDesktop.tableArtwork).clip(RoundedCornerShape(RiffDesktop.microInset)).background(RiffColors.raised))
                            RiffText("Loading…",color=RiffColors.muted,modifier=Modifier.weight(1f))
                        }
                        else {
                            val song=record.song
                            val key=songSelectionKey(song)
                            val chosen=if(key in selection.selected)selection.selected.size else 1
                            val actions=listOf(
                                MenuAction("select",if(key in selection.selected)"Unselect"else"Select"){selection.toggle(key)},
                                MenuAction("play-selection","Play $chosen selected",enabled=chosen<=5000&&!busy){runSelection(song.id,true)},
                                MenuAction("queue-selection","Add $chosen selected to queue",enabled=chosen<=5000&&!busy){runSelection(song.id,false)})
                            val interaction=remember{MutableInteractionSource()}
                            val hovered by interaction.collectIsHoveredAsState()
                            val showing=hovered||key==hoveredKey
                            var menu by remember{mutableStateOf(false)}
                            RiffContextMenu(actions) {
                                Row(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight)
                                    .background(if(key==hoveredKey)RiffColors.white.copy(alpha=RiffOpacity.selectionWash)else androidx.compose.ui.graphics.Color.Transparent)
                                    .hoverable(interaction)
                                    .riffSelectableSong(key){if(song.available)dispatch(DesktopCommand.PlayTrack(song))}
                                    .padding(horizontal=RiffSpace.item),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                                    Box(Modifier.size(RiffDesktop.iconTarget),contentAlignment=Alignment.Center){SelectionCheckbox(key)}
                                    Box(Modifier.size(RiffDesktop.tableArtwork).clip(RoundedCornerShape(RiffDesktop.microInset))) {
                                        Box(Modifier.matchParentSize().trackArtwork(song,requestPixels=96))
                                        // R4.14: the artwork itself shows Play on hover, as the other tabs' rows do.
                                        if(showing&&song.available)Box(Modifier.matchParentSize()
                                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha=RiffOpacity.selected))
                                            .riffClickable(role=Role.Button,label="Play ${song.title}",hover=HoverKind.None){
                                                dispatch(DesktopCommand.PlayTrack(song))
                                            },contentAlignment=Alignment.Center) {
                                            RiffIcon(RiffIcons.Play,tint=RiffColors.white,
                                                modifier=Modifier.size(RiffLibrary.playGlyph))
                                        }
                                    }
                                    RiffText(song.title,modifier=Modifier.weight(1f))
                                    if(artist)RiffText(song.artist,color=RiffColors.muted,modifier=Modifier.weight(1f))
                                    if(album)RiffText(song.album,color=RiffColors.muted,modifier=Modifier.weight(1f))
                                    RiffText(formatDuration(song.durationMs),color=RiffColors.muted,modifier=Modifier.width(RiffDesktop.tableDurationWidth))
                                    if(date)RiffText(friendlyDate(record.addedMs,now),color=RiffColors.muted,modifier=Modifier.width(RiffDesktop.tableDateWidth))
                                    Box(Modifier.width(RiffLibrary.actionColumn),contentAlignment=Alignment.CenterEnd) {
                                        if(showing)Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)) {
                                            RiffIconButton(RiffIcons.Play,"Play ${song.title}"){if(song.available)dispatch(DesktopCommand.PlayTrack(song))}
                                            RiffIconButton(RiffIcons.More,"More actions"){menu=true}
                                        }
                                        RiffMenuPopup(actions,expanded=menu){menu=false}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A plain header cell, not a pill: muted text that turns white when sorted, with an arrow on the sorted column. */
@Composable
private fun HeaderCell(label:String,column:TrackSort,sort:TrackSort,descending:Boolean,onClick:()->Unit,modifier:Modifier=Modifier) {
    val sorted=sort==column
    // The description says what a click will do: an unsorted or ascending column sorts ascending, a descending one flips.
    val direction=if(sorted&&!descending)"descending" else "ascending"
    Row(modifier.clip(RoundedCornerShape(RiffDesktop.microInset))
        .riffClickable(role=Role.Button,label="Sort by $label, $direction",onClick=onClick)
        // Audit A8: no start inset, so the heading starts where its values do.
        .padding(end=RiffSpace.tight),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)) {
        RiffText(label,style=RiffText.subtitle,color=if(sorted)RiffColors.white else RiffColors.muted)
        if(sorted)RiffIcon(if(descending)RiffIcons.ArrowDown else RiffIcons.ArrowUp,tint=RiffColors.white,
            label=if(descending)"Sorted descending" else "Sorted ascending")
    }
}
