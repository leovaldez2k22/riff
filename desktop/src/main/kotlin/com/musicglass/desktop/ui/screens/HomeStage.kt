package com.musicglass.desktop

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.musicglass.data.PageState

internal data class HomeScreenState(val feed:PageState<ProviderHomeSection>,val moods:List<HomeMood>,val mood:HomeMood?,
    val pins:List<ProviderHomeCard>,val filters:Boolean,val localTracks:List<SongItem>,val owner:String="guest",val mixes:List<EncoreMix> = emptyList(),val mixOwner:String=owner,val initialized:Boolean=true,val offline:Boolean=false,val accountName:String?=null,
    val account:AccountState=AccountState.SignedOut,val avatarKey:String?=null,val picksRefill:HomePicksRefill=HomePicksRefill(),
    val mixesRefill:HomePicksRefill=HomePicksRefill())

/**
 * Home after the owner's 17 November review: a personal greeting, all provider categories plus Speed dial,
 * the mood photo behind the top 60 % of the page (M10), and one row of compact speed-dial tiles
 * (G19, M40), then the provider's own shelves with their names inside the artwork (G18, G20). The feed cross-fades when
 * a chip changes (M6); each section rises in once per visit (M35).
 */
/**
 * Owner, 22 November 2026 ("Home looks a bit empty"): Home's density in one place, so options can be rendered side by
 * side. The defaults are Home as built (option C, speed dial kept to one row): the [RiffHome] sizes and
 * three columns of this device's songs.
 */
internal data class HomeDensity(val tile:androidx.compose.ui.unit.Dp=RiffHome.tile,val speedTile:androidx.compose.ui.unit.Dp=RiffHome.speedTile,
    val speedRows:Int=1,val shelfGap:androidx.compose.ui.unit.Dp=RiffHome.shelfGap,val localColumns:Int=RiffHome.LOCAL_COLUMNS)
internal val LocalHomeDensity=androidx.compose.runtime.staticCompositionLocalOf{HomeDensity()}

@Composable internal fun HomeStage(state:HomeScreenState,dispatch:HostCommandSink,photos:DailyMoodPhotos?,modifier:Modifier=Modifier) {
    recompositionProbe("stage")
    LaunchedEffect(state.mixOwner,state.initialized){if(state.initialized)dispatch(DesktopCommand.LoadEncoreMixes)}
    LaunchedEffect(Unit){if(state.feed==PageState.Empty)dispatch(DesktopCommand.LoadHome())}
    val motion=LocalMotionPolicy.current
    val shelves=(state.feed as? PageState.Ready)?.items.orEmpty()
    val speed=remember(state.pins,shelves){withSpeedDialPins(state.pins,homeSpeedDialCandidates(emptyList(),shelves))}
    val pinnedKeys=remember(state.pins){state.pins.mapTo(HashSet()){it.key()}}
    var speedOnly by remember(state.owner) { mutableStateOf(false) }
    val categories=remember(state.moods){state.moods.filterNot{it.title=="All"||it.title=="Speed dial"}}
    // Owner, 21 November 2026 (Home markup, change 3): Speed dial is a shelf, not a mood, so it leaves the chips; its More
    // pill still opens every choice, with no chip chosen, and All brings the feed back.
    val labels=remember(categories){listOf("All")+categories.map{it.title}}
    val selected=when {
        speedOnly->-1
        state.mood==null->0
        else->categories.indexOf(state.mood).let{if(it<0)0 else it+1}
    }
    // Change 4: rails run on to the window's edge; everything else keeps the page's right margin.
    val pageEnd=RiffSpace.screenEdge+RiffHome.pageEnd
    val edge=Modifier.padding(end=pageEnd)
    val density=LocalHomeDensity.current
    val feedKey=state.mood?.title to speedOnly
    val feedKeyId="${state.mood?.title.orEmpty()}:$speedOnly"
    // M6: the feed fades in when the chip changes, while keeping each shelf a lazy item of the outer list (Lag audit Fix 5).
    val feedAlpha=remember{Animatable(1f)}
    var lastFeedKey by remember{mutableStateOf(feedKey)}
    LaunchedEffect(feedKey){
        if(feedKey!=lastFeedKey){
            lastFeedKey=feedKey
            if(!motion.reduced){
                feedAlpha.snapTo(0f)
                feedAlpha.animateTo(1f,GlassMotion.timed(GlassMotion.selectionMs,motion))
            }else feedAlpha.snapTo(1f)
        }
    }
    val discoveryShelves=remember(shelves,speed){
        homeDiscoveryShelves(shelves).mapNotNull{shelf->
            if(isPicksShelf(shelf)||isSongMixesShelf(shelf))shelf else withoutSpeedDialRepeats(shelf,speed)
        }
    }
    // Speed dial took some of Quick picks' / Song mixes' songs: ask once for the first song's radio to top it up.
    val picksShelf=remember(discoveryShelves){discoveryShelves.firstOrNull(::isPicksShelf)}
    val picksSeed=remember(picksShelf){picksShelf?.let(::quickPicksSeed)}
    val picksTaken=remember(picksShelf,speed){
        picksShelf!=null&&speed.isNotEmpty()&&picksShelf.cards.any{card->speed.any{it.key()==card.key()}}
    }
    if(!speedOnly&&picksTaken&&picksSeed!=null)LaunchedEffect(picksSeed){dispatch(DesktopCommand.RefillHomePicks(picksSeed))}
    val mixesShelf=remember(discoveryShelves){discoveryShelves.firstOrNull(::isSongMixesShelf)}
    val mixesSeed=remember(mixesShelf){mixesShelf?.let(::quickPicksSeed)}
    val mixesTaken=remember(mixesShelf,speed){
        if(mixesShelf==null||speed.isEmpty())false else {
            val shown=speed.mapNotNullTo(HashSet()){it.seedSong()}
            mixesShelf.cards.any{card->card.seedSong() in shown||speed.any{it.key()==card.key()}}
        }
    }
    if(!speedOnly&&mixesTaken&&mixesSeed!=null)LaunchedEffect(mixesSeed){dispatch(DesktopCommand.RefillHomePicks(mixesSeed,mixes=true))}
    val visibleShelves=remember(discoveryShelves,speed,state.picksRefill,state.mixesRefill){
        discoveryShelves.mapIndexedNotNull{index,shelf->
            when {
                isPicksShelf(shelf)->{
                    val seed=quickPicksSeed(shelf)
                    val refill=state.picksRefill.takeIf{it.seed==seed}?.cards.orEmpty()
                    withoutSpeedDialSongs(shelf,speed,refill)?.let{ResolvedHomeShelf(index,it,picks=true)}
                }
                isSongMixesShelf(shelf)->{
                    val seed=quickPicksSeed(shelf)
                    val refill=state.mixesRefill.takeIf{it.seed==seed}?.cards.orEmpty()
                    withoutSpeedDialSongs(shelf,speed,refill)?.let{ResolvedHomeShelf(index,it,picks=false)}
                }
                else->ResolvedHomeShelf(index,shelf,picks=false)
            }
        }
    }
    val feed=state.feed
    val showStatus=(feed !is PageState.Ready||feed.cached)&&!(speedOnly&&(feed==PageState.Empty||feed==PageState.NotFound))
    val name=state.accountName?.trim()?.takeIf{it.isNotEmpty()}
    val discoveryCount=remember(shelves){homeDiscoveryShelves(shelves).size}
    val feedFade=if(feedAlpha.value<1f)Modifier.graphicsLayer{alpha=feedAlpha.value}else Modifier
    Box(modifier.fillMaxSize()) {
        // M10: the picked mood's photo sits behind the page, over the artwork mesh and under the shell's glass.
        if(state.filters&&state.mood!=null&&photos!=null)MoodBackdrop(state.mood,photos)
        RiffLazyColumn(Modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),
            contentPadding=PaddingValues(top=RiffHome.chipsTop,bottom=RiffPlayerBar.clearance),
            verticalArrangement=Arrangement.spacedBy(density.shelfGap)) {
            // Owner's Home picture (19 November): no page title; the chips lead, and the account's picture and name sit
            // above the first shelf instead of a big greeting.
            item(key="home-header") {
                Box(Modifier.fillMaxWidth().padding(end=pageEnd).riseIn(0).semantics{heading();contentDescription="Home"}.pageTitleFocus(true)) {
                    RiffChipGroup(labels,selected,soft=true,onSelect={index->
                        speedOnly=false
                        val mood=if(index==0)null else categories.getOrNull(index-1)
                        if(mood!=state.mood)dispatch(DesktopCommand.SelectHomeMood(mood))
                    })
                }
            }
            // Only a state that shows something gets an item: an empty one would still take a shelf gap.
            if(showStatus)item(key="home-status:$feedKeyId") {
                Box(edge.then(feedFade)) { when(feed) {
                    PageState.Loading->HomeSkeleton()
                    is PageState.Ready->RiffText("Showing cached Home",color=RiffColors.muted)
                    is PageState.Failed->if(state.offline) RiffOfflineState({dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))})
                        else RiffFailedState("Home",false,{dispatch(DesktopCommand.LoadHome())},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})
                    is PageState.Unsupported->RiffFailedState("Home",false,{dispatch(DesktopCommand.LoadHome())},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})
                    PageState.Empty,PageState.NotFound->RiffEmptyState(RiffIcons.Home,"Nothing here yet",
                        "Import audio or search YouTube Music to fill Home.","Search",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))})
                } }
            }
            if(speedOnly) {
                item(key="home-speed-only:$feedKeyId") {
                    Box(edge.then(feedFade)) {
                        if(speed.isNotEmpty())SpeedDialGrid(speed,state.pins,dispatch,state.owner)
                        else if(state.feed is PageState.Ready||state.feed==PageState.Empty||state.feed==PageState.NotFound)
                            RiffEmptyState(RiffIcons.Home,"Your speed dial is empty",
                                "Pin songs, albums or playlists to find them here.","Search",
                                {dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))})
                    }
                }
            } else {
                if(speed.isNotEmpty())item(key="home-speed-dial:$feedKeyId") {
                    Box(Modifier.fillMaxWidth().then(feedFade).riseIn(1,key="speed:$feedKeyId")){
                        SpeedDial(speed,state.pins,dispatch,state.owner,name,
                            picture=name?.let{{HomeAccountPicture(state.account,it,state.avatarKey)}},more={speedOnly=true},endPad=pageEnd,
                            tile=density.speedTile,rows=density.speedRows)
                    }
                }
                items(visibleShelves,key={entry->"home-shelf:$feedKeyId:${entry.index}:${entry.shelf.title}"}) { entry->
                    val shelf=entry.shelf
                    val more=shelf.more?.let{more->{
                        dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,
                            accountScope=state.owner.takeIf{it.startsWith("account_")}))
                    }}
                    Box(Modifier.fillMaxWidth().then(feedFade).riseIn(3+entry.index,key="shelf:$feedKeyId:${entry.index}:${shelf.title}")) {
                        if(entry.picks) HomePicksShelf(shelf,pinnedKeys,state.owner,dispatch,pageEnd,more)
                        else RiffShelf(shelf.title,height=density.tile,large=true,more=more,endPad=pageEnd){
                            items(shelf.cards,key={it.key()}){card->
                                ProviderTile(card,card.key() in pinnedKeys,dispatch,owner=state.owner,
                                    size=density.tile,nameSize=RiffHome.tileName)
                            }
                        }
                    }
                }
                if(state.localTracks.isNotEmpty()) {
                    item(key="home-local:$feedKeyId") {
                        Column(Modifier.fillMaxWidth().then(edge).then(feedFade).riseIn(3+discoveryCount,key="local:$feedKeyId"),
                            verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                            RiffText("On this device",style=RiffHome.shelfHeading)
                            val songs=state.localTracks.take(12)
                            if(density.localColumns<=1)songs.forEach{song->TrackListRow(song){dispatch(DesktopCommand.PlayTrack(song))}}
                            else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffHome.tileGap)) {
                                songs.chunked((songs.size+density.localColumns-1)/density.localColumns).forEach{column->
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                                        column.forEach{song->TrackListRow(song){dispatch(DesktopCommand.PlayTrack(song))}}
                                    }
                                }
                            }
                        }
                    }
                } else if(shelves.isEmpty()&&speed.isEmpty()) {
                    item(key="home-local-hint:$feedKeyId") {
                        RiffText("Use Ctrl+O to import audio, or Ctrl+K to search.",color=RiffColors.muted,modifier=edge.then(feedFade))
                    }
                }
                // Owner, 21 November 2026: "Made from your listening" sits at the very end of Home, after every YouTube Music shelf and this
                // device's songs.
                if(state.mixes.isNotEmpty())item(key="home-mixes:$feedKeyId") {
                    Box(Modifier.fillMaxWidth().then(edge).then(feedFade).riseIn(3+discoveryCount,key="mixes:$feedKeyId")){EncoreMixShelf(state.mixes,dispatch)}
                }
                (state.feed as? PageState.Ready)?.cursor?.let{cursor->
                    item(key="home-load-more:$feedKeyId:$cursor") {
                        Box(edge.then(feedFade)){HomeLoadMore(cursor){dispatch(DesktopCommand.LoadHome(cursor))}}
                    }
                }
            }
        }
    }
}

private data class ResolvedHomeShelf(val index:Int,val shelf:ProviderHomeSection,val picks:Boolean)

/** The phone's rule (`HomeFeed.kt`): a shelf called Quick picks shows as rows of songs, not tiles. */
internal fun isPicksShelf(shelf:ProviderHomeSection):Boolean=shelf.title.contains("quick picks",ignoreCase=true)
/** YouTube Music's Song mixes: a list of songs, like Quick picks, drawn from the songs you play. */
internal fun isSongMixesShelf(shelf:ProviderHomeSection):Boolean=shelf.title.contains("song mixes",ignoreCase=true)

/**
 * Owner, 21 November 2026 (Home markup, change 6): Quick picks as the phone's row shelf, columns of four songs with
 * their artwork beside two lines, so Home alternates rows of squares with rows of songs. Paged by the same arrows.
 */
@Composable private fun HomePicksShelf(shelf:ProviderHomeSection,pinnedKeys:Set<String>,owner:String,dispatch:HostCommandSink,
    pageEnd:androidx.compose.ui.unit.Dp,more:(() -> Unit)?) {
    val columns=remember(shelf.cards){shelf.cards.chunked(RiffHome.PICK_ROWS)}
    val height=RiffHome.pickArt*RiffHome.PICK_ROWS+RiffHome.pickGap*(RiffHome.PICK_ROWS-1)
    RiffShelf(shelf.title,height=height,large=true,more=more,endPad=pageEnd,labels=false) {
        items(columns.size,key={columns[it].first().key()}){index->
            Column(Modifier.width(RiffHome.pickColumn).testTag("pick_column"),verticalArrangement=Arrangement.spacedBy(RiffHome.pickGap)) {
                columns[index].forEach{card->
                    ProviderTile(card,card.key() in pinnedKeys,dispatch,owner=owner,pick=true)
                }
            }
        }
    }
}

/**
 * Owner, 20 November 2026: no Load more button. The end of Home asks for the next page by itself as soon as any of it
 * scrolls into view, once per page.
 */
@Composable private fun HomeLoadMore(cursor:String,onLoad:()->Unit) {
    var asked by remember{mutableStateOf<String?>(null)}
    val load by rememberUpdatedState(onLoad)
    Box(Modifier.fillMaxWidth().height(RiffDesktop.iconTarget).testTag("home_load_more").onGloballyPositioned{at->
        if(asked!=cursor&&at.boundsInWindow().height>0f){asked=cursor;load()}
    },contentAlignment=Alignment.Center) {
        RiffText("Loading more…",style=RiffText.subtitle,color=RiffColors.muted)
    }
}

/** The account's picture beside the first shelf's heading, as in the owner's Home picture. */
@Composable private fun HomeAccountPicture(account:AccountState,name:String,avatarKey:String?) {
    val picture=rememberArtworkBitmap(avatarKey,128)
    AccountPicture(account,name,LocalAccent.current,picture,Modifier.size(RiffHome.eyebrowPicture))
}
