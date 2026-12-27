package com.musicglass.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.zIndex
import kotlin.math.abs

/** The five most played songs carry the play-share bars on the Artist page (`08-artist.html`). */
internal const val ARTIST_PLAY_BARS = 5

/** Optional gallery override for deterministic Artist offscreen renders (`08-artist-top`, `turned`, `scroll`). */
internal data class ArtistGalleryOverride(
    val state: CollectionScreenState,
    val biography: String = "",
    val viewsCount: String = "",
    val toneOverride: Color? = null,
    val playingVideoId: String? = null,
    val initialRecordIndex: Int = 0,
    val initialTurned: Boolean = false,
    val recordLineOverride: String? = null,
    val recordAllLabelOverride: String? = null,
    val recordMostPlayedOverride: String? = null,
    val recordTrackShares: List<Float>? = null,
    val details: RecordDetails? = null,
    val showHeroSilhouette: Boolean = false,
)

internal val LocalArtistGalleryOverride = staticCompositionLocalOf<ArtistGalleryOverride?> { null }

/**
 * Redesign v2 Artist page (`docs/desktop/redesign-v2/08-artist.html` & `LOCKED.md` "Artist page"):
 * full-bleed 450 dp hero fading into the artist's colour; Play / Shuffle / Radio; two-column top band with
 * 5 cover-coloured play-bar Top songs beside the interactive 3D vinyl Records shelf (draggable & flippable to
 * its track list); sticky name bar once the hero scrolls past; On screen (featured video + 2x2 grid);
 * Fans also like beside About.
 */
@Composable
internal fun ArtistPage(
    state: CollectionScreenState,
    albums: List<AlbumItem>,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    recordDetails: RecordDetails? = null,
    biography: String = "",
    views: String = "",
    station: SongStation? = null,
) {
    val gallery = LocalArtistGalleryOverride.current
    val effState = gallery?.state ?: state
    val effBio = gallery?.biography?.takeIf { it.isNotBlank() } ?: biography
    val effViews = gallery?.viewsCount?.takeIf { it.isNotBlank() } ?: views

    val songsShelf = remember(effState.shelves) { artistSongsShelf(effState.shelves) }
    val sections = remember(effState.shelves) { artistSections(effState.shelves) }
    val topCards = remember(songsShelf) { songsShelf?.cards?.filter { it.videoId != null }?.map { it.heard() }.orEmpty() }
    val tracks = remember(effState.tracks, topCards, effState.owner) {
        topCards.map { it.song(effState.owner) }.ifEmpty { effState.tracks }
    }
    val shares = remember(topCards) { playShares(topCards) }
    val hostPlayingId = collectHostSlice<String?>(null) { it.currentTrack.id.removePrefix("youtube:").takeIf(String::isNotBlank) }
    val hostPlaying = collectHostSlice(false) { it.isPlaying }
    val playingId = gallery?.playingVideoId ?: hostPlayingId
    val isPlaying = if (gallery?.playingVideoId != null) true else hostPlaying

    val albumShelf = remember(sections.albums, albums, effState.owner) {
        sections.albums ?: if (albums.isNotEmpty()) {
            ProviderHomeSection(
                title = "Albums",
                cards = albums.map { alb ->
                    val leadTrack = alb.tracks.firstOrNull()
                    ProviderHomeCard(
                        title = alb.title,
                        subtitle = if (alb.year > 0) "Album \u00b7 ${alb.year}" else "Album",
                        artworkUrl = leadTrack?.artworkUrl,
                        browseId = alb.id,
                        kind = CatalogKind.Album,
                        facts = CardFacts(year = alb.year.takeIf { it > 0 }),
                    )
                },
            )
        } else null
    }
    val singlesShelf = sections.singles
    val recordCards = remember(albumShelf, singlesShelf) {
        albumShelf?.cards.orEmpty() + singlesShelf?.cards.orEmpty()
    }
    val recordHost = LocalDesktopHost.current
    val details = remember(gallery?.details, recordDetails, recordCards, effState.tracks, albums, recordHost) {
        gallery?.details ?: recordDetails ?: RecordDetails(load = { id ->
            val localAlb = albums.firstOrNull { it.id == id }
            if (localAlb != null) {
                val cards = localAlb.tracks.map { it.recordCard() }
                Result.success(DesktopCatalogPage(cards = cards, next = null, title = localAlb.title, albumTracks = cards, headerSongCount = cards.size))
            } else {
                // Owner, 11 December 2026: a YouTube album the library doesn't hold is asked for, as on the phone;
                // the artist page's own songs answer only when it can't be had.
                val local = localRecordPage(id, recordCards, effState.tracks)
                val remote = if (recordHost != null && id.startsWith("MPRE")) recordHost.loadRecordPage(id).getOrNull() else null
                Result.success(remote?.takeIf { it.albumTracks.isNotEmpty() || it.cards.any { card -> card.videoId != null } } ?: local)
            }
        })
    }

    val realPhoto = effState.artwork?.takeIf { it.artworkUrl != null || it.artworkKey != null }
    val photo = realPhoto ?: tracks.firstOrNull()
    val derivedTone by rememberArtworkTone(photo ?: EmptyDesktopTrack)
    val tone = gallery?.toneOverride ?: if (photo != null) derivedTone else RiffRedesignArtist.defaultTone
    val lead = LocalSidebarClearance.current
    ShareToneWithTopBar(tone)
    ShareToneWithShell(tone)

    val listState = rememberRiffLazyListState()
    val galleryScroll = LocalRedesignScrollOffset.current
    LaunchedEffect(galleryScroll) {
        if (galleryScroll > 0) {
            listState.scrollBy(galleryScroll.toFloat())
        }
    }

    CompositionLocalProvider(LocalPageTint provides tone) {
        BoxWithConstraints(modifier.fillMaxSize().background(tone).testTag("artist_page")) {
            val density = LocalDensity.current
            val wide = maxWidth >= RiffRedesignArtist.stackBreakpoint
            val heroHeight = if (wide) RiffRedesignArtist.heroHeight else RiffRedesignArtist.heroCompactHeight
            val heroPx = with(density) { heroHeight.toPx() }
            val barPx = with(density) { RiffSpace.compactRow.toPx() }
            val stickyShown: () -> Float = {
                when {
                    galleryScroll >= 400 -> RiffOpacity.opaque
                    listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 -> RiffOpacity.transparent
                    else -> barShown(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, heroPx, barPx)
                }
            }
            val sidePad = Modifier.padding(start = lead, end = RiffRedesignShell.edge)

            RiffLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(bottom = RiffRedesignArtist.bottomClearance),
            ) {
                item(key = "artist-hero") {
                    ArtistRedesignHero(
                        state = effState,
                        photo = realPhoto,
                        tone = tone,
                        lead = lead,
                        heroHeight = heroHeight,
                        tracks = tracks,
                        cards = topCards,
                        station = station,
                        showSilhouette = gallery?.showHeroSilhouette == true,
                        dispatch = dispatch,
                    )
                }

                // Top songs + Records band (.cols).
                val hasSongs = tracks.isNotEmpty() || topCards.isNotEmpty()
                val hasRecords = albumShelf != null || singlesShelf != null
                if (hasSongs || hasRecords) {
                    softItem(key = "artist-top-band") {
                        if (wide) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .then(sidePad)
                                    .padding(top = RiffRedesignArtist.colsTop),
                                horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.colsGap),
                                verticalAlignment = Alignment.Top,
                            ) {
                                if (hasSongs) {
                                    Box(Modifier.width(RiffRedesignArtist.leftColWidth)) {
                                        ArtistTopSongsColumn(
                                            artistName = effState.title,
                                            songsShelf = songsShelf,
                                            topCards = topCards,
                                            tracks = tracks,
                                            shares = shares,
                                            playingId = playingId,
                                            isPlaying = isPlaying,
                                            owner = effState.owner,
                                            dispatch = dispatch,
                                        )
                                    }
                                }
                                if (hasRecords) {
                                    Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                        ArtistRecordShelf(
                                            albums = albumShelf,
                                            singles = singlesShelf,
                                            details = details,
                                            owner = effState.owner,
                                            localTracks = effState.tracks,
                                            playingId = playingId,
                                            playing = isPlaying,
                                            onPlay = { card, at ->
                                                val songs = recordShelfTracks(card, details.page(card), effState.tracks)
                                                if (songs.isNotEmpty()) {
                                                    dispatch(DesktopCommand.PlayCollection(songs.map { it.song(effState.owner) }, at ?: 0))
                                                } else {
                                                    card.browseId?.let { id ->
                                                        if (id.startsWith("MPRE")) dispatch(DesktopCommand.OpenAlbumDetail(id))
                                                        else dispatch(DesktopCommand.OpenAlbumDetail(id))
                                                    }
                                                }
                                            },
                                            onOpen = { card ->
                                                card.browseId?.let { id ->
                                                    if (id.startsWith("MPRE") || id.startsWith("VL")) {
                                                        dispatch(DesktopCommand.BrowseProvider(id, accountScope = effState.owner.takeIf { it.startsWith("account_") }))
                                                    } else {
                                                        dispatch(DesktopCommand.OpenAlbumDetail(id))
                                                    }
                                                }
                                            },
                                            onAll = { shelf ->
                                                dispatch(
                                                    DesktopCommand.OpenSeeAll(
                                                        title = effState.title,
                                                        source = "Albums, singles and EPs",
                                                        browseId = shelf.more?.browseId,
                                                        // Feature 39: without the shelf\'s own filter the answer is every record.
                                                        params = shelf.more?.takeUnless { it.browseId.startsWith(DISCOGRAPHY_ID) }?.params,
                                                        kind = "artist",
                                                    ),
                                                )
                                            },
                                            tone = tone,
                                            initialIndex = gallery?.initialRecordIndex ?: 0,
                                            initialTurned = gallery?.initialTurned == true,
                                            recordLineOverride = gallery?.recordLineOverride,
                                            recordAllLabelOverride = gallery?.recordAllLabelOverride,
                                            recordMostPlayedOverride = gallery?.recordMostPlayedOverride,
                                            recordTrackShares = gallery?.recordTrackShares,
                                        )
                                    }
                                }
                            }
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .then(sidePad)
                                    .padding(top = RiffRedesignArtist.colsTop),
                                verticalArrangement = Arrangement.spacedBy(RiffRedesignArtist.lowerTop),
                            ) {
                                if (hasSongs) {
                                    ArtistTopSongsColumn(
                                        artistName = effState.title,
                                        songsShelf = songsShelf,
                                        topCards = topCards,
                                        tracks = tracks,
                                        shares = shares,
                                        playingId = playingId,
                                        isPlaying = isPlaying,
                                        owner = effState.owner,
                                        dispatch = dispatch,
                                    )
                                }
                                if (hasRecords) {
                                    ArtistRecordShelf(
                                        albums = albumShelf,
                                        singles = singlesShelf,
                                        details = details,
                                        owner = effState.owner,
                                        localTracks = effState.tracks,
                                        playingId = playingId,
                                        playing = isPlaying,
                                        onPlay = { card, at ->
                                            val songs = recordShelfTracks(card, details.page(card), effState.tracks)
                                            if (songs.isNotEmpty()) {
                                                dispatch(DesktopCommand.PlayCollection(songs.map { it.song(effState.owner) }, at ?: 0))
                                            }
                                        },
                                        onOpen = { card ->
                                            card.browseId?.let { id ->
                                                dispatch(DesktopCommand.OpenAlbumDetail(id))
                                            }
                                        },
                                        onAll = { shelf ->
                                            dispatch(
                                                DesktopCommand.OpenSeeAll(
                                                    title = effState.title,
                                                    source = "Albums, singles and EPs",
                                                    browseId = shelf.more?.browseId,
                                                    // Feature 39: without the shelf\'s own filter the answer is every record.
                                                    params = shelf.more?.takeUnless { it.browseId.startsWith(DISCOGRAPHY_ID) }?.params,
                                                    kind = "artist",
                                                ),
                                            )
                                        },
                                        tone = tone,
                                        initialIndex = gallery?.initialRecordIndex ?: 0,
                                        initialTurned = gallery?.initialTurned == true,
                                        recordLineOverride = gallery?.recordLineOverride,
                                        recordAllLabelOverride = gallery?.recordAllLabelOverride,
                                        recordMostPlayedOverride = gallery?.recordMostPlayedOverride,
                                        recordTrackShares = gallery?.recordTrackShares,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!hasSongs && !hasRecords && effState.page is com.musicglass.data.PageState.Loading) item(key = "artist-loading") {
                    CollectionLoadingRows(Modifier.then(sidePad), rows = 5)
                }

                // On screen (Videos / Live shows).
                if (sections.videos != null || sections.live != null) {
                    softItem(key = "artist-on-screen") {
                        ArtistOnScreenSection(
                            artistName = effState.title,
                            sections = sections,
                            wide = wide,
                            owner = effState.owner,
                            dispatch = dispatch,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(sidePad)
                                .padding(top = RiffRedesignArtist.lowerTop),
                        )
                    }
                }

                // Extra YouTube Music shelves (Featured on, playlists, etc.).
                sections.others.forEachIndexed { idx, shelf ->
                    if (shelf.cards.isNotEmpty()) {
                        softItem(key = "artist-other-$idx") {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .then(sidePad)
                                    .padding(top = RiffRedesignArtist.lowerTop),
                            ) {
                                ArtistSectionHeader(
                                    title = shelf.title,
                                    onSeeAll = shelf.more?.takeUnless { it.browseId.startsWith("UC") }?.let { more ->
                                        {
                                            dispatch(
                                                DesktopCommand.OpenSeeAll(
                                                    title = shelf.title,
                                                    source = effState.title,
                                                    browseId = more.browseId,
                                                    params = more.params,
                                                    kind = "albums",
                                                ),
                                            )
                                        }
                                    },
                                )
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignBrowse.coverGap),
                                ) {
                                    shelf.cards.forEach { card ->
                                        ProviderTile(card, false, dispatch, owner = effState.owner, size = RiffRedesignBrowse.cardCompactSize)
                                    }
                                }
                            }
                        }
                    }
                }

                // Fans also like beside About.
                val similar = sections.similar?.takeIf { it.cards.isNotEmpty() }
                val hasAbout = effBio.isNotBlank() || effViews.isNotBlank()
                if (similar != null || hasAbout) {
                    softItem(key = "artist-fans-about") {
                        if (wide && similar != null && hasAbout) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .then(sidePad)
                                    .padding(top = RiffRedesignArtist.lowerTop),
                                horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.colsGap),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(Modifier.width(RiffRedesignArtist.leftColWidth)) {
                                    ArtistFansSection(similar, effState.owner, dispatch)
                                }
                                Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                    ArtistAboutSection(effState.title, effBio, effViews)
                                }
                            }
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .then(sidePad)
                                    .padding(top = RiffRedesignArtist.lowerTop),
                                verticalArrangement = Arrangement.spacedBy(RiffRedesignArtist.lowerTop),
                            ) {
                                if (similar != null) ArtistFansSection(similar, effState.owner, dispatch)
                                if (hasAbout) ArtistAboutSection(effState.title, effBio, effViews)
                            }
                        }
                    }
                }

                effState.onLoadMore?.let { load ->
                    item(key = "artist-load-more") {
                        Box(Modifier.then(sidePad).padding(top = RiffRedesignArtist.lowerTop)) {
                            RiffButton("Load more", load)
                        }
                    }
                }
            }

            ArtistStickyBar(
                name = effState.title,
                tone = tone,
                shown = stickyShown,
                canPlay = tracks.isNotEmpty(),
                playing = isPlaying,
                onPlay = { dispatch(DesktopCommand.PlayCollection(tracks, 0)) },
            )
        }
    }
}

@Composable
private fun ArtistRedesignHero(
    state: CollectionScreenState,
    photo: SongItem?,
    tone: Color,
    lead: Dp,
    heroHeight: Dp,
    tracks: List<SongItem>,
    cards: List<ProviderHomeCard>,
    station: SongStation?,
    showSilhouette: Boolean,
    dispatch: HostCommandSink,
) {
    val longName = state.title.length > RiffCollection.longName
    val canRadio = station != null || tracks.any { it.accountVideoId() != null } || cards.any { it.videoId != null }
    Box(
        Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .clip(RoundedCornerShape(RiffDesktop.zero))
            .testTag("artist_photo"),
    ) {
        if (photo != null) {
            // From the top: cut around its middle, a wide window took the head off a standing person.
            Box(Modifier.fillMaxSize().trackArtwork(photo, requestPixels = 2048, fromTop = true))
        } else {
            Box(Modifier.fillMaxSize().background(tone))
        }
        if (showSilhouette) {
            ArtistHeroSilhouette(Modifier.fillMaxSize())
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        RiffOpacity.transparent to Color.Black.copy(alpha = RiffRedesignArtist.heroShadeTopAlpha),
                        RiffRedesignArtist.heroShadeMidStop to Color.Transparent,
                        RiffRedesignArtist.heroShadeToneStop to tone.copy(alpha = RiffRedesignArtist.heroShadeToneAlpha),
                        RiffOpacity.opaque to tone,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = lead, end = RiffRedesignShell.edge, bottom = RiffRedesignArtist.heroBottomPad),
        ) {
            Box(
                Modifier.height(if (longName) RiffRedesignArtist.heroTitleCompactHeight else RiffRedesignArtist.heroTitleHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                RiffText(
                    text = state.title,
                    style = if (longName) RiffRedesignArtist.heroNameLongStyle else RiffRedesignArtist.heroNameStyle,
                    color = RiffColors.white,
                    tracked = false,
                    isPageTitle = true,
                    maxLines = if (longName) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.wrapContentHeight(unbounded = true).pageTitleFocus().testTag("artist_name"),
                )
            }
            if (state.subtitle.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignArtist.heroAudienceTop))
                RiffText(
                    text = inRiffDots(state.subtitle),
                    style = RiffRedesignArtist.audienceStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("artist_audience"),
                )
            }
            Spacer(Modifier.height(RiffRedesignArtist.heroActsTop))
            Row(
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.heroActsGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtistActionPill(
                    label = "Play",
                    icon = RiffIcons.Play,
                    light = true,
                    tone = tone,
                    enabled = tracks.isNotEmpty(),
                    onClick = { dispatch(DesktopCommand.PlayCollection(tracks, 0)) },
                )
                ArtistRoundAction(
                    label = "Shuffle",
                    icon = RiffIcons.Shuffle,
                    light = false,
                    tone = tone,
                    enabled = tracks.isNotEmpty(),
                    onClick = { dispatch(DesktopCommand.PlayCollection(tracks.fairlyShuffled(), 0)) },
                )
                ArtistActionPill(
                    label = "Radio",
                    icon = RiffIcons.RadioWaves,
                    light = false,
                    tone = tone,
                    enabled = canRadio,
                    onClick = {
                        // Feature 1: the artist's own station; it used to be the radio of the first song on the page.
                        if (station != null) dispatch(DesktopCommand.PlayStation(station, "${state.title} radio", state.owner))
                        else (cards.firstNotNullOfOrNull { it.videoId } ?: tracks.firstNotNullOfOrNull { it.accountVideoId() })
                            ?.let { dispatch(DesktopCommand.BrowseProvider(radioVideoId = it)) }
                    },
                )
            }
        }
    }
}

@Composable
private fun ArtistHeroSilhouette(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width * 0.66f
        val baseY = size.height + 40f
        drawOval(
            color = RiffRedesignArtist.silhouetteHeadColor,
            topLeft = Offset(cx - 104f, baseY - 524f),
            size = Size(208f, 248f),
        )
        drawOval(
            color = RiffRedesignArtist.silhouetteBodyColor,
            topLeft = Offset(cx - 260f, baseY - 256f),
            size = Size(520f, 380f),
        )
    }
}

@Composable
private fun ArtistActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    light: Boolean,
    tone: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignArtist.pillCorner)
    val bg = if (light) RiffColors.white else Color.Black.copy(alpha = RiffRedesignArtist.darkBtnBgAlpha)
    val fg = if (light) tone else RiffColors.white
    Row(
        Modifier
            .height(RiffRedesignArtist.pillHeight)
            .clip(shape)
            .background(bg, shape)
            .then(
                if (!light) Modifier.border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignArtist.darkBtnRimAlpha), shape)
                else Modifier,
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = label, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(start = RiffRedesignArtist.pillStartPad, end = RiffRedesignArtist.pillEndPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.pillGap),
    ) {
        RiffIcon(icon, tint = fg, modifier = Modifier.size(RiffRedesignArtist.pillIcon))
        RiffText(label, style = RiffRedesignArtist.actionLabelStyle, color = fg, tracked = false, maxLines = 1)
    }
}

@Composable
private fun ArtistRoundAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    light: Boolean,
    tone: Color,
    enabled: Boolean = true,
    size: Dp = RiffRedesignArtist.roundSize,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (light) RiffColors.white else Color.Black.copy(alpha = RiffRedesignArtist.darkBtnBgAlpha)
    val fg = if (light) tone else RiffColors.white
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .then(
                if (!light) Modifier.border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignArtist.darkBtnRimAlpha), CircleShape)
                else Modifier,
            )
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon, tint = fg, modifier = Modifier.size(RiffRedesignArtist.pillIcon))
    }
}

@Composable
private fun ArtistSectionHeader(
    title: String,
    onSeeAll: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().height(RiffRedesignArtist.sectionHeadHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        RiffText(
            text = title,
            style = RiffRedesignArtist.sectionHeadStyle,
            color = RiffColors.white,
            tracked = false,
            isHeading = true,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onSeeAll != null) {
            Box(
                Modifier
                    .clickable(role = Role.Button, onClickLabel = "See all $title", onClick = onSeeAll)
                    .testTag("artist_see_all:$title"),
            ) {
                RiffText(
                    text = "See all",
                    style = RiffRedesignArtist.seeAllStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignArtist.seeAllAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ArtistTopSongsColumn(
    artistName: String,
    songsShelf: ProviderHomeSection?,
    topCards: List<ProviderHomeCard>,
    tracks: List<SongItem>,
    shares: List<Float>?,
    playingId: String?,
    isPlaying: Boolean,
    owner: String,
    dispatch: HostCommandSink,
) {
    val shownCount = if (topCards.isNotEmpty()) topCards.size.coerceAtMost(ARTIST_PLAY_BARS) else tracks.size.coerceAtMost(ARTIST_PLAY_BARS)
    val allPlayable = remember(topCards, tracks, owner) {
        if (topCards.isNotEmpty()) topCards.map { it.song(owner) } else tracks
    }
    // Feature 47: what is known of this artist, and the rest of the songs in one click.
    val host = LocalDesktopHost.current
    val artistId = remember(topCards, tracks, artistName) { topCards.firstOrNull { it.subtitle.startsWith(artistName, true) }?.artistId ?: tracks.firstOrNull { it.artist.equals(artistName, true) }?.artistId }
    val known by androidx.compose.runtime.produceState(0, host, artistName) { value = try { host?.knownTitles(artistName)?.size ?: 0 } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) { 0 } }
    Column(Modifier.fillMaxWidth()) {
        ArtistSectionHeader(
            title = "Top songs",
            onSeeAll = if (songsShelf?.more != null || allPlayable.size > ARTIST_PLAY_BARS) {
                {
                    dispatch(
                        DesktopCommand.OpenSeeAll(
                            title = "Top songs",
                            source = artistName,
                            browseId = songsShelf?.more?.browseId,
                            params = songsShelf?.more?.params,
                            kind = "songs",
                        ),
                    )
                }
            } else null,
        )
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignArtist.songRowGap),
        ) {
            repeat(shownCount) { index ->
                val card = topCards.getOrNull(index)
                val song = card?.song(owner) ?: tracks[index]
                val share = shares?.getOrNull(index)
                val isCurrent = isPlaying && playingId != null &&
                    (card?.videoId == playingId || song.id.removePrefix("youtube:") == playingId)
                val mostPlayed = share != null && share >= 0.999f
                ArtistTopSongRow(
                    card = card,
                    song = song,
                    index = index,
                    share = share,
                    current = isCurrent,
                    mostPlayed = mostPlayed,
                    onClick = { dispatch(DesktopCommand.PlayCollection(allPlayable, index)) },
                    dispatch = dispatch,
                )
            }
        }
        if (known >= ARTIST_KNOWN_LEAST && artistId?.startsWith("UC") == true && songsShelf?.more != null) {
            Row(Modifier.padding(top = RiffSpace.block).testTag("artist_new_to_you"), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                RiffText("You know ${counted(known, "song")}.", style = RiffText.subtitle, color = RiffColors.muted)
                RiffLink("Play the ones you don't", { dispatch(DesktopCommand.PlayOnline(artistId, artistName, CollectionUse.NewToMe, owner.takeIf { it.startsWith("account_") })) })
            }
        }
    }
}
/** With fewer songs heard, "Top songs" says as much. */
private const val ARTIST_KNOWN_LEAST = 3

@Composable
private fun ArtistTopSongRow(
    card: ProviderHomeCard?,
    song: SongItem,
    index: Int,
    share: Float?,
    current: Boolean,
    mostPlayed: Boolean,
    onClick: () -> Unit,
    dispatch: HostCommandSink,
) {
    val accent = LocalAccent.current
    val cover by rememberArtworkColour(song)
    val rowBg = remember(cover) { coverTint(cover) }
    val barColors = remember(cover) {
        val bright = lerp(cover, RiffColors.white, RiffRedesignArtist.songBarBrightMix)
        listOf(
            bright.copy(alpha = RiffRedesignArtist.songBarTopAlpha),
            rowBg.copy(alpha = RiffRedesignArtist.songBarBottomAlpha),
        )
    }
    val shape = RoundedCornerShape(RiffRedesignArtist.songRowCorner)
    val facts = card?.facts
    // Owner, 10 December 2026: a song whose card printed no count gets the looked-up one ("1.7B" over "plays").
    val looked = if (facts?.count.isNullOrBlank()) rememberSongPlayCount(song) else null
    // The word stands under the number, so it is not said twice ("3.3B plays" over "plays").
    val countText = (facts?.short ?: facts?.count ?: looked)?.let { withoutPlaysWord(inRiffCounts(it)) }

    SongRowFrame(song, dispatch, onClick, shape = shape) { row ->
        Box(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignArtist.songRowHeight)
                .clip(shape)
                .background(row.background(RiffColors.white.copy(alpha = RiffRedesignArtist.songBaseAlpha)), shape)
                .drawBehind {
                    val corner = CornerRadius(RiffRedesignArtist.songRowCorner.toPx())
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(
                                rowBg.copy(alpha = RiffRedesignArtist.songTintTopAlpha),
                                rowBg.copy(alpha = RiffRedesignArtist.songTintBottomAlpha),
                            ),
                        ),
                        cornerRadius = corner,
                    )
                    if (share != null) {
                        val startX = RiffRedesignArtist.songBarStart.toPx()
                        val w = artistSongBarWidth(size.width, startX, share)
                        if (w > 0f) {
                            drawRoundRect(
                                brush = Brush.verticalGradient(barColors),
                                topLeft = Offset(startX, RiffOpacity.transparent),
                                size = Size(w, size.height),
                                cornerRadius = corner,
                            )
                        }
                    }
                }
                .then(row.touch)
                .testTag("artist_song_$index"),
        ) {
            Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignArtist.songRowHeight)
                        .clip(shape)
                        .background(RiffPageColour.slot),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 160))
                    if (current) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = RiffRedesignArtist.songEqScrimAlpha)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.songEqBarGap),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val eqShape = RoundedCornerShape(RiffRedesignArtist.songEqBarCorner)
                                Box(Modifier.size(RiffRedesignArtist.songEqBarWidth, RiffRedesignArtist.songEqBar1).background(accent, eqShape))
                                Box(Modifier.size(RiffRedesignArtist.songEqBarWidth, RiffRedesignArtist.songEqBar2).background(accent, eqShape))
                                Box(Modifier.size(RiffRedesignArtist.songEqBarWidth, RiffRedesignArtist.songEqBar3).background(accent, eqShape))
                            }
                        }
                    }
                }
                Column(
                    Modifier
                        .weight(RiffRedesignShell.fullFraction)
                        .padding(horizontal = RiffRedesignArtist.songTextPadX),
                ) {
                    RiffText(
                        text = song.title,
                        style = RiffRedesignArtist.songTitleStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.songSubGap),
                    ) {
                        if (facts?.explicit == true) {
                            Box(
                                Modifier
                                    .size(RiffRedesignArtist.explicitSize)
                                    .clip(RoundedCornerShape(RiffRedesignArtist.explicitCorner))
                                    .background(RiffColors.white.copy(alpha = RiffRedesignArtist.explicitBgAlpha))
                                    .semantics { contentDescription = "Explicit" },
                                contentAlignment = Alignment.Center,
                            ) {
                                RiffText("E", style = RiffRedesignArtist.explicitStyle, color = Color.Black, tracked = false, maxLines = 1)
                            }
                        }
                        val subColor = RiffColors.white.copy(alpha = RiffRedesignArtist.songSubAlpha)
                        if (song.album.isNotBlank()) SongAlbumLink(song, dispatch, RiffRedesignArtist.songSubStyle, subColor)
                        else SongLine(song.copy(explicit = false), dispatch, RiffRedesignArtist.songSubStyle, subColor)
                    }
                }
                if (!countText.isNullOrBlank()) {
                    Column(
                        Modifier.padding(end = RiffRedesignArtist.songCountPadEnd),
                        horizontalAlignment = Alignment.End,
                    ) {
                        RiffText(
                            text = countText,
                            style = RiffRedesignArtist.songCountStyle,
                            color = RiffColors.white,
                            tracked = false,
                            maxLines = 1,
                        )
                        RiffText(
                            text = if (mostPlayed) "Most played" else "plays",
                            style = RiffRedesignArtist.songPlaysLabelStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignArtist.songPlaysLabelAlpha),
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                }
                SongRowMore(row, RiffRedesignSearch.resultsSongMoreSize, RiffRedesignSearch.resultsSongMoreIcon, RiffColors.white.copy(alpha = RiffRedesignArtist.songSubAlpha))
            }
        }
    }
}

/**
 * Interactive 3D vinyl Record Shelf (`08-artist.html .stage`, `.rec`, `.disc`, `.back2`):
 * Albums and Singles & EPs toggle; front sleeve with peeking vinyl disc and side sleeves angled away;
 * drag or Left/Right arrow keys move the shelf; clicking the front sleeve or Songs button turns it over
 * to its first 8 songs with play bars, "Most played: …", close, and "All N songs".
 */
@Composable
internal fun ArtistRecordShelf(
    albums: ProviderHomeSection?,
    singles: ProviderHomeSection?,
    details: RecordDetails?,
    owner: String,
    localTracks: List<SongItem>,
    playingId: String?,
    playing: Boolean,
    onPlay: (ProviderHomeCard, Int?) -> Unit,
    onOpen: (ProviderHomeCard) -> Unit,
    onAll: (ProviderHomeSection) -> Unit = {},
    modifier: Modifier = Modifier,
    tone: Color = RiffRedesignArtist.defaultTone,
    initialIndex: Int = 0,
    initialTurned: Boolean = false,
    recordLineOverride: String? = null,
    recordAllLabelOverride: String? = null,
    recordMostPlayedOverride: String? = null,
    recordTrackShares: List<Float>? = null,
) {
    val both = albums != null && singles != null
    var singlesShown by remember(albums, singles) { mutableStateOf(albums == null) }
    val shelf = (if (singlesShown) singles else albums) ?: albums ?: singles ?: return
    val cards = shelf.cards
    if (cards.isEmpty()) return

    var activeIndex by remember(shelf, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, cards.lastIndex))
    }
    var turned by remember(shelf, initialTurned) { mutableStateOf(initialTurned) }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    // Owner, 12 December 2026 ("flipping though the albums in a artist page ... better transition animations"): the
    // shelf glides on a spring between records, every sleeve placed from where the shelf stands now, not jumping.
    val shelfMotion = LocalMotionPolicy.current
    val shown by animateFloatAsState(
        // The shelf follows the hand; half a record's drag brings the next one to the front.
        (activeIndex - dragAccum / RECORD_DRAG_PX).coerceIn(-0.35f, cards.lastIndex + 0.35f),
        shelfSpring(shelfMotion),
        label = "record shelf",
    )

    val activeCard = cards[activeIndex.coerceIn(0, cards.lastIndex)]
    val page = details?.page(activeCard)
    LaunchedEffect(turned, activeCard.key()) {
        if (turned && page == null && activeCard.browseId != null) details?.want(activeCard)
    }
    val songs = remember(activeCard, page, localTracks) { recordShelfTracks(activeCard, page, localTracks) }
    val allLabel = recordAllLabelOverride ?: recordAllSongsLabel(activeCard, page) ?: if (songs.size == 1) "The song" else "All ${songs.size} songs"
    val activeSongItem = remember(activeCard, owner) { activeCard.song(owner) }
    val frontColor by rememberArtworkColour(activeSongItem)
    val infoLine = recordLineOverride ?: recordLine(activeCard, page)
    val density = LocalDensity.current

    Column(modifier.fillMaxWidth()) {
        ArtistSectionHeader(
            title = if (both) "Records" else shelf.title,
            onSeeAll = if (shelf.more != null || cards.size > 1) {
                { onAll(shelf) }
            } else null,
        )
        if (both) {
            Row(
                Modifier.padding(top = RiffRedesignArtist.chipsTop),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.chipsGap),
            ) {
                ArtistChip("Albums", !singlesShown) {
                    singlesShown = false
                    turned = false
                }
                ArtistChip("Singles & EPs", singlesShown) {
                    singlesShown = true
                    turned = false
                }
            }
        }

        EscapeLayer(turned) { turned = false }
        // 3D Stage (.stage) + optional turned-over overlay (.back2).
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = RiffRedesignArtist.stageTop)
                .height(RiffRedesignArtist.stageHeight)
                .focusable()
                .onKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        when (ev.key) {
                            Key.DirectionLeft -> {
                                if (activeIndex > 0) { activeIndex--; turned = false }
                                true
                            }
                            Key.DirectionRight -> {
                                if (activeIndex < cards.lastIndex) { activeIndex++; turned = false }
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                // G11: keyed by the shelf, not its length, so Albums and Singles with as many records each still drag.
                .pointerInput(shelf) {
                    detectHorizontalDragGestures(
                        onDragEnd = { dragAccum = 0f },
                        onDragCancel = { dragAccum = 0f },
                        onHorizontalDrag = { _, delta ->
                            dragAccum += delta
                            if (dragAccum <= -RECORD_DRAG_PX / 2f && activeIndex < cards.lastIndex) {
                                activeIndex++
                                turned = false
                                dragAccum += RECORD_DRAG_PX
                            } else if (dragAccum >= RECORD_DRAG_PX / 2f && activeIndex > 0) {
                                activeIndex--
                                turned = false
                                dragAccum -= RECORD_DRAG_PX
                            }
                        },
                    )
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            // Soft colour wash behind front sleeve.
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(frontColor.copy(alpha = RiffRedesignArtist.washAlpha), Color.Transparent),
                                center = Offset(size.width / 2f, size.height * 0.56f),
                                radius = size.height * 0.95f,
                            ),
                        )
                    },
            )

            // Side records angled away; they fade while the front record is turned over, and come back as it closes (G11).
            val aside by animateFloatAsState(
                if (turned) 0f else 1f,
                if (turned) GlassMotion.exit(GlassMotion.selectionMs, shelfMotion) else GlassMotion.timed(GlassMotion.selectionMs, shelfMotion),
                label = "record sleeves",
            )
            val asideGone by remember { derivedStateOf { aside <= 0.001f } }
            if (!turned || !asideGone) {
                cards.forEachIndexed { idx, card ->
                    val d = idx - shown
                    if (idx != activeIndex && abs(d) <= 3.5f) {
                        val place = shelfPlace(d)
                        val shape = RoundedCornerShape(RiffRedesignArtist.sleeveCorner)
                        val sideSong = remember(card, owner) { card.song(owner) }
                        Box(
                            Modifier
                                .zIndex(10f - abs(d))
                                .padding(top = RiffRedesignArtist.sleeveTop)
                                .size(RiffRedesignArtist.sleeveSize)
                                .graphicsLayer {
                                    alpha = aside
                                    translationX = place.tx * density.density
                                    rotationY = place.rotation
                                    scaleX = place.scale
                                    scaleY = place.scale
                                    cameraDistance = RiffRedesignArtist.sleeveCameraDistance * density.density
                                }
                                .shadow(RiffRedesignArtist.sleeveShadow, shape)
                                .clip(shape)
                                .background(RiffPageColour.slot)
                                .riffClickable(focusShape = shape, role = Role.Button, label = card.title) {
                                    activeIndex = idx
                                },
                        ) {
                            Box(Modifier.fillMaxSize().trackArtwork(sideSong, requestPixels = 384, fallbackKey = card.collectionFallbackKey()))
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = place.dim)))
                        }
                    }
                }
                // The front record arrives along the same path the side sleeves take.
                val front = shelfPlace(activeIndex - shown)

                // Peeking grooved vinyl disc above the front sleeve.
                ArtistVinylDisc(
                    coverTrack = activeSongItem,
                    modifier = Modifier
                        .zIndex(19f)
                        .padding(top = RiffRedesignArtist.discTop)
                        .graphicsLayer {
                            val away = abs(activeIndex - shown).coerceAtMost(1f)
                            alpha = (1f - away).coerceIn(0f, 1f) * aside
                            translationX = front.tx * density.density
                            translationY = away * RiffMotionTokens.recordTitleSlide.toPx()
                        },
                )

                // Front record sleeve (.rec).
                val sleeveShape = RoundedCornerShape(RiffRedesignArtist.sleeveCorner)
                Box(
                    Modifier
                        .zIndex(20f)
                        .padding(top = RiffRedesignArtist.sleeveTop)
                        .size(RiffRedesignArtist.sleeveSize)
                        .graphicsLayer {
                            alpha = aside
                            translationX = front.tx * density.density
                            rotationY = front.rotation
                            scaleX = front.scale
                            scaleY = front.scale
                            cameraDistance = RiffRedesignArtist.sleeveCameraDistance * density.density
                        }
                        .shadow(RiffRedesignArtist.sleeveShadow, sleeveShape)
                        .clip(sleeveShape)
                        .background(RiffPageColour.slot)
                        .riffClickable(focusShape = sleeveShape, role = Role.Button, label = activeCard.title) {
                            turned = true
                        }
                        .testTag("record_card:${activeCard.title}"),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(activeSongItem, requestPixels = 512, fallbackKey = activeCard.collectionFallbackKey()))
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0f to RiffColors.white.copy(alpha = RiffRedesignArtist.sleeveHighlightAlpha),
                                    0.03f to Color.Transparent,
                                    0.92f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = RiffRedesignArtist.sleeveShadeAlpha),
                                ),
                            ),
                    )
                }
            }

            // Turned-over record panel (.back2), turning over into view.
            // The panel keeps the record it was opened for until it has gone.
            val panelHeld = remember { arrayOfNulls<Triple<ProviderHomeCard, List<ProviderHomeCard>, String>>(1) }
            if (turned || panelHeld[0] == null) panelHeld[0] = Triple(activeCard, songs, allLabel)
            androidx.compose.animation.AnimatedVisibility(
                turned,
                modifier = Modifier.zIndex(30f),
                enter = androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.selectionMs, shelfMotion)) +
                    androidx.compose.animation.scaleIn(GlassMotion.timed(GlassMotion.selectionMs, shelfMotion), initialScale = RiffMotionTokens.recordTurnScale),
                exit = androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.pressMs, shelfMotion)) +
                    androidx.compose.animation.scaleOut(GlassMotion.exit(GlassMotion.pressMs, shelfMotion), targetScale = RiffMotionTokens.recordTurnScale),
            ) {
                val (panelCard, panelSongs, panelLabel) = panelHeld[0] ?: return@AnimatedVisibility
                ArtistRecordTurnedPanel(
                    card = panelCard,
                    coverTrack = remember(panelCard, owner) { panelCard.song(owner) },
                    songs = panelSongs,
                    shares = recordTrackShares ?: playShares(panelSongs),
                    mostPlayedTitle = recordMostPlayedOverride ?: panelSongs.maxByOrNull { it.facts?.number ?: 0L }?.takeIf { (it.facts?.number ?: 0L) > 0L }?.title,
                    allLabel = panelLabel,
                    playingId = playingId,
                    onPlaySong = { idx -> onPlay(panelCard, idx) },
                    onOpenAll = { onOpen(panelCard) },
                    onClose = { turned = false },
                    modifier = Modifier
                        .offset(y = RiffRedesignArtist.turnedTopOffset),
                )
            }
        }

        // Info row below stage (.info).
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = RiffRedesignArtist.recordInfoTop),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.recordInfoGap),
        ) {
            Column(Modifier.weight(RiffRedesignShell.fullFraction).graphicsLayer {
                // The title and its line slide with the shelf and settle as the record comes to the front.
                val off = activeIndex - shown
                translationX = off.coerceIn(-1f, 1f) * RiffMotionTokens.recordTitleSlide.toPx()
                alpha = (1f - abs(off).coerceAtMost(1f) * RiffMotionTokens.recordTitleDim).coerceIn(0f, 1f)
            }) {
                RiffText(
                    text = activeCard.title,
                    style = RiffRedesignArtist.recordTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (infoLine.isNotBlank()) {
                    Spacer(Modifier.height(RiffRedesignArtist.recordSubTop))
                    RiffText(
                        text = infoLine,
                        style = RiffRedesignArtist.recordSubStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignArtist.recordSubAlpha),
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            ArtistRoundAction(
                label = if (turned) "Close songs" else "Songs",
                icon = if (turned) RiffIcons.Close else RiffIcons.Queue,
                light = false,
                tone = tone,
                onClick = { turned = !turned },
            )
            ArtistRoundAction(
                label = "Play ${activeCard.title}",
                icon = RiffIcons.Play,
                light = true,
                tone = tone,
                onClick = { onPlay(activeCard, 0) },
            )
        }
    }
}

@Composable
private fun ArtistVinylDisc(
    coverTrack: SongItem,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(RiffRedesignArtist.discSize)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(color = RiffRedesignArtist.vinylGrooveDark, radius = r)
            var groove = r - 4f
            while (groove > r * 0.36f) {
                drawCircle(color = RiffRedesignArtist.vinylGrooveLight, radius = groove, style = Stroke(width = 1.5f))
                groove -= 4f
            }
            drawCircle(
                brush = Brush.sweepGradient(
                    0f to Color.Transparent,
                    0.12f to RiffColors.white.copy(alpha = RiffRedesignArtist.vinylShineAlpha),
                    0.22f to Color.Transparent,
                    0.62f to RiffColors.white.copy(alpha = RiffRedesignArtist.vinylShineSecondAlpha),
                    0.72f to Color.Transparent,
                    1f to Color.Transparent,
                ),
                radius = r,
            )
        }
        Box(
            Modifier
                .size(RiffRedesignArtist.discLabelSize)
                .clip(CircleShape)
                .background(RiffPageColour.slot),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(coverTrack, requestPixels = 160))
            Box(
                Modifier
                    .size(RiffRedesignArtist.discHoleSize)
                    .clip(CircleShape)
                    .background(RiffRedesignArtist.vinylHoleColor),
            )
        }
    }
}

@Composable
private fun ArtistRecordTurnedPanel(
    card: ProviderHomeCard,
    coverTrack: SongItem,
    songs: List<ProviderHomeCard>,
    shares: List<Float>?,
    mostPlayedTitle: String?,
    allLabel: String,
    playingId: String?,
    onPlaySong: (Int) -> Unit,
    onOpenAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignArtist.turnedCorner)
    Box(
        modifier
            .width(RiffRedesignArtist.turnedWidth)
            .wrapContentHeight(unbounded = true, align = Alignment.Top)
            .shadow(RiffRedesignArtist.turnedShadow, shape)
            .clip(shape)
            .testTag("record_flip:${card.title}"),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .blur(RiffRedesignArtist.turnedBlur)
                .trackArtwork(coverTrack, requestPixels = 256, fallbackKey = card.collectionFallbackKey()),
        )
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = RiffRedesignArtist.turnedScrimAlpha)))
        Column(Modifier.fillMaxWidth().padding(vertical = RiffRedesignArtist.turnedPadY)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = RiffRedesignArtist.turnedHeadStart,
                        end = RiffRedesignArtist.turnedHeadEnd,
                        bottom = RiffRedesignArtist.turnedHeadBottom,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    RiffText("Songs", style = RiffRedesignArtist.turnedTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    if (!mostPlayedTitle.isNullOrBlank()) {
                        RiffText(
                            text = "Most played: $mostPlayedTitle",
                            style = RiffRedesignArtist.recordSubStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignArtist.turnedSubAlpha),
                            tracked = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    Modifier
                        .size(RiffRedesignArtist.turnedCloseSize)
                        .clip(CircleShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignArtist.turnedCloseBgAlpha), CircleShape)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Close songs", onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Close, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignArtist.pillIcon))
                }
            }

            if (songs.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().height(RiffRedesignArtist.turnedRowHeight).padding(horizontal = RiffRedesignArtist.turnedRowPadX),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    RiffText("No songs listed", style = RiffRedesignArtist.recordSubStyle, color = RiffColors.muted, tracked = false)
                }
            } else {
                songs.take(8).forEachIndexed { idx, track ->
                    val share = shares?.getOrNull(idx) ?: 0f
                    val isNow = playingId != null && track.videoId == playingId
                    val lenText = track.durationMs?.takeIf { it > 0L }?.let(::formatSeeAllTrackTime).orEmpty()
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(RiffRedesignArtist.turnedRowHeight)
                            .drawBehind {
                                if (share > 0.01f) {
                                    val insetX = RiffRedesignArtist.turnedBarInsetX.toPx()
                                    val insetY = RiffRedesignArtist.turnedBarInsetY.toPx()
                                    val barW = ((size.width - insetX * 2f) * share.coerceIn(0f, 1f)).coerceAtLeast(0f)
                                    drawRoundRect(
                                        color = RiffColors.white.copy(alpha = RiffRedesignArtist.turnedBarAlpha),
                                        topLeft = Offset(insetX, insetY),
                                        size = Size(barW, size.height - insetY * 2f),
                                        cornerRadius = CornerRadius(RiffRedesignArtist.turnedBarCorner.toPx()),
                                    )
                                }
                            }
                            .riffClickable(role = Role.Button, label = track.title) { onPlaySong(idx) }
                            .padding(horizontal = RiffRedesignArtist.turnedRowPadX),
                    ) {
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            RiffText(
                                text = "${idx + 1}",
                                style = RiffRedesignArtist.turnedLenStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignArtist.turnedMutedAlpha),
                                tracked = false,
                                maxLines = 1,
                                modifier = Modifier.width(RiffRedesignArtist.turnedNumWidth),
                            )
                            RiffText(
                                text = track.title,
                                style = if (isNow) RiffRedesignArtist.turnedRowNowStyle else RiffRedesignArtist.turnedRowStyle,
                                color = if (isNow) accent else RiffColors.white,
                                tracked = false,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                            )
                            if (lenText.isNotBlank()) {
                                RiffText(
                                    text = lenText,
                                    style = RiffRedesignArtist.turnedLenStyle,
                                    color = RiffColors.white.copy(alpha = RiffRedesignArtist.turnedMutedAlpha),
                                    tracked = false,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(RiffRedesignArtist.turnedAllHeight)
                    .riffClickable(role = Role.Button, label = allLabel, onClick = onOpenAll),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(allLabel, style = RiffRedesignArtist.turnedAllStyle, color = RiffColors.white, tracked = false, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ArtistChip(label: String, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffRedesignArtist.chipCorner)
    Box(
        Modifier
            .height(RiffRedesignArtist.chipHeight)
            .clip(shape)
            .background(if (active) RiffColors.white else Color.Black.copy(alpha = RiffRedesignArtist.chipBgAlpha), shape)
            .then(
                if (!active) Modifier.border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignArtist.chipRimAlpha), shape)
                else Modifier,
            )
            .riffClickable(focusShape = shape, role = Role.Tab, label = label, onClick = onClick)
            .semantics {
                selected = active
                contentDescription = label
            }
            .padding(horizontal = RiffRedesignArtist.chipPadX),
        contentAlignment = Alignment.Center,
    ) {
        RiffText(
            text = label,
            style = RiffRedesignArtist.chipStyle,
            color = if (active) Color.Black else RiffColors.white,
            tracked = false,
            maxLines = 1,
        )
    }
}

@Composable
private fun ArtistOnScreenSection(
    artistName: String,
    sections: ArtistSections,
    wide: Boolean,
    owner: String,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    val videos = sections.videos
    val live = sections.live
    val both = videos != null && live != null
    var liveShown by remember(videos, live) { mutableStateOf(videos == null) }
    val shelf = (if (liveShown) live else videos) ?: videos ?: live ?: return
    val first = shelf.cards.firstOrNull() ?: return
    val rest = shelf.cards.drop(1).take(4)

    Column(modifier) {
        ArtistSectionHeader(
            title = if (both) "On screen" else shelf.title,
            // A shelf of live shows links to the artist's own page, which holds no list of them.
            onSeeAll = if (shelf.more != null && !shelf.more.browseId.startsWith("UC")) {
                {
                    dispatch(
                        DesktopCommand.OpenSeeAll(
                            title = if (both) "On screen" else shelf.title,
                            source = artistName,
                            browseId = shelf.more?.browseId,
                            params = shelf.more?.params,
                            kind = "videos",
                        ),
                    )
                }
            } else null,
        )
        if (both) {
            Row(
                Modifier.padding(top = RiffRedesignArtist.chipsTop, bottom = RiffRedesignArtist.onScreenChipsBottom),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.chipsGap),
            ) {
                ArtistChip("Videos", !liveShown) { liveShown = false }
                ArtistChip("Live shows", liveShown) { liveShown = true }
            }
        }

        if (wide) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.screenGapX),
                verticalAlignment = Alignment.Top,
            ) {
                ArtistFeaturedVideoCard(
                    card = first,
                    owner = owner,
                    onClick = { watchCard(first, owner, dispatch) },
                    modifier = Modifier.width(RiffRedesignArtist.leftColWidth),
                )
                Column(
                    Modifier.weight(RiffRedesignShell.fullFraction),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignArtist.screenGapY),
                ) {
                    val row1 = rest.take(2)
                    val row2 = rest.drop(2).take(2)
                    if (row1.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.screenGapX)) {
                            row1.forEach { v -> ArtistSmallVideoCard(v, owner, { watchCard(v, owner, dispatch) }, Modifier.weight(RiffRedesignShell.fullFraction)) }
                            if (row1.size == 1) Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                        }
                    }
                    if (row2.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.screenGapX)) {
                            row2.forEach { v -> ArtistSmallVideoCard(v, owner, { watchCard(v, owner, dispatch) }, Modifier.weight(RiffRedesignShell.fullFraction)) }
                            if (row2.size == 1) Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignArtist.screenGapY)) {
                ArtistFeaturedVideoCard(first, owner, { watchCard(first, owner, dispatch) }, Modifier.fillMaxWidth())
                rest.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.screenGapX)) {
                        pair.forEach { v -> ArtistSmallVideoCard(v, owner, { watchCard(v, owner, dispatch) }, Modifier.weight(RiffRedesignShell.fullFraction)) }
                        if (pair.size == 1) Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistFeaturedVideoCard(
    card: ProviderHomeCard,
    owner: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignArtist.videoBigCorner)
    val song = remember(card, owner) { card.song(owner) }
    Box(
        modifier
            .height(RiffRedesignArtist.videoBigHeight)
            .clip(shape)
            .background(RiffPageColour.slot)
            .riffClickable(focusShape = shape, role = Role.Button, label = "Watch ${card.title}", onClick = onClick)
            .testTag("artist_video"),
    ) {
        Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 1024))
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        RiffRedesignArtist.videoBigScrimStop to Color.Transparent,
                        RiffOpacity.opaque to Color.Black.copy(alpha = RiffRedesignArtist.videoBigScrimAlpha),
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = RiffRedesignArtist.videoBigCapStart, bottom = RiffRedesignArtist.videoBigCapBottom, end = RiffRedesignArtist.videoBigPlaySize + RiffRedesignArtist.videoBigPlayEnd),
        ) {
            RiffText(card.title, style = RiffRedesignArtist.videoBigTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = card.facts?.count?.let(::inRiffCounts) ?: withPlayCount(card.subtitle, rememberPlayCount(card))
            if (sub.isNotBlank()) {
                RiffText(sub, style = RiffRedesignArtist.recordSubStyle, color = RiffColors.white.copy(alpha = RiffRedesignArtist.turnedSubAlpha), tracked = false, maxLines = 1)
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = RiffRedesignArtist.videoBigPlayEnd, bottom = RiffRedesignArtist.videoBigPlayBottom)
                .size(RiffRedesignArtist.videoBigPlaySize)
                .clip(CircleShape)
                .background(RiffColors.white.copy(alpha = RiffRedesignArtist.videoBigPlayAlpha), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.Play, tint = Color.Black, modifier = Modifier.size(RiffRedesignArtist.videoBigPlayIcon))
        }
    }
}

@Composable
private fun ArtistSmallVideoCard(
    card: ProviderHomeCard,
    owner: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignArtist.videoSmallCorner)
    val lenShape = RoundedCornerShape(RiffRedesignArtist.videoLenCorner)
    val song = remember(card, owner) { card.song(owner) }
    val len = card.durationMs?.takeIf { it > 0L }?.let(::formatSeeAllTrackTime).orEmpty()
    Column(
        modifier
            .riffClickable(focusShape = shape, role = Role.Button, label = "Watch ${card.title}", onClick = onClick)
            .testTag("artist_video_small"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignArtist.videoSmallHeight)
                .clip(shape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 512))
            if (len.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(RiffRedesignArtist.videoLenInset)
                        .clip(lenShape)
                        .background(Color.Black.copy(alpha = RiffRedesignArtist.videoLenBgAlpha), lenShape)
                        .padding(horizontal = RiffRedesignArtist.videoLenPadX, vertical = RiffRedesignArtist.videoLenPadY),
                ) {
                    RiffText(len, style = RiffRedesignArtist.videoLenStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignArtist.videoSmallTitleTop))
        RiffText(card.title, style = RiffRedesignArtist.videoSmallTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub = card.facts?.count?.let(::inRiffCounts) ?: withPlayCount(card.subtitle, rememberPlayCount(card))
        if (sub.isNotBlank()) {
            RiffText(sub, style = RiffRedesignArtist.recordSubStyle, color = RiffColors.white.copy(alpha = RiffRedesignArtist.videoSubAlpha), tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ArtistFansSection(
    shelf: ProviderHomeSection,
    owner: String,
    dispatch: HostCommandSink,
) {
    Column(Modifier.fillMaxWidth()) {
        ArtistSectionHeader(title = shelf.title)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignArtist.fansGap),
        ) {
            shelf.cards.take(5).forEach { card ->
                val song = remember(card, owner) { card.song(owner) }
                Column(
                    Modifier
                        .width(RiffRedesignArtist.fanSize)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = card.title) {
                            card.browseId?.let { id ->
                                if (id.startsWith("UC")) dispatch(DesktopCommand.OpenArtistDetail(id))
                                else dispatch(DesktopCommand.BrowseProvider(id, accountScope = owner.takeIf { it.startsWith("account_") }))
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(RiffRedesignArtist.fanSize)
                            .clip(CircleShape)
                            .background(RiffPageColour.slot)
                            .testTag("tile_artwork_round:${card.title}"),
                    ) {
                        Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 320))
                    }
                    Spacer(Modifier.height(RiffRedesignArtist.fanTitleTop))
                    RiffText(
                        text = card.title,
                        style = RiffRedesignArtist.videoSmallTitleStyle.copy(textAlign = TextAlign.Center),
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (card.subtitle.isNotBlank()) {
                        RiffText(
                            text = inRiffDots(card.subtitle),
                            style = RiffRedesignArtist.recordSubStyle.copy(textAlign = TextAlign.Center),
                            color = RiffColors.white.copy(alpha = RiffRedesignArtist.videoSubAlpha),
                            tracked = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistAboutSection(name: String, biography: String, views: String) {
    var expanded by remember(name) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        ArtistSectionHeader(title = "About")
        if (biography.isNotBlank()) {
            RiffText(
                text = biography,
                style = RiffRedesignArtist.aboutBodyStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignArtist.aboutBodyAlpha),
                tracked = false,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("artist_about"),
            )
        }
        if (views.isNotBlank() || biography.isNotBlank()) {
            Spacer(Modifier.height(RiffRedesignArtist.aboutFooterTop))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (views.isNotBlank()) {
                    val parts = views.split(" ", limit = 2)
                    val annotated = buildAnnotatedString {
                        withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.Bold, fontSize = RiffRedesignArtist.aboutBoldStyle.fontSize)) {
                            append(parts[0])
                        }
                        if (parts.size > 1) {
                            append(" ${parts[1]}")
                        }
                    }
                    RiffText(
                        text = annotated,
                        style = RiffRedesignArtist.recordSubStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignArtist.videoSubAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                } else {
                    Spacer(Modifier.width(RiffDesktop.zero))
                }
                if (biography.isNotBlank()) {
                    Box(Modifier.clickable(role = Role.Button, onClickLabel = if (expanded) "Less" else "More") { expanded = !expanded }) {
                        RiffText(
                            text = if (expanded) "Less" else "More",
                            style = RiffRedesignArtist.aboutBoldStyle,
                            color = RiffColors.white,
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** Sticky top bar that takes the artist's name and Play button once the hero photo scrolls past (`08-artist-scroll.png`). */
@Composable
private fun BoxScope.ArtistStickyBar(
    name: String,
    tone: Color,
    shown: () -> Float,
    canPlay: Boolean,
    playing: Boolean,
    onPlay: () -> Unit,
) {
    val progress = shown()
    val alpha = stickyTitleAlpha(progress)
    Box(
        Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .height(RiffRedesignArtist.stickyHeight)
            .drawBehind {
                if (progress > RiffRedesignShell.alphaMinVisible) {
                    drawRect(
                        Brush.verticalGradient(
                            RiffOpacity.transparent to tone,
                            RiffRedesignArtist.stickyOpaqueStop to tone,
                            RiffOpacity.opaque to Color.Transparent,
                        ),
                        alpha = progress,
                    )
                }
            }
            .testTag("artist_bar"),
    ) {
        if (alpha > RiffRedesignShell.alphaMinVisible) {
            RiffText(
                text = name,
                style = RiffRedesignArtist.stickyNameStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = RiffRedesignArtist.stickyNameLeft, top = RiffRedesignArtist.stickyNameTop, end = RiffRedesignArtist.stickyNameLeft)
                    .graphicsLayer { this.alpha = alpha }
                    .testTag("artist_bar_title"),
            )
            if (canPlay) {
                ArtistRoundAction(
                    label = "Play",
                    icon = RiffIcons.Play,
                    light = true,
                    tone = tone,
                    size = RiffRedesignArtist.stickyPlaySize,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = RiffRedesignArtist.stickyPlayRight, top = RiffRedesignArtist.stickyPlayTop)
                        .graphicsLayer { this.alpha = alpha },
                    onClick = onPlay,
                )
            }
        }
    }
}

/** T6.2: the disc that peeks from behind a record while the pointer is over it, turning as a record does. */
@Composable
internal fun SpinningDisc(title: String, visible: Boolean, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val rotation = if (visible && !motion.reduced) {
        val transition = rememberInfiniteTransition(label = "record disc $title")
        transition.animateFloat(0f, 360f, infiniteRepeatable(tween(5_600, easing = LinearEasing)), label = "disc angle") // motion: loop
    } else null
    if (!visible) return
    Box(
        modifier
            .size(RiffCollection.artwork)
            .graphicsLayer { this.rotationZ = rotation?.value ?: 0f }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = RiffOpacity.nearOpaque))
            .semantics { contentDescription = "Record disc" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(RiffCollection.mark).clip(CircleShape).background(RiffColors.white.copy(alpha = RiffOpacity.rim)))
    }
}

private fun watchCard(card: ProviderHomeCard, owner: String, dispatch: HostCommandSink) {
    dispatch(DesktopCommand.PlayTrack(card.song(owner).copy(isVideo = true)))
    // Owner, 9 December 2026: a video is watched, as on the phone; its picture plays in the video player.
    dispatch(DesktopCommand.OpenVideoPlayer)
}

/** The artist's own Songs shelf ("Songs", "Top songs"), whose cards are playable; null when the page has none. */
internal fun artistSongsShelf(shelves: List<ProviderHomeSection>): ProviderHomeSection? = shelves.firstOrNull { shelf ->
    shelf.title.contains("song", ignoreCase = true) && shelf.cards.any { it.videoId != null }
}

/** 0 while the picture is in view, 1 once the name has gone under the bar. */
internal fun barShown(item: Int, offset: Int, hero: Float, bar: Float): Float =
    if (item > 0) 1f else ((offset - (hero - bar * 4f)) / bar).coerceIn(0f, 1f)

/** Crossfade curve for the sticky bar title: fades in from 20% to 100%, overlapping the hero name with no blank gap. */
internal fun stickyTitleAlpha(shown: Float): Float = ((shown - .2f) / .8f).coerceIn(0f, 1f)

/** Width of an artist top-song colour bar starting at [startX] for play share [share] in 0..1. */
internal fun artistSongBarWidth(totalWidth: Float, startX: Float, share: Float): Float =
    (totalWidth - startX).coerceAtLeast(0f) * share.coerceIn(0f, 1f)

/** A cover colour pulled towards ink so a row's text stays readable; the phone's .38 shade. */
private fun coverTint(cover: Color): Color = lerp(cover, RiffColors.ink, .38f)

/** G11: how far the hand moves for one record. */
private const val RECORD_DRAG_PX = 180f

/** The songs a record's back shows: the fetched page first, then whatever this page already knows. */
internal fun recordShelfTracks(card: ProviderHomeCard, page: DesktopCatalogPage?, localTracks: List<SongItem>): List<ProviderHomeCard> {
    val fromPage = page?.let { recordTracks(card, it) }.orEmpty()
    if (fromPage.isNotEmpty()) return fromPage.map { it.heard() }
    return localTracks.filter { song ->
        song.albumId == card.browseId || song.album.equals(card.title, ignoreCase = true)
    }.map { it.recordCard() }
}

/** "All 13 songs"; the count the record header states, else the songs it lists. */
internal fun recordAllSongsLabel(card: ProviderHomeCard, page: DesktopCatalogPage?): String? {
    val count = page?.headerSongCount ?: page?.albumTracks?.size?.takeIf { it > 0 } ?: page?.cards?.size?.takeIf { it > 0 }
    return count?.let { "All $it songs" }
}

/** A page of the record's songs built from the artist page's own list, for when no provider page was passed in. */
private fun localRecordPage(id: String, cards: List<ProviderHomeCard>, tracks: List<SongItem>): DesktopCatalogPage {
    val card = cards.firstOrNull { it.browseId == id }
    val songs = tracks.filter { song -> song.albumId == id || (card != null && song.album.equals(card.title, true)) }
        .map { it.recordCard() }
    return DesktopCatalogPage(
        cards = songs,
        next = null,
        title = card?.title.orEmpty(),
        albumTracks = songs,
        artistName = card?.subtitle.orEmpty(),
        artworkUrl = card?.artworkUrl,
    )
}

private fun SongItem.recordCard(): ProviderHomeCard = ProviderHomeCard(
    title = title,
    subtitle = artist,
    artworkUrl = artworkUrl,
    videoId = accountVideoId(),
    kind = CatalogKind.Song,
    albumId = albumId,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber,
)

/** Where a sleeve [d] places from the front stands on the record shelf; fractional while the shelf glides. */
internal class ShelfPlace(val tx: Float, val rotation: Float, val scale: Float, val dim: Float)

internal fun shelfPlace(d: Float): ShelfPlace {
    val k = d.coerceIn(-1f, 1f)
    val far = abs(d).coerceAtMost(3f)
    return ShelfPlace(
        tx = k * RiffRedesignArtist.sleeveStepNear + (d - k) * RiffRedesignArtist.sleeveStepFar,
        rotation = -k * RiffRedesignArtist.sleeveRotateDeg,
        scale = 1f - far * RiffRedesignArtist.sleeveScaleStep,
        dim = (abs(d) * RiffRedesignArtist.sleeveDimStep).coerceAtMost(RiffRedesignArtist.sleeveMaxDimAlpha),
    )
}

/** "3.3B plays" and "1 play" without their last word. */
internal fun withoutPlaysWord(count: String): String = count.trim().removeSuffix("plays").removeSuffix("play").removeSuffix("views").removeSuffix("view").trim()
