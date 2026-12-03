package com.musicglass.personal

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Under a speed-dial tile's title. The title's top edge is 22 dp up; by there the black is deep enough for 4.5:1 (Q13). */
internal const val SPEED_DIAL_SCRIM_DP = 42
internal val speedDialScrim = arrayOf(0f to Color.Transparent, .45f to Color.Black.copy(alpha = .62f), 1f to Color.Black.copy(alpha = .9f))

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun HomeFeedScreen(model: ShellModel, bottom: Dp, playback: PlaybackGateway,
    collections: LocalCollections, provider: YouTubeMusicProvider, onNotice: (String) -> Unit,
    onCategoryBounds: (String, Rect?) -> Unit = { _, _ -> }) {
    val scope = rememberCoroutineScope()
    val categories = listOf("All")+provider.homeMoods.map {it.title}
    val mood=model.homeMood
    val epoch by provider.feedCache.revision.collectAsStateWithLifecycle()
    val solidControls = LocalAccessibilitySettings.current.solidControls
    DisposableEffect(Unit) {
        onDispose { categories.forEach { onCategoryBounds(it, null) } }
    }
    var shelves by remember(mood,provider.authRevision,epoch) { mutableStateOf(provider.cachedFeed("home:$mood").orEmpty()) }
    val profile = provider.accountProfile
    var feedReady by remember(mood,provider.authRevision,epoch) {mutableStateOf(provider.cachedFeed("home:$mood")!=null)}
    var loading by remember(mood,provider.authRevision,epoch) { mutableStateOf(!feedReady) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    // Pulled down at the top (owner, 13 Nov): the shelves on screen stay while the fresh feed loads.
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(provider.authRevision, mood, epoch, refresh) {
        error = null; loading = provider.cachedFeed("home:$mood")==null && shelves.isEmpty()
        provider.homeSections(mood).fold(onSuccess = { shelves = it;feedReady=true },
            onFailure = { error = it.message ?: string(R.string.youtube_music_is_unavailable) })
        loading = false; refreshing = false
    }
    LaunchedEffect(provider.authRevision, epoch, refresh) {
        if (provider.signedIn) provider.profile()
    }
    // Q14: the start is complete when Home shows its shelves, or says why it cannot.
    androidx.activity.compose.ReportDrawnWhen { feedReady || error != null }
    fun open(card: ProviderHomeCard) { openCatalogCard(model,card) { track ->
        scope.launch { playRealTrack(provider,playback,track,onNotice) }
    } }
    val photoContext=androidx.compose.ui.platform.LocalContext.current
    val hidden = remember(photoContext) { NotInterestedStore.get(photoContext) }
    val pins = remember(photoContext) { SpeedDialPins.get(photoContext) }
    val hiddenKeys = hidden.keys
    val recent = remember(feedReady, mood, collections.onlineHistory) {
        if (feedReady && mood.isBlank()) collections.onlineHistory.map(ProviderTrack::homeCard) else emptyList()
    }
    val musicShelves = remember(shelves, hiddenKeys) { shelves.filterNot(::podcastShelf).withoutNotInterestedCards(hidden) }
    // Pins are stored on the phone, so they show with the feed or, when the feed cannot load, on their own (All only).
    val pinned = remember(mood, feedReady, error, pins.cards, hiddenKeys) {
        if (mood.isBlank() && (feedReady || error != null)) pins.cards.withoutNotInterested(hidden) else emptyList()
    }
    val pinnedKeys = remember(pinned) { pinned.mapTo(HashSet()) { it.key() } }
    val speed = remember(pinned, feedReady, recent, musicShelves, hiddenKeys) {
        withSpeedDialPins(pinned, if (feedReady) homeSpeedDialCandidates(recent, musicShelves).withoutNotInterested(hidden) else emptyList())
    }
    val photoRepository=remember(photoContext) {MoodPhotos.get(photoContext)}
    val photos by photoRepository.photos.collectAsStateWithLifecycle()
    var photoCredits by remember {mutableStateOf(false)}
    val currentPhoto=photos[mood]
    if(photoCredits && currentPhoto!=null) {
        val context=androidx.compose.ui.platform.LocalContext.current
        FrostedAlertDialog(onDismissRequest={photoCredits=false},title={Text(string(R.string.background_photo))},text={Column {
            Text(currentPhoto.author);Text(currentPhoto.license)
            androidx.compose.material3.TextButton({openWebPage(context,currentPhoto.page)}) {Text(string(R.string.view_original_photo))}
            if(httpsAddress(currentPhoto.licenseUrl)!=null) androidx.compose.material3.TextButton({openWebPage(context,currentPhoto.licenseUrl)}) {Text(string(R.string.view_licence))}
        }},confirmButton={androidx.compose.material3.TextButton({photoCredits=false}) {Text(string(R.string.done))}})
    }
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 5.3.2: the shelves and their keys are worked out when the feed changes, not on every recomposition. A shelf is
    // keyed by its title, so one inserted above (Encore, recently played) leaves the others' state alone.
    val forgottenTitle = string(R.string.forgotten_favourites)
    val orderedShelves = remember(musicShelves, mood, loading, error, forgottenTitle) {
        orderedHomeShelves(homeDiscoveryShelves(musicShelves)+if(mood.isBlank() && !loading && error==null && musicShelves.none {it.title.contains("forgotten fav",true)}) listOf(ProviderHomeSection(forgottenTitle,emptyList())) else emptyList())
    }
    val shelfKeys = remember(orderedShelves) { occurrenceKeys(orderedShelves) { "shelf:" + it.title } }
    Box(Modifier.fillMaxSize()) {
    if(mood.isNotBlank()) MoodBackdrop(mood)
    val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = refreshing, state = pull,
        onRefresh = { uiHaptic(); refreshing = true; provider.feedCache.invalidate(provider.feedKey("home:$mood")); refresh++ },
        modifier = Modifier.fillMaxSize().testTag("home_pull_refresh"),
        indicator = { androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(state = pull, isRefreshing = refreshing,
            color = Pink, modifier = Modifier.align(Alignment.TopCenter).padding(top = statusInset)) }) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = statusInset + 2.dp, bottom = bottom + 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item(key = "home_heading", contentType = "home_heading") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(string(R.string.home), color = White, style = RiffText.largeTitle, modifier = Modifier.weight(1f))
                IconButton(onClick = { uiHaptic();  model.push(Route.Settings()) },modifier = Modifier.testTag("home_settings")) {
                    if (profile?.artworkUrl != null) AsyncImage(profile?.artworkUrl, contentDescription = string(R.string.settings),
                        contentScale = ContentScale.Crop, modifier = Modifier.size(38.dp).clip(CircleShape))
                    else Icon(Icons.Filled.AccountCircle, contentDescription = string(R.string.settings), tint = White)
                }
            }
        }
        item(key = "home_chips", contentType = "home_chips") {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { label ->
                    GlassCategoryChip(label,selected=if(label=="All") mood.isBlank() else label==mood) {model.homeMood=if(label=="All") "" else label}

                }
            }
        }
        if(mood.isNotBlank() && currentPhoto!=null) item {Text(string(R.string.photo_credits),color=Muted,fontSize=10.sp,modifier=Modifier.padding(horizontal=20.dp).clickable {photoCredits=true})}
        // Placeholder shelves sized like the real ones (W3); Home still waits for the fresh feed (rc17).
        if (loading && shelves.isEmpty()) item(key = "skeleton", contentType = "skeleton") { HomeFeedSkeleton(Modifier.padding(top = 8.dp)) }
        error?.let { message -> item(key = "error", contentType = "state") {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message, color = Muted)
                Text(string(R.string.retry), color = Pink, modifier = Modifier.clickable { uiHaptic();  refresh++ }.padding(8.dp))
                // With no connection at all, the songs that play anyway are one tap away (owner, 13 Nov).
                if (offlineDownloadsShortcut(error, phoneHasInternet(photoContext))) Text(string(R.string.go_to_downloads), color = Pink,
                    modifier = Modifier.testTag("home_go_downloads").clickable { uiHaptic(); model.push(Route.Downloads) }.padding(RiffSpace.item))
            }
        } }
        if (speed.isNotEmpty()) item(key = "speed_dial", contentType = "speed_dial") {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(if (!provider.signedIn) string(R.string.discover_your_music) else
                    profile?.name?.takeIf(String::isNotBlank)?.let { string(R.string.hello_x, it) } ?: string(R.string.welcome_back),
                    color = Muted, fontSize = 12.sp)
                HomeHeading(string(R.string.speed_dial))
            }
            Spacer(Modifier.height(16.dp))
            HomeSpeedDial(speed, pinnedKeys, ::open)
        }
        // The year's story, for as long as it is new (0.46.0); it draws nothing the rest of the year.
        if (mood.isBlank() && toyboxSeason(java.time.LocalDate.now()) != null) item(key = "toybox") {
            ToyboxCard(provider, Modifier.padding(horizontal = RiffSpace.screenEdge), canPutAway = true)
        }
        // Feature 13 (Riff+): mixes from Encore, below speed dial on All; Riff draws nothing.
        if (Edition.plus && mood.isBlank() && (feedReady || error != null)) item(key = "encore_mixes") { Edition.HomeMixes(provider, playback) }
        // Feature 12.6: on Sundays, the week in Encore; the row stays away until the week has some listening.
        if (mood.isBlank() && encoreRecapToday(java.time.LocalDate.now())) item(key = "encore_week") {
            Box(Modifier.padding(horizontal = RiffSpace.screenEdge)) { EncoreLibraryCard(model, provider, sunday = true) }
        }
        if (recent.isNotEmpty() && musicShelves.none {it.title.contains("listen again",true)}) item(key = "recent", contentType = "row_shelf") { HomeRowShelf(string(R.string.recently_played), recent, ::open) }
        orderedShelves.forEachIndexed {index,shelf->
            val rowShelf=shelf.title.contains("quick picks",true)
            if(shelf.cards.isNotEmpty()) item(key=shelfKeys[index],contentType=if(rowShelf) "row_shelf" else "card_shelf") {
                if(rowShelf) HomeRowShelf(shelf.title,shelf.cards,::open)
                else HomeCardShelf(shelf.title,shelf.cards,150.dp,onOpen=::open)
            } else if(shelf.title.contains("forgotten fav",true)) item(key=shelfKeys[index],contentType="state") {
                Column(Modifier.padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    HomeHeading(string(R.string.forgotten_favourites))
                    Text(if(provider.signedIn) string(R.string.youtube_music_hasn_t_offered_this_shelf) else string(R.string.sign_in_to_find_your_forgotten_favourites),color=Muted,fontSize=13.sp)
                }
            }
        }
        if (!loading && error == null && speed.isEmpty() && orderedShelves.none { it.cards.isNotEmpty() }) item(key = "empty", contentType = "state") {
            Text(string(R.string.no_recommendations_available_search_for_musi), color = Muted,
                modifier = Modifier.padding(horizontal = 20.dp))
        }
    }
    }
    }
}

@Composable
private fun HomeHeading(title: String, action: (() -> Unit)? = null,
    actionLabel: String = string(R.string.play_all)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = White, style = RiffText.sectionHeading,
            maxLines = 2, modifier = Modifier.weight(1f))
        if (action != null) Text(actionLabel, color = White, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(20.dp))
                .background(White.copy(alpha = .10f)).clickable(onClick = hapticClick(action))
                .padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

/** 5.6.3: two columns on a narrow window or at large text, so a label has room; three otherwise. */
internal fun speedDialColumns(widthDp: Float, fontScale: Float): Int = if (widthDp < 340f || fontScale > 1.3f) 2 else 3

@Composable
internal fun HomeSpeedDial(cards: List<ProviderHomeCard>, pinned: Set<String>, onOpen: (ProviderHomeCard) -> Unit) {
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    val columns = speedDialColumns(window / density.density, density.fontScale)
    val perPage = columns * 3
    val pages = ((cards.size + perPage - 1) / perPage).coerceAtLeast(1)
    val pager = rememberPagerState(pageCount = { pages })
    val pagerDragged by pager.interactionSource.collectIsDraggedAsState()
    var manualPage by remember {mutableStateOf(false)}
    LaunchedEffect(pagerDragged) {if(pagerDragged) manualPage=true}
    LaunchedEffect(pager.settledPage,pager.isScrollInProgress) {
        if(manualPage && !pager.isScrollInProgress) {uiHaptic(HapticCue.Selection);manualPage=false}
    }
    Column {
        HorizontalPager(state = pager,modifier=Modifier) { page ->
            Column(Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(columns) { column ->
                            val card = cards.getOrNull(page * perPage + row * columns + column)
                            Box(Modifier.weight(1f).aspectRatio(1f)
                                .then(if (card != null) Modifier.cardPeek(card, 13.dp) { onOpen(card) }
                                    else Modifier).clip(RoundedCornerShape(13.dp))
                                .background(White.copy(alpha = .08f))) {
                                if (card != null) {
                                    HomeArtwork(card.artworkUrl,card.key(), Modifier.fillMaxSize())
                                    Box(Modifier.fillMaxWidth().height(SPEED_DIAL_SCRIM_DP.dp)
                                        .background(speedDialScrimBrush)
                                        .align(Alignment.BottomCenter))
                                    if (card.key() in pinned) Icon(Icons.Rounded.PushPin, string(R.string.pinned), tint = White,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(RiffSpace.tight).size(RiffSpace.icon).clip(CircleShape)
                                            .background(Color.Black.copy(alpha = .55f)).padding(RiffSpace.tight))
                                    Text(card.title, color = White, fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.BottomStart)
                                            .padding(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.Center) {
            repeat(pages) { index ->
                Box(Modifier.padding(horizontal = 3.dp).size(7.dp).clip(CircleShape)
                    .background(if (pager.currentPage == index) White else White.copy(alpha = .3f)))
            }
        }
    }
}

@Composable
private fun HomeArtwork(url:String?,key:String,modifier:Modifier=Modifier) {
    CatalogArtwork(url,key,modifier)
}

private val speedDialScrimBrush = Brush.verticalGradient(*speedDialScrim)

@Composable
internal fun HomeRowShelf(title: String, cards: List<ProviderHomeCard>,
    onOpen: (ProviderHomeCard) -> Unit, emptyMessage: String = string(R.string.loading_from_youtube_music),
    action: (() -> Unit)? = null, actionLabel: String = string(R.string.play_all)) {
    val columns = remember(cards) { cards.chunked(4) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(horizontal = 20.dp)) {
            HomeHeading(title, action.takeIf { cards.isNotEmpty() }, actionLabel)
        }
        if (cards.isEmpty()) Text(emptyMessage, color = Muted, fontSize = 13.sp,
            modifier = Modifier.padding(end = 20.dp))
        else LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            itemsIndexed(columns, key = { index, group -> "${group.firstOrNull()?.key().orEmpty()}:$index" }, contentType = { _, _ -> "row_column" }) { _, group ->
                Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    group.forEach { card ->
                        Row(Modifier.fillMaxWidth().cardPeek(card, 12.dp) { onOpen(card) },
                            verticalAlignment = Alignment.CenterVertically) {
                            HomeArtwork(card.artworkUrl,card.key(), Modifier.size(58.dp)
                                .clip(RoundedCornerShape(9.dp)))
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(card.title, color = White, fontSize = 13.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text(card.subtitle, color = Muted, fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeCardShelf(title: String, cards: List<ProviderHomeCard>, width: Dp, maxCards:Int=12,
    /** Feature 8: set when YouTube sent a "See all" for this shelf. */
    onMore: (() -> Unit)? = null,
    onOpen: (ProviderHomeCard) -> Unit) {
    // 5.3.2: cards keyed by their own id, not their position, so a reordered shelf keeps each card's state.
    val shown = remember(cards, maxCards) { cards.take(maxCards) }
    val keys = remember(shown) { occurrenceKeys(shown) { it.key() } }
    Column(Modifier.fillMaxWidth().fullBleed(LocalShelfInset.current), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.padding(horizontal=20.dp)) {HomeHeading(title, onMore.takeIf { cards.isNotEmpty() }, string(R.string.see_all))}
        if (cards.isEmpty()) CardShelfSkeleton(width)
        else LazyRow(Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(shown,key={index,_->keys[index]},contentType={_,_->"card"}) {_,card->
                Column(Modifier.width(width).cardPeek(card, 15.dp) { onOpen(card) }) {
                    HomeArtwork(card.artworkUrl,card.key(), Modifier.fillMaxWidth()
                        .aspectRatio(if (width > 200.dp && title.contains("videos", true)) 1.7f
                            else 1f).clip(RoundedCornerShape(15.dp)))
                    Spacer(Modifier.height(7.dp))
                    Text(card.title, color = White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(card.subtitle, color = Muted, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
