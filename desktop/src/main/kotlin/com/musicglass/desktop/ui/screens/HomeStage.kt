package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicglass.data.PageState
import java.time.LocalTime

internal data class HomeScreenState(val feed:PageState<ProviderHomeSection>,val moods:List<HomeMood>,val mood:HomeMood?,
    val pins:List<ProviderHomeCard>,val filters:Boolean,val localTracks:List<SongItem>,val owner:String="guest",val mixes:List<EncoreMix> = emptyList(),val mixOwner:String=owner,val initialized:Boolean=true,val offline:Boolean=false,val accountName:String?=null,
    val account:AccountState=AccountState.SignedOut,val avatarKey:String?=null,val picksRefill:HomePicksRefill=HomePicksRefill(),
    val mixesRefill:HomePicksRefill=HomePicksRefill())

/**
 * Home after the owner's 17 November review: a personal greeting, all provider categories plus Speed dial, and one row of
 * compact speed-dial tiles (G19, M40), then the provider's own shelves with their names inside the artwork (G18, G20).
 * The feed cross-fades when a chip changes (M6); each section rises in once per visit (M35).
 */
/**
 * Owner, 22 November 2026 ("Home looks a bit empty"): Home's density in one place, so options can be rendered side by
 * side. The defaults are Home as built (option C, speed dial kept to one row): the [RiffHome] sizes and
 * three columns of this device's songs.
 */
internal data class HomeDensity(val tile:androidx.compose.ui.unit.Dp=RiffHome.tile,val speedTile:androidx.compose.ui.unit.Dp=RiffHome.speedTile,
    val speedRows:Int=1,val shelfGap:androidx.compose.ui.unit.Dp=RiffHome.shelfGap,val localColumns:Int=RiffHome.LOCAL_COLUMNS)
internal val LocalHomeDensity=androidx.compose.runtime.staticCompositionLocalOf{HomeDensity()}

/**
 * 0.50.0 Phase 6.1 (T6.5, G6c): the phone's Home - "Home", a greeting and the Moods pill over the same chip row desktop
 * already had - with the speed dial unchanged and the provider's shelves rebuilt below it. The default page is the
 * shell's Dark glow ([ShellBackground.Glow]); a picked mood tints the window from its cover's colour
 * ([ShareToneWithShell]) instead of putting the retired `MoodPhotos` photograph behind the page. No Wrapped, Toybox,
 * recap card, banner or story ring is drawn here, by design.
 *
 * [photos] is retained so every existing caller (DesktopWorkspace, the galleries, the audit sweep) compiles unchanged;
 * G6c retired the imagery it names, so Home no longer reads it.
 */
@Suppress("UNUSED_PARAMETER")
@Composable internal fun HomeStage(state:HomeScreenState,dispatch:HostCommandSink,photos:DailyMoodPhotos?,modifier:Modifier=Modifier) {
    recompositionProbe("stage")
    LaunchedEffect(state.mixOwner,state.initialized){if(state.initialized)dispatch(DesktopCommand.LoadEncoreMixes)}
    LaunchedEffect(Unit){if(state.feed==PageState.Empty)dispatch(DesktopCommand.LoadHome())}
    val motion=LocalMotionPolicy.current
    val shelves=(state.feed as? PageState.Ready)?.items.orEmpty()
    val speed=remember(state.pins,shelves){withSpeedDialPins(state.pins,homeSpeedDialCandidates(emptyList(),shelves))}
    val pinnedKeys=remember(state.pins){state.pins.mapTo(HashSet()){it.key()}}
    var speedOnly by remember(state.owner) { mutableStateOf(false) }
    var moodsOpen by remember(state.owner) { mutableStateOf(false) }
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
        homeOrderedShelves(homeDiscoveryShelves(shelves)).mapNotNull{shelf->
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
    val listState=rememberRiffLazyListState()
    // G6c: a picked mood tints the window with its shelf cover's colour; no mood leaves the shell's Dark glow alone.
    val activeMood=state.mood
    val moodCover=remember(activeMood,shelves){activeMood?.let{shelves.asSequence().flatMap{it.cards}
        .firstOrNull{it.artworkUrl!=null}?.song(state.owner)}}
    if(activeMood!=null){
        val tone: State<Color> = if(moodCover!=null)rememberArtworkColour(moodCover)
            else remember(activeMood.title){mutableStateOf(homeMoodTone(activeMood.title))}
        ShareToneWithShell(tone.value)
    }
    val moodCovers=remember{ mutableStateMapOf<String,String>() }
    LaunchedEffect(activeMood,moodCover){ activeMood?.let{mood->moodCover?.artworkUrl?.let{moodCovers[mood.title]=it}} }
    if(moodsOpen)HomeMoodsSheet(categories,activeMood,moodCovers,
        onPick={picked->moodsOpen=false;if(picked!=state.mood)dispatch(DesktopCommand.SelectHomeMood(picked))},
        onDismiss={moodsOpen=false})
    Box(modifier.fillMaxSize()) {
        RiffLazyColumn(Modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),state=listState,
            contentPadding=PaddingValues(top=RiffHome.chipsTop,bottom=RiffPlayerBar.clearance),
            verticalArrangement=Arrangement.spacedBy(density.shelfGap)) {
            item(key="home-header") {
                Box(Modifier.fillMaxWidth().riseIn(0)) {
                    HomeHeader(state,name,categories,labels,selected,
                        onMood={
                            // The phone's MoodButton: the mood on shows its name and leaves it; none opens the sheet.
                            if(state.mood==null)moodsOpen=true
                            else dispatch(DesktopCommand.SelectHomeMood(null))
                        },
                        onSelect={index->
                            speedOnly=false
                            val mood=if(index==0)null else categories.getOrNull(index-1)
                            if(mood!=state.mood)dispatch(DesktopCommand.SelectHomeMood(mood))
                        },pageEnd=pageEnd)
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
                itemsIndexed(visibleShelves,key={_,entry->"home-shelf:$feedKeyId:${entry.index}:${entry.shelf.title}"}) { _,entry->
                    val shelf=entry.shelf
                    val itemKey="home-shelf:$feedKeyId:${entry.index}:${entry.shelf.title}"
                    val more=shelf.more?.let{more->{
                        dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,
                            accountScope=state.owner.takeIf{it.startsWith("account_")}))
                    }}
                    // T6.5: Forgotten favourites stays muted until the page has actually come to it (the phone's LOOK rule).
                    val reached by remember(listState,itemKey) { derivedStateOf {
                        val info=listState.layoutInfo
                        info.visibleItemsInfo.firstOrNull{it.key==itemKey}?.let{visible->shelfReachedAt(visible.offset,info.viewportEndOffset)}==true
                    } }
                    Box(Modifier.fillMaxWidth().then(feedFade).riseIn(3+entry.index,key="shelf:$feedKeyId:${entry.index}:${shelf.title}")) {
                        Column {
                            shelf.strapline?.let{line->RiffText(homeShelfLine(line),style=RiffText.subtitle,color=RiffColors.muted,
                                maxLines=2,modifier=Modifier.padding(end=pageEnd,bottom=RiffSpace.tight))}
                            when {
                                entry.picks->HomePicksShelf(shelf,pinnedKeys,state.owner,dispatch,pageEnd,more)
                                isForgottenShelf(shelf)->HomeForgottenShelf(shelf,pinnedKeys,state.owner,dispatch,pageEnd,more,reached)
                                else->HomeProviderShelf(shelf,pinnedKeys,state.owner,dispatch,pageEnd,more,
                                    tile=if(isAlbumsShelf(shelf))HomeAlbumTile else density.tile,
                                    nameSize=if(isAlbumsShelf(shelf))HomeAlbumName else RiffHome.tileName)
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

/** The phone's Home heading: "Home", the greeting and Moods pill, then the provider's chips. */
@Composable private fun HomeHeader(state:HomeScreenState,name:String?,categories:List<HomeMood>,labels:List<String>,selected:Int,
    onMood:()->Unit,onSelect:(Int)->Unit,pageEnd:androidx.compose.ui.unit.Dp) {
    val hour=remember{LocalTime.now().hour}
    val greeting=state.mood?.title ?: homeGreeting(hour,name)
    Column(Modifier.fillMaxWidth().padding(end=pageEnd),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Home",style=RiffPage.title,modifier=Modifier.testTag("home_title").semantics{heading();contentDescription="Home"}.pageTitleFocus(true))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            RiffText(greeting,style=RiffText.sectionHeading.copy(fontSize=RiffHome.shelfTitle),color=RiffColors.white,
                maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f).testTag("home_greeting"))
            // Nothing to choose from (no categories and no mood on): no button.
            if(categories.isNotEmpty()||state.mood!=null)HomeMoodButton(state.mood,onMood)
        }
        RiffChipGroup(labels,selected,soft=true,onSelect=onSelect)
    }
}

/** "Good evening, Leo": the part of the day and the first word of the account's name (Android `homeGreeting`). */
internal fun homeGreeting(hour:Int,name:String?):String {
    val first=name?.trim()?.substringBefore(' ')?.takeIf{it.isNotBlank()}
    val part=when(hour){in 5..11->"Good morning";in 12..16->"Good afternoon";else->"Good evening"}
    return if(first==null)part else "$part, $first"
}

/** YouTube shouts a shelf's line ("SNUG MUSIC THAT FEELS LIKE A HUG"); Home reads it as a sentence, as the phone does. */
internal fun homeShelfLine(line:String):String {
    val trimmed=line.trim()
    return if(trimmed.any(Char::isLowerCase))trimmed else trimmed.lowercase().replaceFirstChar(Char::uppercase)
}

/** The phone's shelf order: Mixes for you, Quick picks, Forgotten favourites, Albums for you, then YouTube's own order. */
internal fun isMixesShelf(shelf:ProviderHomeSection)=listOf("mixed for you","mixes for you","your mixes").any{shelf.title.contains(it,true)}
internal fun isForgottenShelf(shelf:ProviderHomeSection)=shelf.title.contains("forgotten fav",true)
internal fun isAlbumsShelf(shelf:ProviderHomeSection)=shelf.title.contains("albums for you",true)
internal fun homeOrderedShelves(shelves:List<ProviderHomeSection>):List<ProviderHomeSection> {
    fun rank(shelf:ProviderHomeSection)=when {
        isMixesShelf(shelf)->0
        isPicksShelf(shelf)->1
        isForgottenShelf(shelf)->2
        isAlbumsShelf(shelf)->3
        else->4
    }
    return shelves.sortedBy{shelf->rank(shelf)}
}

/** How far down the viewport a shelf counts as looked at: the phone's `LOOK` (49 %). */
internal const val HOME_LOOK=.49f
internal fun shelfLookLine(viewportEnd:Int)=viewportEnd*HOME_LOOK
/** T6.5: a shelf is reached once its top is inside the looked-at part of the viewport; Forgotten favourites un-greys. */
internal fun shelfReachedAt(itemOffset:Int,viewportEnd:Int)=itemOffset<shelfLookLine(viewportEnd)
/** The muted half of the reveal: still grey until [reached]. */
internal fun forgottenMuted(reached:Boolean)=!reached

private data class ResolvedHomeShelf(val index:Int,val shelf:ProviderHomeSection,val picks:Boolean)

/** The phone's rule (`HomeFeed.kt`): a shelf called Quick picks shows as rows of songs, not tiles. */
internal fun isPicksShelf(shelf:ProviderHomeSection):Boolean=shelf.title.contains("quick picks",ignoreCase=true)
/** YouTube Music's Song mixes: a list of songs, like Quick picks, drawn from the songs you play. */
internal fun isSongMixesShelf(shelf:ProviderHomeSection):Boolean=shelf.title.contains("song mixes",ignoreCase=true)

/** Quick picks groups its songs into pages of [RiffHome.PICK_ROWS] rows, top to bottom. */
internal fun homePickColumns(cards:List<ProviderHomeCard>):List<List<ProviderHomeCard>> =cards.chunked(RiffHome.PICK_ROWS)

/**
 * Owner, 21 November 2026 (Home markup, change 6): Quick picks as the phone's row shelf, columns of four songs with
 * their artwork beside two lines, so Home alternates rows of squares with rows of songs. Paged by the same arrows.
 * T6.5: the heading carries "Play all", and each row's second line is the artist and YouTube's play count.
 */
@Composable private fun HomePicksShelf(shelf:ProviderHomeSection,pinnedKeys:Set<String>,owner:String,dispatch:HostCommandSink,
    pageEnd:androidx.compose.ui.unit.Dp,more:(() -> Unit)?) {
    val columns=remember(shelf.cards){homePickColumns(shelf.cards)}
    val height=RiffHome.pickArt*RiffHome.PICK_ROWS+RiffHome.pickGap*(RiffHome.PICK_ROWS-1)
    val songs=remember(shelf,owner){shelf.cards.filter{it.videoId!=null&&it.kind==CatalogKind.Song}.map{it.song(owner)}}
    RiffShelf(shelf.title,height=height,large=true,more=more,endPad=pageEnd,labels=false,
        trailing={if(songs.isNotEmpty())PlayAllPill("Play all of ${shelf.title}"){dispatch(DesktopCommand.PlayCollection(songs))}}) {
        items(columns.size,key={columns[it].first().key()}){index->
            Column(Modifier.width(RiffHome.pickColumn).testTag("pick_column"),verticalArrangement=Arrangement.spacedBy(RiffHome.pickGap)) {
                columns[index].forEach{card->
                    HomePickRow(card,owner,dispatch)
                }
            }
        }
    }
}

/** One song of Quick picks: its cover, its name, then the secondary #ADB0BF line with the artist and play count. */
@Composable private fun HomePickRow(card:ProviderHomeCard,owner:String,dispatch:HostCommandSink) {
    val action={if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song(owner)))
        else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it,accountScope=owner.takeIf{scope->scope.startsWith("account_")}))};Unit}
    val density=androidx.compose.ui.platform.LocalDensity.current
    RiffProviderCardContextMenu(card,owner=owner) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffHome.pickArtCorner)).riffClickable(label=card.title,onClick=action)
            .semantics{contentDescription=card.title}.testTag("pick:${card.title}"),
            horizontalArrangement=Arrangement.spacedBy(RiffHome.pickTextGap),verticalAlignment=Alignment.CenterVertically) {
            val pickPixels=remember(density.density){artworkRequestPixels(with(density){RiffHome.pickArt.toPx()})}
            Box(Modifier.size(RiffHome.pickArt).clip(RoundedCornerShape(RiffHome.pickArtCorner))
                .background(RiffColors.white.copy(alpha=RiffHome.placeholder)).trackArtwork(card.song(owner),pickPixels))
            Column(Modifier.weight(1f)) {
                RiffText(card.title,style=RiffText.body,maxLines=1,overflow=TextOverflow.Ellipsis)
                RiffText(homeSongLine(card),style=RiffText.subtitle,color=RiffColors.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Adele · 1.7B plays" for Home's secondary line; the artist alone when YouTube sent no count. */
internal fun homeSongLine(card:ProviderHomeCard):String {
    val artist=playerArtistLabel(card.subtitle).ifBlank{card.subtitle.trim()}
    val count=card.facts?.count?.trim().orEmpty()
    return listOfNotNull(artist.takeIf{it.isNotBlank()},count.takeIf{it.isNotBlank()}).joinToString(" · ")
}

/** A shelf's plain covers, with the play count on the secondary line where YouTube sent one. */
@Composable private fun HomeProviderShelf(shelf:ProviderHomeSection,pinnedKeys:Set<String>,owner:String,dispatch:HostCommandSink,
    pageEnd:androidx.compose.ui.unit.Dp,more:(() -> Unit)?,tile:androidx.compose.ui.unit.Dp,nameSize:androidx.compose.ui.unit.TextUnit) {
    RiffShelf(shelf.title,height=tile,large=true,more=more,endPad=pageEnd) {
        items(shelf.cards,key={it.key()}){card->
            ProviderTile(homeTileCard(card),card.key() in pinnedKeys,dispatch,owner=owner,size=tile,nameSize=nameSize)
        }
    }
}

/** T6.5: Forgotten favourites, muted grey until the shelf is scrolled into the looked-at part of the page. */
@Composable private fun HomeForgottenShelf(shelf:ProviderHomeSection,pinnedKeys:Set<String>,owner:String,dispatch:HostCommandSink,
    pageEnd:androidx.compose.ui.unit.Dp,more:(() -> Unit)?,reached:Boolean) {
    val tone=animateFloatAsState(if(forgottenMuted(reached))1f else 0f,GlassMotion.timed(GlassMotion.screenMs,LocalMotionPolicy.current),
        label="forgotten favourites")
    Box(Modifier.semantics{stateDescription=if(reached) "shown" else "muted"}.testTag("home_forgotten")) {
        RiffShelf(shelf.title,height=RiffHome.tile,large=true,more=more,endPad=pageEnd) {
            items(shelf.cards,key={it.key()}){card->
                Box(Modifier.greyed{ tone.value }) {
                    ProviderTile(homeTileCard(card),card.key() in pinnedKeys,dispatch,owner=owner,size=RiffHome.tile,nameSize=RiffHome.tileName)
                }
            }
        }
    }
}

/** The play count replaces nothing when YouTube sent none; the tile's own subtitle then stands as it was. */
internal fun homeTileCard(card:ProviderHomeCard):ProviderHomeCard =
    card.facts?.count?.takeIf{it.isNotBlank()}?.let{card.copy(subtitle=homeSongLine(card))}?:card

/** The heading's "Play all": a soft pill, as the phone's HomeHead draws it. */
@Composable private fun PlayAllPill(spoken:String,onClick:()->Unit) {
    val shape=RoundedCornerShape(RiffRadius.pill)
    Box(Modifier.height(RiffHome.arrow).riffGlass(RiffGlassRole.Pill,shape,tint=RiffColors.white.copy(alpha=RiffHome.softFill))
        .riffClickable(focusShape=shape,role=androidx.compose.ui.semantics.Role.Button,label=spoken,onClick=onClick)
        .semantics{contentDescription=spoken}.testTag("home_play_all").padding(horizontal=RiffHome.morePad),contentAlignment=Alignment.Center) {
        RiffText("Play all",style=RiffText.subtitle.copy(fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold),color=RiffColors.white)
    }
}

/**
 * Takes the colour out, and a little light with it (Android `HomeShelves.greyed`): white text keeps its contrast while
 * a cover reads as muted. [amount] is read while drawing, so the reveal animates without recomposing the tile.
 */
internal fun Modifier.greyed(amount:()->Float):Modifier {
    val paint=Paint()
    return drawWithContent {
        val grey=amount()
        if(grey<=0f){drawContent();return@drawWithContent}
        val matrix=ColorMatrix().apply{setToSaturation(1f-grey)}
        val light=1f-.2f*grey
        for(line in 0..2)for(column in 0..2)matrix[line,column]*=light
        paint.colorFilter=ColorFilter.colorMatrix(matrix)
        drawIntoCanvas{it.saveLayer(Rect(0f,0f,size.width,size.height),paint);drawContent();it.restore()}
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

/** T6.5's large "Albums for you" covers: a step above every other 160 dp shelf, without moving the shared token. */
private val HomeAlbumTile=192.dp
private val HomeAlbumName=17.sp.scaled()
