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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class SearchScreenState(val query:String,val catalog:DesktopCatalog,val suggestions:SearchSuggestions,val recent:List<String>,val status:String?,val top:ProviderHomeCard?,val cards:List<ProviderHomeCard>)
@Composable internal fun SearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val query=state.query;val catalog=state.catalog
    val onPlayTrack:(SongItem)->Unit={dispatch(DesktopCommand.PlayTrack(it))}
    val onOpenAlbum:(String)->Unit={dispatch(DesktopCommand.OpenAlbumDetail(it))}
    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Songs", "Artists", "Albums")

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
            RiffLazyRow(Modifier.height(RiffDesktop.desktopRowHeight),horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                items(filters) { filter ->
                    val isSelected = selectedFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RiffDesktop.largeArtworkRadius))
                            .background(if (isSelected) RiffColors.pink else RiffColors.white.copy(alpha = RiffOpacity.card))
                            .riffClickable { selectedFilter = filter }
                            .padding(horizontal = RiffDesktop.compactInset, vertical = RiffDesktop.compactGap)
                    ) {
                        RiffText(filter, style=RiffText.subtitle, color=if (isSelected) RiffColors.ink else RiffColors.muted)
                    }
                }
            }
        }

        if(selectedFilter=="All"&&topSong!=null)item{RiffText("TOP SONG",style=RiffText.subtitle,color=RiffColors.muted);TrackListRow(topSong.song()){onPlayTrack(topSong.song())}}
        if(selectedFilter=="All")state.top?.takeUnless{it.videoId!=null&&it.kind==CatalogKind.Song}?.let{card->item{
            RiffProviderCardContextMenu(card) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.raised).riffClickable(role=Role.Button){if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))}}.padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)){
                Box(Modifier.size(RiffTopResult.artwork).clip(if(card.kind==CatalogKind.Artist)CircleShape else RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song()))
                Column{RiffText("TOP RESULT", style=RiffText.subtitle, color=RiffColors.muted);RiffText(card.title, style=RiffText.headline.copy(fontSize=RiffTopResult.title), color=RiffColors.white);RiffText("${card.kind.name} · ${card.subtitle}", style=RiffText.body, color=RiffColors.muted, maxLines=3)}
            }
            }
        }}
        val remoteCollections=state.cards.filter{it.browseId!=null&&when(selectedFilter){"Artists"->it.kind==CatalogKind.Artist;"Albums"->it.kind==CatalogKind.Album;"All"->it.kind in setOf(CatalogKind.Artist,CatalogKind.Album,CatalogKind.Playlist,CatalogKind.Podcast);else->false}}
        items(remoteCollections){card->ProviderTile(card,false,dispatch,compact=true)}
        // Results Section or Empty State
        if (query.isNotBlank() && matchingTracks.isEmpty() && matchingAlbums.isEmpty() && remoteCollections.isEmpty() && state.status==null) {
            item {
                StageStateView(title = "No results found", message = "Could not find anything matching \"$query\". Try a different search term.")
            }
        } else {
            if (selectedFilter in listOf("All", "Songs")) {
                item {
                    RiffText("SONGS · ${catalog.searchResults.size} provider / ${matchingTracks.count{it.scope=="local"}} local", style=RiffText.subtitle, color=RiffColors.muted)
                }
                items(matchingTracks.filterNot{selectedFilter=="All"&&topSong?.videoId!=null&&it.id=="youtube:${topSong.videoId}"}) { track ->
                    TrackListRow(track = track, onClick = { onPlayTrack(track) })
                }
            }

            if (selectedFilter in listOf("All", "Albums") && matchingAlbums.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(RiffSpace.rowGap))
                    RiffText("ALBUMS (${matchingAlbums.size})", style=RiffText.subtitle, color=RiffColors.muted)
                }
                item {
                    RiffLazyRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                        items(matchingAlbums) { album ->
                            AlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                        }
                    }
                }
            }
        }
    }
}
}
