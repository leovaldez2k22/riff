package com.musicglass.desktop

import com.musicglass.data.Scopes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.graphicsLayer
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

internal data class SearchScreenState(val query:String,val catalog:DesktopCatalog,val suggestions:SearchSuggestions,val recent:List<String>,val status:String?,val top:ProviderHomeCard?,val cards:List<ProviderHomeCard>,val mode:SearchMode=SearchMode.Catalog,val lyricHits:List<LyricsSearchHit> = emptyList(),val updating:Boolean=false,val matches:List<SongItem> = catalog.searchResults)
/** Dedicated Search tab: the field stays above catalog and lyric results, and Ctrl+K focuses it. */
/**
 * The Search page. Owner, 19 November 2026: the field lives in the top bar ([TopBarSearch]); this page shows what it
 * finds, or, before anything is typed, the Catalog / Lyrics choice.
 */
@Composable internal fun SearchPage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    Column(modifier.fillMaxSize().padding(top=RiffSpace.screenEdge),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        if(state.query.isBlank()&&state.mode==SearchMode.Catalog) {
            RiffText("Search",style=RiffPage.title,modifier=Modifier.padding(horizontal=RiffSpace.screenEdge))
            Column(Modifier.padding(horizontal=RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                RiffChipGroup(listOf("Catalog","Lyrics"),0,{index->if(index==1)dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics))})
                RiffText("Type in the search field at the top to find songs, albums, artists, playlists and podcasts.",color=RiffColors.muted,maxLines=2)
            }
        } else SearchStage(state,dispatch,Modifier.weight(1f).fillMaxWidth())
    }
}

/**
 * The top bar's search field (owner, 19 November 2026). Typing opens the Search page; Ctrl+K ([focusGeneration])
 * focuses it. The suggestions drop-down is the one the Search page used to carry.
 */
@Composable internal fun TopBarSearch(state:SearchScreenState,route:WorkspaceRoute,dispatch:HostCommandSink,
    focus:FocusRequester,focusGeneration:Int,modifier:Modifier=Modifier) {
    LaunchedEffect(focusGeneration) { if(focusGeneration>0){ withFrameNanos{}; focus.requestFocus() } }
    fun showPage(){ if(route!=WorkspaceRoute.Search)dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search)) }
    SearchInput(state.query,{dispatch(DesktopCommand.SetSearchQuery(it));if(it.isNotBlank())showPage()},
        {query->if(query.isNotBlank()){dispatch(DesktopCommand.SubmitSearch(query));showPage()}},
        modifier,focus,state.suggestions,state.top,state.recent,
        onRemoveRecentSearch={dispatch(DesktopCommand.RemoveRecentSearch(it))},
        onOpenSearchResult={card->
            if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))
            else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))}
        },onPlaySearchResult={dispatch(DesktopCommand.PlayTrack(it.song()))},
        placeholder="Search songs, albums, artists, podcasts")
}

@Composable internal fun SearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    if(state.mode==SearchMode.Lyrics){LyricsSearchStage(state,dispatch,modifier);return}
    val query=state.query
    val cards=state.cards
    val motion=LocalMotionPolicy.current
    val songs=remember(cards,state.matches) {
        val providerSongs=cards.filter{it.kind==CatalogKind.Song&&it.videoId!=null}.map{it.song()}
        val matches=state.matches.filter{it.scope==Scopes.LOCAL||cards.isEmpty()}
        (matches+providerSongs).distinctBy{it.scope to it.id}
    }
    // R4.12: the chips are the kinds the provider actually sent, in the phone's order; Lyrics is Riff's own mode.
    val filters=remember(cards,songs){
        buildList {
            add("All")
            if(songs.isNotEmpty())add("Songs")
            listOf(CatalogKind.Live to "Videos",CatalogKind.Album to "Albums",CatalogKind.Artist to "Artists",
                CatalogKind.Playlist to "Playlists",CatalogKind.Podcast to "Podcasts").forEach{(kind,label)->
                if(cards.any{it.kind==kind})add(label)
            }
            add("Lyrics")
        }
    }
    var filter by remember(query){mutableStateOf("All")}
    val chosen=filters.indexOf(filter).coerceAtLeast(0)
    val top=state.top
    RiffLazyColumn(modifier.fillMaxSize().padding(horizontal=RiffSpace.screenEdge,vertical=RiffSpace.screenEdge),
        contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="search-header") {
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText("Results for \"$query\"",style=RiffPage.title)
                RiffChipGroup(filters,chosen,onSelect={index->
                    val label=filters[index]
                    if(label=="Lyrics")dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics)) else filter=label
                })
                state.status?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted)}
            }
        }
        item(key="search-body") {
            // Owner, 21 November 2026: the first results of a search fade in over "Searching…", as a chip change does;
            // each side of the fade keeps the results it was showing.
            val body=SearchCatalogBody(filters[chosen],cards,top,songs)
            AnimatedContent(targetState=body,label="search filter",
                contentKey={Triple(it.filter,query,it.hasResults)},
                transitionSpec={
                    fadeIn(GlassMotion.timed(GlassMotion.selectionMs,motion)) togetherWith
                        fadeOut(GlassMotion.exit(GlassMotion.selectionMs,motion))
                }) { shown ->
                if(state.updating&&!shown.hasResults)return@AnimatedContent
                val (selected,cards,top,songs)=shown
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
                    when(selected) {
                        "All" -> SearchAllResults(top,songs,cards,dispatch)
                        "Songs" -> Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                            RiffText("Songs",style=RiffText.sectionHeading.copy(fontSize=RiffHome.shelfTitle))
                            if(songs.isEmpty())EmptySearchResults(dispatch) else songs.forEach{song->
                                SearchSongRow(song,dispatch)
                            }
                        }
                        else -> {
                            val label=selected
                            val filtered=cards.filter{kindLabel(it.kind)==label}
                            if(filtered.isEmpty())EmptySearchResults(dispatch) else Column(Modifier.fillMaxWidth()) {
                                RiffText(label,style=RiffText.sectionHeading.copy(fontSize=RiffHome.shelfTitle))
                                Spacer(Modifier.height(RiffSpace.item))
                                SearchResultGrid(filtered,dispatch)
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class SearchCatalogBody(
    val filter:String,
    val cards:List<ProviderHomeCard>,
    val top:ProviderHomeCard?,
    val songs:List<SongItem>,
) {
    val hasResults get()=top!=null||cards.isNotEmpty()||songs.isNotEmpty()
}

/** "All": the big top result beside Songs, then the albums, artists and playlists shelves. */
@Composable private fun SearchAllResults(top:ProviderHomeCard?,songs:List<SongItem>,
    cards:List<ProviderHomeCard>,dispatch:HostCommandSink) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        if(top!=null||songs.isNotEmpty()) Row(Modifier.fillMaxWidth(),
            horizontalArrangement=Arrangement.spacedBy(RiffSpace.section),verticalAlignment=Alignment.Top) {
            if(top!=null)Box(Modifier.weight(RiffSearch.topCardShare)){SearchTopCard(top,dispatch)}
            if(songs.isNotEmpty())Column(Modifier.weight(1f-RiffSearch.topCardShare),
                verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                RiffText("Songs",style=RiffText.sectionHeading.copy(fontSize=RiffHome.shelfTitle))
                songs.take(5).forEach{SearchSongRow(it,dispatch)}
            }
        }
        for((kind,title) in listOf(CatalogKind.Album to "Albums",CatalogKind.Artist to "Artists",
            CatalogKind.Playlist to "Playlists",CatalogKind.Podcast to "Podcasts")) {
            val shelf=cards.filter{it.kind==kind&&it.key()!=top?.key()}
            if(shelf.isEmpty())continue
            RiffShelf(title,height=RiffDesktop.providerTileWidth) {
                items(shelf,key={it.key()}){card->ProviderTile(card,false,dispatch)}
            }
        }
        if(top==null&&songs.isEmpty()&&cards.isEmpty())EmptySearchResults(dispatch)
    }
}

/** G23: the top result card: large artwork, the name at 28 sp, the kind and artist, and a white Play pill. */
@Composable private fun SearchTopCard(card:ProviderHomeCard,dispatch:HostCommandSink) {
    val action={if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))
        else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))};Unit}
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card))
        .riffGlass(RiffGlassRole.Card,RoundedCornerShape(RiffRadius.card))
        .riffClickable(label=card.title,onClick=action)
        .padding(RiffSpace.block),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
            val side=minOf(maxWidth,RiffSearch.topCardArtwork)
            Box(Modifier.size(side)
                .clip(if(card.kind==CatalogKind.Artist)CircleShape else RoundedCornerShape(RiffRadius.card))) {
                Box(Modifier.matchParentSize().trackArtwork(card.song()))
            }
        }
        RiffText(card.title,style=RiffText.headline.copy(fontSize=RiffSearch.topCardName),maxLines=2)
        RiffText(topResultLine(card),style=RiffText.body,color=RiffColors.muted,maxLines=2)
        RiffButton("Play",{dispatch(DesktopCommand.PlayTrack(card.song()))},emphasis=ButtonEmphasis.Primary,
            icon=RiffIcons.Play)
    }
}

/** A results grid for one filter: the shared tiles in as many columns as fit. */
@Composable private fun SearchResultGrid(cards:List<ProviderHomeCard>,dispatch:HostCommandSink) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns=adaptiveGridColumns(maxWidth)
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            cards.chunked(columns).forEach{row->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    row.forEach{card->Box(Modifier.weight(1f)){ProviderTile(card,false,dispatch)}}
                    repeat(columns-row.size){Box(Modifier.weight(1f)){}}
                }
            }
        }
    }
}

/**
 * R4.12: a table-like song row - artwork that plays on hover, title and artist, the length and a menu - as the Library
 * table shows a song. The menu is the shared song action list, so every entry is a real command.
 */
@Composable private fun SearchSongRow(song:SongItem,dispatch:HostCommandSink) {
    val motion=LocalMotionPolicy.current
    val interaction=remember{MutableInteractionSource()}
    val hovered by interaction.collectIsHoveredAsState()
    val playAlpha by animateFloatAsState(if(hovered)1f else 0f,GlassMotion.timed(GlassMotion.selectionMs,motion),
        label="search play")
    var menu by remember{mutableStateOf(false)}
    val host=LocalDesktopHost.current
    val snapshot=host?.state?.collectAsState()?.value
    val actions=remember(song,snapshot){host?.let{host->
        songActions(song,ActionContext(host::dispatch,neverPlay=snapshot?.neverPlayEntries.orEmpty(),
            accountToken=snapshot?.accountToken,accountConnected=snapshot?.let{canLikeOnAccount(song,it)}?:false,
            accountLiked=snapshot?.accountLikes?.get(song.accountVideoId()),
            saved=if(snapshot?.currentTrack?.id==song.id&&snapshot.currentTrack.scope==song.scope)
                snapshot.isCurrentTrackSaved else null,
            downloaded=snapshot?.downloads?.any{it.job.state==com.musicglass.data.DownloadState.Complete&&it.song.id==song.id}==true))
    }.orEmpty()}
    RiffSongContextMenu(song) {
    Row(Modifier.fillMaxWidth().height(RiffSearch.songRow).hoverable(interaction)
        .riffClickable(label=song.title,onClick={dispatch(DesktopCommand.PlayTrack(song))})
        .padding(horizontal=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.size(RiffSearch.songArtwork).clip(RoundedCornerShape(RiffRadius.artwork))
            .riffClickable(label="Play ${song.title}",hover=HoverKind.None,
                onClick={dispatch(DesktopCommand.PlayTrack(song))})) {
            Box(Modifier.matchParentSize().trackArtwork(song))
            if(playAlpha>0f)Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=RiffOpacity.selected))
                .graphicsLayer{alpha=playAlpha},contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.Play,tint=RiffColors.white,modifier=Modifier.size(RiffSearch.playGlyph))
            }
        }
        Column(Modifier.weight(1f)) {
            RiffText(song.title,style=RiffText.body)
            RiffText(song.artist,style=RiffText.subtitle,color=RiffColors.muted)
        }
        RiffText(if(song.durationMs>0)formatDuration(song.durationMs) else "",style=RiffText.subtitle,
            color=RiffColors.muted,modifier=Modifier.width(RiffSearch.songLengthWidth),textAlign=androidx.compose.ui.text.style.TextAlign.End)
        Box {
            Box(Modifier.size(RiffSearch.more).clip(CircleShape)
                .riffClickable(focusShape=CircleShape,role=Role.Button,label="More for ${song.title}",hover=HoverKind.None,
                    onClick={if(actions.isNotEmpty())menu=true})
                .semantics{contentDescription="More for ${song.title}"},contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.More,tint=RiffColors.muted,modifier=Modifier.size(RiffDesktop.largeArtworkRadius))
            }
            if(actions.isNotEmpty())RiffMenuPopup(actions,expanded=menu,onDismiss={menu=false})
        }
    }
    }
}

@Composable private fun EmptySearchResults(dispatch:HostCommandSink) {
    RiffEmptyState(RiffIcons.Search, "No results", "Try a different search or another filter.",
        "Open Library", { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library)) })
}

/** The provider's kinds as the chips name them. */
internal fun kindLabel(kind:CatalogKind):String=when(kind) {
    CatalogKind.Song->"Songs";CatalogKind.Live->"Videos";CatalogKind.Album->"Albums";CatalogKind.Artist->"Artists"
    CatalogKind.Playlist->"Playlists";CatalogKind.Podcast,CatalogKind.Episode->"Podcasts"
}

@Composable private fun LyricsSearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier) {
    val tracks=state.lyricHits.map{it.track}
    RiffTrackSelectionScope(tracks.map(::songSelectionKey),tracks.associateBy(::songSelectionKey),listKey=state.query,dispatch=dispatch){
        RiffLazyColumn(modifier.fillMaxSize().padding(horizontal=RiffDesktop.screenHorizontalInset,vertical=RiffDesktop.screenVerticalInset),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),verticalArrangement=Arrangement.spacedBy(RiffSpace.screenEdge)){
            item {RiffText("Search",style=RiffText.largeTitle);RiffText("Complete downloads · saved lyrics only",color=RiffColors.muted)}
            item {Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                RiffChipGroup(listOf("Catalog","Lyrics"),1,{index->if(index==0)dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog))})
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

/**
 * Live audit, 21 November 2026: the top result's line under its name. The provider's own line usually starts with the
 * kind already ("Artist • 206M monthly audience"), which read "Artist · Artist • …"; the kind is added only when missing.
 */
internal fun topResultLine(card:ProviderHomeCard):String {
    val kind=card.kind.name
    val words=card.subtitle.trim()
    return when {
        words.isEmpty()->kind
        words.startsWith(kind,ignoreCase=true)&&words.drop(kind.length).let{it.isEmpty()||!it.first().isLetterOrDigit()}->words
        else->"$kind · $words"
    }
}
