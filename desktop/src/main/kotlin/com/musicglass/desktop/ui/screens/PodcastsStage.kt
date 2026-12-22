package com.musicglass.desktop

import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.zIndex
import com.musicglass.data.EpisodeProgressRecord
import com.musicglass.data.PageState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Locked Podcasts genre pills (`03-podcasts.html`, `LOCKED.md` "Podcasts"). */
internal val podcastChips = listOf(
    "For you",
    "Tech",
    "True crime",
    "Politics",
    "Science",
    "History",
    "Comedy",
    "Business",
    "Health",
    "Education",
    "Sports",
)

/** One episode row in Carry on, Ruler fits, or Show page (`03-podcasts.html .erow`). */
internal data class PodcastEpisodeRowData(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String? = null,
    val heardFraction: Float = 0f,
    val lengthShare: Float = 1f,
    val episode: Episode? = null,
)

/** One show card in the Shows 3D cover flow (`03-podcasts.html .flow`). */
internal data class PodcastShowTile(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String? = null,
)

/** One wide topic episode card (`03-podcasts.html .wide`). */
internal data class PodcastWideEpisode(
    val id: String,
    val title: String,
    val show: String,
    val lengthLabel: String,
    val heardFraction: Float = 0f,
    val artworkUrl: String? = null,
    val episode: Episode? = null,
)

/** Show page render state (`03-podcasts-show.png`). */
internal data class PodcastShowViewState(
    val title: String,
    val byline: String,
    val about: String,
    val coverUrl: String? = null,
    val newestTitle: String,
    val newestMeta: String,
    val newestArtUrl: String? = null,
    val newestHeardFraction: Float = 0f,
    val newestEpisode: Episode? = null,
    val episodes: List<PodcastEpisodeRowData>,
    val groundTop: Color = RiffRedesignPodcasts.defaultShowTop,
    val groundMid: Color = RiffRedesignPodcasts.defaultShowMid,
)

/** Optional gallery override for deterministic offscreen renders (`03-podcasts-top`, `scroll`, `show`). */
internal data class PodcastGalleryOverride(
    val stageEpisodes: List<Episode>,
    val stageShowIconUrl: String? = null,
    val stageHeardFraction: Float = 0f,
    val stageMetaOverride: String? = null,
    val filmFrameUrls: List<String> = emptyList(),
    val filmChapterFractions: List<Float> = emptyList(),
    val momentTimeText: String = "",
    val momentRestText: String = "",
    val carryOn: List<PodcastEpisodeRowData> = emptyList(),
    val rulerMinutes: Int = 45,
    val rulerEpisodeLengthsMin: List<Int> = emptyList(),
    val rulerFits: List<PodcastEpisodeRowData> = emptyList(),
    val flowShows: List<PodcastShowTile> = emptyList(),
    val flowCenterIndex: Int = 0,
    val topicTitle: String = "",
    val topicEpisodes: List<PodcastWideEpisode> = emptyList(),
    val showPage: PodcastShowViewState? = null,
    val groundTop: Color = RiffRedesignPodcasts.defaultStageTop,
    val groundMid: Color = RiffRedesignPodcasts.defaultStageMid,
    val account: AccountState = AccountState.SignedIn(AccountProfile("L")),
    val accountName: String? = "L",
)

internal val LocalPodcastGalleryOverride = staticCompositionLocalOf<PodcastGalleryOverride?> { null }

/**
 * Redesign v2 Podcasts page (`docs/desktop/redesign-v2/03-podcasts.html` & `LOCKED.md` "Podcasts"):
 * `#0C0C0F` floor under front episode colour, genre pills, 3D looping episode stage, full-width film strip with
 * sprocket holes / chapters / pink needle, Carry on, interactive "How long have you got?" ruler, Shows 3D cover flow,
 * wide topic shelves, Find a podcast, and the Show view (`03-podcasts-show.png`). Episodes play through the locked
 * player bar (no separate episode player card).
 */
@Composable
internal fun PodcastsStage(
    feed: PageState<ProviderHomeSection>,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    personalized: Boolean = false,
    owner: String = "guest",
    genre: String = "For you",
    account: AccountState = AccountState.SignedOut,
    accountName: String? = null,
    avatarKey: String? = null,
) {
    val gallery = LocalPodcastGalleryOverride.current
    LaunchedEffect(genre, gallery) {
        if (gallery == null && feed == PageState.Empty) {
            dispatch(DesktopCommand.LoadPublicFeed(true, genre))
        }
    }
    val readySections = (feed as? PageState.Ready)?.items.orEmpty()
    val cached = (feed as? PageState.Ready)?.cached == true
    val episodes = remember(feed, gallery) {
        gallery?.stageEpisodes ?: episodeCards(readySections)
    }
    val progress = collectHostSlice(emptyList<EpisodeProgressRecord>()) { it.episodeProgress }
    val places = remember(progress, episodes) {
        val byId = episodes.associateBy { it.id }
        recentPlaces(progress).mapValues { (id, place) -> byId[id]?.let { place.with(it) } ?: place }
    }
    val newest = remember(episodes) { newestPerShow(episodes) }

    var front by remember(newest) { mutableIntStateOf(0) }
    var look by remember(newest, front) { mutableLongStateOf(0L) }
    var activeShowId by remember { mutableStateOf<String?>(null) }

    val frontEpisode = newest.getOrNull(front.mod(newest.size.coerceAtLeast(1)))
    val frontSong = remember(frontEpisode, owner) { frontEpisode?.card()?.song(owner) ?: EmptyDesktopTrack }
    val frontColor by rememberArtworkColour(frontSong)

    val showView = gallery?.showPage ?: activeShowId?.let { id ->
        val showEps = showEpisodes(episodes, id, episodes.firstOrNull { it.showId == id }?.show.orEmpty())
        val first = showEps.firstOrNull()
        val longest = showEps.maxOfOrNull { it.seconds }?.coerceAtLeast(1) ?: 1
        if (first != null) {
            PodcastShowViewState(
                title = first.show.ifBlank { "Show" },
                byline = "",
                about = first.about,
                coverUrl = first.picture,
                newestTitle = first.title,
                newestMeta = listOf("Newest", episodeSpan(first.seconds).takeIf { first.seconds > 0 }, first.age)
                    .filterNotNull().filter { it.isNotBlank() }.joinToString(" \u00b7 "),
                newestArtUrl = first.picture,
                newestHeardFraction = places[first.id]?.part ?: 0f,
                newestEpisode = first,
                episodes = showEps.drop(1).map { ep ->
                    PodcastEpisodeRowData(
                        id = ep.id,
                        title = ep.title,
                        subtitle = listOf(episodeSpan(ep.seconds).takeIf { ep.seconds > 0 }, ep.age)
                            .filterNotNull().filter { it.isNotBlank() }.joinToString(" \u00b7 "),
                        artworkUrl = ep.picture,
                        heardFraction = places[ep.id]?.part ?: 0f,
                        lengthShare = lengthShare(ep.seconds, longest),
                        episode = ep,
                    )
                },
            )
        } else null
    }

    val stageTopColor = gallery?.groundTop ?: if (frontEpisode != null) lerp(frontColor, RiffRedesignPodcasts.groundFloor, RiffRedesignPodcasts.groundTopBlend) else RiffRedesignPodcasts.defaultStageTop
    val stageMidColor = gallery?.groundMid ?: if (frontEpisode != null) lerp(frontColor, RiffRedesignPodcasts.groundFloor, RiffRedesignPodcasts.groundMidBlend) else RiffRedesignPodcasts.defaultStageMid
    if (showView != null) {
        ProvidePageGround(
            PageGroundSpec.PodcastGround(
                top = showView.groundTop,
                mid = showView.groundMid,
                midStop = RiffRedesignPodcasts.showMidStop,
                floorStop = RiffRedesignPodcasts.showFloorStop,
            ),
        )
    } else {
        ProvidePageGround(
            PageGroundSpec.PodcastGround(
                top = stageTopColor,
                mid = stageMidColor,
                midStop = RiffRedesignPodcasts.stageMidStop,
                floorStop = RiffRedesignPodcasts.stageFloorStop,
            ),
        )
    }

    fun startEpisode(episode: Episode, fromMs: Long? = null, asVideo: Boolean = false) {
        dispatch(DesktopCommand.PlayTrack(episode.card().song(owner).copy(isVideo = asVideo)))
        if (fromMs != null && fromMs > 0L) dispatch(DesktopCommand.SeekTo(fromMs))
        // Owner, 9 December 2026: Watch opens the video player; before, the episode only played under the page.
        if (asVideo) dispatch(DesktopCommand.OpenVideoPlayer)
    }

    if (showView != null) {
        PodcastRedesignShowPage(
            state = showView,
            owner = owner,
            onBack = { activeShowId = null },
            onListen = { ep -> startEpisode(ep, places[ep.id]?.resumeMs, asVideo = false) },
            onWatch = { ep -> startEpisode(ep, places[ep.id]?.resumeMs, asVideo = true) },
            modifier = modifier,
        )
        return
    }

    val selectedChip = podcastChips.indexOf(genre).coerceAtLeast(0)
    val listState = rememberRiffLazyListState()
    val galleryScroll = LocalRedesignScrollOffset.current
    LaunchedEffect(galleryScroll) {
        if (galleryScroll > 0) {
            listState.scrollBy(galleryScroll.toFloat())
        }
    }
    val pageScroll = LocalPageScrollHost.current
    LaunchedEffect(listState, pageScroll) {
        snapshotFlow { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
            .distinctUntilChanged()
            .collect { pageScroll?.scrolled = it }
    }

    val carryOnItems = remember(gallery, episodes, places) {
        gallery?.carryOn ?: carryOn(places, episodes).take(3).map { place ->
            PodcastEpisodeRowData(
                id = place.episode.id,
                title = place.title,
                subtitle = listOf(place.show, episodeClock(place.leftMs) + " left").filter { it.isNotBlank() }.joinToString(" \u00b7 "),
                artworkUrl = place.episode.picture,
                heardFraction = place.part,
                episode = place.episode,
            )
        }
    }

    val showCardsFromFeed = remember(readySections) {
        readySections.flatMap { it.cards }.filter { it.kind == CatalogKind.Podcast && it.browseId != null }.distinctBy { it.browseId }
    }
    val flowShows = remember(gallery, showCardsFromFeed) {
        gallery?.flowShows ?: showCardsFromFeed.map { card ->
            PodcastShowTile(card.browseId.orEmpty(), card.title, card.subtitle, card.artworkUrl)
        }
    }
    val filteredTopicSections = remember(readySections, flowShows) {
        val shownBrowseIds = flowShows.mapTo(HashSet()) { it.id }
        readySections.mapIndexedNotNull { idx, section ->
            val remaining = section.cards.filterNot { it.kind == CatalogKind.Podcast && it.browseId in shownBrowseIds }
            if (remaining.isEmpty()) null else Triple(idx, section, remaining)
        }
    }

    RiffLazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag("podcast_stage"),
        contentPadding = PaddingValues(bottom = RiffRedesignPodcasts.bottomClearance),
    ) {
        item(key = "podcasts-head") {
            PageTitleRow(
                title = "Podcasts",
                account = gallery?.account ?: account,
                accountName = gallery?.accountName ?: accountName,
                avatarKey = avatarKey,
                onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
            )
        }

        item(key = "podcasts-pills") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignPodcasts.pillsTop)
                    .horizontalScroll(rememberScrollState())
                    .testTag("podcasts_pills"),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.pillsGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pillShape = RoundedCornerShape(RiffRedesignPodcasts.pillCorner)
                podcastChips.forEachIndexed { idx, chip ->
                    val on = idx == selectedChip
                    Box(
                        Modifier
                            .height(RiffRedesignPodcasts.pillHeight)
                            .clip(pillShape)
                            .background(if (on) RiffColors.white else RiffRedesignPodcasts.buttonSurface, pillShape)
                            .then(
                                if (!on) Modifier.border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignPodcasts.pillRimAlpha), pillShape)
                                else Modifier,
                            )
                            .riffClickable(focusShape = pillShape, role = Role.Tab, label = chip) {
                                dispatch(DesktopCommand.LoadPublicFeed(true, chip))
                            }
                            .semantics { selected = on }
                            .padding(horizontal = RiffRedesignPodcasts.pillPadX)
                            .testTag("podcast_pill:$chip"),
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffText(
                            text = chip,
                            style = RiffRedesignPodcasts.pillStyle,
                            color = if (on) Color.Black else RiffColors.white,
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (cached && gallery == null) {
            item(key = "podcasts-cached") {
                RiffText("Showing cached results", style = RiffRedesignPodcasts.erowSubStyle, color = RiffColors.muted, tracked = false, modifier = Modifier.padding(top = RiffRedesignPodcasts.insideTop))
            }
        }

        // 3D Episode Stage + Film strip + Moment controls.
        if (newest.isNotEmpty() && frontEpisode != null) {
            softItem(key = "podcasts-film-stage") {
                val place = places[frontEpisode.id]
                val heard = gallery?.stageHeardFraction ?: place?.part ?: 0f
                val parts = remember(frontEpisode) { chapters(frontEpisode.about, frontEpisode.lengthMs) }
                Column(Modifier.fillMaxWidth()) {
                    // Owner's bug round, 10 December 2026 (PC3): arrows step the cover flow one episode at a time.
                    Box(Modifier.fillMaxWidth()) {
                    PodcastEpisodeCarousel(
                        episodes = newest,
                        frontIndex = front,
                        heardFraction = heard,
                        showIconUrl = gallery?.stageShowIconUrl ?: frontEpisode.picture,
                        metaOverride = gallery?.stageMetaOverride,
                        owner = owner,
                        onFrontChange = { front = it },
                        onPlay = { startEpisode(frontEpisode, place?.resumeMs, asVideo = false) },
                    )
                    if (newest.size > 1) {
                        Box(Modifier.align(Alignment.CenterStart)) { RiffPageArrow(false, "Previous episode") { front = (front - 1).mod(newest.size) } }
                        Box(Modifier.align(Alignment.CenterEnd)) { RiffPageArrow(true, "Next episode") { front = (front + 1).mod(newest.size) } }
                    }
                    }
                    PodcastFilmStrip(
                        episode = frontEpisode,
                        chapters = parts,
                        chapterFractionsOverride = gallery?.filmChapterFractions,
                        frameUrlsOverride = gallery?.filmFrameUrls,
                        look = look,
                        owner = owner,
                        onLook = { look = it },
                        onSeek = { ms ->
                            look = ms
                            startEpisode(frontEpisode, ms, asVideo = false)
                        },
                    )
                    PodcastInsideControls(
                        episode = frontEpisode,
                        chapters = parts,
                        look = look,
                        place = place,
                        momentTimeOverride = gallery?.momentTimeText,
                        momentRestOverride = gallery?.momentRestText,
                        onFromStart = {
                            look = 0L
                            startEpisode(frontEpisode, 0L, asVideo = false)
                        },
                        onWatch = { startEpisode(frontEpisode, look.takeIf { it > 0L } ?: place?.resumeMs, asVideo = true) },
                        onListen = { startEpisode(frontEpisode, look.takeIf { it > 0L } ?: place?.resumeMs, asVideo = false) },
                    )
                }
            }
        }

        // Carry on shelf.
        if (carryOnItems.isNotEmpty()) {
            softItem(key = "podcasts-carry-on") {
                Column(Modifier.fillMaxWidth().padding(top = RiffRedesignPodcasts.shelfTop).testTag("carry_on")) {
                    PodcastShelfHead("Carry on")
                    PodcastEpisodeRowsGrid(
                        items = carryOnItems,
                        owner = owner,
                        onClick = { item -> item.episode?.let { startEpisode(it, places[it.id]?.resumeMs) } },
                    )
                }
            }
        }

        // "How long have you got?" ruler.
        if (episodes.isNotEmpty() || gallery?.rulerEpisodeLengthsMin?.isNotEmpty() == true) {
            softItem(key = "podcasts-ruler") {
                PodcastTimeRulerSection(
                    episodes = episodes,
                    places = places,
                    initialMinutes = gallery?.rulerMinutes ?: RULER_FIRST,
                    overrideLengthsMin = gallery?.rulerEpisodeLengthsMin,
                    overrideFits = gallery?.rulerFits,
                    owner = owner,
                    onPlay = { ep -> startEpisode(ep, places[ep.id]?.resumeMs) },
                )
            }
        }

        // Shows 3D cover flow.
        if (flowShows.isNotEmpty()) {
            val showsHeading = if (gallery != null) "Shows"
            else readySections.firstOrNull { sec ->
                sec.cards.isNotEmpty() && sec.cards.all { it.kind == CatalogKind.Podcast }
            }?.title?.takeIf { it.isNotBlank() } ?: "Shows"
            softItem(key = "podcasts-shows-flow") {
                PodcastShowsFlowSection(
                    heading = showsHeading,
                    shows = flowShows,
                    initialCenter = gallery?.flowCenterIndex ?: (flowShows.size / 2),
                    owner = owner,
                    // Owner's bug round, 10 December 2026 (PC6): a recommended show has no episodes loaded here, so the
                    // in-page show view found nothing and the click did nothing. Such a show opens its provider page, as
                    // a podcast tile does everywhere else.
                    onOpenShow = { tile ->
                        if (tile.id.isBlank()) return@PodcastShowsFlowSection
                        if (episodes.any { it.showId == tile.id }) activeShowId = tile.id
                        else dispatch(DesktopCommand.BrowseProvider(tile.id, accountScope = owner.takeIf { it.startsWith("account_") }))
                    },
                )
            }
        }

        // Gallery or live topic wide shelves.
        if (gallery != null && gallery.topicEpisodes.isNotEmpty()) {
            softItem(key = "podcasts-topic-gallery") {
                PodcastWideShelfSection(
                    title = gallery.topicTitle,
                    items = gallery.topicEpisodes,
                    owner = owner,
                    onClick = { item -> item.episode?.let { startEpisode(it) } },
                )
            }
        } else {
            filteredTopicSections.forEach { (idx, section, remaining) ->
                softItem(key = "podcasts-feed-shelf-$idx") {
                        val wideItems = remember(section, remaining) {
                            remaining.mapIndexed { cIdx, card ->
                                PodcastWideEpisode(
                                    id = "${card.key()}:$cIdx",
                                    title = card.title,
                                    show = card.subtitle,
                                    lengthLabel = card.durationMs?.takeIf { it > 0L }?.let { episodeSpan((it / 1000L).toInt()) }.orEmpty(),
                                    artworkUrl = card.artworkUrl ?: card.videoId?.let(::providerArtworkUrl),
                                    episode = if (card.videoId != null) Episode(card.videoId, card.title, card.subtitle, picture = card.artworkUrl, seconds = ((card.durationMs ?: 0L) / 1000L).toInt()) else null,
                                )
                            }
                        }
                        PodcastWideShelfSection(
                            title = section.title,
                            items = wideItems,
                            owner = owner,
                            onClick = { item ->
                                val ep = item.episode
                                if (ep != null) startEpisode(ep)
                                else {
                                    val card = section.cards.firstOrNull { it.title == item.title }
                                    card?.browseId?.let { id ->
                                        dispatch(DesktopCommand.BrowseProvider(id, accountScope = owner.takeIf { it.startsWith("account_") }))
                                    }
                                }
                            },
                        )
                    }
            }
        }

        // Empty / loading / error states when feed has nothing yet.
        if (gallery == null && readySections.isEmpty()) {
            when (feed) {
                PageState.Loading -> softItem(key = "podcasts-loading") {
                    RiffText("Loading podcasts…", style = RiffRedesignPodcasts.insideAtStyle, color = RiffColors.muted, tracked = false, modifier = Modifier.padding(top = RiffRedesignPodcasts.shelfTop))
                }
                is PageState.Failed -> softItem(key = "podcasts-failed") {
                    Box(Modifier.padding(top = RiffRedesignPodcasts.shelfTop)) {
                        RiffEmptyState(
                            icon = RiffIcons.Refresh,
                            heading = "Could not load podcasts",
                            line = feed.message,
                            button = "Retry",
                            onButton = { dispatch(DesktopCommand.LoadPublicFeed(true, genre)) },
                            alignStart = true,
                        )
                    }
                }
                else -> softItem(key = "podcasts-empty") {
                    val empty = CatalogEmpty("shows", "Search podcasts", "Try another category, or search for a show.")
                    Box(Modifier.padding(top = RiffRedesignPodcasts.shelfTop)) {
                        RiffEmptyState(
                            icon = RiffIcons.Podcasts,
                            heading = empty.heading(genre.takeUnless { it == "For you" }),
                            line = empty.line,
                            button = empty.button,
                            onButton = {
                                dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
                                dispatch(DesktopCommand.SubmitSearch("podcasts"))
                            },
                            alignStart = true,
                        )
                    }
                }
            }
        }

        // Find a podcast button at foot (.find).
        item(key = "podcasts-find") {
            val shape = RoundedCornerShape(RiffRedesignPodcasts.findCorner)
            Row(
                Modifier
                    .padding(top = RiffRedesignPodcasts.findTop)
                    .widthIn(max = RiffRedesignPodcasts.findWidth)
                    .fillMaxWidth()
                    .height(RiffRedesignPodcasts.findHeight)
                    .clip(shape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignPodcasts.findBgAlpha), shape)
                    .riffClickable(focusShape = shape, role = Role.Button, label = "Find a podcast") {
                        dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
                        dispatch(DesktopCommand.SubmitSearch("podcasts"))
                    }
                    .padding(horizontal = RiffRedesignPodcasts.findPadX)
                    .testTag("podcasts_find_link"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.findGap),
            ) {
                RiffIcon(RiffIcons.Search, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignPodcasts.findIcon))
                RiffText(
                    text = "Find a podcast",
                    style = RiffRedesignPodcasts.findStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                )
                RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignPodcasts.findIcon))
            }
        }
    }
}

@Composable
private fun PodcastShelfHead(title: String, trailing: (@Composable () -> Unit)? = null) {
    Box(
        Modifier.fillMaxWidth().height(RiffRedesignPodcasts.headHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        trailing?.let { Box(Modifier.align(Alignment.CenterEnd)) { it() } }
        RiffText(
            text = title,
            style = RiffRedesignPodcasts.headStyle,
            color = RiffColors.white,
            tracked = false,
            isHeading = true,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(RiffRedesignPodcasts.headBottom))
}

@Composable
private fun PodcastEpisodeCarousel(
    episodes: List<Episode>,
    frontIndex: Int,
    heardFraction: Float,
    showIconUrl: String?,
    metaOverride: String?,
    owner: String,
    onFrontChange: (Int) -> Unit,
    onPlay: () -> Unit,
) {
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val count = episodes.size
    if (count == 0) return
    val centerIdx = frontIndex.mod(count)
    val front = episodes[centerIdx]
    val shape = RoundedCornerShape(RiffRedesignPodcasts.epCorner)
    // G10 (23 December 2026): the cards move with the hand. Past half a card's distance the next episode takes the front and
    // the offset is carried over, so nothing jumps; let go, they settle. The handler reads the episode now in front.
    val slide = remember { Animatable(0f) }
    val slideScope = rememberCoroutineScope()
    val slideMotion = LocalMotionPolicy.current
    val nowFront by rememberUpdatedState(frontIndex)
    val nowChange by rememberUpdatedState(onFrontChange)
    val cardStep = with(density) { RiffRedesignPodcasts.nearOffsetX.dp.toPx() }
    fun step(by: Int) {
        nowChange(nowFront + by)
        slideScope.launch {
            if (slideMotion.reduced) slide.snapTo(0f)
            else { slide.snapTo((slide.value + by * cardStep).coerceIn(-2f * cardStep, 2f * cardStep)); slide.animateTo(0f, GlassMotion.settle(slideMotion)) }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignPodcasts.stageTop),
    ) {
        val wide = maxWidth >= RiffRedesignPodcasts.wideBreakpoint
        val stageH = if (wide) RiffRedesignPodcasts.stageHeight else RiffRedesignPodcasts.stageCompactHeight
        val frontW = if (wide) RiffRedesignPodcasts.frontWidth else maxWidth.coerceAtMost(RiffRedesignPodcasts.frontWidth)
        val frontH = if (wide) RiffRedesignPodcasts.frontHeight else stageH

        Box(
            Modifier
                .fillMaxWidth()
                .height(stageH)
                .pointerInput(count, cardStep) {
                    var dragged = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = slide.value },
                        onDragEnd = { slideScope.launch { slide.animateTo(0f, GlassMotion.settle(slideMotion)) } },
                        onDragCancel = { slideScope.launch { slide.animateTo(0f, GlassMotion.settle(slideMotion)) } },
                        onHorizontalDrag = { change, delta ->
                            change.consume()
                            dragged += delta
                            if (count > 1 && dragged <= -cardStep / 2f) { nowChange(nowFront + 1); dragged += cardStep }
                            else if (count > 1 && dragged >= cardStep / 2f) { nowChange(nowFront - 1); dragged -= cardStep }
                            val to = dragged
                            slideScope.launch { slide.snapTo(to) }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (wide && count > 1) {
                val slots = listOf(
                    Triple(-2, RiffRedesignPodcasts.farWidth to RiffRedesignPodcasts.farHeight, Triple(-RiffRedesignPodcasts.farOffsetX, -RiffRedesignPodcasts.farRotateDeg, RiffRedesignPodcasts.farDimAlpha)),
                    Triple(2, RiffRedesignPodcasts.farWidth to RiffRedesignPodcasts.farHeight, Triple(RiffRedesignPodcasts.farOffsetX, RiffRedesignPodcasts.farRotateDeg, RiffRedesignPodcasts.farDimAlpha)),
                    Triple(-1, RiffRedesignPodcasts.nearWidth to RiffRedesignPodcasts.nearHeight, Triple(-RiffRedesignPodcasts.nearOffsetX, -RiffRedesignPodcasts.nearRotateDeg, RiffRedesignPodcasts.nearDimAlpha)),
                    Triple(1, RiffRedesignPodcasts.nearWidth to RiffRedesignPodcasts.nearHeight, Triple(RiffRedesignPodcasts.nearOffsetX, RiffRedesignPodcasts.nearRotateDeg, RiffRedesignPodcasts.nearDimAlpha)),
                )
                slots.forEach { (offset, dims, transform) ->
                    val ep = episodes[(centerIdx + offset).mod(count)]
                    val song = remember(ep, owner) { ep.card().song(owner) }
                    val z = if (abs(offset) == 1) 2f else 1f
                    Box(
                        Modifier
                            .zIndex(z)
                            .size(dims.first, dims.second)
                            .graphicsLayer {
                                translationX = transform.first * density.density + slide.value
                                rotationY = transform.second
                                cameraDistance = RiffRedesignPodcasts.stageCameraDistance * density.density
                            }
                            .clip(shape)
                            .background(RiffPageColour.slot)
                            .riffClickable(focusShape = shape, role = Role.Button, label = ep.title) {
                                step(offset)
                            },
                    ) {
                        Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 256))
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = transform.third)))
                    }
                }
            }

            // Front episode card (.ep.f).
            val frontSong = remember(front, owner) { front.card().song(owner) }
            val showIconTrack = remember(showIconUrl, front.show, owner) {
                showIconUrl?.let { EmptyDesktopTrack.copy(id = "showicon:${front.id}", title = front.show, artworkUrl = it, scope = owner) }
            }
            val metaText = metaOverride ?: listOf(
                episodeSpan(front.seconds).takeIf { front.seconds > 0 },
                front.age,
            ).filterNotNull().filter { it.isNotBlank() }.joinToString(" \u00b7 ")

            Box(
                Modifier
                    .zIndex(3f)
                    .size(frontW, frontH)
                    .graphicsLayer { translationX = slide.value }
                    .shadow(RiffRedesignPodcasts.epShadow, shape)
                    .clip(shape)
                    .background(RiffPageColour.slot)
                    .riffClickable(focusShape = shape, role = Role.Button, label = front.title, onClick = onPlay)
                    .testTag("stage_front"),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(frontSong, requestPixels = 512))
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(RiffRedesignPodcasts.epScrimHeightFraction)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = RiffRedesignPodcasts.epScrimBottomAlpha)),
                            ),
                        ),
                )
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = RiffRedesignPodcasts.epPadX, bottom = RiffRedesignPodcasts.epWhoBottom),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.epWhoGap),
                ) {
                    if (showIconTrack != null) {
                        Box(
                            Modifier
                                .size(RiffRedesignPodcasts.epShowIconSize)
                                .clip(RoundedCornerShape(RiffRedesignPodcasts.epShowIconCorner))
                                .background(RiffPageColour.slot),
                        ) {
                            Box(Modifier.fillMaxSize().trackArtwork(showIconTrack, requestPixels = 128))
                        }
                    }
                    RiffText(front.show, style = RiffRedesignPodcasts.epWhoStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                }
                RiffText(
                    text = front.title,
                    style = RiffRedesignPodcasts.epTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = RiffRedesignPodcasts.epPadX, end = RiffRedesignPodcasts.epPadX, bottom = RiffRedesignPodcasts.epTitleBottom),
                )
                if (metaText.isNotBlank()) {
                    RiffText(
                        text = metaText,
                        style = RiffRedesignPodcasts.epMetaStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignPodcasts.epMetaAlpha),
                        tracked = false,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = RiffRedesignPodcasts.epPadX, bottom = RiffRedesignPodcasts.epMetaBottom),
                    )
                }
                if (heardFraction > 0f) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(heardFraction.coerceIn(0f, 1f))
                            .height(RiffRedesignPodcasts.epHeardHeight)
                            .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun PodcastFilmStrip(
    episode: Episode,
    chapters: List<Chapter>,
    chapterFractionsOverride: List<Float>?,
    frameUrlsOverride: List<String>?,
    look: Long,
    owner: String,
    onLook: (Long) -> Unit,
    onSeek: (Long) -> Unit,
) {
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val bleedPx = with(density) { RiffRedesignPodcasts.filmBleedX.roundToPx() }
    var widthPx by remember { mutableFloatStateOf(1f) }
    var draggedTo by remember { mutableLongStateOf(look) }
    val length = episode.lengthMs
    val fallbackSong = remember(episode, owner) { episode.card().song(owner) }
    val chapterFractions = remember(chapters, length, chapterFractionsOverride) {
        chapterFractionsOverride ?: if (length > 0L) {
            chapters.drop(1).map { (it.startMs.toFloat() / length).coerceIn(0f, 1f) }
        } else emptyList()
    }

    Box(
        Modifier
            .padding(top = RiffRedesignPodcasts.filmTop)
            .layout { measurable, constraints ->
                val expandedWidth = (constraints.maxWidth + bleedPx * 2).coerceAtLeast(0)
                val placeable = measurable.measure(
                    constraints.copy(minWidth = expandedWidth, maxWidth = expandedWidth),
                )
                layout(constraints.maxWidth, placeable.height) {
                    placeable.place(-bleedPx, 0)
                }
            }
            .height(RiffRedesignPodcasts.filmHeight)
            .clip(RoundedCornerShape(RiffDesktop.zero))
            .background(RiffRedesignPodcasts.filmBg)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(episode.id, length) {
                detectHorizontalDragGestures(
                    onDragStart = { draggedTo = look },
                    onDragEnd = { if (length > 0L) onSeek(draggedTo.coerceIn(0L, (length - 1000L).coerceAtLeast(0L))) },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        if (length > 0L) {
                            draggedTo = (draggedTo + (amount / widthPx * length).toLong()).coerceIn(0L, length)
                            onLook(draggedTo)
                        }
                    },
                )
            }
            .pointerInput(episode.id, length) {
                detectTapGestures { offset ->
                    if (length > 0L) onSeek((offset.x / widthPx * length).toLong().coerceIn(0L, length))
                }
            }
            .testTag("film_strip"),
    ) {
        // Film frames row.
        val frames = frameUrlsOverride?.takeIf { it.isNotEmpty() }
        if (frames == null) {
            // Lag audit (11 December 2026): with no chapter frames, all 18 frames are the episode's cover, so it is loaded
            // once at the frame's size and drawn 18 times in one canvas instead of by 18 cover loaders.
            val cover = rememberTrackArtworkBitmap(fallbackSong, requestPixels = RiffRedesignPodcasts.filmFallbackPixels)
            Canvas(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(top = RiffRedesignPodcasts.filmHolesBand)
                    .height(RiffRedesignPodcasts.filmFrameHeight),
            ) {
                val frameW = RiffRedesignPodcasts.filmFrameWidth.toPx()
                val frameH = RiffRedesignPodcasts.filmFrameHeight.toPx()
                val step = frameW + RiffRedesignPodcasts.filmFrameGap.toPx()
                val start = RiffRedesignPodcasts.filmFrameStartOffset.toPx()
                val dim = Color.Black.copy(alpha = RiffRedesignPodcasts.filmFrameDimAlpha)
                val image = cover
                // The cover is cropped to the frame's shape from its centre, as trackArtwork does.
                val srcSize = image?.let { img ->
                    val scale = maxOf(frameW / img.width, frameH / img.height)
                    androidx.compose.ui.unit.IntSize((frameW / scale).toInt().coerceIn(1, img.width), (frameH / scale).toInt().coerceIn(1, img.height))
                }
                val srcOffset = if (image != null && srcSize != null)
                    androidx.compose.ui.unit.IntOffset((image.width - srcSize.width) / 2, (image.height - srcSize.height) / 2) else null
                repeat(RiffRedesignPodcasts.filmFallbackFrames) { index ->
                    val left = start + index * step
                    if (left > size.width) return@repeat
                    if (image != null && srcSize != null && srcOffset != null) {
                        drawImage(image, srcOffset, srcSize, androidx.compose.ui.unit.IntOffset(left.toInt(), 0),
                            androidx.compose.ui.unit.IntSize(frameW.toInt(), frameH.toInt()))
                    } else {
                        drawRect(RiffPageColour.slot, androidx.compose.ui.geometry.Offset(left, 0f), androidx.compose.ui.geometry.Size(frameW, frameH))
                    }
                    drawRect(dim, androidx.compose.ui.geometry.Offset(left, 0f), androidx.compose.ui.geometry.Size(frameW, frameH))
                }
            }
        } else Row(
            Modifier
                .align(Alignment.TopStart)
                .wrapContentWidth(unbounded = true, align = Alignment.Start)
                .offset(x = RiffRedesignPodcasts.filmFrameStartOffset, y = RiffRedesignPodcasts.filmHolesBand),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.filmFrameGap),
        ) {
            repeat(frames.size) { i ->
                val track = remember(frames, i, fallbackSong, owner) {
                    val url = frames.getOrNull(i)
                    if (url != null) EmptyDesktopTrack.copy(id = "film-$i", title = "Frame $i", artworkUrl = url, scope = owner)
                    else fallbackSong
                }
                Box(Modifier.size(RiffRedesignPodcasts.filmFrameWidth, RiffRedesignPodcasts.filmFrameHeight)) {
                    Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 256))
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = RiffRedesignPodcasts.filmFrameDimAlpha)))
                }
            }
        }

        // Dimmed past half.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = RiffRedesignPodcasts.filmHolesBand)
                .fillMaxWidth(RiffRedesignPodcasts.halfFraction)
                .height(RiffRedesignPodcasts.filmFrameHeight)
                .background(Color.Black.copy(alpha = RiffRedesignPodcasts.filmPastDimAlpha)),
        )

        // Top/bottom sprocket holes, chapter ticks, and center pink needle.
        Canvas(Modifier.fillMaxSize()) {
            val holeColor = RiffColors.white.copy(alpha = RiffRedesignPodcasts.filmHoleAlpha)
            val pitch = RiffRedesignPodcasts.filmHolePitch.toPx()
            val holeW = RiffRedesignPodcasts.filmHoleWidth.toPx()
            val holeH = RiffRedesignPodcasts.filmHoleHeight.toPx()
            val holeOffX = RiffRedesignPodcasts.filmHoleOffsetX.toPx()
            val holeOffY = RiffRedesignPodcasts.filmHoleOffsetY.toPx()
            val topBand = RiffRedesignPodcasts.filmHolesBand.toPx()
            var x = holeOffX
            while (x < size.width) {
                drawRect(holeColor, Offset(x, holeOffY), Size(holeW, holeH))
                drawRect(holeColor, Offset(x, size.height - topBand + holeOffY), Size(holeW, holeH))
                x += pitch
            }
            val chapW = RiffRedesignPodcasts.filmChapterWidth.toPx()
            chapterFractions.forEach { f ->
                drawRect(RiffColors.white, Offset(f * size.width, RiffOpacity.transparent), Size(chapW, topBand))
            }
            val mid = size.width / 2f
            val glowW = RiffRedesignPodcasts.filmNeedleGlowWidth.toPx()
            val needleW = RiffRedesignPodcasts.filmNeedleWidth.toPx()
            drawRect(accent.copy(alpha = RiffRedesignPodcasts.filmNeedleGlowAlpha), Offset(mid - glowW / 2f, RiffOpacity.transparent), Size(glowW, size.height))
            drawRect(accent, Offset(mid - needleW / 2f, RiffOpacity.transparent), Size(needleW, size.height))
        }
    }
}

@Composable
private fun PodcastInsideControls(
    episode: Episode,
    chapters: List<Chapter>,
    look: Long,
    place: EpisodePlace?,
    momentTimeOverride: String?,
    momentRestOverride: String?,
    onFromStart: () -> Unit,
    onWatch: () -> Unit,
    onListen: () -> Unit,
) {
    val activeMs = look.takeIf { it > 0L } ?: place?.placeMs ?: 0L
    val timeText = momentTimeOverride ?: episodeClock(activeMs)
    val restText = momentRestOverride ?: run {
        val chap = chapterFor(chapters, activeMs)?.title
        val leftMs = (episode.lengthMs - activeMs).coerceAtLeast(0L)
        val leftLabel = if (episode.lengthMs > 0L) "${episodeSpan((leftMs / 1000L).toInt())} left" else null
        listOfNotNull(chap?.takeIf { it.isNotBlank() }, leftLabel).joinToString(" \u00b7 ")
    }
    val annotated = remember(timeText, restText) {
        buildAnnotatedString {
            if (timeText.isNotBlank()) {
                withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) {
                    append(timeText)
                }
                if (restText.isNotBlank()) append(" \u00b7 ")
            }
            append(restText)
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignPodcasts.insideTop),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.insideGap),
    ) {
        RiffText(
            text = annotated,
            style = RiffRedesignPodcasts.insideAtStyle,
            color = RiffColors.muted,
            tracked = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction).testTag("stage_moment"),
        )
        PodcastActionPill("From the start", RiffIcons.Previous, pink = false, onClick = onFromStart)
        PodcastActionPill("Watch", RiffIcons.TwoToneTv, pink = false, onClick = onWatch, modifier = Modifier.testTag("stage_watch"))
        PodcastActionPill("Listen", RiffIcons.Headphones, pink = true, onClick = onListen, modifier = Modifier.testTag("stage_listen"))
    }
}

@Composable
private fun PodcastActionPill(
    label: String,
    icon: ImageVector,
    pink: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignPodcasts.btnCorner)
    val bg = if (pink) accent else RiffColors.white.copy(alpha = RiffRedesignPodcasts.watchBtnBgAlpha)
    val fg = if (pink) Color.Black else RiffColors.white
    Row(
        modifier
            .height(RiffRedesignPodcasts.btnHeight)
            .clip(shape)
            .background(bg, shape)
            .then(
                if (!pink) Modifier.border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignPodcasts.watchBtnRimAlpha), shape)
                else Modifier,
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = label, onClick = onClick)
            .padding(start = RiffRedesignPodcasts.btnStartPad, end = RiffRedesignPodcasts.btnEndPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.btnGap),
    ) {
        RiffIcon(icon, tint = fg, modifier = Modifier.size(RiffRedesignPodcasts.btnIcon))
        RiffText(label, style = RiffRedesignPodcasts.btnStyle, color = fg, tracked = false, maxLines = 1)
    }
}

@Composable
private fun PodcastEpisodeRowsGrid(
    items: List<PodcastEpisodeRowData>,
    owner: String,
    onClick: (PodcastEpisodeRowData) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = when {
            maxWidth < RiffRedesignSeeAll.gridNarrowBreakpoint -> 1
            maxWidth < RiffRedesignPodcasts.wideBreakpoint -> 2
            else -> 3
        }
        val rows = (items.size + cols - 1) / cols
        Column(Modifier.fillMaxWidth()) {
            repeat(rows) { r ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.rows3ColGap),
                ) {
                    repeat(cols) { c ->
                        val item = items.getOrNull(r * cols + c)
                        if (item != null) {
                            PodcastEpisodeRow(
                                item = item,
                                owner = owner,
                                showLengthBar = false,
                                rowHeight = RiffRedesignPodcasts.erowHeight,
                                onClick = { onClick(item) },
                                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                            )
                        } else {
                            Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastEpisodeRow(
    item: PodcastEpisodeRowData,
    owner: String,
    showLengthBar: Boolean,
    rowHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val thumbShape = RoundedCornerShape(RiffRedesignPodcasts.thumbCorner)
    val track = remember(item.id, item.artworkUrl, owner) {
        EmptyDesktopTrack.copy(id = item.id, title = item.title, artworkUrl = item.artworkUrl, scope = owner)
    }
    Row(
        modifier
            .height(rowHeight)
            .riffClickable(role = Role.Button, label = item.title, onClick = onClick)
            .testTag("carry_on_item"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.erowGap),
    ) {
        Box(
            Modifier
                .size(RiffRedesignPodcasts.thumbWidth, RiffRedesignPodcasts.thumbHeight)
                .clip(thumbShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 256))
            val showThumbBar = if (showLengthBar) item.heardFraction >= RiffRedesignPodcasts.finishedHeardThreshold else item.heardFraction > 0f
            if (showThumbBar) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(item.heardFraction.coerceIn(0f, 1f))
                        .height(RiffRedesignPodcasts.epHeardHeight)
                        .background(accent),
                )
            }
        }
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = item.title,
                style = RiffRedesignPodcasts.erowTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignPodcasts.erowSubTop))
                RiffText(
                    text = item.subtitle,
                    style = RiffRedesignPodcasts.erowSubStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showLengthBar) {
                val barShape = RoundedCornerShape(RiffRedesignPodcasts.lenBarCorner)
                Box(
                    Modifier
                        .padding(top = RiffRedesignPodcasts.lenBarTop)
                        .fillMaxWidth(item.lengthShare.coerceIn(RiffRedesignPodcasts.minLengthShare, RiffRedesignShell.fullFraction))
                        .height(RiffRedesignPodcasts.lenBarHeight)
                        .clip(barShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignPodcasts.lenBarTrackAlpha), barShape),
                ) {
                    if (item.heardFraction > 0f) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(item.heardFraction.coerceIn(0f, 1f)).background(accent))
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastTimeRulerSection(
    episodes: List<Episode>,
    places: Map<String, EpisodePlace>,
    initialMinutes: Int,
    overrideLengthsMin: List<Int>?,
    overrideFits: List<PodcastEpisodeRowData>?,
    owner: String,
    onPlay: (Episode) -> Unit,
) {
    val accent = LocalAccent.current
    var minutes by remember(initialMinutes) { mutableIntStateOf(initialMinutes.coerceIn(5, 120)) }
    val lengthsMin = remember(episodes, overrideLengthsMin) {
        overrideLengthsMin ?: episodes.mapNotNull { ep -> (ep.seconds / 60).takeIf { it in 1..120 } }
    }
    val fitRows = remember(episodes, places, minutes, overrideFits) {
        if (overrideFits != null && minutes == initialMinutes) overrideFits
        else rulerPicks(episodes, minutes, 3).map { ep ->
            val p = places[ep.id]
            val sub = listOf(ep.show, episodeSpan(ep.seconds).takeIf { ep.seconds > 0 }).filterNotNull().joinToString(" \u00b7 ")
            PodcastEpisodeRowData(ep.id, ep.title, sub, ep.picture, p?.part ?: 0f, episode = ep)
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = RiffRedesignPodcasts.shelfTop).testTag("podcast_ruler")) {
        PodcastShelfHead("How long have you got?")
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.rulerGap),
        ) {
            Row(
                Modifier.width(RiffRedesignPodcasts.rulerNumWidth),
                verticalAlignment = Alignment.Bottom,
            ) {
                RiffText(
                    text = minutes.toString(),
                    style = RiffRedesignPodcasts.rulerNumStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.testTag("ruler_minutes"),
                )
                Spacer(Modifier.width(RiffRedesignPodcasts.rulerUnitGap))
                RiffText(
                    text = "min",
                    style = RiffRedesignPodcasts.rulerUnitStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = RiffRedesignPodcasts.lenBarTop),
                )
            }

            BoxWithConstraints(
                Modifier
                    .weight(RiffRedesignShell.fullFraction)
                    .height(RiffRedesignPodcasts.rulerHeight)
                    .claimWheel()
                    // Owner's bug round, 10 December 2026 (PC5): a drag rounded each small move to whole minutes, so a slow
                    // drag stuck; the needle now follows the pointer, and the mouse wheel steps it by five minutes.
                    .pointerInput(Unit) {
                        fun at(x: Float) = (x / size.width.coerceAtLeast(1) * 120f).roundToInt().coerceIn(5, 120)
                        detectHorizontalDragGestures(onDragStart = { minutes = at(it.x) }) { change, _ ->
                            change.consume()
                            minutes = at(change.position.x)
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            minutes = (offset.x / size.width.coerceAtLeast(1) * 120f).roundToInt().coerceIn(5, 120)
                        }
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type != androidx.compose.ui.input.pointer.PointerEventType.Scroll) continue
                                val delta = event.changes.firstOrNull()?.scrollDelta ?: continue
                                val step = if (delta.y != 0f) delta.y else delta.x
                                if (step == 0f) continue
                                minutes = (minutes + if (step > 0f) 5 else -5).coerceIn(5, 120)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                    .testTag("ruler"),
            ) {
                val rulerW = maxWidth
                Canvas(Modifier.fillMaxSize()) {
                    val tickBottomY = size.height - RiffRedesignPodcasts.rulerTickBottom.toPx()
                    val minorH = RiffRedesignPodcasts.rulerMinorTick.toPx()
                    val majorH = RiffRedesignPodcasts.rulerMajorTick.toPx()
                    val tickColor = RiffColors.white.copy(alpha = RiffRedesignPodcasts.rulerTickAlpha)
                    for (m in 0..120 step 5) {
                        val x = (m / 120f) * size.width
                        val h = if (m % 15 == 0) majorH else minorH
                        drawRect(tickColor, Offset(x, tickBottomY - h), Size(1f, h))
                    }
                    val markBottomY = size.height - RiffRedesignPodcasts.rulerMarkBottom.toPx()
                    val markW = RiffRedesignPodcasts.rulerMarkWidth.toPx()
                    val markR = CornerRadius(RiffRedesignPodcasts.rulerMarkCorner.toPx())
                    val shortH = RiffRedesignPodcasts.rulerMarkShort.toPx()
                    val tallH = RiffRedesignPodcasts.rulerMarkTall.toPx()
                    val offColor = RiffColors.white.copy(alpha = RiffRedesignPodcasts.rulerMarkOffAlpha)
                    lengthsMin.forEach { l ->
                        val up = l <= minutes && l >= minutes - 12
                        val x = (l / 120f) * size.width - markW / 2f
                        val h = if (up) tallH else shortH
                        drawRoundRect(if (up) accent else offColor, Offset(x, markBottomY - h), Size(markW, h), markR)
                    }
                    val atX = (minutes / 120f) * size.width
                    val fillH = RiffRedesignPodcasts.rulerFillHeight.toPx()
                    drawRect(accent, Offset(RiffOpacity.transparent, tickBottomY - fillH), Size(atX, fillH))
                    val needleW = RiffRedesignPodcasts.rulerNeedleWidth.toPx()
                    val needleR = CornerRadius(RiffRedesignPodcasts.rulerNeedleCorner.toPx())
                    val needleTop = -RiffRedesignPodcasts.rulerNeedleTopOverhang.toPx()
                    val needleBottom = size.height - RiffRedesignPodcasts.rulerNeedleBottom.toPx()
                    drawRoundRect(RiffColors.white, Offset(atX - needleW / 2f, needleTop), Size(needleW, needleBottom - needleTop), needleR)
                }
                // Labels every 15 minutes along the bottom, centered on their tick (.lab transform: translateX(-50%)).
                for (m in 0..120 step 15) {
                    val label = if (m < 60) "$m min" else {
                        val h = m / 60
                        val rem = m % 60
                        if (rem == 0) "$h h" else "$h h $rem"
                    }
                    val frac = m / 120f
                    RiffText(
                        text = label,
                        style = RiffRedesignPodcasts.rulerLabelStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints.copy(minWidth = 0))
                                val parentWidthPx = rulerW.toPx()
                                val cx = (parentWidthPx * frac).roundToInt()
                                layout(0, placeable.height) {
                                    placeable.place(cx - placeable.width / 2, 0)
                                }
                            },
                    )
                }
            }
        }
        if (fitRows.isNotEmpty()) {
            Spacer(Modifier.height(RiffRedesignPodcasts.rulerFitTop))
            PodcastEpisodeRowsGrid(
                items = fitRows,
                owner = owner,
                onClick = { item -> item.episode?.let(onPlay) },
            )
        }
    }
}

@Composable
private fun PodcastShowsFlowSection(
    heading: String = "Shows",
    shows: List<PodcastShowTile>,
    initialCenter: Int,
    owner: String,
    onOpenShow: (PodcastShowTile) -> Unit,
) {
    if (shows.isEmpty()) return
    var center by remember(shows, initialCenter) { mutableIntStateOf(initialCenter.coerceIn(0, shows.lastIndex)) }
    val density = LocalDensity.current
    val shape = RoundedCornerShape(RiffRedesignPodcasts.flowCorner)
    val active = shows[center.coerceIn(0, shows.lastIndex)]

    Column(Modifier.fillMaxWidth().padding(top = RiffRedesignPodcasts.shelfTop).testTag("podcasts_shows_flow")) {
        PodcastShelfHead(heading) {
            if (shows.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffPageArrow(false, "Previous show") { center = (center - 1).mod(shows.size) }
                RiffPageArrow(true, "Next show") { center = (center + 1).mod(shows.size) }
            }
        }
        Box(
            Modifier.fillMaxWidth().height(RiffRedesignPodcasts.flowHeight),
            contentAlignment = Alignment.TopCenter,
        ) {
            val sideSpecs = listOf(
                Triple(-4, RiffRedesignPodcasts.flowStep4Size, RiffRedesignPodcasts.flowStep4DimAlpha),
                Triple(4, RiffRedesignPodcasts.flowStep4Size, RiffRedesignPodcasts.flowStep4DimAlpha),
                Triple(-3, RiffRedesignPodcasts.flowStep3Size, RiffRedesignPodcasts.flowStep3DimAlpha),
                Triple(3, RiffRedesignPodcasts.flowStep3Size, RiffRedesignPodcasts.flowStep3DimAlpha),
                Triple(-2, RiffRedesignPodcasts.flowStep2Size, RiffRedesignPodcasts.flowStep2DimAlpha),
                Triple(2, RiffRedesignPodcasts.flowStep2Size, RiffRedesignPodcasts.flowStep2DimAlpha),
                Triple(-1, RiffRedesignPodcasts.flowStep1Size, RiffRedesignPodcasts.flowStep1DimAlpha),
                Triple(1, RiffRedesignPodcasts.flowStep1Size, RiffRedesignPodcasts.flowStep1DimAlpha),
            )
            if (shows.size > 1) {
                sideSpecs.forEach { (o, sz, dimAlpha) ->
                    val idx = (center + o).mod(shows.size)
                    val tile = shows[idx]
                    val track = remember(tile, owner) { EmptyDesktopTrack.copy(id = "show:${tile.id}:$o", title = tile.title, artworkUrl = tile.artworkUrl, scope = owner) }
                    val topOffset = (RiffRedesignPodcasts.flowCenterSize - sz) / 2
                    val tx = o * RiffRedesignPodcasts.flowStepX + sign(o.toFloat()) * RiffRedesignPodcasts.flowExtraOffsetX
                    Box(
                        Modifier
                            .zIndex((5 - abs(o)).toFloat())
                            .padding(top = topOffset)
                            .size(sz)
                            .graphicsLayer {
                                translationX = tx * density.density
                                rotationY = sign(o.toFloat()) * RiffRedesignPodcasts.flowRotateDeg
                                cameraDistance = RiffRedesignPodcasts.flowCameraDistance * density.density
                            }
                            .clip(shape)
                            .background(RiffPageColour.slot)
                            .riffClickable(focusShape = shape, role = Role.Button, label = tile.title) { center = idx },
                    ) {
                        Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 256))
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dimAlpha)))
                    }
                }
            }

            // Center show tile.
            val centerTrack = remember(active, owner) { EmptyDesktopTrack.copy(id = "show-center:${active.id}", title = active.title, artworkUrl = active.artworkUrl, scope = owner) }
            Box(
                Modifier
                    .zIndex(5f)
                    .size(RiffRedesignPodcasts.flowCenterSize)
                    .shadow(RiffRedesignPodcasts.flowShadow, shape)
                    .clip(shape)
                    .background(RiffPageColour.slot)
                    .riffClickable(focusShape = shape, role = Role.Button, label = active.title) { onOpenShow(active) }
                    .testTag("podcast_show_center"),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(centerTrack, requestPixels = 512))
            }

            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = RiffRedesignPodcasts.flowNameTop)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RiffText(active.title, style = RiffRedesignPodcasts.flowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1, textAlign = TextAlign.Center)
                if (active.subtitle.isNotBlank()) {
                    RiffText(active.subtitle, style = RiffRedesignPodcasts.erowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun PodcastWideShelfSection(
    title: String,
    items: List<PodcastWideEpisode>,
    owner: String,
    onClick: (PodcastWideEpisode) -> Unit,
) {
    val accent = LocalAccent.current
    val picShape = RoundedCornerShape(RiffRedesignPodcasts.wideCorner)
    val lenShape = RoundedCornerShape(RiffRedesignPodcasts.wideLenCorner)
    Column(Modifier.fillMaxWidth().padding(top = RiffRedesignPodcasts.shelfTop)) {
        // Lag audit (11 December 2026): a lazy row, so episodes off to the side are neither built nor their covers
        // fetched on Podcasts' first visit.
        val rowScroll = rememberLazyListState()
        PodcastShelfHead(title) { ScrollRowArrows(rowScroll, title) }
        RiffLazyRow(
            Modifier.fillMaxWidth(),
            state = rowScroll,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.widesGap),
            scrollbar = false,
        ) {
            items(items) { item ->
                val track = remember(item, owner) { EmptyDesktopTrack.copy(id = item.id, title = item.title, artworkUrl = item.artworkUrl, scope = owner) }
                Column(
                    Modifier
                        .width(RiffRedesignPodcasts.wideWidth)
                        .riffClickable(focusShape = picShape, role = Role.Button, label = item.title) { onClick(item) },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(RiffRedesignPodcasts.widePicHeight)
                            .clip(picShape)
                            .background(RiffPageColour.slot),
                    ) {
                        Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 256))
                        if (item.lengthLabel.isNotBlank()) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(RiffRedesignPodcasts.wideLenInset)
                                    .clip(lenShape)
                                    .background(Color.Black.copy(alpha = RiffRedesignPodcasts.wideLenBgAlpha), lenShape)
                                    .padding(horizontal = RiffRedesignPodcasts.wideLenPadX, vertical = RiffRedesignPodcasts.wideLenPadY),
                            ) {
                                RiffText(item.lengthLabel, style = RiffRedesignPodcasts.wideLenStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                            }
                        }
                        if (item.heardFraction > 0f) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth(item.heardFraction.coerceIn(0f, 1f))
                                    .height(RiffRedesignPodcasts.epHeardHeight)
                                    .background(accent),
                            )
                        }
                    }
                    Spacer(Modifier.height(RiffRedesignPodcasts.wideTitleTop))
                    RiffText(item.title, style = RiffRedesignPodcasts.erowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.show.isNotBlank()) {
                        Spacer(Modifier.height(RiffRedesignPodcasts.wideSubTop))
                        RiffText(item.show, style = RiffRedesignPodcasts.erowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastRedesignShowPage(
    state: PodcastShowViewState,
    owner: String,
    onBack: () -> Unit,
    onListen: (Episode) -> Unit,
    onWatch: (Episode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val listState = rememberRiffLazyListState()
    var bioExpanded by remember(state.title) { mutableStateOf(false) }
    val coverShape = RoundedCornerShape(RiffRedesignPodcasts.showCoverCorner)
    val newestShape = RoundedCornerShape(RiffRedesignPodcasts.newestCorner)
    val coverTrack = remember(state.title, state.coverUrl, owner) {
        EmptyDesktopTrack.copy(id = "showcover:${state.title}", title = state.title, artworkUrl = state.coverUrl, scope = owner)
    }
    val newestTrack = remember(state.newestTitle, state.newestArtUrl, owner) {
        EmptyDesktopTrack.copy(id = "shownewest:${state.newestTitle}", title = state.newestTitle, artworkUrl = state.newestArtUrl, scope = owner)
    }

    BoxWithConstraints(modifier.fillMaxSize().testTag("podcast_show_page")) {
        val wide = maxWidth >= RiffRedesignPodcasts.wideBreakpoint
        RiffLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = RiffRedesignPodcasts.bottomClearance),
        ) {
            item(key = "show-head") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = RiffRedesignPodcasts.showHeadTop),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.showHeadGap),
                ) {
                    Box(
                        Modifier
                            .size(RiffRedesignPodcasts.showCoverSize)
                            .shadow(RiffRedesignPodcasts.showCoverShadow, coverShape)
                            .clip(coverShape)
                            .background(RiffPageColour.slot),
                    ) {
                        Box(Modifier.fillMaxSize().trackArtwork(coverTrack, requestPixels = 512))
                    }
                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        RiffText(
                            text = state.title,
                            style = RiffRedesignPodcasts.showTitleStyle,
                            color = RiffColors.white,
                            tracked = false,
                            isPageTitle = true,
                            maxLines = 2,
                            modifier = Modifier.pageTitleFocus(),
                        )
                        if (state.byline.isNotBlank()) {
                            Spacer(Modifier.height(RiffRedesignPodcasts.showByTop))
                            RiffText(
                                text = state.byline,
                                style = RiffRedesignPodcasts.showByStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignPodcasts.epMetaAlpha),
                                tracked = false,
                                maxLines = 1,
                            )
                        }
                        if (state.about.isNotBlank()) {
                            Spacer(Modifier.height(RiffRedesignPodcasts.showAboutTop))
                            val annotated = remember(state.about, bioExpanded) {
                                buildAnnotatedString {
                                    append(state.about)
                                    if (!bioExpanded) {
                                        append(" ")
                                        withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) {
                                            append("More")
                                        }
                                    }
                                }
                            }
                            RiffText(
                                text = annotated,
                                style = RiffRedesignPodcasts.showAboutStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignPodcasts.showAboutAlpha),
                                tracked = false,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 3,
                                modifier = Modifier
                                    .widthIn(max = RiffRedesignPodcasts.showAboutMaxWidth)
                                    .clickable(role = Role.Button, onClickLabel = "Toggle description") { bioExpanded = !bioExpanded },
                            )
                        }
                    }
                }
            }

            softItem(key = "show-body") {
                val newestBlock: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(RiffRedesignPodcasts.newestPicHeight)
                                .clip(newestShape)
                                .background(RiffPageColour.slot)
                                .riffClickable(focusShape = newestShape, role = Role.Button, label = state.newestTitle) {
                                    state.newestEpisode?.let(onListen)
                                },
                        ) {
                            Box(Modifier.fillMaxSize().trackArtwork(newestTrack, requestPixels = 512))
                            if (state.newestHeardFraction > 0f) {
                                Box(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth(state.newestHeardFraction.coerceIn(0f, 1f))
                                        .height(RiffRedesignPodcasts.epHeardHeight)
                                        .background(accent),
                                )
                            }
                        }
                        Spacer(Modifier.height(RiffRedesignPodcasts.newestTitleTop))
                        RiffText(state.newestTitle, style = RiffRedesignPodcasts.newestTitleStyle, color = RiffColors.white, tracked = false, maxLines = 2)
                        if (state.newestMeta.isNotBlank()) {
                            Spacer(Modifier.height(RiffRedesignPodcasts.newestMetaTop))
                            RiffText(state.newestMeta, style = RiffRedesignPodcasts.epMetaStyle, color = RiffColors.white.copy(alpha = RiffRedesignPodcasts.epMetaAlpha), tracked = false, maxLines = 1)
                        }
                        Spacer(Modifier.height(RiffRedesignPodcasts.newestActsTop))
                        Row(horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.newestActsGap)) {
                            PodcastActionPill("Listen", RiffIcons.Headphones, pink = true, onClick = { state.newestEpisode?.let(onListen) })
                            PodcastActionPill("Watch", RiffIcons.TwoToneTv, pink = false, onClick = { state.newestEpisode?.let(onWatch) })
                        }
                    }
                }
                val listBlock: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod) {
                        PodcastShelfHead("Episodes")
                        state.episodes.forEach { epRow ->
                            PodcastEpisodeRow(
                                item = epRow,
                                owner = owner,
                                showLengthBar = true,
                                rowHeight = RiffRedesignPodcasts.erowShowHeight,
                                onClick = { epRow.episode?.let(onListen) },
                                modifier = Modifier.fillMaxWidth().testTag("show_episode"),
                            )
                        }
                    }
                }

                if (wide) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = RiffRedesignPodcasts.showBodyTop),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.showBodyGap),
                        verticalAlignment = Alignment.Top,
                    ) {
                        newestBlock(Modifier.width(RiffRedesignPodcasts.newestWidth))
                        listBlock(Modifier.weight(RiffRedesignShell.fullFraction))
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().padding(top = RiffRedesignPodcasts.showBodyTop),
                        verticalArrangement = Arrangement.spacedBy(RiffRedesignPodcasts.showBodyGap),
                    ) {
                        newestBlock(Modifier.fillMaxWidth())
                        listBlock(Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // Back button at top-start of show page (x = 140, y = 34).
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = RiffRedesignPodcasts.showBackTop)
                .size(RiffRedesignPodcasts.showBackSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = RiffRedesignPodcasts.showBackBgAlpha), CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Back", onClick = onBack)
                .testTag("podcast_show_back"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.ChevronLeft, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignPodcasts.showBackIcon))
        }
    }
}

/** The Show page's episodes from the feed: the same show id, or the same name when YouTube sent no id. */
internal fun showEpisodes(all: List<Episode>, showId: String?, show: String): List<Episode> =
    all.filter { (showId != null && it.showId == showId) || (showId == null && it.show == show) }
