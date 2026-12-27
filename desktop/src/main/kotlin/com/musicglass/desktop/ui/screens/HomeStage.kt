@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.data.PageState
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal data class HomeScreenState(
    val feed: PageState<ProviderHomeSection>,
    val moods: List<HomeMood>,
    val mood: HomeMood?,
    val pins: List<ProviderHomeCard>,
    val filters: Boolean,
    val localTracks: List<SongItem>,
    val owner: String = "guest",
    val mixes: List<EncoreMix> = emptyList(),
    val mixOwner: String = owner,
    val initialized: Boolean = true,
    val offline: Boolean = false,
    val accountName: String? = null,
    val account: AccountState = AccountState.SignedOut,
    val avatarKey: String? = null,
    val picksRefill: HomePicksRefill = HomePicksRefill(),
    val mixesRefill: HomePicksRefill = HomePicksRefill(),
    val playingTrackId: String = "",
    /** What stands beside Speed dial until there are mixes; null shows nothing there. */
    val starters: HomeStarters? = null,
    /** The songs behind music videos, by the video's id. */
    val songs: Map<String, ProviderHomeCard> = emptyMap(),
    /** The played ids that YouTube calls songs; null where it is not asked (SongVersions.kt). */
    val knownSongs: Set<String>? = null,
)

/** Kept for compatibility with legacy gallery/audit callers. */
internal data class HomeDensity(
    val tile: Dp = RiffHome.tile,
    val speedTile: Dp = RiffHome.speedTile,
    val speedRows: Int = 1,
    val shelfGap: Dp = RiffRedesignHome.shelfGap,
    val localColumns: Int = RiffHome.LOCAL_COLUMNS,
)
internal val LocalHomeDensity = staticCompositionLocalOf { HomeDensity() }

/**
 * Redesign v2 Home (`LOCKED.md` "Home", `01-home.html`):
 * - `PageTitleRow` ("Home" + 48 dp account picture opening Settings)
 * - Greeting + Moods pill (active mood replaces greeting with mood title, turns pill white "Moods ×", and tints page ground)
 * - Top band (when unfiltered): Speed dial (3×3 128 dp tiles with vertical page dots) beside Mixed for you (3 fan cards)
 * - Quick picks (4 columns × 4 song rows, Play all, playing song pink with bars)
 * - YouTube Music shelves in Android's order: Listen again (203), Forgotten favourites (260, Play all, grey until reached),
 *   Albums for you (232), Music videos for you (400×225), and remaining provider shelves.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun HomeStage(
    state: HomeScreenState,
    dispatch: HostCommandSink,
    photos: DailyMoodPhotos?,
    modifier: Modifier = Modifier,
) {
    recompositionProbe("stage")
    LaunchedEffect(state.mixOwner, state.initialized) { if (state.initialized) dispatch(DesktopCommand.LoadEncoreMixes) }
    LaunchedEffect(Unit) { if (state.feed == PageState.Empty) dispatch(DesktopCommand.LoadHome()) }

    val motion = LocalMotionPolicy.current
    val shelves = (state.feed as? PageState.Ready)?.items.orEmpty()
    val feedKey = state.mood?.title.orEmpty()
    val activeMood = state.mood
    // Owner (#12): lock the display order and Speed Dial base once the initial Home page loads so scrolling down
    // strictly appends continuation shelves below without rearranging categories already on screen.
    val seenShelfOrder = remember(state.owner, feedKey) { mutableListOf<String>() }
    val lockedSpeedBase = remember(state.owner, feedKey) { mutableStateOf<List<ProviderHomeCard>?>(null) }
    val lockedTopMixTitle = remember(state.owner, feedKey) { mutableStateOf<String?>(null) }
    val initialTopResolved = remember(state.owner, feedKey) { mutableStateOf(false) }

    val speedBase = remember(shelves, state.owner, feedKey) {
        if (shelves.isEmpty()) {
            lockedSpeedBase.value = null
            emptyList()
        } else {
            // An empty one is not held: the songs may come with a later part of the page.
            lockedSpeedBase.value ?: homeSpeedDialCandidates(emptyList(), shelves).also { found -> if (found.isNotEmpty()) lockedSpeedBase.value = found }
        }
    }
    val ownSpeed = remember(state.pins, speedBase, state.songs, state.knownSongs) { withSpeedDialPins(state.pins.map { it.asSong(state.songs) }, speedBase.map { it.asSong(state.songs) }.songsOnly(state.knownSongs, asked = false)) }
    val heldRecents = remember(state.owner) { mutableListOf<ProviderHomeCard>() }
    val dial = remember(ownSpeed, state.starters, state.knownSongs, shelves.isEmpty(), activeMood == null, state.owner) {
        val from = state.starters
        if (from == null || shelves.isEmpty() || activeMood != null) HomeDial(ownSpeed, false) else {
            val recent = heldRecent(heldRecents, from.recentCards.songsOnly(state.knownSongs, asked = true))
            heldRecents.clear(); heldRecents.addAll(recent)
            homeDial(ownSpeed, recent, from.charts)
        }
    }
    // Pins and played songs do not say whether they are music videos; YouTube's own cards do.
    val unsure = remember(state.pins, speedBase, state.starters?.recentCards) {
        (state.pins + state.starters?.recentCards.orEmpty() + speedBase.filter { it.musicVideo }).filter { it.kind == CatalogKind.Song && it.songId == null && it.videoId != null }
    }
    if (activeMood == null && !state.offline && unsure.isNotEmpty()) LaunchedEffect(unsure) { dispatch(DesktopCommand.FindSongs(unsure)) }
    val speed = dial.cards
    val pinnedKeys = remember(state.pins) { state.pins.mapTo(HashSet()) { it.key() } }
    var moodsOpen by remember(state.owner) { mutableStateOf(false) }
    val categories = remember(state.moods) { state.moods.filterNot { it.title == "All" || it.title == "Speed dial" } }

    val feedAlpha = remember { Animatable(RiffOpacity.opaque) }
    var lastFeedKey by remember { mutableStateOf(feedKey) }
    LaunchedEffect(feedKey) {
        if (feedKey != lastFeedKey) {
            lastFeedKey = feedKey
            if (!motion.reduced) {
                feedAlpha.snapTo(RiffOpacity.transparent)
                feedAlpha.animateTo(RiffOpacity.opaque, GlassMotion.timed(GlassMotion.selectionMs, motion))
            } else {
                feedAlpha.snapTo(RiffOpacity.opaque)
            }
        }
    }

    val discoveryShelves = remember(shelves, speed, activeMood, state.owner, feedKey) {
        val raw = shelves.filterNot(::podcastShelf)
        if (raw.isEmpty()) {
            seenShelfOrder.clear()
            lockedTopMixTitle.value = null
            initialTopResolved.value = false
            return@remember emptyList()
        }
        val ordered = if (seenShelfOrder.isEmpty()) {
            val initial = if (activeMood != null) raw else homeOrderedShelves(raw)
            initial.forEach { seenShelfOrder.add(it.title) }
            if (!initialTopResolved.value) {
                lockedTopMixTitle.value = if (activeMood == null) initial.firstOrNull(::isMixesShelf)?.title else null
                initialTopResolved.value = true
            }
            initial
        } else {
            stableAppendHomeShelves(raw, seenShelfOrder)
        }
        ordered.mapNotNull { shelf ->
            when {
                activeMood != null -> shelf
                isPicksShelf(shelf) || isSongMixesShelf(shelf) || isMixesShelf(shelf) || listenAgainShelf(shelf) -> shelf
                else -> withoutSpeedDialRepeats(shelf, speed)
            }
        }
    }

    // Extract "Mixed for you" shelf for the top band beside Speed dial (from initial page only; never hijack late pages).
    val providerMixShelf = remember(discoveryShelves, activeMood, lockedTopMixTitle.value) {
        val pinnedTitle = lockedTopMixTitle.value
        if (activeMood == null && pinnedTitle != null) discoveryShelves.firstOrNull { it.title == pinnedTitle } else null
    }
    val topBandMixes = remember(providerMixShelf, state.mixes, state.owner, activeMood) {
        if (activeMood != null) {
            emptyList()
        } else if (providerMixShelf != null && providerMixShelf.cards.isNotEmpty()) {
            val pool = providerMixShelf.cards.map { it.song(state.owner) }
            providerMixShelf.cards.take(RiffRedesignHome.mixMaxCards).mapIndexed { index, card ->
                val front = card.song(state.owner)
                val left = pool.getOrNull((index + 1) % pool.size)
                val right = pool.getOrNull((index + 2) % pool.size)
                HomeFanMixModel(
                    id = card.key(),
                    title = card.title,
                    subtitle = inRiffDots(card.subtitle),
                    covers = listOfNotNull(front, left, right),
                    fallbackColor = RiffRedesignHome.mixFallbackColours[index % RiffRedesignHome.mixFallbackColours.size],
                    onOpen = { openHomeCard(card, state.owner, dispatch) },
                )
            }
        } else {
            state.mixes.take(RiffRedesignHome.mixMaxCards).mapIndexed { index, mix ->
                HomeFanMixModel(
                    id = mix.id,
                    title = mix.title,
                    subtitle = mix.detail,
                    covers = mix.tracks.take(RiffRedesignHome.mixMaxCards),
                    fallbackColor = RiffRedesignHome.mixFallbackColours[index % RiffRedesignHome.mixFallbackColours.size],
                    onOpen = { dispatch(DesktopCommand.PlayCollection(mix.tracks)) },
                )
            }
        }
    }

    // Until there are three mixes, starter cards hold the places left over. They wait for the page itself, so nothing jumps.
    val bandCanFill = activeMood == null && state.starters != null && (speed.isNotEmpty() || state.feed != PageState.Loading && state.feed != PageState.Empty)
    val startersWanted = bandCanFill && topBandMixes.size < RiffRedesignHome.mixMaxCards
    var starterWaitOver by remember(state.owner) { mutableStateOf(false) }
    LaunchedEffect(state.owner, bandCanFill) { if (bandCanFill) { delay(HOME_STARTER_WAIT_MS); starterWaitOver = true } }
    val dialWaiting = bandCanFill && speed.isEmpty() && shelves.isNotEmpty() && !state.offline && !starterWaitOver
    val topBandSlots = remember(topBandMixes, state.starters, state.offline, state.owner, startersWanted, starterWaitOver, dial, dialWaiting) {
        if (!startersWanted) return@remember topBandMixes
        val left = homeStarterSlots(checkNotNull(state.starters), state.offline,
            if (dial.charts) speed.dialKeys() else emptySet(), !starterWaitOver).drop(topBandMixes.size)
            .mapIndexed { index, starter -> starter?.let { starterCard(it, topBandMixes.size + index, state.owner, dispatch) } }
        val shown = if (starterWaitOver || state.offline) left.filterNotNull() else left
        if (topBandMixes.isEmpty() && shown.isEmpty()) emptyList() else topBandMixes + shown
    }

    // Refill Quick picks / Song mixes if Speed dial took cards from them.
    val picksShelf = remember(discoveryShelves) { discoveryShelves.firstOrNull(::isPicksShelf) }
    val picksSeed = remember(picksShelf) { picksShelf?.let(::quickPicksSeed) }
    val picksTaken = remember(picksShelf, speed) {
        picksShelf != null && speed.isNotEmpty() && picksShelf.cards.any { card -> speed.any { it.key() == card.key() } }
    }
    if (activeMood == null && picksTaken && picksSeed != null) {
        LaunchedEffect(picksSeed) { dispatch(DesktopCommand.RefillHomePicks(picksSeed)) }
    }
    val mixesShelf = remember(discoveryShelves) { discoveryShelves.firstOrNull(::isSongMixesShelf) }
    val mixesSeed = remember(mixesShelf) { mixesShelf?.let(::quickPicksSeed) }
    val mixesTaken = remember(mixesShelf, speed) {
        if (mixesShelf == null || speed.isEmpty()) false else {
            val shown = speed.mapNotNullTo(HashSet()) { it.seedSong() }
            mixesShelf.cards.any { card -> card.seedSong() in shown || speed.any { it.key() == card.key() } }
        }
    }
    if (activeMood == null && mixesTaken && mixesSeed != null) {
        LaunchedEffect(mixesSeed) { dispatch(DesktopCommand.RefillHomePicks(mixesSeed, mixes = true)) }
    }

    val visibleShelves = remember(discoveryShelves, speed, state.picksRefill, state.mixesRefill, activeMood, providerMixShelf) {
        discoveryShelves.mapIndexedNotNull { index, shelf ->
            if (activeMood == null && providerMixShelf != null && shelf === providerMixShelf) return@mapIndexedNotNull null
            when {
                isPicksShelf(shelf) -> {
                    val seed = quickPicksSeed(shelf)
                    val refill = state.picksRefill.takeIf { it.seed == seed }?.cards.orEmpty()
                    val filtered = if (activeMood != null) shelf else withoutSpeedDialSongs(shelf, speed, refill)
                    filtered?.let { ResolvedHomeShelf(index, it, picks = true) }
                }
                isSongMixesShelf(shelf) -> {
                    val seed = quickPicksSeed(shelf)
                    val refill = state.mixesRefill.takeIf { it.seed == seed }?.cards.orEmpty()
                    val filtered = if (activeMood != null) shelf else withoutSpeedDialSongs(shelf, speed, refill)
                    filtered?.let { ResolvedHomeShelf(index, it, picks = true) }
                }
                else -> ResolvedHomeShelf(index, shelf, picks = isHomeSongsShelf(shelf))
            }
        }
    }

    val feed = state.feed
    val showStatus = feed !is PageState.Ready || feed.cached
    val name = state.accountName?.trim()?.takeIf { it.isNotEmpty() }
    val feedFade = if (feedAlpha.value < RiffOpacity.opaque) Modifier.graphicsLayer { alpha = feedAlpha.value } else Modifier
    val listState = rememberRiffLazyListState()

    val scrollTarget = LocalRedesignScrollOffset.current
    LaunchedEffect(scrollTarget) {
        if (scrollTarget > 0) {
            listState.scrollBy(scrollTarget.toFloat())
        }
    }

    // Mood ground: cover-derived tone with 30% black bottom gradient eased over 500 ms.
    val moodCover = remember(activeMood, shelves) {
        activeMood?.let { shelves.asSequence().flatMap { it.cards }.firstOrNull { it.artworkUrl != null }?.song(state.owner) }
    }
    if (activeMood != null) {
        val tone: State<Color> = if (moodCover != null) {
            rememberArtworkColour(moodCover)
        } else {
            remember(activeMood.title) { mutableStateOf(homeMoodTone(activeMood.title)) }
        }
        ProvidePageGround(PageGroundSpec.MoodTint(tone.value))
        ShareToneWithShell(tone.value)
    }

    val moodCovers = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(activeMood, moodCover) {
        activeMood?.let { mood -> moodCover?.artworkUrl?.let { moodCovers[mood.title] = it } }
    }
    HomeMoodsSheet(
        moods = categories,
        mood = activeMood,
        covers = moodCovers,
        onPick = { picked ->
            moodsOpen = false
            if (picked != state.mood) dispatch(DesktopCommand.SelectHomeMood(picked))
        },
        onDismiss = { moodsOpen = false },
        expanded = moodsOpen,
    )

    val showTopBand = activeMood == null && (speed.isNotEmpty() || dialWaiting || topBandSlots.isNotEmpty())

    Box(modifier.fillMaxSize()) {
        // Lag audit (11 December 2026): the shelves are as wide as this list; it is measured once here instead of by a
        // subcomposition in every shelf.
        BoxWithConstraints(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalStageWidth provides maxWidth) {
        RiffLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current),
        ) {
            item(key = "home-header") {
                HomeHeader(
                    state = state,
                    name = name,
                    categories = categories,
                    onMood = {
                        if (state.mood == null) moodsOpen = true
                        else dispatch(DesktopCommand.SelectHomeMood(null))
                    },
                    onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                )
            }

            if (showStatus) {
                item(key = "home-status:$feedKey") {
                    Box(Modifier.fillMaxWidth().padding(top = RiffRedesignHome.shelfGap).then(feedFade)) {
                        when (feed) {
                            PageState.Loading -> HomeSkeleton()
                            is PageState.Ready -> RiffText("Showing cached Home", color = RiffColors.muted, tracked = false)
                            is PageState.Failed -> if (state.offline) {
                                RiffOfflineState({ dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads)) })
                            } else {
                                RiffFailedState(
                                    "Home",
                                    false,
                                    { dispatch(DesktopCommand.LoadHome()) },
                                    { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account)) },
                                )
                            }
                            is PageState.Unsupported -> RiffFailedState(
                                "Home",
                                false,
                                { dispatch(DesktopCommand.LoadHome()) },
                                { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account)) },
                            )
                            PageState.Empty, PageState.NotFound -> RiffEmptyState(
                                RiffIcons.Home,
                                "Nothing here yet",
                                "Import audio or search YouTube Music to fill Home.",
                                "Search",
                                { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search)) },
                            )
                        }
                    }
                }
            }

            if (showTopBand) {
                item(key = "home-top-band:$feedKey") {
                    Box(Modifier.fillMaxWidth().then(feedFade)) {
                        HomeTopBand(
                            speed = speed,
                            dialWaiting = dialWaiting,
                            pinnedKeys = pinnedKeys,
                            mixes = topBandSlots,
                            starting = topBandMixes.isEmpty(),
                            owner = state.owner,
                            dispatch = dispatch,
                        )
                    }
                }
            }

            itemsIndexed(
                visibleShelves,
                key = { _, entry -> "home-shelf:$feedKey:${entry.shelf.title}" },
            ) { listIdx, entry ->
                val shelf = entry.shelf
                val itemKey = "home-shelf:$feedKey:${shelf.title}"
                val topSpace = if (listIdx == 0 && activeMood != null) {
                    RiffRedesignHome.moodFirstShelfTop
                } else {
                    RiffRedesignHome.shelfGap
                }
                val reached by remember(listState, itemKey) {
                    derivedStateOf {
                        val info = listState.layoutInfo
                        info.visibleItemsInfo.firstOrNull { it.key == itemKey }
                            ?.let { visible -> shelfReachedAt(visible.offset, info.viewportEndOffset) } == true
                    }
                }
                Box(Modifier.fillMaxWidth().padding(top = topSpace).then(feedFade)) {
                    Column(Modifier.fillMaxWidth()) {
                        val showStrapline = shelf.strapline?.takeIf { line ->
                            !listenAgainShelf(shelf) &&
                                (state.accountName.isNullOrBlank() || !line.trim().equals(state.accountName.trim(), ignoreCase = true))
                        }
                        showStrapline?.let { line ->
                            RiffText(
                                text = homeShelfLine(line),
                                style = RiffRedesignShell.rowSubStyle,
                                color = RiffColors.muted,
                                tracked = false,
                                maxLines = 2,
                            )
                        }
                        when {
                            entry.picks -> HomePicksShelf(
                                shelf = shelf,
                                owner = state.owner,
                                playingTrackId = state.playingTrackId,
                                dispatch = dispatch,
                            )
                            isForgottenShelf(shelf) -> HomeForgottenShelf(
                                shelf = shelf,
                                owner = state.owner,
                                reached = reached,
                                dispatch = dispatch,
                            )
                            isVideoShelf(shelf) -> HomeVideoShelf(
                                shelf = shelf,
                                owner = state.owner,
                                dispatch = dispatch,
                            )
                            isAlbumCardsShelf(shelf) -> HomeCoversShelf(
                                shelf = shelf,
                                tileWidth = RiffRedesignHome.albumTile,
                                owner = state.owner,
                                dispatch = dispatch,
                            )
                            else -> HomeCoversShelf(
                                shelf = shelf,
                                tileWidth = RiffRedesignHome.listenAgainTile,
                                owner = state.owner,
                                dispatch = dispatch,
                            )
                        }
                    }
                }
            }

            // Owner, 9 December 2026: Home has no "On this device" shelf; local files live in Library and This PC.
            if (state.localTracks.isEmpty() && shelves.isEmpty() && speed.isEmpty()) {
                item(key = "home-local-hint:$feedKey") {
                    Box(Modifier.padding(top = RiffRedesignHome.shelfGap).then(feedFade)) {
                        RiffText("Use Ctrl+O to import audio, or Ctrl+F to search.", color = RiffColors.muted, tracked = false)
                    }
                }
            }

            // Beside Speed dial already, when YouTube sent no mixes of its own.
            if (activeMood == null && state.mixes.isNotEmpty() && !providerMixShelf?.cards.isNullOrEmpty()) {
                item(key = "home-mixes:$feedKey") {
                    Box(Modifier.fillMaxWidth().padding(top = RiffRedesignHome.shelfGap).then(feedFade)) {
                        EncoreMixShelf(state.mixes, dispatch)
                    }
                }
            }

            (state.feed as? PageState.Ready)?.cursor?.let { cursor ->
                item(key = "home-load-more:$feedKey:$cursor") {
                    Box(Modifier.padding(top = RiffRedesignHome.shelfGap).then(feedFade)) {
                        HomeLoadMore(cursor) { dispatch(DesktopCommand.LoadHome(cursor)) }
                    }
                }
            }
        }
        }
        }
    }
}

@Composable
private fun HomeHeader(
    state: HomeScreenState,
    name: String?,
    categories: List<HomeMood>,
    onMood: () -> Unit,
    onAccount: () -> Unit,
) {
    val fixedHour = LocalHomeGreetingHour.current
    val hour = fixedHour ?: remember { LocalTime.now().hour }
    val firstName = remember(name) { name?.trim()?.takeIf { it.isNotBlank() }?.substringBefore(' ') }
    val greeting = state.mood?.title ?: if (firstName != null && fixedHour == null) {
        "${homeGreetingPart(hour)}, $firstName"
    } else {
        homeGreetingPart(hour)
    }
    Column(Modifier.fillMaxWidth()) {
        PageTitleRow(
            title = "Home",
            account = state.account,
            accountName = name,
            avatarKey = state.avatarKey,
            onAccount = onAccount,
            modifier = Modifier.testTag("home_title"),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = RiffRedesignHome.greetTop, bottom = RiffRedesignHome.greetBottom),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.greetGap),
        ) {
            RiffText(
                text = greeting,
                style = RiffRedesignHome.greetStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_greeting"),
            )
            if (categories.isNotEmpty() || state.mood != null) {
                HomeMoodPill(mood = state.mood, onClick = onMood)
            }
        }
    }
}

@Composable
private fun HomeMoodPill(mood: HomeMood?, onClick: () -> Unit) {
    val active = mood != null
    val shape = RoundedCornerShape(RiffRedesignHome.moodsCorner)
    val spoken = mood?.let { "Leave ${it.title}" } ?: "Moods"
    val fill = if (active) RiffColors.white else RiffPageColour.button
    val fg = if (active) RiffColors.ink else RiffColors.white
    Row(
        Modifier
            .height(RiffRedesignHome.moodsHeight)
            .then(
                if (!active) {
                    Modifier
                        .riffGlass(RiffGlassRole.Pill, shape, tint = fill)
                        .border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignShell.pillRimAlpha),
                            shape,
                        )
                } else {
                    Modifier.clip(shape).background(fill)
                },
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = spoken, onClick = onClick)
            .semantics { contentDescription = spoken }
            .testTag("home_moods")
            .padding(start = RiffRedesignHome.moodsStartPad, end = RiffRedesignHome.moodsEndPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.moodsGap),
    ) {
        RiffText(
            text = "Moods",
            style = RiffRedesignShell.pillLabelStyle,
            color = fg,
            tracked = false,
        )
        RiffIcon(
            icon = if (active) RiffIcons.Close else RiffIcons.ChevronDown,
            tint = fg,
            modifier = Modifier.size(RiffRedesignHome.moodsIcon),
        )
    }
}

private data class HomeFanMixModel(
    val id: String,
    val title: String,
    val subtitle: String,
    val covers: List<SongItem>,
    val fallbackColor: Color,
    /** Stands in front when there is no cover to show. */
    val glyph: ImageVector? = null,
    val onOpen: () -> Unit,
)

/** The card a starter shows, looking like the mix that will take its place. */
private fun starterCard(starter: HomeStarter, place: Int, owner: String, dispatch: HostCommandSink): HomeFanMixModel {
    fun card(id: String, title: String, subtitle: String, covers: List<SongItem>, glyph: ImageVector? = null, onOpen: () -> Unit) =
        HomeFanMixModel("starter:$id", title, subtitle, covers, RiffRedesignHome.mixFallbackColours[place % RiffRedesignHome.mixFallbackColours.size], glyph, onOpen)
    fun songs(id: String, title: String, subtitle: String, cards: List<ProviderHomeCard>): HomeFanMixModel {
        val songs = cards.filter { !it.unavailable && it.videoId != null }.map { it.heard().song(owner) }
        return card(id, title, subtitle, songs.take(RiffRedesignHome.mixMaxCards)) { dispatch(DesktopCommand.PlayCollection(songs)) }
    }
    return when (starter) {
        is HomeStarter.Recent -> card("recent", "Recently played", counted(starter.songs.size, "song"), recentCovers(starter.songs)) {
            dispatch(DesktopCommand.PlayCollection(starter.songs))
        }
        is HomeStarter.MoreLike -> card("radio", "More like this", starter.song.title, listOf(starter.song)) {
            dispatch(DesktopCommand.PlayStation(starter.station, "${starter.song.title} radio", starter.song.scope))
        }
        is HomeStarter.Releases -> card("releases", "New releases", "Albums and singles just out",
            starter.cards.take(RiffRedesignHome.mixMaxCards).map { it.song(owner) }) { dispatch(NEW_MUSIC) }
        is HomeStarter.TopSongs -> songs("top", "Top songs", "What people play most", starter.cards)
        is HomeStarter.MoreCharts -> songs("charts", "More from the charts", "Popular right now", starter.cards)
        is HomeStarter.Mood -> card("mood:${starter.mood.title}", starter.mood.title, "Music for the mood", emptyList(), RiffIcons.MusicNote) {
            dispatch(DesktopCommand.SelectHomeMood(starter.mood))
        }
    }
}

@Composable
private fun HomeTopBand(
    speed: List<ProviderHomeCard>,
    dialWaiting: Boolean,
    pinnedKeys: Set<String>,
    mixes: List<HomeFanMixModel?>,
    starting: Boolean,
    owner: String,
    dispatch: HostCommandSink,
) {
    ShelfWidthBox(Modifier.fillMaxWidth()) { maxWidth ->
        val sideBySide = maxWidth >= RiffRedesignShell.homeBesideFrom && (speed.isNotEmpty() || dialWaiting) && mixes.isNotEmpty()
        if (sideBySide) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.bandGap),
                verticalAlignment = Alignment.Top,
            ) {
                if (dialWaiting) SpeedDialWaiting(Modifier.width(RiffRedesignHome.dialWidth))
                else SpeedDialBand(speed, pinnedKeys, owner, dispatch, Modifier.width(RiffRedesignHome.dialWidth))
                val room = maxWidth - RiffRedesignHome.dialWidth - RiffRedesignHome.bandGap
                val scrolls = (room - RiffRedesignHome.mixRowGap * (RiffRedesignHome.mixMaxCards - 1)) / RiffRedesignHome.mixMaxCards < RiffRedesignHome.mixLeastWidth
                MixedForYouBand(mixes, starting, Modifier.weight(RiffRedesignShell.fullFraction), scrolls)
            }
        } else {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignHome.shelfGap),
            ) {
                if (dialWaiting) SpeedDialWaiting(Modifier.width(RiffRedesignHome.dialWidth))
                if (speed.isNotEmpty()) {
                    SpeedDialBand(speed, pinnedKeys, owner, dispatch, Modifier.width(RiffRedesignHome.dialWidth))
                }
                if (mixes.isNotEmpty()) {
                    MixedForYouBand(mixes, starting, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Speed dial's first page while its songs are on their way. */
@Composable
private fun SpeedDialWaiting(modifier: Modifier = Modifier) {
    Column(modifier.testTag("speed_dial_waiting")) {
        ShelfHeading("Speed dial")
        Column(verticalArrangement = Arrangement.spacedBy(RiffRedesignHome.dialTileGap)) {
            repeat(RiffRedesignHome.dialRows) {
                Row(horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.dialTileGap)) {
                    repeat(RiffRedesignHome.dialColumns) {
                        RiffPlaceholder(RoundedCornerShape(RiffRedesignHome.dialTileCorner), Modifier.size(RiffRedesignHome.dialTileSize))
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedDialBand(
    cards: List<ProviderHomeCard>,
    pinnedKeys: Set<String>,
    owner: String,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    val motion = LocalMotionPolicy.current
    val pages = remember(cards) {
        cards.chunked(RiffRedesignHome.dialPageSize).take(RiffRedesignHome.dialMaxPages)
    }
    var pageIndex by remember { mutableIntStateOf(0) } // G13: a pin that changes the number of pages keeps the page
    val clampedPage = pageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val dotCount = pages.size.coerceAtLeast(1)
    val gridWidth = RiffRedesignHome.dialTileSize * RiffRedesignHome.dialColumns +
        RiffRedesignHome.dialTileGap * (RiffRedesignHome.dialColumns - 1)

    Column(modifier) {
        ShelfHeading("Speed dial")
        // Track 13: horizontal paging with weighted slide transition, controlled solely by the two bottom buttons (no mouse-wheel paging).
        AnimatedContent(
            targetState = clampedPage,
            transitionSpec = {
                if (motion.reduced) {
                    fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)) togetherWith
                        fadeOut(GlassMotion.timed(GlassMotion.pressMs, motion))
                } else {
                    val forward = targetState > initialState
                    val slideEnter = GlassMotion.timed<androidx.compose.ui.unit.IntOffset>(GlassMotion.screenMs, motion)
                    val slideExit = GlassMotion.exit<androidx.compose.ui.unit.IntOffset>(GlassMotion.screenMs, motion)
                    val fadeEnter = GlassMotion.timed<Float>(GlassMotion.selectionMs, motion)
                    val fadeExit = GlassMotion.exit<Float>(GlassMotion.selectionMs, motion)
                    (slideInHorizontally(slideEnter) { w -> if (forward) w else -w } + fadeIn(fadeEnter)) togetherWith
                        (slideOutHorizontally(slideExit) { w -> if (forward) -w else w } + fadeOut(fadeExit))
                }
            },
            label = "speed dial page",
            // G13: every page is as tall as the first, so a short last page does not pull up what is below it.
            modifier = Modifier.width(gridWidth).heightIn(min = dialGridHeight(pages.firstOrNull()?.size ?: 0)).clipToBounds().testTag("speed_dial_grid"),
        ) { page ->
            val pageCards = pages.getOrNull(page).orEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(RiffRedesignHome.dialTileGap)) {
                val rows = pageCards.chunked(RiffRedesignHome.dialColumns)
                for (row in rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.dialTileGap)) {
                        for (card in row) {
                            SpeedDialTile(
                                card = card,
                                pinned = card.key() in pinnedKeys,
                                owner = owner,
                                dispatch = dispatch,
                            )
                        }
                    }
                }
            }
        }
        if (dotCount > 1) {
            val canPrev = clampedPage > 0
            val canNext = clampedPage < pages.lastIndex
            Row(
                Modifier
                    .width(gridWidth)
                    .padding(top = RiffRedesignHome.dialNavTop)
                    .testTag("speed_dial_nav"),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.dialNavGap, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpeedDialNavButton(
                    icon = RiffIcons.ChevronLeft,
                    label = "Previous speed dial page",
                    enabled = canPrev,
                    tag = "speed_dial_prev",
                ) { if (canPrev) pageIndex = clampedPage - 1 }
                Row(
                    Modifier.testTag("speed_dot_row"),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.dialDotsGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (index in 0 until dotCount) {
                        val active = index == clampedPage
                        val on by androidx.compose.animation.core.animateFloatAsState(if (active) 1f else 0f,
                            GlassMotion.timed(GlassMotion.selectionMs, motion), label = "speed dial dot")
                        Box(
                            Modifier
                                .height(RiffRedesignHome.dialDotSize)
                                .layout { measurable, constraints ->
                                    // C5: the dot of the page on show is wider, and the width glides from one to the next.
                                    val w = (RiffRedesignHome.dialDotSize.toPx() * (1f + RiffRedesignHome.dialDotStretch * on)).roundToInt()
                                    val placed = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                                    layout(w, placed.height) { placed.place(0, 0) }
                                }
                                .clip(CircleShape)
                                .drawBehind {
                                    drawRect(RiffColors.white.copy(alpha = RiffRedesignHome.dialDotOffAlpha + (1f - RiffRedesignHome.dialDotOffAlpha) * on))
                                },
                        )
                    }
                }
                SpeedDialNavButton(
                    icon = RiffIcons.ChevronRight,
                    label = "Next speed dial page",
                    enabled = canNext,
                    tag = "speed_dial_next",
                ) { if (canNext) pageIndex = clampedPage + 1 }
            }
        }
    }
}

private fun dialGridHeight(tiles: Int): androidx.compose.ui.unit.Dp {
    val rows = (tiles + RiffRedesignHome.dialColumns - 1) / RiffRedesignHome.dialColumns
    return RiffRedesignHome.dialTileSize * rows + RiffRedesignHome.dialTileGap * (rows - 1).coerceAtLeast(0)
}

@Composable
private fun SpeedDialNavButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val alpha = if (enabled) RiffOpacity.opaque else RiffRedesignHome.dialNavDisabledAlpha
    Box(
        Modifier
            .size(RiffRedesignHome.dialNavBtnSize)
            .riffGlass(RiffGlassRole.Control, CircleShape)
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignShell.glassRimAlpha), CircleShape)
            .then(
                if (enabled) {
                    Modifier.riffClickable(focusShape = CircleShape, role = Role.Button, label = label, onClick = onClick)
                } else Modifier,
            )
            .semantics { contentDescription = label }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(
            icon = icon,
            tint = RiffColors.white.copy(alpha = alpha),
            modifier = Modifier.size(RiffRedesignHome.dialNavBtnIcon),
        )
    }
}

@Composable
private fun SpeedDialTile(
    card: ProviderHomeCard,
    pinned: Boolean,
    owner: String,
    dispatch: HostCommandSink,
) {
    val density = LocalDensity.current
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { RiffRedesignHome.dialTileSize.toPx() }) }
    val shape = RoundedCornerShape(RiffRedesignHome.dialTileCorner)
    val song = remember(card, owner) { card.heard().song(owner) }
    RiffProviderCardContextMenu(remember(card) { card.heard() }, owner = owner) {
        Box(
            Modifier
                .size(RiffRedesignHome.dialTileSize)
                .clip(shape)
                .background(RiffPageColour.slot)
                .riffClickable(focusShape = shape, role = Role.Button, label = card.title) {
                    openHomeCard(card, owner, dispatch)
                }
                .testTag("tile:${card.title}"),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(song, pixels))
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(RiffRedesignHome.dialTileFadeHeight)
                    .background(
                        Brush.verticalGradient(
                            RiffOpacity.transparent to Color.Transparent,
                            RiffRedesignHome.dialTileFadeMid to Color.Black.copy(alpha = RiffRedesignHome.dialTileFadeMidAlpha),
                            RiffOpacity.opaque to Color.Black.copy(alpha = RiffRedesignHome.dialTileFadeBottomAlpha),
                        ),
                    ),
            )
            if (pinned) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(RiffRedesignHome.dialPinInset)
                        .size(RiffRedesignHome.dialPinSize)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = RiffRedesignHome.dialPinFillAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        icon = RiffIcons.Pin,
                        tint = RiffColors.white,
                        modifier = Modifier.size(RiffRedesignHome.dialPinIcon),
                    )
                }
            }
            RiffText(
                text = card.title,
                style = RiffRedesignHome.dialTileLabelStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(
                        start = RiffRedesignHome.dialTileLabelPadX,
                        end = RiffRedesignHome.dialTileLabelPadX,
                        bottom = RiffRedesignHome.dialTileLabelBottom,
                    ),
            )
        }
    }
}

@Composable
private fun MixedForYouBand(
    mixes: List<HomeFanMixModel?>,
    starting: Boolean,
    modifier: Modifier = Modifier,
    /** Too narrow for three cards: they keep their least width and the row scrolls. */
    scrolls: Boolean = false,
) {
    Column(modifier) {
        ShelfHeading(if (starting) "Start here" else "Mixed for you")
        Row(
            Modifier.fillMaxWidth().then(if (scrolls) Modifier.riffHorizontalScroll(rememberScrollState()) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.mixRowGap),
        ) {
            for (mix in mixes) {
                val place = if (scrolls) Modifier.width(RiffRedesignHome.mixLeastWidth) else Modifier.weight(RiffRedesignShell.fullFraction)
                if (mix != null) HomeFanMixCard(mix, place)
                else RiffPlaceholder(RoundedCornerShape(RiffRedesignHome.mixCorner), place.height(RiffRedesignHome.mixHeight).testTag("home_mix_waiting"))
            }
            // A lone card keeps the size it has among three.
            if (!scrolls) repeat(RiffRedesignHome.mixMaxCards - mixes.size) { Spacer(Modifier.weight(RiffRedesignShell.fullFraction)) }
        }
    }
}

@Composable
private fun HomeFanMixCard(
    mix: HomeFanMixModel,
    modifier: Modifier = Modifier,
) {
    val front = mix.covers.firstOrNull()
    val left = mix.covers.getOrNull(1) ?: front
    val right = mix.covers.getOrNull(2) ?: left
    val rawTone = if (front != null) {
        val observed by rememberArtworkColour(front)
        observed
    } else {
        mix.fallbackColor
    }
    val cardTone = remember(rawTone, mix.fallbackColor) {
        val base = if (rawTone == RiffColors.ink) mix.fallbackColor else rawTone
        pageTone(base, RiffPageColour.CONTRAST)
    }
    val shape = RoundedCornerShape(RiffRedesignHome.mixCorner)
    val fanShape = RoundedCornerShape(RiffRedesignHome.mixFanCorner)
    val density = LocalDensity.current
    val frontPx = remember(density.density) { artworkRequestPixels(with(density) { RiffRedesignHome.mixFrontSize.toPx() }) }
    val fanPx = remember(density.density) { artworkRequestPixels(with(density) { RiffRedesignHome.mixFanSize.toPx() }) }

    Box(
        modifier
            .height(RiffRedesignHome.mixHeight)
            .clip(shape)
            .drawBehind {
                drawRect(cardTone)
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = RiffRedesignHome.mixSheenTopAlpha),
                            Color.Black.copy(alpha = RiffRedesignHome.mixSheenBottomAlpha),
                        ),
                    ),
                )
            }
            .riffClickable(focusShape = shape, role = Role.Button, label = mix.title, onClick = mix.onOpen)
            .testTag("home_mix_card:${mix.id}"),
    ) {
        if (left != null) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = RiffRedesignHome.mixFanInset, top = RiffRedesignHome.mixFanTop)
                    .size(RiffRedesignHome.mixFanSize)
                    .graphicsLayer { rotationZ = -RiffRedesignHome.mixFanAngle }
                    .clip(fanShape)
                    .background(RiffPageColour.slot)
                    .trackArtwork(left, fanPx),
            )
        }
        if (right != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = RiffRedesignHome.mixFanInset, top = RiffRedesignHome.mixFanTop)
                    .size(RiffRedesignHome.mixFanSize)
                    .graphicsLayer { rotationZ = RiffRedesignHome.mixFanAngle }
                    .clip(fanShape)
                    .background(RiffPageColour.slot)
                    .trackArtwork(right, fanPx),
            )
        }
        if (front == null && mix.glyph != null) {
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = RiffRedesignHome.mixFrontTop).size(RiffRedesignHome.mixFrontSize),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(mix.glyph, tint = RiffPageColour.dim, modifier = Modifier.size(RiffRedesignHome.mixGlyph))
            }
        }
        if (front != null) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = RiffRedesignHome.mixFrontTop)
                    .size(RiffRedesignHome.mixFrontSize)
                    .graphicsLayer {
                        shadowElevation = RiffRedesignHome.mixFrontShadow.toPx()
                        this.shape = fanShape
                        clip = true
                    }
                    .background(RiffPageColour.slot)
                    .trackArtwork(front, frontPx),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = RiffRedesignHome.mixWordsPadX,
                    end = RiffRedesignHome.mixWordsPadX,
                    bottom = RiffRedesignHome.mixWordsBottom,
                ),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignHome.mixWordsGap),
        ) {
            RiffText(
                text = mix.title,
                style = RiffRedesignHome.mixTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (mix.subtitle.isNotBlank()) {
                RiffText(
                    text = mix.subtitle,
                    style = RiffRedesignHome.mixSubStyle,
                    color = RiffPageColour.dim,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomePicksShelf(
    shelf: ProviderHomeSection,
    owner: String,
    playingTrackId: String,
    dispatch: HostCommandSink,
) {
    val allColumns = remember(shelf.cards) { homePickColumns(shelf.cards) }
    val songs = remember(shelf, owner) { shelf.cards.filter { it.videoId != null && it.kind == CatalogKind.Song }.map { it.heard().song(owner) } }
    Column(Modifier.fillMaxWidth()) {
        val pages = remember { ShelfPages() }
        ShelfHeading(
            title = shelf.title,
            trailing = if (songs.isNotEmpty()) {
                {
                    val spoken = "Play all of ${shelf.title}"
                    RoundPillButton(
                        label = "Play all",
                        icon = RiffIcons.Play,
                        onClick = { dispatch(DesktopCommand.PlayCollection(songs)) },
                        modifier = Modifier
                            .semantics { contentDescription = spoken }
                            .testTag("home_play_all"),
                    )
                }
            } else null,
            pages = pages,
            total = allColumns.size,
        )
        ShelfWidthBox(Modifier.fillMaxWidth()) { maxWidth ->
            val maxCols = shelfColumnCount(maxWidth, RiffRedesignHome.picksMinColumnWidth, RiffRedesignHome.picksColumnGap)
                .coerceAtMost(RiffRedesignHome.picksMaxColumns)
            ShelfPageOf(pages, allColumns, maxCols) { visibleColumns ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.picksColumnGap),
                    verticalAlignment = Alignment.Top,
                ) {
                    for (col in visibleColumns) {
                        Column(Modifier.weight(RiffRedesignShell.fullFraction).testTag("pick_column")) {
                            for (card in col) {
                                HomePickRow(card, owner, playingTrackId, dispatch)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePickRow(
    card: ProviderHomeCard,
    owner: String,
    playingTrackId: String,
    dispatch: HostCommandSink,
) {
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val song = remember(card, owner) { card.heard().song(owner) }
    val isPlaying = remember(playingTrackId, card.videoId, song.id) {
        playingTrackId.isNotBlank() && (
            playingTrackId == song.id ||
                (card.videoId != null && (playingTrackId == card.videoId || playingTrackId.endsWith(":${card.videoId}")))
            )
    }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { RiffRedesignShell.songCoverSize.toPx() }) }
    val shape = RoundedCornerShape(RiffRedesignShell.songRowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignShell.songCoverCorner)
    val highlight = when {
        isPlaying -> RiffColors.white.copy(alpha = RiffRedesignShell.songNowFillAlpha)
        hovered -> RiffColors.white.copy(alpha = RiffRedesignShell.songHoverFillAlpha)
        else -> Color.Transparent
    }
    val content: @Composable (SongRowState?) -> Unit = { row ->
        Row(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignShell.songRowHeight)
                .drawBehind {
                    val highlight = if (row?.picked == true) accent.copy(alpha = RiffRedesignCollection.rowPickedAlpha) else highlight
                    if (highlight.alpha > RiffRedesignShell.alphaMinVisible) {
                        val inset = RiffRedesignShell.songRowPadX.toPx()
                        val radius = RiffRedesignShell.songRowCorner.toPx()
                        drawRoundRect(
                            color = highlight,
                            topLeft = Offset(-inset, RiffOpacity.transparent),
                            size = Size(size.width + inset * 2f, size.height),
                            cornerRadius = CornerRadius(radius, radius),
                        )
                    }
                }
                .hoverable(interaction)
                .then(row?.touch ?: Modifier.riffClickable(focusShape = shape, role = Role.Button, label = card.title) { openHomeCard(card, owner, dispatch) })
                .semantics { contentDescription = card.title }
                .testTag("pick:${card.title}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.songRowGap),
        ) {
            Box(
                Modifier
                    .size(RiffRedesignShell.songCoverSize)
                    .clip(coverShape)
                    .background(RiffPageColour.slot),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(song, pixels))
                if (isPlaying) PlayingBars(scrim = true)
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(
                    text = card.title,
                    style = RiffRedesignShell.rowTitleStyle,
                    color = if (isPlaying) accent else RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val line = homeSongLine(card)
                // The singers are links; what the line says besides ("12M plays") follows them.
                if (row != null && song.artist.isNotBlank()) SongLine(song, dispatch, RiffRedesignShell.rowSubStyle, RiffColors.muted,
                    extra = if (line.startsWith(song.artist)) line.removePrefix(song.artist).trim(' ', '\u00b7', '\u2022').takeIf { song.singers.size < 2 } else null)
                else RiffText(line, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (row != null && hovered) SongRowMore(row, RiffRedesignSearch.resultsSongMoreSize, RiffRedesignSearch.resultsSongMoreIcon, RiffColors.muted)
        }
    }
    if (card.videoId != null) SongRowFrame(song, dispatch, { openHomeCard(card, owner, dispatch) }, shape = shape) { content(it) }
    else RiffProviderCardContextMenu(card, owner = owner) { content(null) }
}

@Composable
private fun HomeCoversShelf(
    shelf: ProviderHomeSection,
    tileWidth: Dp,
    owner: String,
    dispatch: HostCommandSink,
) {
    val density = LocalDensity.current
    val pixels = remember(density.density, tileWidth) { artworkRequestPixels(with(density) { tileWidth.toPx() }) }
    Column(Modifier.fillMaxWidth()) {
        val pages = remember { ShelfPages() }
        ShelfHeading(
            title = shelf.title,
            seeAllLabel = if (shelf.more != null) "See all" else null,
            onSeeAll = shelf.more?.let { more ->
                {
                    dispatch(
                        DesktopCommand.OpenSeeAll(
                            title = shelf.title,
                            source = "Home",
                            browseId = more.browseId,
                            params = more.params,
                            kind = if (listenAgainShelf(shelf)) "auto" else "albums",
                            accountScope = owner.takeIf { it.startsWith("account_") },
                        ),
                    )
                }
            },
            pages = pages,
            total = shelf.cards.size,
        )
        ShelfWidthBox(Modifier.fillMaxWidth()) { maxWidth ->
            val count = shelfColumnCount(maxWidth, tileWidth, RiffRedesignHome.coverGap)
            ShelfPageOf(pages, shelf.cards, count) { shown ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.coverGap),
                ) {
                    for (card in shown) {
                        HomeSquareCard(card, tileWidth, pixels, owner, dispatch)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeForgottenShelf(
    shelf: ProviderHomeSection,
    owner: String,
    reached: Boolean,
    dispatch: HostCommandSink,
) {
    val density = LocalDensity.current
    val tileWidth = RiffRedesignHome.forgottenTile
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { tileWidth.toPx() }) }
    val songs = remember(shelf, owner) { shelf.cards.filter { it.videoId != null }.map { it.heard().song(owner) } }
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { stateDescription = if (reached) "shown" else "muted" }
            .testTag("home_forgotten"),
    ) {
        val pages = remember { ShelfPages() }
        ShelfHeading(
            title = shelf.title,
            trailing = if (songs.isNotEmpty()) {
                {
                    val spoken = "Play all of ${shelf.title}"
                    RoundPillButton(
                        label = "Play all",
                        icon = RiffIcons.Play,
                        onClick = { dispatch(DesktopCommand.PlayCollection(songs)) },
                        modifier = Modifier.semantics { contentDescription = spoken },
                    )
                }
            } else null,
            pages = pages,
            total = shelf.cards.size,
        )
        ShelfWidthBox(Modifier.fillMaxWidth()) { maxWidth ->
            val count = shelfColumnCount(maxWidth, tileWidth, RiffRedesignHome.coverGap)
            ShelfPageOf(pages, shelf.cards, count) { shown ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.coverGap),
                ) {
                    shown.forEach { card ->
                        HomeSquareCard(
                            card = card,
                            tileWidth = tileWidth,
                            pixels = pixels,
                            owner = owner,
                            dispatch = dispatch,
                            // Owner, 13 December 2026: every Forgotten favourites card (including Archive mix at index 0)
                            // stays black and white at rest and blooms into colour on hover.
                            greyAmount = { RiffOpacity.opaque },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSquareCard(
    card: ProviderHomeCard,
    tileWidth: Dp,
    pixels: Int,
    owner: String,
    dispatch: HostCommandSink,
    greyAmount: (() -> Float)? = null,
) {
    val tileCard = remember(card) { homeTileCard(card).heard() }
    val song = remember(tileCard, owner) { tileCard.song(owner) }
    val isArtist = tileCard.kind == CatalogKind.Artist
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val coverShape = if (isArtist) CircleShape else RoundedCornerShape(RiffRedesignShell.coverCorner)
    val artTag = if (isArtist) "tile_artwork_round:${tileCard.title}" else "tile_artwork:${tileCard.title}"

    RiffProviderCardContextMenu(tileCard, owner = owner) {
        Column(
            Modifier
                .width(tileWidth)
                .hoverable(interaction)
                .riffClickable(
                    focusShape = RoundedCornerShape(RiffRedesignShell.coverCorner),
                    role = Role.Button,
                    label = tileCard.title,
                ) { openHomeCard(tileCard, owner, dispatch) }
                .testTag("tile:${tileCard.title}"),
            horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Box(
                Modifier
                    .size(tileWidth)
                    .clip(coverShape)
                    .background(RiffPageColour.slot)
                    .then(if (greyAmount != null && !hovered) Modifier.greyed(greyAmount) else Modifier)
                    .testTag(artTag),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(song, pixels))
                val play = coverPlay(tileCard, owner, dispatch)
                if (hovered && play != null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = RiffRedesignShell.coverHoverScrimAlpha)),
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(RiffRedesignShell.coverHoverPlayInset)
                            .size(RiffRedesignShell.coverHoverPlaySize)
                            .clip(CircleShape)
                            .background(RiffColors.white)
                            .riffClickable(
                                focusShape = CircleShape,
                                role = Role.Button,
                                label = "Play ${tileCard.title}",
                            ) { play() },
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(
                            icon = RiffIcons.Play,
                            tint = RiffColors.ink,
                            modifier = Modifier.size(RiffRedesignShell.coverHoverPlayIcon),
                        )
                    }
                }
            }
            Spacer(Modifier.height(RiffRedesignShell.coverTitleTop))
            RiffText(
                text = tileCard.title,
                style = RiffRedesignShell.rowTitleStyle.copy(textAlign = if (isArtist) TextAlign.Center else TextAlign.Start),
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            if (tileCard.subtitle.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignShell.coverSubTop))
                RiffText(
                    text = inRiffDots(tileCard.subtitle),
                    style = RiffRedesignShell.rowSubStyle.copy(textAlign = if (isArtist) TextAlign.Center else TextAlign.Start),
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun HomeVideoShelf(
    shelf: ProviderHomeSection,
    owner: String,
    dispatch: HostCommandSink,
) {
    val density = LocalDensity.current
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { RiffRedesignHome.videoWidth.toPx() }) }
    val corner = RoundedCornerShape(RiffRedesignShell.coverCorner)
    Column(Modifier.fillMaxWidth()) {
        val pages = remember { ShelfPages() }
        ShelfHeading(
            title = shelf.title,
            seeAllLabel = if (shelf.more != null) "See all" else null,
            onSeeAll = shelf.more?.let { more ->
                {
                    dispatch(
                        DesktopCommand.OpenSeeAll(
                            title = shelf.title,
                            source = "Home",
                            browseId = more.browseId,
                            params = more.params,
                            kind = "videos",
                            accountScope = owner.takeIf { it.startsWith("account_") },
                        ),
                    )
                }
            },
            pages = pages,
            total = shelf.cards.size,
        )
        ShelfWidthBox(Modifier.fillMaxWidth()) { maxWidth ->
            val count = shelfColumnCount(maxWidth, RiffRedesignHome.videoWidth, RiffRedesignHome.coverGap)
            ShelfPageOf(pages, shelf.cards, count) { shown ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignHome.coverGap),
                ) {
                    for (card in shown) {
                        val song = remember(card, owner) { card.song(owner) }
                        RiffProviderCardContextMenu(card, owner = owner) {
                            Column(
                                Modifier
                                    .width(RiffRedesignHome.videoWidth)
                                    .riffClickable(focusShape = corner, role = Role.Button, label = card.title) {
                                        openHomeCard(card, owner, dispatch, video = true)
                                    }
                                    .testTag("tile:${card.title}"),
                            ) {
                                Box(
                                    Modifier
                                        .width(RiffRedesignHome.videoWidth)
                                        .height(RiffRedesignHome.videoHeight)
                                        .clip(corner)
                                        .background(RiffPageColour.slot)
                                        .trackArtwork(song, pixels),
                                )
                                Spacer(Modifier.height(RiffRedesignShell.coverTitleTop))
                                RiffText(
                                    text = card.title,
                                    style = RiffRedesignShell.rowTitleStyle,
                                    color = RiffColors.white,
                                    tracked = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (card.subtitle.isNotBlank()) {
                                    Spacer(Modifier.height(RiffRedesignShell.coverSubTop))
                                    RiffText(
                                        text = inRiffDots(homeTileCard(card).subtitle),
                                        style = RiffRedesignShell.rowSubStyle,
                                        color = RiffColors.muted,
                                        tracked = false,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openHomeCard(card: ProviderHomeCard, owner: String, dispatch: HostCommandSink, video: Boolean = false) {
    if (card.videoId != null && card.kind == CatalogKind.Song) {
        dispatch(DesktopCommand.PlayTrack((if (video) card else card.heard()).song(owner)))
    } else if (card.browseId != null) {
        dispatch(
            DesktopCommand.BrowseProvider(
                card.browseId,
                accountScope = owner.takeIf { it.startsWith("account_") },
            ),
        )
    } else if (card.videoId != null) {
        dispatch(DesktopCommand.PlayTrack(card.song(owner)))
    }
}

/** Part of day greeting without name ("Good morning" / "Good afternoon" / "Good evening"). */
internal fun homeGreetingPart(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

/** YouTube shouts a shelf's line ("SNUG MUSIC THAT FEELS LIKE A HUG"); Home reads it as a sentence, as the phone does. */
internal fun homeShelfLine(line: String): String {
    val trimmed = line.trim()
    return if (trimmed.any(Char::isLowerCase)) trimmed else trimmed.lowercase().replaceFirstChar(Char::uppercase)
}

/** The phone's shelf order: Mixes for you, Quick picks, Forgotten favourites, Albums for you, then YouTube's own order. */
internal fun isMixesShelf(shelf: ProviderHomeSection) =
    listOf("mixed for you", "mixes for you", "your mixes").any { shelf.title.contains(it, true) }

internal fun isForgottenShelf(shelf: ProviderHomeSection) = shelf.title.contains("forgotten fav", true)
internal fun isAlbumsShelf(shelf: ProviderHomeSection) = shelf.title.contains("albums for you", true)
internal fun isAlbumCardsShelf(shelf: ProviderHomeSection) =
    isAlbumsShelf(shelf) ||
        (shelf.cards.isNotEmpty() && !listenAgainShelf(shelf) && !shelf.title.contains("morning", true) &&
            shelf.cards.all { it.kind == CatalogKind.Album })
internal fun isVideoShelf(shelf: ProviderHomeSection) =
    shelf.title.contains("video", true) ||
        (shelf.cards.isNotEmpty() && shelf.cards.count { it.musicVideo || it.facts?.wide == true || it.kind == CatalogKind.Live } * 2 > shelf.cards.size)

internal fun isHomeSongsShelf(shelf: ProviderHomeSection): Boolean =
    !isForgottenShelf(shelf) && !isAlbumsShelf(shelf) && !isMixesShelf(shelf) && !isVideoShelf(shelf) &&
        !shelf.title.contains("listen again", true) && !shelf.title.contains("morning", true) &&
        shelf.cards.size >= RiffRedesignHome.picksRowsPerColumn &&
        shelf.cards.count { it.videoId != null && it.kind == CatalogKind.Song } * 2 > shelf.cards.size

internal fun homeOrderedShelves(shelves: List<ProviderHomeSection>): List<ProviderHomeSection> {
    fun rank(shelf: ProviderHomeSection) = when {
        isMixesShelf(shelf) -> 0
        isPicksShelf(shelf) -> 1
        listenAgainShelf(shelf) -> 2
        isForgottenShelf(shelf) -> 3
        isAlbumsShelf(shelf) -> 4
        else -> 5
    }
    return shelves.sortedBy { shelf -> rank(shelf) }
}

/**
 * Owner (#12): preserves the display order of already-shown shelves across Home continuation loads, strictly appending
 * newly arrived categories at the bottom instead of re-sorting them above existing shelves.
 */
internal fun stableAppendHomeShelves(
    shelves: List<ProviderHomeSection>,
    seenOrder: MutableList<String>,
): List<ProviderHomeSection> {
    val byTitle = shelves.associateBy { it.title }
    val seenSet = seenOrder.toHashSet()
    for (shelf in shelves) {
        if (seenSet.add(shelf.title)) seenOrder.add(shelf.title)
    }
    return seenOrder.mapNotNull { byTitle[it] }
}

/** How far down the viewport a shelf counts as looked at (60 % so scrolled Forgotten favourites blooms when in view). */
internal const val HOME_LOOK = .60f
internal fun shelfLookLine(viewportEnd: Int) = viewportEnd * HOME_LOOK
internal fun shelfReachedAt(itemOffset: Int, viewportEnd: Int) = itemOffset < shelfLookLine(viewportEnd)

private data class ResolvedHomeShelf(val index: Int, val shelf: ProviderHomeSection, val picks: Boolean)

/** The phone's rule (`HomeFeed.kt`): a shelf called Quick picks shows as rows of songs, not tiles. */
internal fun isPicksShelf(shelf: ProviderHomeSection): Boolean = shelf.title.contains("quick picks", ignoreCase = true)
internal fun isSongMixesShelf(shelf: ProviderHomeSection): Boolean = shelf.title.contains("song mixes", ignoreCase = true)

/** Quick picks groups its songs into pages of [RiffRedesignHome.picksRowsPerColumn] rows, top to bottom. */
internal fun homePickColumns(cards: List<ProviderHomeCard>): List<List<ProviderHomeCard>> =
    cards.chunked(RiffRedesignHome.picksRowsPerColumn)

/** "Adele · 1.7B plays" for Home's secondary line; the artist alone when YouTube sent no count. */
internal fun homeSongLine(card: ProviderHomeCard): String {
    val artist = playerArtistLabel(card.subtitle).ifBlank { card.subtitle.trim() }
    val count = inRiffCounts(card.facts?.count?.trim().orEmpty())
    return listOfNotNull(artist.takeIf { it.isNotBlank() }, count.takeIf { it.isNotBlank() }).joinToString(" · ")
}

/** The play count replaces nothing when YouTube sent none; the tile's own subtitle then stands as it was. */
internal fun homeTileCard(card: ProviderHomeCard): ProviderHomeCard =
    card.facts?.count?.takeIf { it.isNotBlank() }?.let { card.copy(subtitle = homeSongLine(card)) } ?: card

/**
 * Takes the colour out, and a little light with it (Android `HomeShelves.greyed`): white text keeps its contrast while
 * a cover reads as muted. [amount] is read while drawing, so the reveal animates without recomposing the tile.
 */
internal fun Modifier.greyed(amount: () -> Float): Modifier {
    val paint = Paint()
    // Lag audit (11 December 2026): the colour filter is made again only when the amount changes, not on every draw.
    var filterFor = Float.NaN
    return drawWithContent {
        val grey = amount()
        if (grey <= RiffOpacity.transparent) {
            drawContent()
            return@drawWithContent
        }
        if (grey != filterFor) {
            val matrix = ColorMatrix().apply { setToSaturation(RiffOpacity.opaque - grey) }
            val light = RiffOpacity.opaque - 0.2f * grey
            for (line in 0..2) for (column in 0..2) matrix[line, column] *= light
            paint.colorFilter = ColorFilter.colorMatrix(matrix)
            filterFor = grey
        }
        drawIntoCanvas { it.saveLayer(Rect(0f, 0f, size.width, size.height), paint); drawContent(); it.restore() }
    }
}

@Composable
private fun HomeLoadMore(cursor: String, onLoad: () -> Unit) {
    var asked by remember { mutableStateOf<String?>(null) }
    val load by rememberUpdatedState(onLoad)
    Box(
        Modifier
            .fillMaxWidth()
            .height(RiffDesktop.iconTarget)
            .testTag("home_load_more")
            .onGloballyPositioned { at ->
                if (asked != cursor && at.boundsInWindow().height > RiffOpacity.transparent) {
                    asked = cursor
                    load()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        RiffText("Loading more…", style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false)
    }
}
