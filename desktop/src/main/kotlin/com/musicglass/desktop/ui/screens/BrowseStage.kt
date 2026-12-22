package com.musicglass.desktop

import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import com.musicglass.data.PageState
import com.musicglass.data.Scopes

/** Sub-kind pill on a Mood or Genre browse page. */
internal data class BrowseSubKind(
    val label: String,
    val browseId: String? = null,
    val params: String? = null,
)

/** One card in a Mood or Genre cover shelf. */
internal data class BrowseCardItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String? = null,
    val round: Boolean = false,
    val card: ProviderHomeCard? = null,
)

/** One song in a Mood/Genre 3-column songs shelf. */
internal data class BrowseSongItem(
    val id: String,
    val title: String,
    val artist: String,
    val durationLabel: String,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val song: SongItem? = null,
)

/** One wide decade tile in a Genre's "Through the decades" shelf. */
internal data class BrowseDecadeItem(
    val decade: String,
    val tagline: String,
    val artworkUrl: String? = null,
    val browseId: String? = null,
    val params: String? = null,
)

/** Shelf layouts rendered on [BrowseStage] (`17-mood.html`). */
internal sealed interface BrowseShelf {
    val id: String
    val title: String
    val seeAllBrowseId: String?
    val seeAllParams: String?

    data class Covers(
        override val id: String,
        override val title: String,
        val items: List<BrowseCardItem>,
        val compact: Boolean = false,
        val round: Boolean = false,
        val hoveredIndex: Int = -1,
        override val seeAllBrowseId: String? = null,
        override val seeAllParams: String? = null,
    ) : BrowseShelf

    data class Songs(
        override val id: String,
        override val title: String,
        val items: List<BrowseSongItem>,
        override val seeAllBrowseId: String? = null,
        override val seeAllParams: String? = null,
    ) : BrowseShelf

    data class Decades(
        override val id: String,
        override val title: String,
        val items: List<BrowseDecadeItem>,
        override val seeAllBrowseId: String? = null,
        override val seeAllParams: String? = null,
    ) : BrowseShelf
}

/** Optional gallery override for deterministic offscreen renders (`17-mood-*`). */
internal val LocalBrowseGalleryOverride = androidx.compose.runtime.staticCompositionLocalOf<BrowseScreenState?> { null }

/** Render state for [BrowseStage]. */
internal data class BrowseScreenState(
    val title: String,
    val isGenre: Boolean,
    val tagline: String = "",
    val tone: Color,
    val fanArtworkUrls: List<String> = emptyList(),
    val subKinds: List<BrowseSubKind> = emptyList(),
    val shelves: List<BrowseShelf> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val owner: String = Scopes.GUEST,
    val onRetry: (() -> Unit)? = null,
)

/** Builds [BrowseScreenState] from the active [RouteArgs] and catalog state. */
internal fun browseScreenStateFromHost(
    args: RouteArgs,
    catalog: CatalogScreenState,
    dispatch: HostCommandSink,
): BrowseScreenState {
    val owner = catalog.request.accountScope ?: Scopes.GUEST
    val isGenre = args.browseKind.equals("genre", ignoreCase = true)
    val title = args.browseTitle?.takeIf { it.isNotBlank() } ?: catalog.title.ifBlank { if (isGenre) "Genre" else "Mood" }
    val tone = args.toneArgb?.let { Color(it.toInt()) }
        ?: if (isGenre) RiffRedesignBrowse.defaultGenreTone else RiffRedesignBrowse.defaultMoodTone
    val ready = catalog.page as? PageState.Ready<ProviderHomeCard>
    val rawSections = if (catalog.sections.isNotEmpty()) {
        catalog.sections
    } else if (ready != null && ready.items.isNotEmpty()) {
        listOf(ProviderHomeSection(title = if (isGenre) "Essential $title" else "Featured playlists", cards = ready.items))
    } else {
        emptyList()
    }
    val shelves = rawSections.mapIndexedNotNull { idx, section ->
        section.toBrowseShelf(idx, owner)
    }
    val fanArts = rawSections.flatMap { it.cards }.mapNotNull { it.artworkUrl }.distinct().take(3)
    val retry = args.browseId?.let { id ->
        { dispatch(DesktopCommand.BrowseProvider(id, params = args.browseParams, accountScope = catalog.request.accountScope)) }
    }
    return BrowseScreenState(
        title = title,
        isGenre = isGenre,
        tagline = catalog.subtitle,
        tone = tone,
        fanArtworkUrls = fanArts,
        subKinds = emptyList(),
        shelves = shelves,
        isLoading = catalog.page is PageState.Loading && shelves.isEmpty(),
        errorMessage = (catalog.page as? PageState.Failed)?.message,
        owner = owner,
        onRetry = retry,
    )
}

private fun ProviderHomeSection.toBrowseShelf(index: Int, owner: String): BrowseShelf? {
    if (cards.isEmpty()) return null
    val songCount = cards.count { it.videoId != null && !it.musicVideo && it.kind != CatalogKind.Album && it.kind != CatalogKind.Playlist }
    val allArtists = cards.all { it.kind == CatalogKind.Artist }
    val isAlbums = title.contains("new", ignoreCase = true) || cards.all { it.kind == CatalogKind.Album }
    return when {
        songCount >= (cards.size + 1) / 2 && songCount > 0 -> BrowseShelf.Songs(
            id = "browse-songs-$index",
            title = title,
            items = cards.mapIndexed { i, card ->
                val song = card.song(owner)
                BrowseSongItem(
                    id = "${card.key()}:$i",
                    title = card.title,
                    artist = card.subtitle,
                    durationLabel = card.durationMs?.takeIf { it > 0L }?.let(::formatSeeAllTrackTime).orEmpty(),
                    durationMs = card.durationMs ?: 0L,
                    artworkUrl = card.artworkUrl ?: card.videoId?.let(::providerArtworkUrl),
                    song = song,
                )
            },
            seeAllBrowseId = more?.browseId,
            seeAllParams = more?.params,
        )
        else -> BrowseShelf.Covers(
            id = "browse-covers-$index",
            title = title,
            items = cards.mapIndexed { i, card ->
                BrowseCardItem(
                    id = "${card.key()}:$i",
                    title = card.title,
                    subtitle = card.subtitle,
                    artworkUrl = card.artworkUrl ?: card.videoId?.let(::providerArtworkUrl),
                    round = allArtists || card.kind == CatalogKind.Artist,
                    card = card,
                )
            },
            compact = allArtists || isAlbums,
            round = allArtists,
            seeAllBrowseId = more?.browseId,
            seeAllParams = more?.params,
        )
    }
}

/**
 * Redesign v2 Mood and genre page (`docs/desktop/redesign-v2/17-mood.html` & `LOCKED.md` "Mood and genre pages"):
 * washes the full window in the tile's colour fading to dark ground, renders the 96/800 hero with fan of 3 covers
 * and Play mix / Shuffle actions, sub-kind pills, cover shelves, 3-column songs shelf, and Through the decades tiles.
 */
@Composable
internal fun BrowseStage(
    state: BrowseScreenState,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    ProvidePageGround(PageGroundSpec.MoodWash(state.tone))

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

    var selectedSubKind by remember(state.title) { mutableStateOf(state.subKinds.firstOrNull()?.label ?: "All") }

    val allSongs = remember(state.shelves, state.owner) {
        state.shelves.flatMap { shelf ->
            when (shelf) {
                is BrowseShelf.Songs -> shelf.items.mapNotNull { it.song }
                is BrowseShelf.Covers -> shelf.items.mapNotNull { item -> item.card?.takeIf { it.videoId != null }?.song(state.owner) }
                is BrowseShelf.Decades -> emptyList()
            }
        }
    }

    val playMix: (Boolean) -> Unit = { shuffle ->
        when {
            allSongs.isNotEmpty() -> {
                val queue = if (shuffle) allSongs.shuffled() else allSongs
                dispatch(DesktopCommand.PlayCollection(queue, 0))
            }
            else -> {
                val firstCard = state.shelves.filterIsInstance<BrowseShelf.Covers>()
                    .firstOrNull()?.items?.firstOrNull()?.card
                val id = firstCard?.browseId
                if (id != null) {
                    dispatch(DesktopCommand.BrowseProvider(id, accountScope = state.owner.takeIf { it.startsWith("account_") }))
                }
            }
        }
    }

    val openCard: (BrowseCardItem) -> Unit = { item ->
        val card = item.card
        when {
            card?.videoId != null -> dispatch(DesktopCommand.PlayTrack(card.song(state.owner)))
            card?.browseId != null -> {
                val id = card.browseId
                when {
                    id.startsWith("MPRE") -> dispatch(DesktopCommand.OpenAlbumDetail(id))
                    id.startsWith("UC") -> dispatch(DesktopCommand.OpenArtistDetail(id))
                    else -> dispatch(DesktopCommand.BrowseProvider(id, accountScope = state.owner.takeIf { it.startsWith("account_") }))
                }
            }
        }
    }

    RiffLazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag("browse_stage"),
        contentPadding = PaddingValues(bottom = RiffRedesignBrowse.bottomClearance),
    ) {
        item(key = "browse-hero") {
            BrowseHero(
                state = state,
                onPlayMix = { playMix(false) },
                onShuffle = { playMix(true) },
            )
        }

        if (state.subKinds.isNotEmpty()) {
            softItem(key = "browse-pills") {
                BrowseSubKindPills(
                    pills = state.subKinds,
                    selected = selectedSubKind,
                    onSelect = { pill ->
                        selectedSubKind = pill.label
                        if (pill.browseId != null) {
                            dispatch(
                                DesktopCommand.OpenBrowse(
                                    browseId = pill.browseId,
                                    params = pill.params,
                                    title = pill.label,
                                    kind = if (state.isGenre) "genre" else "mood",
                                    toneArgb = state.tone.value.toLong(),
                                ),
                            )
                        }
                    },
                )
            }
        }

        when {
            state.isLoading -> softItem(key = "browse-loading") {
                Spacer(Modifier.height(RiffRedesignBrowse.shelfTop))
                RiffText("Loading ${state.title}…", style = RiffRedesignBrowse.taglineStyle, color = RiffColors.muted, tracked = false)
            }
            state.errorMessage != null -> softItem(key = "browse-error") {
                Spacer(Modifier.height(RiffRedesignBrowse.shelfTop))
                RiffEmptyState(
                    icon = RiffIcons.Refresh,
                    heading = "Could not load ${state.title}",
                    line = state.errorMessage,
                    button = if (state.onRetry != null) "Retry" else "Go back",
                    onButton = { state.onRetry?.invoke() ?: dispatch(DesktopCommand.NavigateBack) },
                    alignStart = true,
                )
            }
            state.shelves.isEmpty() -> softItem(key = "browse-empty") {
                Spacer(Modifier.height(RiffRedesignBrowse.shelfTop))
                RiffEmptyState(
                    icon = RiffIcons.Library,
                    heading = "Nothing here yet",
                    line = "No shelves returned for ${state.title}.",
                    button = "Go back",
                    onButton = { dispatch(DesktopCommand.NavigateBack) },
                    alignStart = true,
                )
            }
            else -> {
                state.shelves.forEach { shelf ->
                    softItem(key = shelf.id) {
                        Column(Modifier.fillMaxWidth().padding(top = RiffRedesignBrowse.shelfTop)) {
                            when (shelf) {
                                is BrowseShelf.Covers -> {
                                    BrowseShelfHeader(
                                        title = shelf.title,
                                        onSeeAll = shelf.seeAllBrowseId?.let { id ->
                                            {
                                                dispatch(
                                                    DesktopCommand.OpenSeeAll(
                                                        title = shelf.title,
                                                        source = state.title,
                                                        browseId = id,
                                                        params = shelf.seeAllParams,
                                                        kind = "albums",
                                                    ),
                                                )
                                            }
                                        },
                                    )
                                    BrowseCoversRow(
                                        shelf = shelf,
                                        owner = state.owner,
                                        onOpen = openCard,
                                    )
                                }
                                is BrowseShelf.Songs -> {
                                    val songs = remember(shelf.items) { shelf.items.mapNotNull { it.song } }
                                    BrowseShelfHeader(
                                        title = shelf.title,
                                        playAll = if (songs.isNotEmpty()) {
                                            { dispatch(DesktopCommand.PlayCollection(songs, 0)) }
                                        } else {
                                            null
                                        },
                                    )
                                    BrowseSongsGrid(
                                        items = shelf.items,
                                        owner = state.owner,
                                        onPlayAt = { idx ->
                                            if (songs.isNotEmpty() && idx in songs.indices) {
                                                dispatch(DesktopCommand.PlayCollection(songs, idx))
                                            }
                                        },
                                    )
                                }
                                is BrowseShelf.Decades -> {
                                    BrowseShelfHeader(title = shelf.title)
                                    BrowseDecadesRow(
                                        items = shelf.items,
                                        owner = state.owner,
                                        onOpen = { dec ->
                                            if (dec.browseId != null) {
                                                dispatch(
                                                    DesktopCommand.OpenSeeAll(
                                                        title = "${state.title} ${dec.decade}",
                                                        source = state.title,
                                                        browseId = dec.browseId,
                                                        params = dec.params,
                                                        kind = "albums",
                                                    ),
                                                )
                                            }
                                        },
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

@Composable
private fun BrowseHero(
    state: BrowseScreenState,
    onPlayMix: () -> Unit,
    onShuffle: () -> Unit,
) {
    val mixShape = RoundedCornerShape(RiffRedesignBrowse.pmixCorner)
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("browse_hero")) {
        val showFan = maxWidth >= RiffRedesignBrowse.fanBreakpoint && state.fanArtworkUrls.isNotEmpty()
        val compact = maxWidth < RiffRedesignBrowse.songsNarrowBreakpoint
        Box(Modifier.fillMaxWidth().height(if (compact) RiffRedesignBrowse.heroNarrowHeight else RiffRedesignBrowse.heroHeight)) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(RiffRedesignBrowse.kindPadTop))
                RiffText(
                    text = if (state.isGenre) "GENRE" else "MOOD",
                    style = RiffRedesignBrowse.kindStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignBrowse.kindAlpha),
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.testTag("browse_kind"),
                )
                Spacer(Modifier.height(RiffRedesignBrowse.titleTop))
                Box(
                    Modifier.height(if (compact) RiffRedesignBrowse.heroTitleCompactHeight else RiffRedesignBrowse.heroTitleHeight),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    RiffText(
                        text = state.title,
                        style = if (compact) RiffRedesignBrowse.heroTitleCompactStyle else RiffRedesignBrowse.heroTitleStyle,
                        color = RiffColors.white,
                        tracked = false,
                        isPageTitle = true,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.wrapContentHeight(unbounded = true).pageTitleFocus(),
                    )
                }
                if (state.tagline.isNotBlank()) {
                    Spacer(Modifier.height(RiffRedesignBrowse.taglineTop))
                    RiffText(
                        text = state.tagline,
                        style = RiffRedesignBrowse.taglineStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignBrowse.taglineAlpha),
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(RiffRedesignBrowse.actsTop))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.actsGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier
                            .height(RiffRedesignBrowse.pmixHeight)
                            .clip(mixShape)
                            .background(RiffColors.white, mixShape)
                            .riffClickable(
                                focusShape = mixShape,
                                role = Role.Button,
                                label = "Play a ${state.title} mix",
                                onClick = onPlayMix,
                            )
                            .padding(start = RiffRedesignBrowse.pmixStartPad, end = RiffRedesignBrowse.pmixEndPad)
                            .testTag("browse_play_mix"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.pmixGap),
                    ) {
                        RiffIcon(RiffIcons.RadioWaves, tint = Color.Black, modifier = Modifier.size(RiffRedesignBrowse.pmixIcon))
                        RiffText(
                            text = "Play a ${state.title} mix",
                            style = RiffRedesignBrowse.pmixStyle,
                            color = Color.Black,
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier
                            .size(RiffRedesignBrowse.roundBtnSize)
                            .clip(CircleShape)
                            .background(RiffColors.white.copy(alpha = RiffRedesignBrowse.roundBtnBgAlpha), CircleShape)
                            .border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignBrowse.roundBtnRimAlpha),
                                CircleShape,
                            )
                            .riffClickable(
                                focusShape = CircleShape,
                                role = Role.Button,
                                label = "Shuffle ${state.title}",
                                onClick = onShuffle,
                            )
                            .testTag("browse_shuffle"),
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(RiffIcons.Shuffle, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignBrowse.roundBtnIcon))
                    }
                }
            }

            if (showFan) {
                BrowseHeroFan(
                    urls = state.fanArtworkUrls,
                    owner = state.owner,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = RiffRedesignBrowse.fanEndPad, top = RiffRedesignBrowse.fanTopPad),
                )
            }
        }
    }
}

@Composable
private fun BrowseHeroFan(
    urls: List<String>,
    owner: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignBrowse.fanCardCorner)
    Box(modifier.size(RiffRedesignBrowse.fanWidth, RiffRedesignBrowse.fanHeight).testTag("browse_fan")) {
        urls.getOrNull(0)?.let { url ->
            BrowseFanCard(
                url = url,
                id = "fan-0",
                owner = owner,
                x = RiffRedesignBrowse.fanLeftX,
                y = RiffRedesignBrowse.fanLeftY,
                degrees = RiffRedesignBrowse.fanLeftDeg,
                z = 0f,
                shape = shape,
            )
        }
        urls.getOrNull(2)?.let { url ->
            BrowseFanCard(
                url = url,
                id = "fan-2",
                owner = owner,
                x = RiffRedesignBrowse.fanRightX,
                y = RiffRedesignBrowse.fanRightY,
                degrees = RiffRedesignBrowse.fanRightDeg,
                z = 1f,
                shape = shape,
            )
        }
        urls.getOrNull(1)?.let { url ->
            BrowseFanCard(
                url = url,
                id = "fan-1",
                owner = owner,
                x = RiffRedesignBrowse.fanCenterX,
                y = RiffRedesignBrowse.fanCenterY,
                degrees = RiffRedesignBrowse.fanCenterDeg,
                z = 2f,
                shape = shape,
            )
        }
    }
}

@Composable
private fun BrowseFanCard(
    url: String,
    id: String,
    owner: String,
    x: Dp,
    y: Dp,
    degrees: Float,
    z: Float,
    shape: RoundedCornerShape,
) {
    val track = remember(url, id, owner) {
        EmptyDesktopTrack.copy(id = id, title = id, artworkUrl = url, scope = owner)
    }
    Box(
        Modifier
            .zIndex(z)
            .offset(x = x, y = y)
            .size(RiffRedesignBrowse.fanCardSize)
            .graphicsLayer { rotationZ = degrees }
            .shadow(RiffRedesignBrowse.fanCardShadow, shape)
            .clip(shape)
            .background(RiffPageColour.slot),
    ) {
        Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 512))
    }
}

@Composable
private fun BrowseSubKindPills(
    pills: List<BrowseSubKind>,
    selected: String,
    onSelect: (BrowseSubKind) -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignBrowse.pillCorner)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignBrowse.pillsTop)
            .horizontalScroll(rememberScrollState())
            .testTag("browse_pills"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.pillsGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        pills.forEach { pill ->
            val on = pill.label == selected
            Box(
                Modifier
                    .height(RiffRedesignBrowse.pillHeight)
                    .clip(shape)
                    .background(if (on) RiffColors.white else Color.Black.copy(alpha = RiffRedesignBrowse.pillBgAlpha), shape)
                    .then(
                        if (!on) {
                            Modifier.border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignBrowse.pillRimAlpha),
                                shape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .riffClickable(focusShape = shape, role = Role.Tab, label = pill.label) { onSelect(pill) }
                    .semantics { this.selected = on }
                    .padding(horizontal = RiffRedesignBrowse.pillPadX)
                    .testTag("browse_pill:${pill.label}"),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = pill.label,
                    style = RiffRedesignBrowse.pillStyle,
                    color = if (on) Color.Black else RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun BrowseShelfHeader(
    title: String,
    onSeeAll: (() -> Unit)? = null,
    playAll: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignBrowse.headHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        RiffText(
            text = title,
            style = RiffRedesignBrowse.headStyle,
            color = RiffColors.white,
            tracked = false,
            isHeading = true,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        when {
            playAll != null -> {
                val shape = RoundedCornerShape(RiffRedesignBrowse.playAllCorner)
                Row(
                    Modifier
                        .height(RiffRedesignBrowse.playAllHeight)
                        .clip(shape)
                        .background(Color.Black.copy(alpha = RiffRedesignBrowse.playAllBgAlpha), shape)
                        .border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignBrowse.playAllRimAlpha),
                            shape,
                        )
                        .riffClickable(focusShape = shape, role = Role.Button, label = "Play all $title", onClick = playAll)
                        .padding(start = RiffRedesignBrowse.playAllStartPad, end = RiffRedesignBrowse.playAllEndPad)
                        .testTag("browse_play_all:$title"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.playAllGap),
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignBrowse.playAllIcon))
                    RiffText("Play all", style = RiffRedesignBrowse.seeAllStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                }
            }
            onSeeAll != null -> {
                Box(
                    Modifier
                        .riffClickable(role = Role.Button, label = "See all $title", onClick = onSeeAll)
                        .testTag("browse_see_all:$title"),
                ) {
                    RiffText(
                        text = "See all",
                        style = RiffRedesignBrowse.seeAllStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignBrowse.seeAllAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(RiffRedesignBrowse.headBottom))
}

@Composable
private fun BrowseCoversRow(
    shelf: BrowseShelf.Covers,
    owner: String,
    onOpen: (BrowseCardItem) -> Unit,
) {
    val size = if (shelf.compact) RiffRedesignBrowse.cardCompactSize else RiffRedesignBrowse.cardLargeSize
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("browse_covers:${shelf.title}"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.coverGap),
    ) {
        shelf.items.forEachIndexed { idx, item ->
            BrowseCoverCard(
                item = item,
                cardSize = size,
                round = shelf.round || item.round,
                owner = owner,
                forceHovered = idx == shelf.hoveredIndex,
                onClick = { onOpen(item) },
            )
        }
    }
}

@Composable
private fun BrowseCoverCard(
    item: BrowseCardItem,
    cardSize: Dp,
    round: Boolean,
    owner: String,
    forceHovered: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pointerHovered by interaction.collectIsHoveredAsState()
    val hovered = forceHovered || pointerHovered
    val coverShape = if (round) CircleShape else RoundedCornerShape(RiffRedesignBrowse.coverCorner)
    val track = remember(item.id, item.artworkUrl, owner) {
        EmptyDesktopTrack.copy(id = item.id, title = item.title, artworkUrl = item.artworkUrl, scope = owner)
    }

    Column(
        Modifier
            .width(cardSize)
            .hoverable(interaction)
            .riffClickable(focusShape = RoundedCornerShape(RiffRedesignBrowse.coverCorner), role = Role.Button, label = item.title, onClick = onClick)
            .testTag("browse_card:${item.title}"),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(
            Modifier
                .size(cardSize)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            // Owner, 11 December 2026: a missing cover shows one of the 20 stand-ins, as elsewhere (CoverFallback.kt).
            Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 512, fallbackKey = item.id.takeIf { !round }))
            if (hovered && !round) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(RiffRedesignBrowse.cardPlayInset)
                        .size(RiffRedesignBrowse.cardPlaySize)
                        .clip(CircleShape)
                        .background(RiffColors.white, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = Color.Black, modifier = Modifier.size(RiffRedesignBrowse.cardPlayIcon))
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignBrowse.cardTitleTop))
        RiffText(
            text = item.title,
            style = RiffRedesignBrowse.cardTitleStyle.copy(textAlign = if (round) TextAlign.Center else TextAlign.Start),
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        if (item.subtitle.isNotBlank()) {
            Spacer(Modifier.height(RiffRedesignBrowse.cardSubTop))
            RiffText(
                text = item.subtitle,
                style = RiffRedesignBrowse.cardSubStyle.copy(textAlign = if (round) TextAlign.Center else TextAlign.Start),
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BrowseSongsGrid(
    items: List<BrowseSongItem>,
    owner: String,
    onPlayAt: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("browse_songs_grid")) {
        val cols = when {
            maxWidth < RiffRedesignBrowse.songsNarrowBreakpoint -> RiffRedesignBrowse.songsColsNarrow
            maxWidth < RiffRedesignBrowse.songsMediumBreakpoint -> RiffRedesignBrowse.songsColsMedium
            else -> RiffRedesignBrowse.songsColsWide
        }
        val rows = (items.size + cols - 1) / cols
        Column(Modifier.fillMaxWidth()) {
            repeat(rows) { r ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.songsColGap),
                ) {
                    repeat(cols) { c ->
                        val idx = r * cols + c
                        val item = items.getOrNull(idx)
                        if (item != null) {
                            BrowseSongRow(
                                item = item,
                                owner = owner,
                                onPlay = { onPlayAt(idx) },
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
private fun BrowseSongRow(
    item: BrowseSongItem,
    owner: String,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // H12: the ⋮ button opens the song menu; it used to add the song to the queue without a word.
    var menuRequests by remember { mutableStateOf(0) }
    var menuAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val moreAt = rememberPlacedBounds()
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val rowShape = RoundedCornerShape(RiffRedesignBrowse.songRowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignBrowse.songCoverCorner)
    val song = remember(item, owner) {
        item.song ?: EmptyDesktopTrack.copy(
            id = item.id,
            title = item.title,
            artist = item.artist,
            durationMs = item.durationMs,
            artworkUrl = item.artworkUrl,
            scope = owner,
        )
    }

    Box(modifier) {
    RiffSongContextMenu(song, openRequests = menuRequests, requestAnchor = menuAnchor) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignBrowse.songRowHeight)
            .clip(rowShape)
            .then(
                if (hovered) Modifier.background(RiffColors.white.copy(alpha = RiffRedesignBrowse.songRowHoverAlpha), rowShape)
                else Modifier,
            )
            .hoverable(interaction)
            .riffClickable(focusShape = rowShape, role = Role.Button, label = "${item.title}, ${item.artist}", onClick = onPlay)
            .padding(horizontal = RiffRedesignBrowse.songRowPadX)
            .testTag("browse_song:${item.title}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.songRowGap),
    ) {
        Box(
            Modifier
                .size(RiffRedesignBrowse.songCoverSize)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 160))
        }
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = item.title,
                style = RiffRedesignBrowse.songTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.artist.isNotBlank()) {
                RiffText(
                    text = item.artist,
                    style = RiffRedesignBrowse.songArtistStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignBrowse.songArtistAlpha),
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.durationLabel.isNotBlank()) {
            RiffText(
                text = item.durationLabel,
                style = RiffRedesignBrowse.songLenStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignBrowse.songLenAlpha),
                tracked = false,
                maxLines = 1,
            )
        }
        Box(
            Modifier
                .size(RiffRedesignBrowse.songMoreSize)
                .placedBounds(moreAt)
                .clip(CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${item.title}") { menuAnchor = moreAt.inWindow(); menuRequests++ },
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                RiffIcons.More,
                tint = RiffColors.white.copy(alpha = RiffRedesignBrowse.songLenAlpha),
                modifier = Modifier.size(RiffRedesignBrowse.songMoreIcon),
            )
        }
    }
    }
    }
}

@Composable
private fun BrowseDecadesRow(
    items: List<BrowseDecadeItem>,
    owner: String,
    onOpen: (BrowseDecadeItem) -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignBrowse.decadeCorner)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("browse_decades"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.decadesGap),
    ) {
        items.forEach { dec ->
            val track = remember(dec.decade, dec.artworkUrl, owner) {
                EmptyDesktopTrack.copy(id = "decade:${dec.decade}", title = dec.decade, artworkUrl = dec.artworkUrl, scope = owner)
            }
            Box(
                Modifier
                    .size(RiffRedesignBrowse.decadeWidth, RiffRedesignBrowse.decadeHeight)
                    .clip(shape)
                    .background(RiffPageColour.slot)
                    .riffClickable(focusShape = shape, role = Role.Button, label = "${dec.decade}, ${dec.tagline}") { onOpen(dec) }
                    .testTag("browse_decade:${dec.decade}"),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 512))
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = RiffRedesignBrowse.decadeScrimAlpha)),
                )
                RiffText(
                    text = dec.tagline,
                    style = RiffRedesignBrowse.decadeLabelStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignBrowse.decadeLabelAlpha),
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = RiffRedesignBrowse.decadeLabelLeft, top = RiffRedesignBrowse.decadeLabelTop),
                )
                RiffText(
                    text = dec.decade,
                    style = RiffRedesignBrowse.decadeBigStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = RiffRedesignBrowse.decadeBigLeft, bottom = RiffRedesignBrowse.decadeBigBottom),
                )
            }
        }
    }
}
