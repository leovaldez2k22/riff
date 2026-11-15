package com.musicglass.desktop

import androidx.compose.ui.input.key.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class SearchScreenState(val query:String,val catalog:DesktopCatalog,val suggestions:SearchSuggestions,val recent:List<String>,val status:String?,val top:ProviderHomeCard?,val cards:List<ProviderHomeCard>,val mode:SearchMode=SearchMode.Catalog,val lyricHits:List<LyricsSearchHit> = emptyList(),val updating:Boolean=false)
@Composable internal fun SearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    if(state.mode==SearchMode.Lyrics){LyricsSearchStage(state,dispatch,modifier);return}
    val query=state.query;val catalog=state.catalog
    val onPlayTrack:(SongItem)->Unit={dispatch(DesktopCommand.PlayTrack(it))}
    val onOpenAlbum:(String)->Unit={dispatch(DesktopCommand.OpenAlbumDetail(it))}
    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Songs", "Artists", "Albums", "Lyrics")
    val updating=state.updating&&query.isNotBlank()&&(state.cards.isNotEmpty()||catalog.searchResults.isNotEmpty()||catalog.all.isNotEmpty())
    val rowAlpha=if(updating)RiffOpacity.searchUpdating else 1f

    val matchingTracks = remember(query, catalog, state.cards) {
        if (query.isBlank()) catalog.all
        else (catalog.searchResults + state.cards.filter{it.kind==CatalogKind.Song&&it.videoId!=null}.map{it.song()} + catalog.all.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true) ||
            it.album.contains(query, ignoreCase = true)
        }).distinctBy { it.scope to it.id }
    }

    val topSong=state.cards.firstOrNull()?.takeIf{it.videoId!=null&&it.kind==CatalogKind.Song}
    val matchingAlbums = remember(query, catalog) {
        if (query.isBlank()) catalog.albums
        else catalog.albums.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true)
        }
    }

    RiffTrackSelectionScope(if(selectedFilter in listOf("All","Songs"))matchingTracks.map(::songSelectionKey)else emptyList(),matchingTracks.associateBy(::songSelectionKey),listKey=query to selectedFilter,dispatch=dispatch) {
    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = RiffDesktop.screenHorizontalInset, vertical = RiffDesktop.screenVerticalInset),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.screenEdge)
    ) {
        item { RiffText("Search",style=RiffText.largeTitle);RiffText("Use the title-bar field · Ctrl+K",color=RiffColors.muted) }
        item { state.status?.let{RiffText(it, style=RiffText.subtitle, color=RiffColors.muted)} }
        if(query.isBlank()){
            if(state.recent.isNotEmpty())item{DataAction("Clear recent searches"){dispatch(DesktopCommand.ClearSearchHistory)}}
            items(state.recent){recent->DataAction(recent){dispatch(DesktopCommand.SubmitSearch(recent))}}
        }else{
            items(state.suggestions.results){card->
                ProviderTile(card,false,dispatch,compact=true)
            }
            items(state.suggestions.queries){suggestion->DataAction(suggestion){dispatch(DesktopCommand.SubmitSearch(suggestion))}}
        }
        // Category Filter Chips
        item {
            Box {
            RiffLazyRow(Modifier.height(RiffDesktop.desktopRowHeight),horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                items(filters) { filter ->
                    val isSelected = selectedFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RiffDesktop.largeArtworkRadius))
                            .background(if (isSelected) RiffColors.pink else RiffColors.white.copy(alpha = RiffOpacity.card))
                            .riffClickable { if(filter=="Lyrics")dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics))else selectedFilter = filter }
                            .padding(horizontal = RiffDesktop.compactInset, vertical = RiffDesktop.compactGap)
                    ) {
                        RiffText(filter, style=RiffText.subtitle, color=if (isSelected) RiffColors.ink else RiffColors.muted)
                    }
                }
            }
            if(updating)Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(RiffDesktop.hairline).background(RiffColors.pink).testTag("search_updating"))
            }
        }

        if(selectedFilter=="All"&&topSong!=null)item{Box(Modifier.alpha(rowAlpha)){RiffText("TOP SONG",style=RiffText.subtitle,color=RiffColors.muted);TrackListRow(topSong.song()){onPlayTrack(topSong.song())}}}
        if(selectedFilter=="All")state.top?.takeUnless{it.videoId!=null&&it.kind==CatalogKind.Song}?.let{card->item{Box(Modifier.alpha(rowAlpha)){
            RiffProviderCardContextMenu(card) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.raised).riffClickable(role=Role.Button){if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))}}.padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)){
                Box(Modifier.size(RiffTopResult.artwork).clip(if(card.kind==CatalogKind.Artist)CircleShape else RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song()))
                Column{RiffText("TOP RESULT", style=RiffText.subtitle, color=RiffColors.muted);RiffText(card.title, style=RiffText.headline.copy(fontSize=RiffTopResult.title), color=RiffColors.white);RiffText("${card.kind.name} · ${card.subtitle}", style=RiffText.body, color=RiffColors.muted, maxLines=3)}
            }
            }
        }}}
        val remoteCollections=state.cards.filter{it.browseId!=null&&when(selectedFilter){"Artists"->it.kind==CatalogKind.Artist;"Albums"->it.kind==CatalogKind.Album;"All"->it.kind in setOf(CatalogKind.Artist,CatalogKind.Album,CatalogKind.Playlist,CatalogKind.Podcast);else->false}}
        items(remoteCollections){card->Box(Modifier.alpha(rowAlpha)){ProviderTile(card,false,dispatch,compact=true)}}
        // Results Section or Empty State
        if (query.isNotBlank() && matchingTracks.isEmpty() && matchingAlbums.isEmpty() && remoteCollections.isEmpty() && state.status==null) {
            item {
                StageStateView(title = "No results found", message = "Could not find anything matching \"$query\". Try a different search term.")
            }
        } else {
            if (selectedFilter in listOf("All", "Songs")) {
                item {
                    Box(Modifier.alpha(rowAlpha)){RiffText("SONGS · ${catalog.searchResults.size} provider / ${matchingTracks.count{it.scope=="local"}} local", style=RiffText.subtitle, color=RiffColors.muted)}
                }
                items(matchingTracks.filterNot{selectedFilter=="All"&&topSong?.videoId!=null&&it.id=="youtube:${topSong.videoId}"}) { track ->
                    Box(Modifier.alpha(rowAlpha)){TrackListRow(track = track, onClick = { onPlayTrack(track) })}
                }
            }

            if (selectedFilter in listOf("All", "Albums") && matchingAlbums.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(RiffSpace.rowGap))
                    Box(Modifier.alpha(rowAlpha)){RiffText("ALBUMS (${matchingAlbums.size})", style=RiffText.subtitle, color=RiffColors.muted)}
                }
                item {
                    RiffLazyRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                        items(matchingAlbums) { album ->
                            Box(Modifier.alpha(rowAlpha)){AlbumCard(album = album, onClick = { onOpenAlbum(album.id) })}
                        }
                    }
                }
            }
        }
    }
}
}

/** Lyrics results never display provider cards, history or suggestions. */
@Composable private fun LyricsSearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier) {
    val tracks=state.lyricHits.map{it.track}
    RiffTrackSelectionScope(tracks.map(::songSelectionKey),tracks.associateBy(::songSelectionKey),listKey=state.query,dispatch=dispatch){
        RiffLazyColumn(modifier.fillMaxSize().padding(horizontal=RiffDesktop.screenHorizontalInset,vertical=RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.screenEdge)){
            item {RiffText("Search",style=RiffText.largeTitle);RiffText("Complete downloads · saved lyrics only",color=RiffColors.muted)}
            item {Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                DataAction("Catalog"){dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog))}
                DataAction("Lyrics",selected=true,textColor=RiffColors.ink){}
            }}
            state.status?.let{message->item{RiffText(message,color=RiffColors.muted,maxLines=3)}}
            items(state.lyricHits,key={songSelectionKey(it.track)}){hit->
                Column {
                    TrackListRow(hit.track,isDownloaded=true){dispatch(DesktopCommand.PlayTrack(hit.track))}
                    val text=remember(hit.excerpt,hit.highlight){lyricsSearchExcerpt(hit)}
                    RiffText(text,color=RiffColors.muted,maxLines=3,modifier=Modifier.padding(horizontal=RiffSpace.block))
                }
            }
        }
    }
}

internal fun lyricsSearchExcerpt(hit:LyricsSearchHit):androidx.compose.ui.text.AnnotatedString {
    val match=hit.highlight
    var start=((match?.first?:0)-100).coerceAtLeast(0)
    var end=((match?.last?:0)+160).coerceAtMost(hit.excerpt.length)
    if(start>0 && hit.excerpt[start].isLowSurrogate())start--
    if(end<hit.excerpt.length && end>0 && hit.excerpt[end-1].isHighSurrogate())end++
    return androidx.compose.ui.text.buildAnnotatedString {
        if(start>0)append("…")
        val prefix=length
        append(hit.excerpt.substring(start,end))
        if(match!=null && match.first>=start && match.last<end)addStyle(
            androidx.compose.ui.text.SpanStyle(color=RiffColors.pink,fontWeight=FontWeight.Bold),prefix+match.first-start,prefix+match.last+1-start)
        if(end<hit.excerpt.length)append("…")
    }
}
