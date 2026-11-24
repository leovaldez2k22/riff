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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class SearchResultSort(val label:String){Relevance("Relevance"),Title("Title")}
internal data class SortedSearchResults(val top:ProviderHomeCard?,val cards:List<ProviderHomeCard>,val songs:List<SongItem>)
/** Task 13.14 (D36b): Android CatalogScreens sort rule — Title drops the top result and sorts by title. */
internal fun sortSearchResults(sort:SearchResultSort,top:ProviderHomeCard?,cards:List<ProviderHomeCard>,songs:List<SongItem>):SortedSearchResults=when(sort){
    SearchResultSort.Relevance->SortedSearchResults(top,cards,songs)
    SearchResultSort.Title->SortedSearchResults(null,cards.sortedBy{it.title.lowercase()},songs.sortedBy{it.title.lowercase()})
}
internal data class SearchScreenState(val query:String,val catalog:DesktopCatalog,val suggestions:SearchSuggestions,val recent:List<String>,val status:String?,val top:ProviderHomeCard?,val cards:List<ProviderHomeCard>,val mode:SearchMode=SearchMode.Catalog,val lyricHits:List<LyricsSearchHit> = emptyList(),val updating:Boolean=false,val matches:List<SongItem> = catalog.searchResults,val moods:List<HomeMood> = emptyList())
/** Dedicated Search tab: the field stays above catalog and lyric results, and Ctrl+K focuses it. */
/**
 * The Search page. Owner, 19 November 2026: the field lives in the top bar ([TopBarSearch]); this page shows what it
 * finds, or, before anything is typed, the Catalog / Lyrics choice.
 */
@Composable internal fun SearchPage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    Column(modifier.fillMaxSize().padding(top=RiffSpace.screenEdge),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        if(state.query.isBlank()&&state.mode==SearchMode.Catalog)SearchLanding(state,dispatch,Modifier.weight(1f).fillMaxWidth())
        else SearchStage(state,dispatch,Modifier.weight(1f).fillMaxWidth())
    }
}

/** The page's right margin; shelves run past it to the window's edge and fade, as Home's do. */
private val searchPageEnd get()=RiffSpace.screenEdge+RiffHome.pageEnd

/**
 * Owner, 21 November 2026 (Search markup, change 2): Home's soft chips for the kinds, then a thin divider and Lyrics as an
 * outlined chip, since it switches the mode rather than narrowing the results.
 */
@Composable private fun SearchChips(filters:List<String>,chosen:Int,lyrics:Boolean,onFilter:(Int)->Unit,onLyrics:()->Unit) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffChipGroup(filters,if(lyrics)-1 else chosen,onFilter,soft=true)
        Box(Modifier.width(RiffSearch.divider).height(RiffSearch.dividerHeight)
            .background(RiffColors.white.copy(alpha=RiffSearch.dividerAlpha)))
        val shape=RoundedCornerShape(RiffRadius.pill)
        Box(Modifier.height(RiffDesktop.iconTarget).clip(shape)
            .then(if(lyrics)Modifier.background(RiffColors.white)
                else Modifier.border(RiffSearch.divider,RiffColors.white.copy(alpha=RiffSearch.outlineAlpha),shape))
            .riffClickable(focusShape=shape,role=Role.RadioButton,label="Lyrics",onClick=onLyrics)
            .semantics{selected=lyrics;role=Role.RadioButton}
            .padding(horizontal=RiffDesktop.compactInset),contentAlignment=Alignment.Center) {
            RiffText("Lyrics",style=RiffText.subtitle,color=if(lyrics)RiffColors.ink else RiffColors.white)
        }
    }
}

/**
 * Change 6: before anything is typed, the page offers the account's recent searches (x removes one) and the mood tiles
 * Home's chips carry, instead of one sentence.
 */
@Composable private fun SearchLanding(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier) {
    RiffLazyColumn(modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,end=searchPageEnd),
        contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="landing-header") {
            Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText("Search",style=RiffPage.title)
                SearchChips(listOf("All"),0,lyrics=false,onFilter={},onLyrics={dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics))})
                if(state.recent.isEmpty()&&state.moods.isEmpty())
                    RiffText("Type in the search field at the top to find songs, albums, artists, playlists and podcasts.",color=RiffColors.muted,maxLines=2)
            }
        }
        if(state.recent.isNotEmpty())item(key="landing-recent") {
            Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                // Feature 26: Clear removes them all at once, and the notice that says so offers Undo.
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    RiffText("Recent searches",style=RiffSearch.sectionHeading)
                    RiffLink("Clear",{dispatch(DesktopCommand.ClearSearchHistory)},modifier=Modifier.testTag("recent_clear"))
                }
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    state.recent.forEach{query->RecentSearchChip(query,dispatch)}
                }
            }
        }
        if(state.moods.isNotEmpty())item(key="landing-moods") {
            Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText("Browse moods",style=RiffSearch.sectionHeading)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns=adaptiveGridColumns(maxWidth,RiffSearch.moodTile)
                    Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                        state.moods.chunked(columns).forEach{row->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                                row.forEach{mood->Box(Modifier.weight(1f)){MoodTile(mood,dispatch)}}
                                repeat(columns-row.size){Box(Modifier.weight(1f)){}}
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun RecentSearchChip(query:String,dispatch:HostCommandSink) {
    val shape=RoundedCornerShape(RiffRadius.pill)
    Row(Modifier.height(RiffDesktop.iconTarget).clip(shape).background(RiffColors.white.copy(alpha=RiffHome.softFill))
        .testTag("recent:$query"),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.fillMaxHeight().riffClickable(focusShape=shape,role=Role.Button,label=query,onClick={
            dispatch(DesktopCommand.SetSearchQuery(query));dispatch(DesktopCommand.SubmitSearch(query))
        }).padding(start=RiffDesktop.compactInset,end=RiffDesktop.microInset),contentAlignment=Alignment.Center) {
            RiffText(query,style=RiffText.subtitle,color=RiffColors.white)
        }
        Box(Modifier.padding(end=RiffDesktop.microInset).size(RiffSearch.recentClose).clip(CircleShape)
            .riffClickable(focusShape=CircleShape,role=Role.Button,label="Remove $query",hover=HoverKind.None,
                onClick={dispatch(DesktopCommand.RemoveRecentSearch(query))})
            .semantics{contentDescription="Remove $query"},contentAlignment=Alignment.Center) {
            RiffIcon(RiffIcons.Close,tint=RiffColors.muted,modifier=Modifier.size(RiffSearch.recentGlyph))
        }
    }
}

/** A mood tile: a colour drawn from the mood's name, its title in the corner; it opens Home on that mood. */
@Composable private fun MoodTile(mood:HomeMood,dispatch:HostCommandSink) {
    val hue=remember(mood.title){(mood.title.hashCode().toLong() and 0xFFFF).toFloat()%360f}
    val shape=RoundedCornerShape(RiffRadius.card)
    Box(Modifier.fillMaxWidth().height(RiffSearch.moodHeight).clip(shape)
        .background(Brush.linearGradient(listOf(Color.hsl(hue,RiffSearch.moodSaturation,RiffSearch.moodLightness),
            Color.hsl((hue+40f)%360f,RiffSearch.moodSaturation,RiffSearch.moodLightness*.6f))))
        .riffClickable(focusShape=shape,role=Role.Button,label=mood.title,onClick={
            dispatch(DesktopCommand.SelectHomeMood(mood));dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home))
        }).testTag("mood:${mood.title}").padding(RiffSpace.block),contentAlignment=Alignment.BottomStart) {
        RiffText(mood.title,style=RiffText.sectionHeading.copy(fontSize=RiffHome.shelfTitle),color=RiffColors.white,maxLines=2)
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
    var sort by remember(query){mutableStateOf(SearchResultSort.Relevance)}
    val chosen=filters.indexOf(filter).coerceAtLeast(0)
    val ordered=remember(sort,state.top,cards,songs){sortSearchResults(sort,state.top,cards,songs)}
    // Owner, 21 November 2026 (Search markup, change 1): the results use the window's full width, as Home does.
    val edge=Modifier.padding(end=searchPageEnd)
    val kinds=filters.filter{it!="Lyrics"}
    RiffLazyColumn(modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,top=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),
        contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="search-header") {
            Column(Modifier.fillMaxWidth().then(edge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText("Results for \"$query\"",style=RiffPage.title)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    SearchChips(kinds,kinds.indexOf(filter).coerceAtLeast(0),lyrics=false,onFilter={filter=kinds[it]},
                        onLyrics={dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics))})
                    val sortShape=RoundedCornerShape(RiffRadius.pill)
                    val byTitle=sort==SearchResultSort.Title
                    Box(Modifier.height(RiffDesktop.iconTarget).clip(sortShape)
                        .then(if(byTitle)Modifier.background(RiffColors.white)
                            else Modifier.border(RiffSearch.divider,RiffColors.white.copy(alpha=RiffSearch.outlineAlpha),sortShape))
                        .riffClickable(focusShape=sortShape,role=Role.Button,label="Sort: ${sort.label}",onClick={
                            sort=if(byTitle)SearchResultSort.Relevance else SearchResultSort.Title
                        })
                        .semantics{selected=byTitle;role=Role.Button}
                        .testTag("search_sort")
                        .padding(horizontal=RiffDesktop.compactInset),contentAlignment=Alignment.Center) {
                        RiffText("Sort: ${sort.label}",style=RiffText.subtitle,color=if(byTitle)RiffColors.ink else RiffColors.white)
                    }
                }
                state.status?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted)}
            }
        }
        item(key="search-body") {
            // Owner, 21 November 2026: the first results of a search fade in over "Searching…", as a chip change does;
            // each side of the fade keeps the results it was showing.
            val body=SearchCatalogBody(filters[chosen],ordered.cards,ordered.top,ordered.songs,sort)
            AnimatedContent(targetState=body,label="search filter",
                contentKey={listOf(it.filter,query,it.hasResults,it.sort)},
                transitionSpec={
                    fadeIn(GlassMotion.timed(GlassMotion.selectionMs,motion)) togetherWith
                        fadeOut(GlassMotion.exit(GlassMotion.selectionMs,motion))
                }) { shown ->
                if(state.updating&&!shown.hasResults)return@AnimatedContent
                val (selected,cards,top,songs)=shown
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
                    when(selected) {
                        "All" -> SearchAllResults(top,songs,cards,dispatch,edge)
                        "Songs" -> Column(Modifier.fillMaxWidth().then(edge),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                            RiffText("Songs",style=RiffSearch.sectionHeading)
                            if(songs.isEmpty())EmptySearchResults(dispatch) else SearchSongColumns(songs,dispatch)
                        }
                        else -> {
                            val label=selected
                            val filtered=cards.filter{kindLabel(it.kind)==label}
                            if(filtered.isEmpty())Box(edge){EmptySearchResults(dispatch)} else Column(Modifier.fillMaxWidth().then(edge)) {
                                RiffText(label,style=RiffSearch.sectionHeading)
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
    val sort:SearchResultSort=SearchResultSort.Relevance,
) {
    val hasResults get()=top!=null||cards.isNotEmpty()||songs.isNotEmpty()
}

/** "All": the big top result beside Songs, then the albums, artists and playlists shelves. */
@Composable private fun SearchAllResults(top:ProviderHomeCard?,songs:List<SongItem>,
    cards:List<ProviderHomeCard>,dispatch:HostCommandSink,edge:Modifier) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        // Changes 3 and 4: the top result as a wide card, then six songs in two columns below it.
        if(top!=null)Box(Modifier.fillMaxWidth().then(edge)){SearchTopCard(top,dispatch)}
        if(songs.isNotEmpty())Column(Modifier.fillMaxWidth().then(edge),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
            RiffText("Songs",style=RiffSearch.sectionHeading)
            SearchSongColumns(songs.take(RiffSearch.ALL_SONGS),dispatch)
        }
        for((kind,title) in listOf(CatalogKind.Album to "Albums",CatalogKind.Artist to "Artists",
            CatalogKind.Playlist to "Playlists",CatalogKind.Podcast to "Podcasts")) {
            val shelf=cards.filter{it.kind==kind&&it.key()!=top?.key()}
            if(shelf.isEmpty())continue
            // Change 5: 28 sp headings, Home's 16 sp names, and rails that run to the edge.
            RiffShelf(title,height=RiffDesktop.providerTileWidth,endPad=searchPageEnd,titleStyle=RiffSearch.sectionHeading) {
                items(shelf,key={it.key()}){card->ProviderTile(card,false,dispatch,nameSize=RiffHome.tileName)}
            }
        }
        if(top==null&&songs.isEmpty()&&cards.isEmpty())Box(edge){EmptySearchResults(dispatch)}
    }
}

/**
 * Owner, 21 November 2026 (Search markup, change 3): the top result as a wide card - the artwork on the left, a big
 * name and its kind line, and a round white Play beside them - so the songs no longer squeeze in beside a tall card.
 */
@Composable internal fun SearchTopCard(card:ProviderHomeCard,dispatch:HostCommandSink,line:String=topResultLine(card),
    tag:String="search_top") {
    val action={if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))
        else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))};Unit}
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card))
        .riffGlass(RiffGlassRole.Card,RoundedCornerShape(RiffRadius.card))
        .riffClickable(label=card.title,onClick=action).testTag(tag)
        .padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.section)) {
        Box(Modifier.size(RiffSearch.wideArt)
            .clip(if(card.kind==CatalogKind.Artist)CircleShape else RoundedCornerShape(RiffRadius.card))) {
            Box(Modifier.matchParentSize().trackArtwork(card.song()))
            if(card.kind==CatalogKind.Live)RiffLiveBadge(card.title,Modifier.align(Alignment.TopStart).padding(RiffHome.liveGap))
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(card.title,style=RiffText.headline.copy(fontSize=RiffSearch.wideName),maxLines=2)
            RiffText(line,style=RiffText.body,color=RiffColors.muted,maxLines=2)
        }
        Box(Modifier.size(RiffSearch.widePlay).clip(CircleShape).background(RiffColors.white)
            .riffClickable(focusShape=CircleShape,role=Role.Button,label="Play ${card.title}",hover=HoverKind.None,
                // DESK-UI-SCREENS-2-01: the top slot only ever holds an Artist or Album, which has a browse id and no
                // video id. Playing it built a queue entry keyed by the browse id that could never resolve, and the
                // failed source could abort a queue that was already playing. Browse instead, as the card's own click does.
                onClick={if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))
                    else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))};Unit})
            .semantics{contentDescription="Play ${card.title}"},contentAlignment=Alignment.Center) {
            RiffIcon(RiffIcons.Play,tint=RiffColors.ink,modifier=Modifier.size(RiffSearch.widePlayGlyph))
        }
    }
}

/** Change 4: songs fill two columns, top to bottom, so six fit where three did. */
@Composable internal fun SearchSongColumns(songs:List<SongItem>,dispatch:HostCommandSink) {
    val perColumn=(songs.size+RiffSearch.SONG_COLUMNS-1)/RiffSearch.SONG_COLUMNS
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSearch.songColumnGap)) {
        songs.chunked(perColumn.coerceAtLeast(1)).let{columns->columns+List(RiffSearch.SONG_COLUMNS-columns.size){emptyList()}}
            .forEach{column->
                Column(Modifier.weight(1f).testTag("song_column"),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                    column.forEach{SearchSongRow(it,dispatch)}
                }
            }
    }
}

/** The provider's song line starts with its kind ("Song · Artist"); the row already says it is a song. */
internal fun searchSongLine(line:String):String {
    val trimmed=line.trim()
    for(kind in listOf("Song","Video","Episode")) {
        if(trimmed.startsWith(kind,ignoreCase=true)) {
            val rest=trimmed.drop(kind.length).trimStart()
            if(rest.isEmpty())return ""
            if(rest.first() in "·•-|")return rest.drop(1).trim()
        }
    }
    return trimmed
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
            RiffText(searchSongLine(song.artist),style=RiffText.subtitle,color=RiffColors.muted)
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
    // Change 6: the card lines up under the heading rather than floating in the middle.
    RiffEmptyState(RiffIcons.Search, "No results", "Try a different search or another filter.",
        "Open Library", { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library)) }, alignStart = true)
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
            item {SearchChips(listOf("All"),-1,lyrics=true,onFilter={dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog))},onLyrics={})}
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
