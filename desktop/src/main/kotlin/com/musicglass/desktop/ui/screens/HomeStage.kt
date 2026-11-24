package com.musicglass.desktop

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    val speed=withSpeedDialPins(state.pins,homeSpeedDialCandidates(emptyList(),shelves))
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
    Box(modifier.fillMaxSize()) {
        // M10: the picked mood's photo sits behind the page, over the artwork mesh and under the shell's glass.
        if(state.filters&&state.mood!=null&&photos!=null)MoodBackdrop(state.mood,photos)
        RiffLazyColumn(Modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),
            contentPadding=PaddingValues(top=RiffHome.chipsTop,bottom=RiffPlayerBar.clearance),
            verticalArrangement=Arrangement.spacedBy(LocalHomeDensity.current.shelfGap)) {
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
            item(key="home-feed") {
                // M6: the feed cross-fades when the chip changes; leaving is a quarter quicker than arriving.
                AnimatedContent(targetState=state.mood?.title to speedOnly,label="home feed",
                    transitionSpec={
                        fadeIn(GlassMotion.timed(GlassMotion.selectionMs,motion)) togetherWith
                            fadeOut(GlassMotion.exit(GlassMotion.selectionMs,motion))
                    }) { _ ->
                    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(LocalHomeDensity.current.shelfGap)) {
                        HomeFeedBody(state,shelves,speed,dispatch,speedOnly,pageEnd){speedOnly=true}
                    }
                }
            }
        }
    }
}

/** The feed below the chips: speed dial, mixes, every provider shelf in its own order, the device's songs and the rest. */
@Composable private fun HomeFeedBody(state:HomeScreenState,shelves:List<ProviderHomeSection>,
    speed:List<ProviderHomeCard>,dispatch:HostCommandSink,speedOnly:Boolean,pageEnd:androidx.compose.ui.unit.Dp,showSpeedDial:() -> Unit) {
    val edge=Modifier.padding(end=pageEnd)
    // Only a state that shows something gets a box: an empty one would still take a shelf gap in the column.
    val feed=state.feed
    if(feed !is PageState.Ready||feed.cached)if(!(speedOnly&&(feed==PageState.Empty||feed==PageState.NotFound)))Box(edge) { when(feed) {
        PageState.Loading->HomeSkeleton()
        is PageState.Ready->RiffText("Showing cached Home",color=RiffColors.muted)
        is PageState.Failed->if(state.offline) RiffOfflineState({dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))})
            else RiffFailedState("Home",false,{dispatch(DesktopCommand.LoadHome())},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})
        is PageState.Unsupported->RiffFailedState("Home",false,{dispatch(DesktopCommand.LoadHome())},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})
        PageState.Empty,PageState.NotFound->RiffEmptyState(RiffIcons.Home,"Nothing here yet",
            "Import audio or search YouTube Music to fill Home.","Search",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))})
    } }
    if(speedOnly) Box(edge) {
        if(speed.isNotEmpty())SpeedDialGrid(speed,state.pins,dispatch,state.owner)
        else if(state.feed is PageState.Ready||state.feed==PageState.Empty||state.feed==PageState.NotFound)
            RiffEmptyState(RiffIcons.Home,"Your speed dial is empty",
                "Pin songs, albums or playlists to find them here.","Search",
                {dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))})
    }
    if(speedOnly)return
    val name=state.accountName?.trim()?.takeIf{it.isNotEmpty()}
    val density=LocalHomeDensity.current
    if(speed.isNotEmpty())Box(Modifier.fillMaxWidth().riseIn(1)){
        SpeedDial(speed,state.pins,dispatch,state.owner,name,
            picture=name?.let{{HomeAccountPicture(state.account,it,state.avatarKey)}},more=showSpeedDial,endPad=pageEnd,
            tile=density.speedTile,rows=density.speedRows)
    }
    homeDiscoveryShelves(shelves).mapNotNull{shelf->if(isPicksShelf(shelf)||isSongMixesShelf(shelf))shelf else withoutSpeedDialRepeats(shelf,speed)}.forEachIndexed { index,shelf->
        val more=shelf.more?.let{more->{
            dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,
                accountScope=state.owner.takeIf{it.startsWith("account_")}))
        }}
        Box(Modifier.fillMaxWidth().riseIn(3+index)) {
            if(isPicksShelf(shelf)) {
                // Speed dial took some of Quick picks' songs: ask once for its first song's radio to top it up.
                val seed=quickPicksSeed(shelf)
                val taken=speed.isNotEmpty()&&shelf.cards.any{card->speed.any{it.key()==card.key()}}
                if(taken&&seed!=null)LaunchedEffect(seed){dispatch(DesktopCommand.RefillHomePicks(seed))}
                val refill=state.picksRefill.takeIf{it.seed==seed}?.cards.orEmpty()
                withoutSpeedDialSongs(shelf,speed,refill)?.let{picks->HomePicksShelf(picks,state,dispatch,pageEnd,more)}
            }
            else if(isSongMixesShelf(shelf)) {
                // Owner, 22 November 2026: Song mixes offered speed dial's songs again. Like Quick picks, it leaves them
                // out and is topped up from its first song's radio to its own length.
                val seed=quickPicksSeed(shelf)
                val shown=speed.mapNotNullTo(HashSet()){it.seedSong()}
                val taken=speed.isNotEmpty()&&shelf.cards.any{card->card.seedSong() in shown||speed.any{it.key()==card.key()}}
                if(taken&&seed!=null)LaunchedEffect(seed){dispatch(DesktopCommand.RefillHomePicks(seed,mixes=true))}
                val refill=state.mixesRefill.takeIf{it.seed==seed}?.cards.orEmpty()
                withoutSpeedDialSongs(shelf,speed,refill)?.let{mixes->
                    RiffShelf(mixes.title,height=density.tile,large=true,more=more,endPad=pageEnd){
                        items(mixes.cards,key={it.key()}){card->
                            ProviderTile(card,state.pins.any{it.key()==card.key()},dispatch,owner=state.owner,
                                size=density.tile,nameSize=RiffHome.tileName)
                        }
                    }
                }
            }
            else RiffShelf(shelf.title,height=density.tile,large=true,more=more,endPad=pageEnd){
                items(shelf.cards,key={it.key()}){card->
                    ProviderTile(card,state.pins.any{it.key()==card.key()},dispatch,owner=state.owner,
                        size=density.tile,nameSize=RiffHome.tileName)
                }
            }
        }
    }
    if(state.localTracks.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().then(edge).riseIn(3+homeDiscoveryShelves(shelves).size),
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
    }else if(shelves.isEmpty()&&speed.isEmpty()){
        RiffText("Use Ctrl+O to import audio, or Ctrl+K to search.",color=RiffColors.muted,modifier=edge)
    }
    // Owner, 21 November 2026: "Made from your listening" sits at the very end of Home, after every YouTube Music shelf and this
    // device's songs.
    if(state.mixes.isNotEmpty())Box(Modifier.fillMaxWidth().then(edge).riseIn(3+homeDiscoveryShelves(shelves).size)){EncoreMixShelf(state.mixes,dispatch)}
    (state.feed as? PageState.Ready)?.cursor?.let{cursor->Box(edge){HomeLoadMore(cursor){dispatch(DesktopCommand.LoadHome(cursor))}}}
}

/** The phone's rule (`HomeFeed.kt`): a shelf called Quick picks shows as rows of songs, not tiles. */
internal fun isPicksShelf(shelf:ProviderHomeSection):Boolean=shelf.title.contains("quick picks",ignoreCase=true)
/** YouTube Music's Song mixes: a list of songs, like Quick picks, drawn from the songs you play. */
internal fun isSongMixesShelf(shelf:ProviderHomeSection):Boolean=shelf.title.contains("song mixes",ignoreCase=true)

/**
 * Owner, 21 November 2026 (Home markup, change 6): Quick picks as the phone's row shelf, columns of four songs with
 * their artwork beside two lines, so Home alternates rows of squares with rows of songs. Paged by the same arrows.
 */
@Composable private fun HomePicksShelf(shelf:ProviderHomeSection,state:HomeScreenState,dispatch:HostCommandSink,
    pageEnd:androidx.compose.ui.unit.Dp,more:(() -> Unit)?) {
    val columns=remember(shelf.cards){shelf.cards.chunked(RiffHome.PICK_ROWS)}
    val height=RiffHome.pickArt*RiffHome.PICK_ROWS+RiffHome.pickGap*(RiffHome.PICK_ROWS-1)
    RiffShelf(shelf.title,height=height,large=true,more=more,endPad=pageEnd,labels=false) {
        items(columns.size,key={columns[it].first().key()}){index->
            Column(Modifier.width(RiffHome.pickColumn).testTag("pick_column"),verticalArrangement=Arrangement.spacedBy(RiffHome.pickGap)) {
                columns[index].forEach{card->
                    ProviderTile(card,state.pins.any{it.key()==card.key()},dispatch,owner=state.owner,pick=true)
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
