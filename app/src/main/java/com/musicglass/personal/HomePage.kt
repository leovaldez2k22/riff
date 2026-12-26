package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** "Good evening, Leo": the part of the day, and the first word of the account's name. */
internal fun homeGreeting(hour: Int, name: String?): String {
    val first = name?.trim()?.substringBefore(' ')?.takeIf(String::isNotBlank)
    val (plain, named) = when (hour) { in 5..11 -> R.string.good_morning to R.string.good_morning_x; in 12..16 -> R.string.good_afternoon to R.string.good_afternoon_x; else -> R.string.good_evening to R.string.good_evening_x }
    return if (first == null) string(plain) else string(named, first)
}

/** Whether Home tints its background: only while a mood is active; default Home uses the app's dark glow. */
internal fun homeUsesMoodTint(mood: String): Boolean = mood.isNotBlank()

/**
 * Home: the title, greeting, speed dial, and shelves in large covers. Uses the app's default dark glow (or chosen
 * background setting); a mood tints the page and puts its own shelves in place of everything.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun HomeFeedScreen(model: ShellModel, bottom: Dp, playback: PlaybackGateway, collections: LocalCollections, provider: YouTubeMusicProvider, onNotice: (String) -> Unit) {
    val scope = rememberCoroutineScope(); val context = LocalContext.current
    val mood = model.homeMood; val all = mood.isBlank()
    val epoch by provider.feedCache.revision.collectAsStateWithLifecycle()
    val moodCovers = remember(context) { MoodCovers.get(context) }
    var shelves by remember(mood, provider.authRevision, epoch) { mutableStateOf(provider.cachedFeed("home:$mood").orEmpty()) }
    val profile = provider.accountProfile
    var feedReady by remember(mood, provider.authRevision, epoch) { mutableStateOf(provider.cachedFeed("home:$mood") != null) }
    var loading by remember(mood, provider.authRevision, epoch) { mutableStateOf(!feedReady) }
    var loadingMore by remember(mood, provider.authRevision, epoch) { mutableStateOf(false) }
    var hasMore by remember(mood, provider.authRevision, epoch) { mutableStateOf(provider.homeHasMore(mood)) }
    var loadMoreFailed by remember(mood, provider.authRevision, epoch) { mutableStateOf(false) }
    var loadMoreRetry by remember(mood, provider.authRevision, epoch) { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    // Pulled down at the top (owner, 13 Nov): the shelves on screen stay while the fresh feed loads.
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(provider.authRevision, mood, epoch, refresh) {
        error = null; loadMoreFailed = false; loading = provider.cachedFeed("home:$mood") == null && shelves.isEmpty()
        provider.homeSections(mood).fold(onSuccess = { shelves = it; feedReady = true; hasMore = provider.homeHasMore(mood); if (mood.isNotBlank()) moodCovers.remember(mood, it) },
            onFailure = { error = it.message ?: string(R.string.youtube_music_is_unavailable) })
        loading = false; refreshing = false
        // Forgotten favourites may come pages later; Home does not wait for it.
        if (mood.isBlank() && error == null) provider.homeWithForgotten().onSuccess { shelves = it; hasMore = provider.homeHasMore(mood) }
    }
    LaunchedEffect(provider.authRevision, epoch, refresh) { if (provider.signedIn) provider.profile() }
    // Q14: the start is complete when Home shows its shelves, or says why it cannot.
    androidx.activity.compose.ReportDrawnWhen { feedReady || error != null }
    fun open(card: ProviderHomeCard) { openCatalogCard(model, card) { track -> scope.launch { playRealTrack(provider, playback, track, onNotice) } } }

    val hidden = remember(context) { NotInterestedStore.get(context) }; val pins = remember(context) { SpeedDialPins.get(context) }
    val hiddenKeys = hidden.keys
    val recent = remember(feedReady, mood, collections.onlineHistory) { if (feedReady && all) collections.onlineHistory.map(ProviderTrack::homeCard) else emptyList() }
    val musicShelves = remember(shelves, hiddenKeys) { shelves.filterNot(::podcastShelf).withoutNotInterestedCards(hidden) }
    // Pins are stored on the phone, so they show with the feed or, when the feed cannot load, on their own (All only).
    val pinned = remember(mood, feedReady, error, pins.cards, hiddenKeys) { if (all && (feedReady || error != null)) pins.cards.withoutNotInterested(hidden) else emptyList() }
    val pinnedKeys = remember(pinned) { pinned.mapTo(HashSet()) { it.key() } }
    val speed = remember(pinned, feedReady, recent, musicShelves, hiddenKeys, mood) {
        if (all) withSpeedDialPins(pinned, if (feedReady) homeSpeedDialCandidates(recent, musicShelves).withoutNotInterested(hidden) else emptyList()) else emptyList() }
    // 5.3.2: the shelves and their keys are worked out when the feed changes, not on every recomposition. A shelf is keyed by its
    // title, so one inserted above leaves the others' state alone.
    val recentTitle = string(R.string.recently_played)
    // A new place with each fresh feed, kept steady as more shelves append on scroll.
    val livePlace = remember(mood, provider.authRevision, epoch, refresh) { LIVE_SHELF_PLACES.random() }
    val ordered = remember(musicShelves, mood, recent, recentTitle, livePlace) {
        val sent = homeDiscoveryShelves(musicShelves).filter { it.cards.isNotEmpty() }
        if (!all) sent else {
            val own = orderedHomeShelves(sent); val named = own.indexOfLast { HomeShelfNames.kindOf(it.title) != null } + 1
            // Heard lately, where YouTube sent no Listen again.
            val withRecent = if (recent.isEmpty() || musicShelves.any(::listenAgainShelf)) own else own.take(named) + ProviderHomeSection(recentTitle, recent.take(RECENT_SONGS)) + own.drop(named)
            withLiveShelfAt(withRecent, livePlace)
        }
    }
    val shelfKeys = remember(ordered) { occurrenceKeys(ordered) { "shelf:" + it.title } }
    val firstOwn = remember(ordered, mood) { if (all) ordered.indexOfFirst { HomeShelfNames.kindOf(it.title) == null && homeShelfKind(it) == HomeShelfKind.Covers } else 0 }

    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val list = key(mood) { rememberLazyListState() }
    val nearBottom by remember(list, ordered.size) {
        derivedStateOf {
            if (ordered.isEmpty()) false
            else {
                val lastVisible = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                val total = list.layoutInfo.totalItemsCount
                total > 0 && lastVisible >= total - 3
            }
        }
    }
    LaunchedEffect(nearBottom, hasMore, loading, loadMoreFailed, loadMoreRetry, ordered.size, mood, provider.authRevision, epoch) {
        if (!nearBottom || !hasMore || loading || loadMoreFailed) return@LaunchedEffect
        loadingMore = true
        try {
            provider.loadMoreHomeSections(mood).fold(
                onSuccess = { merged -> shelves = merged; hasMore = provider.homeHasMore(mood); loadMoreFailed = false },
                onFailure = { loadMoreFailed = true },
            )
        } finally {
            loadingMore = false
        }
    }
    val tinted = homeUsesMoodTint(mood)
    // Only tinted while a mood is active; default Home shows the shell's dark glow (review 2.1, owner 5 Dec).
    val fronts = remember(mood) { mutableStateMapOf<Any, String?>() }
    val lookedAt by remember(list, fronts, tinted) { derivedStateOf { if (!tinted) null else { val line = list.layoutInfo.viewportEndOffset * LOOK; list.layoutInfo.visibleItemsInfo.lastOrNull { it.offset < line && fronts[it.key] != null }?.key } } }
    LaunchedEffect(speed) { fronts["speed_dial"] = speed.firstOrNull()?.artworkUrl; if (all && feedReady) SpeedDialWidgets.shown(context, speed, pinnedKeys) }
    val cover = if (tinted) lookedAt?.let { fronts[it] } ?: fronts["speed_dial"] else null
    val tone = if (tinted) rememberPageGround(cover) else null
    val moodFallback = remember(mood) { if (tinted) moodColour(mood) else Color.Transparent }
    val playingId by remember(playback) { derivedStateOf { playback.state.mediaId.removePrefix("yt:") } }
    val playing by remember(playback) { derivedStateOf { playback.state.playing } }
    var choosing by remember { mutableStateOf(false) }
    if (choosing) MoodSheet(provider, moodCovers, mood, { choosing = false }) { choosing = false; model.homeMood = it }

    val pull = rememberPullToRefreshState()
    PullToRefreshBox(isRefreshing = refreshing, state = pull,
        onRefresh = { uiHaptic(); refreshing = true; provider.invalidateHome(mood); refresh++ },
        modifier = Modifier.fillMaxSize().then(if (tinted && !BlackPages.on) Modifier.drawBehind {
            drawRect(if (cover == null) moodFallback else tone!!.value)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .3f))))
        } else Modifier).testTag("home_pull_refresh"),
        indicator = { PullToRefreshDefaults.Indicator(state = pull, isRefreshing = refreshing, color = Pink, modifier = Modifier.align(Alignment.TopCenter).padding(top = status)) }) {
        LazyColumn(Modifier.fillMaxSize().testTag("home_list"), state = list, contentPadding = PaddingValues(top = status + RiffSpace.tight, bottom = bottom + RiffSpace.block)) {
            item(key = "home_heading", contentType = "home_heading") { HomeTop(mood, provider.homeMoods.isNotEmpty(), { uiHaptic(); if (all) choosing = true else model.homeMood = "" }, profile, { uiHaptic(); model.push(Route.Settings()) }) }
            // Placeholder shelves sized like the real ones (W3); Home still waits for the fresh feed (rc17).
            if (loading && shelves.isEmpty()) item(key = "skeleton", contentType = "skeleton") { Lively { HomeFeedSkeleton(dial = all) } }
            error?.let { message -> item(key = "error", contentType = "state") {
                Column(Modifier.padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item).then(lively())) {
                    ContentProblem(message, onRetry = { refresh++ }, onSignIn = { model.push(Route.Account) })
                    // With no connection at all, the songs that play anyway are one tap away (owner, 13 Nov).
                    if (offlineDownloadsShortcut(error, phoneHasInternet(context))) Text(string(R.string.go_to_downloads), color = Pink, style = RiffArtist.title,
                        modifier = Modifier.heightIn(min = RiffSpace.touch).wrapContentHeight().testTag("home_go_downloads").clickable(role = Role.Button) { uiHaptic(); model.push(Route.Downloads) }.padding(horizontal = RiffSpace.rowGap))
                }
            } }
            if (speed.isNotEmpty()) item(key = "speed_dial", contentType = "speed_dial") { Lively { HomeSpeedDial(speed, pinnedKeys, ::open) } }
            // The year's story, for as long as it is new (0.46.0); it draws nothing the rest of the year.
            if (all && toyboxSeason(LocalDate.now()) != null) item(key = "toybox") { ToyboxCard(provider, Modifier.padding(horizontal = RiffArtist.edge).padding(top = RiffSpace.screenEdge), canPutAway = true) }
            // Feature 12.6: on Sundays, the week in Encore; the row stays away until the week has some listening.
            if (all && encoreRecapToday(LocalDate.now())) item(key = "encore_week") { Box(Modifier.padding(horizontal = RiffArtist.edge)) { EncoreLibraryCard(model, provider, sunday = true) } }
            // Feature 13 (Riff+): mixes from Encore; Riff draws nothing here.
            if (Edition.plus && all && (feedReady || error != null)) item(key = "encore_mixes") { Edition.HomeMixes(provider, playback) { fronts["encore_mixes"] = it } }
            ordered.forEachIndexed { index, shelf -> val key = shelfKeys[index]
                item(key = key, contentType = homeShelfKind(shelf)) { Lively {
                    HomeShelf(shelf, index == firstOwn, playingId, playing, reached = { list.layoutInfo.let { seen -> seen.visibleItemsInfo.any { it.key == key && it.offset < seen.viewportEndOffset * LOOK } } },
                        onCover = { fronts[key] = it }, onPlayAll = { from -> from.cards.mapNotNull { it.track() }.takeIf { it.isNotEmpty() }?.let { playback.playCollection(it, 0, from.title) } }, onOpen = ::open)
                } }
            }
            if (loadingMore) item(key = "home_loading_more", contentType = "state") {
                // The shelf that is coming, where it will stand.
                Box(lively().testTag("home_loading_more")) { HomeShelfSkeleton() }
            } else if (loadMoreFailed && hasMore) item(key = "home_load_more_retry", contentType = "state") {
                Box(Modifier.fillMaxWidth().padding(vertical = RiffSpace.block), contentAlignment = Alignment.Center) {
                    Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape)
                        .clickable(role = Role.Button) { uiHaptic(); loadMoreFailed = false; loadMoreRetry++ }
                        .padding(horizontal = RiffSpace.screenEdge).testTag("home_load_more_retry"),
                        contentAlignment = Alignment.Center) {
                        Text(string(R.string.retry), color = Pink, style = RiffArtist.title)
                    }
                }
            }
            if (!loading && error == null && speed.isEmpty() && ordered.isEmpty()) item(key = "empty", contentType = "state") { ContentEmpty(string(R.string.no_recommendations_available_search_for_musi), Modifier.padding(horizontal = RiffArtist.edge)) }
        }
    }
}
/** How far down the window a part of the page counts as looked at. */
private const val LOOK = .49f
private const val RECENT_SONGS = 24

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun HomeTop(mood: String, moods: Boolean, onMood: () -> Unit, profile: ProviderProfile?, onSettings: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffSpace.rowPad), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
            Text(string(R.string.home), color = White, style = RiffSearch.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() }.testTag("home_title"))
            LocalOtherSide.current?.let { cross -> RoundAction(Icons.Rounded.SwapHoriz, string(R.string.go_to_watch), "home_watch", size = RiffSpace.touch, onHold = { uiHaptic(); cross.hold() }, holdWords = cross.holdWords(), onClick = hapticClick { cross.tap() }) }
            Box(Modifier.size(RiffSpace.touch).clip(CircleShape).background(PageColour.button).clickable(role = Role.Button, onClick = onSettings).testTag("home_settings"), contentAlignment = Alignment.Center) {
                if (profile?.artworkUrl != null) AsyncImage(profile.artworkUrl, string(R.string.settings), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                else Icon(Icons.Rounded.AccountCircle, string(R.string.settings), tint = White)
            }
        }
        val greeting = if (mood.isBlank()) remember(profile?.name) { homeGreeting(LocalTime.now().hour, profile?.name) } else mood
        FlowRow(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffArtist.edge, top = RiffSpace.tight, bottom = RiffSpace.rowPad),
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap), verticalArrangement = Arrangement.spacedBy(RiffSpace.item),
            itemVerticalAlignment = Alignment.CenterVertically) {
            // Nothing to choose from (offline, or the feed has not come yet): no button, but its room, so that what is below stays where it is when it comes.
            val chooses = moods || mood.isNotBlank()
            Text(greeting, color = White, style = RiffHome.moodTitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_greeting").then(if (chooses) Modifier else Modifier.heightIn(min = RiffSpace.touch).wrapContentHeight()))
            if (chooses) MoodButton(mood, onMood)
        }
    }
}
