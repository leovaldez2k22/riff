package com.musicglass.desktop

import com.musicglass.data.RecentSearchRecord
import com.musicglass.data.RecentSearchRepository
import com.musicglass.data.Scopes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 *
 * 0.50.0 Phase 6.2 (T6.6): the page keeps the app's Dark glow, never a cover wash
 * ([SEARCH_USES_COVER_BACKGROUND]); [recents], when the host supplies it, is the rich recent-search shelf of Track 2's
 * `RecentSearchRepository`, with the snapshot's text history as the graceful fallback.
 */
@Composable internal fun SearchPage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier,
    recents:RecentSearchRepository?=LocalRecentSearches.current) {
    Column(modifier.fillMaxSize().padding(top=RiffSpace.screenEdge),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        if(state.query.isBlank()&&state.mode==SearchMode.Catalog)SearchLanding(state,dispatch,recents,Modifier.weight(1f).fillMaxWidth())
        else SearchStage(state,dispatch,Modifier.weight(1f).fillMaxWidth(),recents)
    }
}

/**
 * T6.6: rich recent finds' store, when the host has one. It is deliberately optional: a build without the data layer
 * (and the offscreen tests) keeps the snapshot's text-only recents. `DesktopHost` does not expose its
 * `SqliteLibraryRepository`, so the shell provides this local once the host's store is passed to the workspace
 * (`LocalRecentSearches provides RecentSearchRepository(store)`); nothing here opens the database itself.
 */
internal val LocalRecentSearches=androidx.compose.runtime.staticCompositionLocalOf<RecentSearchRepository?>{null}
/** Search draws no cover-extracted background: the shell's Dark glow is the page (review 5.3 / G6c). */
internal const val SEARCH_USES_COVER_BACKGROUND=false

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
 * Home's chips carry, instead of one sentence. T6.6 adds the rich recent finds above them when a store is available.
 */
@Composable private fun SearchLanding(state:SearchScreenState,dispatch:HostCommandSink,recents:RecentSearchRepository?,
    modifier:Modifier) {
    val scope=rememberCoroutineScope()
    val owner=searchRecentScope(LocalDesktopHost.current)
    var finds by remember(recents,owner){mutableStateOf<List<RecentSearchRecord>>(emptyList())}
    LaunchedEffect(recents,owner){ if(recents!=null) finds=withContext(Dispatchers.IO){runCatching{recents.list(owner)}.getOrDefault(emptyList())} }
    RiffLazyColumn(modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,end=searchPageEnd),
        contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="landing-header") {
            Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText("Search",style=RiffPage.title)
                SearchChips(listOf("All"),0,lyrics=false,onFilter={},onLyrics={dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics))})
                if(state.recent.isEmpty()&&state.moods.isEmpty()&&finds.isEmpty())
                    RiffText("Type in the search field at the top to find songs, albums, artists, playlists and podcasts.",color=RiffColors.muted,maxLines=2)
            }
        }
        if(recents!=null&&finds.isNotEmpty())item(key="landing-finds") {
            Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    RiffText("Recent finds",style=RiffSearch.sectionHeading)
                    RiffLink("Clear",{
                        recents?.let{repo->scope.launch(Dispatchers.IO){runCatching{repo.clear(owner)}}}
                        finds=emptyList()
                    },modifier=Modifier.testTag("recent_finds_clear"))
                }
                RecentFinds(finds,owner,dispatch,onRemove={record->
                    finds=finds.filterNot{it.queryKey==record.queryKey}
                    recents?.let{repo->scope.launch(Dispatchers.IO){runCatching{repo.remove(owner,record.queryKey)}}}
                })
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
    Row(Modifier.height(RiffDesktop.iconTarget).riffGlass(RiffGlassRole.Chip,shape,tint=RiffColors.white.copy(alpha=RiffHome.softFill))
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

/** T6.6: the rich recent finds as compact cards; artists are round and a step smaller, as on the phone. */
@Composable private fun RecentFinds(finds:List<RecentSearchRecord>,owner:String,dispatch:HostCommandSink,
    onRemove:(RecentSearchRecord)->Unit) {
    RiffLazyRow(Modifier.fillMaxWidth().height(RecentFindRow),contentPadding=PaddingValues(end=searchPageEnd),
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        items(finds,key={it.queryKey}){record->
            val card=remember(record){searchRecentCard(record)}?:return@items
            RecentFindCard(record,card,owner,dispatch){onRemove(record)}
        }
    }
}

@Composable private fun RecentFindCard(record:RecentSearchRecord,card:ProviderHomeCard,owner:String,
    dispatch:HostCommandSink,onRemove:()->Unit) {
    val round=card.kind==CatalogKind.Artist
    val art=if(round)RecentFindArtistArt else RecentFindArt
    val open={openSearchCard(card,dispatch,owner)}
    Column(Modifier.width(if(round) RecentFindArtistWidth else RecentFindWidth).testTag("recent_find:${card.title}")) {
        Box(Modifier.size(art).clip(if(round) CircleShape else RoundedCornerShape(RiffRadius.artwork))
            .riffClickable(focusShape=if(round) CircleShape else RoundedCornerShape(RiffRadius.artwork),label=card.title,onClick=open)
            .semantics{contentDescription=card.title}) {
            Box(Modifier.matchParentSize().background(RiffColors.white.copy(alpha=RiffHome.placeholder)))
            Box(Modifier.matchParentSize().trackArtwork(card.song(owner),requestPixels=256))
        }
        Row(Modifier.padding(top=RiffSpace.tight),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                RiffText(card.title,style=RiffText.rowTitle,maxLines=1,modifier=Modifier.riffClickable(label=card.title,onClick=open))
                val artist=remember(card.subtitle){playerArtistLabel(card.subtitle)}
                if(!round&&artist.isNotBlank())RiffText(artist,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1,
                    modifier=Modifier.riffClickable(label="Open $artist",onClick={openSearchArtist(artist,card.artistId,dispatch)})
                        .semantics{contentDescription="Open $artist"}.testTag("recent_find_artist:${card.title}"))
                else RiffText(searchKindLine(record.kind),style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
            }
            Box(Modifier.size(RiffSpace.icon).clip(CircleShape)
                .riffClickable(focusShape=CircleShape,role=Role.Button,label="Remove ${card.title}",hover=HoverKind.None,onClick=onRemove)
                .semantics{contentDescription="Remove ${card.title}"},contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.Close,tint=RiffColors.muted,modifier=Modifier.size(RiffSearch.recentGlyph))
            }
        }
    }
}

internal fun searchKindLine(kind:String):String = CatalogKind.entries.firstOrNull{it.name==kind}?.let(::kindLabel) ?: kind

/** T6.6: the scope rich finds belong to: the signed-in account's, or the guest's. */
internal fun searchRecentScope(host:DesktopHost?):String = host?.snapshot?.accountToken?.scope ?: Scopes.GUEST

/** One find's identity inside its scope: the words typed, its kind and its provider id. */
internal fun searchRecentKey(query:String,card:ProviderHomeCard):String =
    listOf(query.trim().lowercase(),card.kind.name,card.key()).joinToString("|").take(512)

/** T6.6: a tapped result as the stored rich find: artwork, kind and id, so it can be redrawn without the network. */
internal fun searchRecentRecord(scope:String,query:String,card:ProviderHomeCard,now:Long=System.currentTimeMillis()):RecentSearchRecord {
    val id=card.browseId?:card.videoId
    return RecentSearchRecord(scope,searchRecentKey(query,card),card.kind.name,id,card.title.take(16384),
        card.subtitle.take(16384),card.artworkUrl,now)
}

/** The reverse: a stored find as the card the results page already draws; null when the row cannot be trusted. */
internal fun searchRecentCard(record:RecentSearchRecord):ProviderHomeCard? {
    val kind=CatalogKind.entries.firstOrNull{it.name==record.kind}?:return null
    val id=record.itemId?:return null
    val playable=kind in setOf(CatalogKind.Song,CatalogKind.Live,CatalogKind.Episode)
    return ProviderHomeCard(record.title,record.subtitle,record.artworkUrl,
        videoId=id.takeIf{playable},browseId=id.takeIf{!playable},kind=kind)
}

/** The one gesture every result shares: play a song, open a collection, or open an artist's page. */
internal fun openSearchCard(card:ProviderHomeCard,dispatch:HostCommandSink,owner:String=Scopes.GUEST) {
    when {
        card.kind==CatalogKind.Artist&&(card.browseId?:card.artistId)!=null->
            dispatch(DesktopCommand.OpenArtistDetail((card.browseId?:card.artistId).orEmpty()))
        card.videoId!=null->dispatch(DesktopCommand.PlayTrack(card.song(owner)))
        card.browseId!=null->dispatch(DesktopCommand.BrowseProvider(card.browseId,accountScope=owner.takeIf{it.startsWith("account_")}))
    }
}

/** T6.6: an artist name opens the artist page; a name without an id becomes a search for the artist. */
internal fun openSearchArtist(name:String,id:String?,dispatch:HostCommandSink) {
    val clean=name.trim()
    if(clean.isEmpty())return
    if(!id.isNullOrBlank())dispatch(DesktopCommand.OpenArtistDetail(id))
    else { dispatch(DesktopCommand.SetSearchQuery(clean)); dispatch(DesktopCommand.SubmitSearch(clean)) }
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

/**
 * T6.6: the chips are also the All page's shelves' index. [searchShelfItemIndex] counts the lazy rows the All answer
 * draws, so a chip can `animateScrollToItem` to its shelf's heading exactly as the phone's `searchShelfItemIndex` does.
 */
internal fun searchShelfItemIndex(top:Boolean,alsoCalled:Boolean,songs:Boolean,blocks:List<String>,target:String):Int? {
    var index=1 // the header row
    if(top)index+=1
    if(alsoCalled)index+=1
    if(songs){ if(target=="Songs")return index; index+=2 }
    val at=blocks.indexOf(target)
    return if(at<0)null else index+at
}

/** One kind's shelf of the All answer, in the order the chips name them. */
internal data class SearchShelfBlock(val label:String,val cards:List<ProviderHomeCard>)
internal fun searchShelfBlocks(cards:List<ProviderHomeCard>,top:ProviderHomeCard?):List<SearchShelfBlock> =
    listOf("Albums" to setOf(CatalogKind.Album),"Artists" to setOf(CatalogKind.Artist),
        "Playlists" to setOf(CatalogKind.Playlist),"Podcasts" to setOf(CatalogKind.Podcast,CatalogKind.Episode))
        .mapNotNull{(label,kinds)->
            val shelf=cards.filter{it.kind in kinds&&it.key()!=top?.key()}
            shelf.takeIf{it.isNotEmpty()}?.let{SearchShelfBlock(label,it)}
        }

/** What follows a song's own name: "(Live)", "[Remastered]", "（…）", " - 2011 Remaster". */
private val SEARCH_TITLE_TAIL=Regex("""\s*[(\[（【].*$|\s+[-–—]\s.*$""")
private val SEARCH_NO_LETTER=Regex("""[^\p{L}\p{N}]+""")
/** T6.6: two results have the same name when this is the same; case, accents and punctuation do not count. */
internal fun searchNameKey(title:String):String {
    val bare=title.replace(SEARCH_TITLE_TAIL,"").trim().ifEmpty{title.trim()}
    return bare.lowercase().replace(SEARCH_NO_LETTER," ").trim()
}

/**
 * T6.6: the Best Match's "Also called …" disambiguation. A second result with the same name as the best match (a live
 * version, another artist's song of that name) is called out above the shelves instead of disappearing into Songs.
 */
internal fun alsoCalled(top:ProviderHomeCard?,cards:List<ProviderHomeCard>,limit:Int=3):List<ProviderHomeCard> {
    if(top==null)return emptyList()
    val name=searchNameKey(top.title)
    return cards.filter{it.key()!=top.key()&&searchNameKey(it.title)==name}
        .distinctBy{it.key()}.take(limit)
}

@Composable internal fun SearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier,
    recents:RecentSearchRepository?=LocalRecentSearches.current) {
    if(state.mode==SearchMode.Lyrics){LyricsSearchStage(state,dispatch,modifier);return}
    val query=state.query
    val cards=state.cards
    val motion=LocalMotionPolicy.current
    val scope=rememberCoroutineScope()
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
    val ordered=remember(sort,state.top,cards,songs){sortSearchResults(sort,state.top,cards,songs)}
    val blocks=remember(ordered){searchShelfBlocks(ordered.cards,ordered.top)}
    val also=remember(ordered){alsoCalled(ordered.top,ordered.cards)}
    val hasResults=ordered.top!=null||ordered.cards.isNotEmpty()||songs.isNotEmpty()
    // Owner, 21 November 2026 (Search markup, change 1): the results use the window's full width, as Home does.
    val edge=Modifier.padding(end=searchPageEnd)
    val kinds=filters.filter{it!="Lyrics"}
    val listState=rememberLazyListState()
    var activeTag by remember(query) { mutableStateOf("All") }
    val record=rememberRecentRecorder(recents,query)
    fun pickFilter(label:String) {
        if(label=="Lyrics"){dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics));return}
        // T6.6: in All, a chip is the shelf's index; it scrolls there smoothly instead of narrowing the answer.
        if(filter=="All"&&label!="All"&&ordered.top!=null) {
            val target=searchShelfItemIndex(ordered.top!=null,also.isNotEmpty(),songs.isNotEmpty(),blocks.map{it.label},label)
            if(target!=null){
                activeTag=label
                scope.launch{if(motion.reduced)listState.scrollToItem(target) else listState.animateScrollToItem(target)}
                return
            }
        }
        if(filter=="All"&&label=="All"){
            activeTag="All"
            scope.launch{if(motion.reduced)listState.scrollToItem(0) else listState.animateScrollToItem(0)}
            return
        }
        filter=label;activeTag=label
    }
    RiffLazyColumn(state=listState,modifier=modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,top=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),
        contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="search-header") {
            Column(Modifier.fillMaxWidth().then(edge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText("Results for \"$query\"",style=RiffPage.title)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    SearchChips(kinds,(if(filter=="All")kinds.indexOf(activeTag) else kinds.indexOf(filter)).coerceAtLeast(0),
                        lyrics=false,onFilter={pickFilter(kinds[it])},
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
        when {
            filter=="All"&&hasResults -> {
                ordered.top?.let{top->item(key="search-best") {
                    Box(Modifier.fillMaxWidth().then(edge)){SearchTopCard(top,dispatch,onRecord=record,
                        onOpenArtist={name,id->openSearchArtist(name,id,dispatch)})}
                } }
                if(also.isNotEmpty())item(key="search-also") {
                    AlsoCalledBlock(ordered.top,also,dispatch,onArtist={name,id->openSearchArtist(name,id,dispatch)},onRecord=record)
                }
                if(songs.isNotEmpty()) {
                    item(key="search-songs-heading"){RiffText("Songs",style=RiffSearch.sectionHeading,modifier=edge)}
                    item(key="search-songs"){Box(Modifier.fillMaxWidth().then(edge)){SearchSongColumns(songs,dispatch,record) { name,id->openSearchArtist(name,id,dispatch) }}}
                }
                blocks.forEach{block->item(key="search-shelf:${block.label}") {
                    SearchShelfRail(block,dispatch,record,pageEnd=searchPageEnd){name,id->openSearchArtist(name,id,dispatch)}
                } }
            }
            filter=="All"&&!state.updating -> item(key="search-empty"){Box(edge){EmptySearchResults(dispatch)}}
            filter=="All" -> Unit
            filter=="Songs" -> {
                item(key="search-songs-heading"){RiffText("Songs",style=RiffSearch.sectionHeading,modifier=edge)}
                item(key="search-songs"){Box(Modifier.fillMaxWidth().then(edge)){
                    if(songs.isEmpty())EmptySearchResults(dispatch)
                    else SearchSongColumns(songs,dispatch,record){name,id->openSearchArtist(name,id,dispatch)}
                }}
            }
            else -> {
                val label=filter
                val filtered=cards.filter{kindLabel(it.kind)==label}
                item(key="search-kind-heading"){RiffText(label,style=RiffSearch.sectionHeading,modifier=edge)}
                item(key="search-kind-grid"){Box(Modifier.fillMaxWidth().then(edge)){
                    if(filtered.isEmpty())EmptySearchResults(dispatch)
                    else SearchResultGrid(filtered,dispatch,record){name,id->openSearchArtist(name,id,dispatch)}
                }}
            }
        }
    }
}

/** T6.6: a tapped result is kept as a rich recent find; no store means the snapshot's text history is the fallback. */
@Composable private fun rememberRecentRecorder(recents:RecentSearchRepository?,query:String):(ProviderHomeCard)->Unit {
    val owner=searchRecentScope(LocalDesktopHost.current)
    val scope=rememberCoroutineScope()
    return remember(recents,query,owner){ {card->
        if(card.videoId==null&&card.browseId==null){Unit}else recents?.let{repo->
            val record=searchRecentRecord(owner,query,card)
            scope.launch(Dispatchers.IO){runCatching{repo.record(record)}}
        }
        Unit
    } }
}

/** "Also called “Levitating”": the same name, other versions or artists, above the shelves. */
@Composable private fun AlsoCalledBlock(top:ProviderHomeCard?,others:List<ProviderHomeCard>,dispatch:HostCommandSink,
    onArtist:(String,String?)->Unit,onRecord:(ProviderHomeCard)->Unit) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Also called \u201C${searchNameKey(top?.title.orEmpty()).ifBlank{top?.title.orEmpty()}}\u201D",
            style=RiffSearch.sectionHeading,maxLines=2,modifier=Modifier.testTag("search_also_called"))
        others.forEach{card->
            Row(Modifier.fillMaxWidth().heightIn(min=RiffSearch.songRow).riffClickable(label=card.title,onClick={
                onRecord(card);openSearchCard(card,dispatch)
            }).padding(horizontal=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                Box(Modifier.size(RiffSearch.songArtwork).clip(RoundedCornerShape(RiffRadius.artwork)).background(RiffColors.white.copy(alpha=RiffHome.placeholder))) {
                    Box(Modifier.matchParentSize().trackArtwork(card.song(),requestPixels=128))
                }
                Column(Modifier.weight(1f)) {
                    RiffText(card.title,style=RiffText.body)
                    val artist=remember(card.subtitle){playerArtistLabel(card.subtitle)}
                    if(artist.isNotBlank())SearchArtistLine(searchSongLine(card.subtitle),artist,card.artistId,onArtist,
                        Modifier.testTag("search_artist:${card.key()}"))
                    else RiffText(kindLabel(card.kind),style=RiffText.subtitle,color=RiffColors.muted)
                }
                RiffText(kindLabel(card.kind),style=RiffText.subtitle,color=RiffColors.muted)
            }
        }
    }
}

/** T6.6: the Best Match card grows once the answer settles - its cover from 128 dp to the wide 160 dp - as the phone's. */
@Composable internal fun SearchTopCard(card:ProviderHomeCard,dispatch:HostCommandSink,line:String=topResultLine(card),
    tag:String="search_top",onRecord:(ProviderHomeCard)->Unit={},onOpenArtist:((String,String?)->Unit)?=null) {
    val motion=LocalMotionPolicy.current
    var grown by remember(card.key()){mutableStateOf(motion.reduced)}
    LaunchedEffect(card.key()){ if(!grown){ delay(BestMatchGrowDelayMs); grown=true } }
    val art by animateDpAsState(if(grown) RiffSearch.wideArt else SearchBestSmallArt,GlassMotion.timed(GlassMotion.selectionMs,motion),label="best match cover")
    val action={
        onRecord(card)
        if(card.kind==CatalogKind.Artist)openSearchArtist(card.title,card.browseId?:card.artistId,dispatch)
        else openSearchCard(card,dispatch)
        Unit
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card))
        .riffGlass(RiffGlassRole.Card,RoundedCornerShape(RiffRadius.card))
        .riffClickable(label=card.title,onClick=action).testTag(tag)
        .padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.section)) {
        Box(Modifier.size(art)
            .clip(if(card.kind==CatalogKind.Artist)CircleShape else RoundedCornerShape(RiffRadius.card))) {
            Box(Modifier.matchParentSize().trackArtwork(card.song(),requestPixels=512))
            if(card.kind==CatalogKind.Live)RiffLiveBadge(card.title,Modifier.align(Alignment.TopStart).padding(RiffHome.liveGap))
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(card.title,style=RiffText.headline.copy(fontSize=RiffSearch.wideName),maxLines=2)
            val artist=remember(card.subtitle){playerArtistLabel(card.subtitle)}
            if(card.kind!=CatalogKind.Artist&&artist.isNotBlank()&&onOpenArtist!=null)
                SearchArtistLine(line,artist,card.artistId,onOpenArtist,Modifier.testTag("search_best_artist:${card.key()}"))
            else RiffText(line,style=RiffText.body,color=RiffColors.muted,maxLines=2)
        }
        Box(Modifier.size(RiffSearch.widePlay).clip(CircleShape).background(RiffColors.white)
            .riffClickable(focusShape=CircleShape,role=Role.Button,label="Play ${card.title}",hover=HoverKind.None,
                onClick={onRecord(card);if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))
                    else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))}})
            .semantics{contentDescription="Play ${card.title}"},contentAlignment=Alignment.Center) {
            RiffIcon(RiffIcons.Play,tint=RiffColors.ink,modifier=Modifier.size(RiffSearch.widePlayGlyph))
        }
    }
}

/** A line whose artist name is its own button; the rest keeps the muted secondary colour. */
@Composable private fun SearchArtistLine(text:String,artistName:String,artistId:String?,onArtist:(String,String?)->Unit,
    modifier:Modifier=Modifier) {
    val at=remember(text,artistName){text.indexOf(artistName)}
    if(at<0||artistName.isBlank()){RiffText(text,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1,modifier=modifier);return}
    val before=text.substring(0,at)
    val after=text.substring(at+artistName.length)
    Row(modifier,verticalAlignment=Alignment.CenterVertically) {
        if(before.isNotBlank())RiffText(before,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
        RiffText(artistName,style=RiffText.subtitle,color=RiffColors.white,maxLines=1,
            modifier=Modifier.riffClickable(role=Role.Button,label="Open $artistName",onClick={onArtist(artistName,artistId)})
                .semantics{contentDescription="Open $artistName"})
        if(after.isNotBlank())RiffText(after,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
    }
}

/** Change 4: songs fill two columns, top to bottom, so six fit where three did. T6.6 keeps the rows compact. */
@Composable internal fun SearchSongColumns(songs:List<SongItem>,dispatch:HostCommandSink,
    onRecord:(ProviderHomeCard)->Unit={},onArtist:(String,String?)->Unit={_,_->}) {
    val perColumn=(songs.size+RiffSearch.SONG_COLUMNS-1)/RiffSearch.SONG_COLUMNS
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSearch.songColumnGap)) {
        songs.chunked(perColumn.coerceAtLeast(1)).let{columns->columns+List(RiffSearch.SONG_COLUMNS-columns.size){emptyList()}}
            .forEach{column->
                Column(Modifier.weight(1f).testTag("song_column"),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                    column.forEach{SearchSongRow(it,dispatch,onRecord,onArtist)}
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
@Composable private fun SearchResultGrid(cards:List<ProviderHomeCard>,dispatch:HostCommandSink,
    onRecord:(ProviderHomeCard)->Unit,onArtist:(String,String?)->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns=adaptiveGridColumns(maxWidth)
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            cards.chunked(columns).forEach{row->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    row.forEach{card->Box(Modifier.weight(1f)){SearchShelfTile(card,dispatch,onRecord,onArtist)}}
                    repeat(columns-row.size){Box(Modifier.weight(1f)){}}
                }
            }
        }
    }
}

/** One kind's rail of the All answer: the same heading and tiles as Home, with "See all" narrowing to that kind. */
@Composable private fun SearchShelfRail(block:SearchShelfBlock,dispatch:HostCommandSink,onRecord:(ProviderHomeCard)->Unit,
    pageEnd:androidx.compose.ui.unit.Dp,onArtist:(String,String?)->Unit) {
    RiffShelf(block.label,height=RiffDesktop.providerTileWidth,endPad=pageEnd,titleStyle=RiffSearch.sectionHeading) {
        items(block.cards,key={it.key()}){card->SearchShelfTile(card,dispatch,onRecord,onArtist)}
    }
}

/** T6.6: a result tile with its artist as a button of its own, so a name always leads to the artist page. */
@Composable private fun SearchShelfTile(card:ProviderHomeCard,dispatch:HostCommandSink,onRecord:(ProviderHomeCard)->Unit,
    onArtist:(String,String?)->Unit) {
    val round=card.kind==CatalogKind.Artist
    val shape=if(round)CircleShape else RoundedCornerShape(RiffRadius.artwork)
    Column(Modifier.width(RiffDesktop.providerTileWidth).riffClickable(label=card.title,onClick={onRecord(card);openSearchCard(card,dispatch)})
        .testTag("search_tile:${card.title}")) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
            .background(RiffColors.white.copy(alpha=RiffHome.placeholder))
            .testTag(if(round) "search_tile_round:${card.title}" else "search_tile_square:${card.title}")) {
            Box(Modifier.matchParentSize().trackArtwork(card.song(),requestPixels=512))
            if(card.kind==CatalogKind.Live)RiffLiveBadge(card.title,Modifier.align(Alignment.TopStart).padding(RiffHome.liveGap))
        }
        RiffText(card.title,style=RiffText.rowTitle.copy(fontSize=RiffHome.tileName),maxLines=2,
            textAlign=if(round)androidx.compose.ui.text.style.TextAlign.Center else null,
            modifier=Modifier.fillMaxWidth().padding(top=RiffSpace.tight))
        val artist=remember(card.subtitle){playerArtistLabel(card.subtitle)}
        if(!round&&artist.isNotBlank())SearchArtistLine(card.subtitle,artist,card.artistId,onArtist,
            Modifier.fillMaxWidth().testTag("search_tile_artist:${card.key()}"))
        else if(!round&&card.subtitle.isNotBlank())RiffText(card.subtitle,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
    }
}

/**
 * R4.12: a table-like song row - artwork that plays on hover, title and artist, the length and a menu - as the Library
 * table shows a song. The menu is the shared song action list, so every entry is a real command. T6.6 tightens the row
 * and makes the artist name its own way to the artist page.
 */
@Composable private fun SearchSongRow(song:SongItem,dispatch:HostCommandSink,onRecord:(ProviderHomeCard)->Unit,
    onArtist:(String,String?)->Unit) {
    val motion=LocalMotionPolicy.current
    val interaction=remember{MutableInteractionSource()}
    val hovered by interaction.collectIsHoveredAsState()
    val playAlpha by animateFloatAsState(if(hovered)1f else 0f,GlassMotion.timed(GlassMotion.selectionMs,motion),
        label="search play")
    var menu by remember{mutableStateOf(false)}
    val host=LocalDesktopHost.current
    RiffSongContextMenu(song) {
    Row(Modifier.fillMaxWidth().height(RiffSearchCompactSongRow).hoverable(interaction)
        .riffClickable(label=song.title,onClick={onRecord(song.homeCardForSearch());dispatch(DesktopCommand.PlayTrack(song))})
        .padding(horizontal=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.size(RiffSearchCompactSongArtwork).clip(RoundedCornerShape(RiffRadius.artwork))
            .riffClickable(label="Play ${song.title}",hover=HoverKind.None,
                onClick={onRecord(song.homeCardForSearch());dispatch(DesktopCommand.PlayTrack(song))})) {
            Box(Modifier.matchParentSize().trackArtwork(song))
            if(playAlpha>0f)Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=RiffOpacity.selected))
                .graphicsLayer{alpha=playAlpha},contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.Play,tint=RiffColors.white,modifier=Modifier.size(RiffSearchCompactPlayGlyph))
            }
        }
        Column(Modifier.weight(1f)) {
            RiffText(song.title,style=RiffText.body)
            SearchArtistLine(searchSongLine(song.artist),playerArtistLabel(song.artist),song.artistId,onArtist,
                Modifier.testTag("search_artist:${song.id}"))
        }
        RiffText(if(song.durationMs>0)formatDuration(song.durationMs) else "",style=RiffText.subtitle,
            color=RiffColors.muted,modifier=Modifier.width(RiffSearch.songLengthWidth),textAlign=androidx.compose.ui.text.style.TextAlign.End)
        Box {
            Box(Modifier.size(RiffSearch.more).clip(CircleShape)
                .riffClickable(focusShape=CircleShape,role=Role.Button,label="More for ${song.title}",hover=HoverKind.None,
                    onClick={if(host!=null)menu=true})
                .semantics{contentDescription="More for ${song.title}"},contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.More,tint=RiffColors.muted,modifier=Modifier.size(RiffDesktop.largeArtworkRadius))
            }
            if(menu&&host!=null){
                val snapshot=host.snapshot
                val actions=songActions(song,ActionContext(host::dispatch,neverPlay=snapshot.neverPlayEntries,
                    accountToken=snapshot.accountToken,accountConnected=canLikeOnAccount(song,snapshot),
                    accountLiked=snapshot.accountLikes[song.accountVideoId()],
                    saved=if(snapshot.currentTrack.id==song.id&&snapshot.currentTrack.scope==song.scope)
                        snapshot.isCurrentTrackSaved else null,
                    downloaded=snapshot.downloads.any{it.job.state==com.musicglass.data.DownloadState.Complete&&it.song.id==song.id}))
                if(actions.isNotEmpty())RiffMenuPopup(actions,expanded=true,onDismiss={menu=false})
            }
        }
    }
    }
}

/** A library/search song as the card shape the rich recent store keeps (title, artist, art and the artist's id). */
internal fun SongItem.homeCardForSearch() = ProviderHomeCard(title,artist,artworkUrl,
    videoId=id.removePrefix("youtube:").takeIf{it.matches(PLAYABLE_ID)&&scope!=Scopes.LOCAL},browseId=null,
    kind=if(isEpisode)CatalogKind.Episode else if(isLive)CatalogKind.Live else CatalogKind.Song,
    artistId=artistId,albumId=albumId,album=album,durationMs=durationMs)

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
                    val accent=LocalAccent.current
                    val text=remember(hit.excerpt,hit.highlight,accent){lyricsSearchExcerpt(hit,accent)}
                    RiffText(text,color=RiffColors.muted,maxLines=3,modifier=Modifier.padding(horizontal=RiffSpace.block))
                }
            }
        }
    }
}

internal fun lyricsSearchExcerpt(hit:LyricsSearchHit,accent:Color=Color(AccentPreset.Rose.ui)):androidx.compose.ui.text.AnnotatedString {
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
            androidx.compose.ui.text.SpanStyle(color=accent,fontWeight=FontWeight.Bold),prefix+match.first-start,prefix+match.last+1-start)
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

/** T6.6's compact song rows: 48 dp with a 36 dp cover, a step down from the 56 dp table row they came from. */
private val RiffSearchCompactSongRow=Riff050.Search.compactRow
private val RiffSearchCompactSongArtwork=Riff050.Search.compactArtwork
private val RiffSearchCompactPlayGlyph=Riff050.Search.compactGlyph
/** T6.6's Best Match cover starts at 128 dp and grows to the wide 160 dp once the answer settles. */
private val SearchBestSmallArt=Riff050.Search.bestSmallArt
/** T6.6's rich recent finds: a 72 dp cover, artists 56 dp round, so the row stays one short line under the artwork. */
private val RecentFindArt=Riff050.Search.recentArt
private val RecentFindArtistArt=Riff050.Search.recentArtistArt
private val RecentFindWidth=Riff050.Search.recentWidth
private val RecentFindArtistWidth=Riff050.Search.recentArtistWidth
private val RecentFindRow=Riff050.Search.recentRow

/** How long the Best Match card takes to grow once its answer settles, as the phone's does. */
private const val BestMatchGrowDelayMs=140L
