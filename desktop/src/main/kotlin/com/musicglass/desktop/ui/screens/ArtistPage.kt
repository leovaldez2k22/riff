package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How many songs Top songs lists: ten, five to a column, as every desktop page has shown them. */
internal const val ARTIST_TOP_SONGS = 10
/** T6.2: the five most played songs carry the play-share bars; the rest stay readable rows. */
internal const val ARTIST_PLAY_BARS = 5
/** The row's cover tint and the play bars' own alphas, named so the design lint sees tokens rather than literals. */
private const val ARTIST_ROW_TINT_TOP = .42f
private const val ARTIST_ROW_TINT_BOTTOM = .22f
private const val ARTIST_BAR_TOP_ALPHA = .56f
private const val ARTIST_BAR_MIDDLE_ALPHA = .44f
private const val ARTIST_BAR_BOTTOM_ALPHA = .34f

/** The four corners of an artist page's own measures; no literal is repeated in the composables below. */
private object RiffArtistUi {
    val bar = RiffSpace.compactRow
    val widest = RiffRevamp.readingWidth
    val recordCard = RiffHome.tile
    val recordBack = RiffHome.tile * 1.8f
    val recordBackHeight = RiffHome.tile * 3f
    val wideAspect = 16f / 9f
    val heroNamePad = RiffSpace.block
    val barTitlePad = RiffSpace.item
    val barPlay = RiffSpace.touch
    val shelfTop = RiffSpace.section
    val topBarStart = RiffSpace.tight
    val captionGap = RiffSpace.tight
    val recordSongRow = RiffSpace.listRow
    val recordSongArt = RiffDesktop.compactArtwork
    val disc = RiffCollection.artwork
    val audienceBar = RiffSpace.progressLine
    val equalizerBar = RiffSpace.tight
    val videoTitlePad = RiffSpace.block
}

/**
 * 0.50.0 Phase 5.1 (T6.2), rebuilt from the phone's artist page: a photo that shrinks under a sticky bar carrying the
 * name as the hero name fades, Play / Shuffle / Radio and the monthly audience, the Top five songs as a chart of their
 * plays, the records as a shelf that flips to its songs, the wide videos and live performances, similar artists, and the
 * biography. The page keeps the desktop's older album and fans shelves too, so a local library and a provider page look
 * alike.
 */
@Composable
internal fun ArtistPage(state: CollectionScreenState, albums: List<AlbumItem>, dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    /** T6.2: a record opened elsewhere is free; null builds one from this page's songs. */
    recordDetails: RecordDetails? = null,
    biography: String = "",
    views: String = "") {
    val motion = LocalMotionPolicy.current
    val songsShelf = remember(state.shelves) { artistSongsShelf(state.shelves) }
    val sections = remember(state.shelves) { artistSections(state.shelves) }
    val topCards = remember(songsShelf) { songsShelf?.cards?.filter { it.videoId != null }.orEmpty() }
    val tracks = remember(state.tracks, topCards, state.owner) {
        topCards.map { it.song(state.owner) }.ifEmpty { state.tracks }
    }
    val shares = remember(topCards) { playShares(topCards) }
    val playingId = collectHostSlice<String?>(null) { it.currentTrack.id.removePrefix("youtube:").takeIf(String::isNotBlank) }
    val playing = collectHostSlice(false) { it.isPlaying }
    // The record shelf reads its songs lazily. With no provider page passed in, the page's own songs stand in, so a
    // record still opens instantly and a fetched page can replace it without changing the shelf.
    val recordCards = remember(state.shelves, albums) {
        sections.albums?.cards.orEmpty() + sections.singles?.cards.orEmpty()
    }
    val details = remember(recordDetails, recordCards, state.tracks) {
        recordDetails ?: RecordDetails(load = { id ->
            Result.success(localRecordPage(id, recordCards, state.tracks))
        })
    }
    val realPhoto = state.artwork?.takeIf { it.artworkUrl != null || it.artworkKey != null }
    val photo = realPhoto ?: tracks.firstOrNull()
    val tone by rememberArtworkTone(photo ?: EmptyDesktopTrack)
    val ground = Color.Black.copy(alpha = RiffOpacity.photoScrim).compositeOver(tone)
    val entrance = remember { androidx.compose.animation.core.Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduced) entrance.animateTo(1f, GlassMotion.timed(GlassMotion.artworkMs, motion))
    }
    val scale by animateFloatAsState(if (motion.reduced) 1f else 1.03f - .03f * entrance.value,
        GlassMotion.timed(GlassMotion.ambientMs, motion), label = "artist photo scale")
    val lead = LocalSidebarClearance.current
    ShareToneWithTopBar(tone)
    ShareToneWithShell(tone)
    val surfaces = rememberSurfaceBackdrops(2)
    CompositionLocalProvider(LocalPageTint provides tone, LocalSurfaceBackdrops provides surfaces) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val heroHeight = if (realPhoto != null)
                (maxHeight * .5f).coerceAtLeast(RiffCollection.photoMin) else RiffCollection.photoMin
            val barHeight = RiffArtistUi.bar
            val listState = rememberRiffLazyListState()
            val shown = { barShown(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset,
                with(density) { heroHeight.toPx() }, with(density) { barHeight.toPx() }) }
            val words = Modifier.padding(start = lead + RiffCollection.overPad, end = RiffCollection.overPad)
            Box(Modifier.matchParentSize().background(ground).kyantBackdropSource(surfaces.parts[0]))
            RiffLazyColumn(Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(bottom = RiffPlayerBar.clearance)) {
                item(key = "artist-photo") {
                    Box(Modifier.fillMaxWidth().height(heroHeight).testTag("artist_photo")) {
                        Box(Modifier.matchParentSize().kyantBackdropSource(surfaces.parts[1])) {
                            if (realPhoto != null) {
                                Box(Modifier.matchParentSize().graphicsLayer {
                                    scaleX = scale; scaleY = scale; alpha = entrance.value
                                }.trackArtwork(realPhoto, requestPixels = 2048))
                                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                    RiffCollection.overGradientStart to Color.Transparent,
                                    .82f to tone.copy(alpha = RiffOpacity.strong), 1f to tone)))
                            } else Box(Modifier.matchParentSize().background(tone))
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                .45f to Color.Transparent, 1f to Color.Black.copy(alpha = RiffOpacity.photoScrim))))
                        }
                        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().then(words)
                            .padding(bottom = RiffCollection.overPad), verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(RiffCollection.titlePad)) {
                            if (realPhoto == null && photo != null)
                                Box(Modifier.size(RiffCollection.portrait).clip(CircleShape)
                                    .graphicsLayer { alpha = entrance.value }.trackArtwork(photo, requestPixels = 512)
                                    .testTag("artist_portrait"))
                            ArtistHeading(state, tracks, topCards, dispatch, biography, views,
                                Modifier.weight(1f), shares)
                        }
                    }
                }
                if (tracks.isNotEmpty() || topCards.isNotEmpty()) {
                    item(key = "artist-top") {
                        Row(Modifier.fillMaxWidth().then(words).padding(top = RiffCollection.overPad,
                            bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                            RiffText("Top songs", style = RiffSearch.sectionHeading, modifier = Modifier.weight(1f))
                            songsShelf?.more?.let { more ->
                                RiffMorePill("Top songs") {
                                    dispatch(DesktopCommand.BrowseProvider(more.browseId, params = more.params,
                                        accountScope = state.owner.takeIf { it.startsWith("account_") }))
                                }
                            }
                        }
                    }
                    item(key = "artist-top-rows") {
                        ArtistTopSongs(topCards, tracks, shares, playingId, playing, state.owner,
                            columns = if (maxWidth - lead < RiffRevamp.bentoBreak) 1 else 2,
                            onPlay = { index ->
                                val playable = if (topCards.isNotEmpty()) topCards.map { it.song(state.owner) } else tracks
                                dispatch(DesktopCommand.PlayCollection(playable, index))
                            }, modifier = words)
                    }
                }
                // Older desktop pages carry their own album list; it stays beside the provider's record shelf.
                if (albums.isNotEmpty()) item(key = "artist-albums") {
                    val keys = remember(albums) { occurrenceKeys(albums.map { it.id }) }
                    Box(Modifier.padding(artistShelfPadding(lead))) {
                        RiffShelf("Albums", height = RiffHome.tile, endPad = RiffCollection.overPad,
                            titleStyle = RiffSearch.sectionHeading) {
                            itemsIndexed(albums, key = { index, _ -> keys[index] }, contentType = { _, _ -> "album" }) { _, album ->
                                Box(Modifier.width(RiffHome.tile)) {
                                    LibraryTileCard(LibraryTile(album.id, album.title, album.year.takeIf { it > 0 }?.toString()
                                        ?: album.artist, album.tracks.firstOrNull(), tracks = album.tracks)) {
                                        dispatch(DesktopCommand.OpenAlbumDetail(album.id))
                                    }
                                }
                            }
                        }
                    }
                }
                if (sections.albums != null || sections.singles != null) item(key = "artist-records") {
                    ArtistRecordShelf(
                        albums = sections.albums, singles = sections.singles, details = details,
                        owner = state.owner, localTracks = state.tracks, playingId = playingId, playing = playing,
                        onPlay = { card, at ->
                            val songs = recordShelfTracks(card, details.page(card), state.tracks)
                            if (songs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(songs.map { it.song(state.owner) }, at ?: 0))
                        },
                        onOpen = { card -> card.browseId?.let {
                            dispatch(DesktopCommand.BrowseProvider(it, accountScope = state.owner.takeIf { scope -> scope.startsWith("account_") }))
                        } },
                        onAll = { shelf -> shelf.more?.let { more ->
                            dispatch(DesktopCommand.BrowseProvider(more.browseId, params = more.params,
                                accountScope = state.owner.takeIf { it.startsWith("account_") }))
                        } },
                        modifier = Modifier.padding(artistShelfPadding(lead)),
                    )
                }
                if (sections.videos != null || sections.live != null) item(key = "artist-screen") {
                    ArtistOnScreen(sections, state.owner, dispatch,
                        Modifier.padding(artistShelfPadding(lead)))
                }
                sections.others.forEachIndexed { index, shelf ->
                    if (shelf.cards.isNotEmpty()) item(key = "artist-provider-shelf:$index") {
                        val keys = remember(shelf.cards) { occurrenceKeys(shelf.cards.map { it.key() }) }
                        Box(Modifier.padding(artistShelfPadding(lead))) {
                            RiffShelf(shelf.title, height = RiffHome.tile, endPad = RiffCollection.overPad,
                                titleStyle = RiffSearch.sectionHeading, more = shelf.more?.takeUnless {
                                    it.browseId.startsWith("UC")
                                }?.let { more ->
                                    {
                                        dispatch(DesktopCommand.BrowseProvider(more.browseId, params = more.params,
                                            accountScope = state.owner.takeIf { it.startsWith("account_") }))
                                    }
                                }) {
                                itemsIndexed(shelf.cards, key = { cardIndex, _ -> keys[cardIndex] },
                                    contentType = { _, _ -> "artist-card" }) { _, card ->
                                    ProviderTile(card, false, dispatch, owner = state.owner, size = RiffHome.tile,
                                        nameSize = RiffHome.tileName)
                                }
                            }
                        }
                    }
                }
                sections.similar?.let { shelf -> item(key = "artist-similar") {
                    val keys = remember(shelf.cards) { occurrenceKeys(shelf.cards.map { it.key() }) }
                    Box(Modifier.padding(artistShelfPadding(lead))) {
                        RiffShelf(shelf.title, height = RiffHome.tile, endPad = RiffCollection.overPad,
                            titleStyle = RiffSearch.sectionHeading) {
                            itemsIndexed(shelf.cards, key = { index, _ -> keys[index] },
                                contentType = { _, _ -> "artist" }) { _, card ->
                                ProviderTile(card, false, dispatch, owner = state.owner, size = RiffHome.tile,
                                    nameSize = RiffHome.tileName)
                            }
                        }
                    }
                } }
                if (biography.isNotBlank() || views.isNotBlank()) item(key = "artist-about") {
                    ArtistBiography(state.title, biography, views, words.padding(top = RiffCollection.overPad))
                }
                state.onLoadMore?.let { load ->
                    item(key = "artist-more") { RiffButton("Load more", load, modifier = words.padding(vertical = RiffCollection.overPad)) }
                }
            }
            ArtistStickyBar(state.title, tone, barHeight, shown, tracks.isNotEmpty(), playing,
                onPlay = { dispatch(DesktopCommand.PlayCollection(tracks, 0)) })
        }
    }
}

/**
 * The eyebrow, name, subscriber line and buttons over the band's foot (artist markup, changes 1 and 5). A long name
 * takes the smaller title and may wrap to two lines instead of being cut. T6.2 adds the monthly audience bar.
 */
@Composable
private fun ArtistHeading(state: CollectionScreenState, tracks: List<SongItem>, cards: List<ProviderHomeCard>,
    dispatch: HostCommandSink, biography: String, views: String, modifier: Modifier = Modifier,
    shares: List<Float>?) {
    val long = state.title.length > RiffCollection.longName
    val audience = state.subtitle.ifBlank { biography.lineSequence().firstOrNull().orEmpty() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(RiffCollection.detailGap)) {
        RiffText("ARTIST", style = RiffHome.eyebrowName, color = RiffColors.white, modifier = Modifier.riseIn(0))
        RiffText(state.title, style = if (long) RiffPage.collectionTitle else RiffPage.artistName,
            maxLines = if (long) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.riseIn(0).testTag("artist_name"))
        if (audience.isNotBlank()) {
            RiffText(audience, style = RiffText.body.copy(fontSize = RiffCollection.detailSize), color = RiffColors.white,
                maxLines = 2, modifier = Modifier.riseIn(1).testTag("artist_audience"))
            val share = remember(audience) { audienceShare(audience) }
            if (share != null) Box(Modifier.riseIn(1).widthIn(max = RiffCollection.controlsWidth)
                .height(RiffArtistUi.audienceBar).clip(RoundedCornerShape(RiffArtistUi.audienceBar))
                .background(RiffColors.white.copy(alpha = RiffOpacity.rim)).testTag("artist_audience_bar")) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(share).background(RiffColors.white.copy(alpha = RiffOpacity.strong)))
            }
        }
        Row(Modifier.riseIn(2).padding(top = RiffSpace.item), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffCollection.buttonGap)) {
            ArtistPlay(tracks, dispatch)
            ArtistRound("Shuffle", RiffIcons.Shuffle, enabled = tracks.isNotEmpty()) {
                dispatch(DesktopCommand.PlayCollection(tracks.shuffled(), 0))
            }
            ArtistRound("Radio", RiffIcons.Radio, enabled = tracks.any { it.accountVideoId() != null } || cards.any { it.videoId != null }) {
                (cards.firstNotNullOfOrNull { it.videoId } ?: tracks.firstNotNullOfOrNull { it.accountVideoId() })
                    ?.let { dispatch(DesktopCommand.BrowseProvider(radioVideoId = it)) }
            }
        }
        if (views.isNotBlank()) RiffText(views, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
    }
}

/** H1 (change 1): the collection page's big white Play, its icon and word in the page's colour. */
@Composable
private fun ArtistPlay(tracks: List<SongItem>, dispatch: HostCommandSink) {
    val tint = LocalPageTint.current
    Box(Modifier.width(RiffCollection.artistPlayWidth).height(RiffCollection.playHeight)
        .clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white)
        .riffClickable(focusShape = RoundedCornerShape(RiffRadius.pill), role = Role.Button, label = "Play",
            enabled = tracks.isNotEmpty(), onClick = { dispatch(DesktopCommand.PlayCollection(tracks, 0)) })
        .semantics { contentDescription = "Play" }, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiffIcon(RiffIcons.Play, tint = tint, modifier = Modifier.size(RiffCollection.playGlyph))
            Spacer(Modifier.width(RiffSpace.item))
            RiffText("Play", style = RiffText.body.copy(fontSize = RiffCollection.playText, fontWeight = FontWeight.SemiBold),
                color = tint)
        }
    }
}

/** Shuffle and Radio: round glass buttons the size of the collection page's. */
@Composable
private fun ArtistRound(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean = true,
    onClick: () -> Unit) {
    val tint = if (enabled) RiffColors.white else RiffColors.muted
    Box(Modifier.size(RiffCollection.roundButton).clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
        .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, enabled = enabled, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffSearch.playGlyph))
    }
}

/** T6.2: the shrinking sticky bar. The hero name fades out as its title fades in, with no blank gap between them. */
@Composable
private fun BoxScope.ArtistStickyBar(name: String, tone: Color, height: Dp, shown: () -> Float,
    canPlay: Boolean, playing: Boolean, onPlay: () -> Unit) {
    val alpha = stickyTitleAlpha(shown())
    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().height(height)
        .drawBehind {
            val progress = shown()
            if (progress > 0f) drawRect(Brush.verticalGradient(0f to tone,
                .72f to tone.copy(alpha = RiffOpacity.nearOpaque), 1f to Color.Transparent), alpha = progress)
        }.testTag("artist_bar"), verticalAlignment = Alignment.CenterVertically) {
        if (alpha > .01f) RiffText(name, style = RiffText.rowTitle, color = RiffColors.white,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = RiffArtistUi.barTitlePad)
                .graphicsLayer { this.alpha = alpha; translationY = (1f - alpha) * RiffArtistUi.barTitlePad.toPx() }
                .testTag("artist_bar_title"))
        else Spacer(Modifier.weight(1f))
        if (canPlay && alpha > .01f) Box(Modifier.graphicsLayer { this.alpha = alpha }) {
            ArtistRound(if (playing) "Pause" else "Play", if (playing) RiffIcons.Pause else RiffIcons.Play,
                onClick = onPlay)
        }
        Spacer(Modifier.width(RiffCollection.overPad))
    }
}

/**
 * T6.2: Top songs as two columns on a wide window, one down a narrow one. A row carries the song's cover blurred into
 * the page, a bar as long as its share of the artist's plays, the "Most played" badge on the first, and a live
 * equalizer over the cover while it plays.
 */
@Composable
private fun ArtistTopSongs(cards: List<ProviderHomeCard>, tracks: List<SongItem>, shares: List<Float>?,
    playingId: String?, playing: Boolean, owner: String, columns: Int, onPlay: (Int) -> Unit, modifier: Modifier) {
    val count = if (cards.isNotEmpty()) cards.size.coerceAtMost(ARTIST_TOP_SONGS) else tracks.size.coerceAtMost(ARTIST_TOP_SONGS)
    if (count == 0) return
    val perColumn = (count + columns - 1) / columns
    // Down the first column, then the next, as YouTube Music numbers them; each visual row carries its two songs,
    // so the desktop's long-standing two-column Top songs reading is kept.
    val byRow = (0 until perColumn).map { row ->
        (0 until columns).mapNotNull { column -> (column * perColumn + row).takeIf { it < count } }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        byRow.forEach { row ->
            Row(Modifier.fillMaxWidth().testTag("artist_top_row"),
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                row.forEach { index ->
                    Box(Modifier.weight(1f)) {
                        if (cards.isNotEmpty()) {
                            val card = cards[index]
                            val song = card.song(owner)
                            ArtistSongRow(card = card, song = song, index = index,
                                share = shares?.getOrNull(index).takeIf { index < ARTIST_PLAY_BARS },
                                current = playing && playingId != null && card.videoId == playingId,
                                playing = playing, mostPlayed = index == 0 && shares?.getOrNull(0) == 1f,
                                onClick = { onPlay(index) })
                        } else {
                            val song = tracks[index]
                            ArtistSongRow(card = null, song = song, index = index, share = null,
                                current = playing && song.id.removePrefix("youtube:") == playingId,
                                playing = playing, mostPlayed = false, onClick = { onPlay(index) })
                        }
                    }
                }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) {} }
            }
        }
    }
}

/**
 * One of an artist's top songs on its own cover's colours: a blurred cover behind, a lighter vertical-gradient bar as
 * long as its plays beside the most played, the "Most played" badge, and a live equalizer while it plays. A click plays
 * Top songs from this row, as on the phone.
 */
@Composable
private fun ArtistSongRow(card: ProviderHomeCard?, song: SongItem, index: Int, share: Float?, current: Boolean,
    playing: Boolean, mostPlayed: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    var grown by remember { mutableStateOf(motion.reduced) }
    LaunchedEffect(Unit) { grown = true }
    val length by animateFloatAsState(if (grown) share ?: 0f else 0f,
        GlassMotion.timed(GlassMotion.artworkMs, motion), label = "plays")
    val cover by rememberArtworkColour(song)
    val barColors = remember(cover) { artistSongBarColors(cover) }
    val rowBg = remember(cover) { coverTint(cover) }
    val host = LocalDesktopHost.current
    var menu by remember { mutableStateOf(false) }
    var menuButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val surface = Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow).clip(RoundedCornerShape(RiffArtistUi.recordSongArt))
        .background(RiffColors.white.copy(alpha = RiffOpacity.surface))
        .drawBehind {
            drawRoundRect(brush = Brush.verticalGradient(listOf(rowBg.copy(alpha = ARTIST_ROW_TINT_TOP),
                rowBg.copy(alpha = ARTIST_ROW_TINT_BOTTOM))),
                cornerRadius = CornerRadius(RiffArtistUi.recordSongArt.toPx()))
            if (share != null) {
                val from = RiffArtistUi.recordSongArt.toPx()
                val width = artistSongBarWidth(size.width, from, length)
                if (width > 0f) drawRoundRect(brush = Brush.verticalGradient(barColors), topLeft = Offset(from, 0f),
                    size = Size(width, size.height), cornerRadius = CornerRadius(RiffArtistUi.recordSongArt.toPx()))
            }
        }.testTag("artist_song_$index")
    RiffSongContextMenu(song) {
        Box(modifier) {
            Box(surface.riffClickable(label = song.title, onClick = onClick)) {
                Box(Modifier.matchParentSize().clip(RoundedCornerShape(RiffArtistUi.recordSongArt))
                    .graphicsLayer { alpha = RiffOpacity.border; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .blur(RiffHome.tileGap)) {
                    Box(Modifier.matchParentSize().background(rowBg).trackArtwork(song, requestPixels = 128))
                }
                Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(RiffSpace.listRow), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
                            .trackArtwork(song, requestPixels = 96))
                        if (current) Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
                            .background(Color.Black.copy(alpha = RiffOpacity.half)), contentAlignment = Alignment.Center) {
                            LiveEqualizer(playing)
                        }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.item)) {
                        RiffText(song.title, color = if (current) LocalAccent.current else RiffColors.white,
                            style = RiffText.rowTitle, maxLines = 1)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
                            if (card?.facts?.explicit == true) ArtistExplicitMark()
                            RiffText(song.album.ifBlank { song.artist }, color = RiffColors.muted,
                                style = RiffText.subtitle, maxLines = 1)
                        }
                    }
                    val facts = card?.facts
                    if (facts?.count != null) {
                        val count = facts.count
                        val known = facts.number != null
                        Column(Modifier.padding(end = RiffSpace.block), horizontalAlignment = Alignment.End) {
                            RiffText(if (known) facts.short ?: count else count, color = RiffColors.white,
                                style = if (known) RiffText.rowTitle else RiffText.subtitle)
                            if (mostPlayed) RiffText("Most played", style = RiffText.subtitle, color = RiffColors.muted)
                            else if (known) RiffText("plays", style = RiffText.subtitle, color = RiffColors.muted)
                        }
                    }
                    Box(Modifier.size(RiffDesktop.iconTarget).onGloballyPositioned { menuButton = it.boundsInWindow() }
                        .clip(CircleShape).riffClickable(focusShape = CircleShape, role = Role.Button,
                            label = "More for ${song.title}", hover = HoverKind.None) { if (host != null) menu = true }
                        .semantics { contentDescription = "More for ${song.title}" }, contentAlignment = Alignment.Center) {
                        RiffIcon(RiffIcons.More, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.playGlyph))
                    }
                }
            }
        }
        if (menu && host != null) {
            val snapshot = host.snapshot
            val actions = songActions(song, ActionContext(host::dispatch, neverPlay = snapshot.neverPlayEntries,
                accountToken = snapshot.accountToken, accountConnected = canLikeOnAccount(song, snapshot),
                accountLiked = snapshot.accountLikes[song.accountVideoId()],
                saved = if (snapshot.currentTrack.id == song.id) snapshot.isCurrentTrackSaved else null))
            if (actions.isNotEmpty()) RiffMenuPopup(actions, buttonAnchor = menuButton, expanded = true, onDismiss = { menu = false })
        }
    }
}

/** An "E" in a small box, as YouTube marks a song with explicit words; read out as a word. */
@Composable
private fun ArtistExplicitMark() {
    RiffText("E", color = RiffColors.white, style = RiffText.subtitle,
        modifier = Modifier.clip(RoundedCornerShape(RiffSpace.tight))
            .background(RiffColors.white.copy(alpha = RiffOpacity.strong))
            .padding(horizontal = RiffSpace.tight)
            .semantics { contentDescription = "Explicit" })
}

/** T6.2: a small live equalizer over the playing cover, built from the player's own equalizer bars. */
@Composable
private fun LiveEqualizer(playing: Boolean) {
    val motion = LocalMotionPolicy.current
    val heights = if (motion.reduced || !playing) listOf(.45f, .7f, .55f) else {
        val transition = rememberInfiniteTransition(label = "artist equalizer")
        listOf(
            transition.animateFloat(.25f, .95f, infiniteRepeatable(tween(620, easing = LinearEasing)), label = "bar 0").value, // motion: loop
            transition.animateFloat(.85f, .3f, infiniteRepeatable(tween(740, easing = LinearEasing)), label = "bar 1").value, // motion: loop
            transition.animateFloat(.35f, .8f, infiniteRepeatable(tween(560, easing = LinearEasing)), label = "bar 2").value, // motion: loop
        )
    }
    Canvas(Modifier.size(RiffCollection.mark)) {
        val bar = size.width / 5f
        heights.forEachIndexed { index, height ->
            val left = index * bar * 1.7f
            drawRoundRect(RiffColors.white, topLeft = Offset(left, size.height * (1f - height)),
                size = Size(bar, size.height * height), cornerRadius = CornerRadius(bar / 2))
        }
    }
}

/**
 * T6.2: the interactive Record Shelf. Albums and singles are two sides of one shelf; the cover peeks a spinning disc
 * under the pointer and a click flips the record to as many as eight songs, their plays and lengths, and "All N songs".
 */
@Composable
internal fun ArtistRecordShelf(albums: ProviderHomeSection?, singles: ProviderHomeSection?, details: RecordDetails?,
    owner: String, localTracks: List<SongItem>, playingId: String?, playing: Boolean,
    onPlay: (ProviderHomeCard, Int?) -> Unit, onOpen: (ProviderHomeCard) -> Unit,
    onAll: (ProviderHomeSection) -> Unit = {}, modifier: Modifier = Modifier) {
    val both = albums != null && singles != null
    var singlesShown by remember { mutableStateOf(albums == null) }
    val shelf = (if (singlesShown) singles else albums) ?: albums ?: singles ?: return
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(end = RiffCollection.overPad), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(if (both) "Records" else shelf.title, style = RiffSearch.sectionHeading,
                modifier = Modifier.weight(1f))
            if (both) {
                RiffChip("Albums", !singlesShown, onClick = { singlesShown = false })
                RiffChip("Singles & EPs", singlesShown, onClick = { singlesShown = true })
            }
            shelf.more?.let { more -> RiffMorePill(shelf.title) { onAll(shelf) } }
        }
        Spacer(Modifier.height(RiffSpace.item))
        val keys = remember(shelf.cards) { occurrenceKeys(shelf.cards.map { it.key() }) }
        RiffLazyRow(Modifier.fillMaxWidth().height(RiffArtistUi.recordBackHeight),
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            itemsIndexed(shelf.cards, key = { index, _ -> keys[index] }) { index, card ->
                key(card.key()) {
                    RecordShelfCard(card = card, details = details, owner = owner, localTracks = localTracks,
                        playingId = playingId, playing = playing, onPlay = { at -> onPlay(card, at) },
                        onOpen = { onOpen(card) })
                }
            }
        }
    }
}

@Composable
private fun RecordShelfCard(card: ProviderHomeCard, details: RecordDetails?, owner: String,
    localTracks: List<SongItem>, playingId: String?, playing: Boolean,
    onPlay: (Int?) -> Unit, onOpen: () -> Unit) {
    var flipped by remember(card.key()) { mutableStateOf(false) }
    val page = details?.page(card)
    val songs = remember(card, page, localTracks) { recordShelfTracks(card, page, localTracks) }
    val allSongs = recordAllSongsLabel(card, page) ?: "All ${songs.size} songs"
    val motion = LocalMotionPolicy.current
    LaunchedEffect(flipped, card.key()) { if (flipped && page == null && card.browseId != null) details?.want(card) }
    AnimatedContent(targetState = flipped, label = "record flip",
        transitionSpec = { fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
            fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) }) { back ->
        if (!back) {
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Box(Modifier.width(RiffArtistUi.recordCard).height(RiffArtistUi.recordCard + RiffHome.tileLabelBlock)
                .hoverable(interaction)
                .riffClickable(label = card.title) { flipped = true }
                .testTag("record_card:${card.title}")) {
                Box(Modifier.fillMaxWidth().height(RiffArtistUi.recordCard).clip(RoundedCornerShape(RiffRadius.artwork))
                    .background(RiffColors.white.copy(alpha = RiffHome.placeholder))) {
                    Box(Modifier.matchParentSize().trackArtwork(card.song(owner), requestPixels = 384))
                    SpinningDisc(card.title, visible = hovered, modifier = Modifier.align(Alignment.CenterEnd)
                        .offset(x = RiffHome.tileGap, y = RiffHome.tileGap))
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        .66f to Color.Transparent, 1f to Color.Black.copy(alpha = RiffOpacity.photoScrim))))
                    if (playing && playingId != null && page?.albumTracks?.any { it.videoId == playingId } == true)
                        LiveEqualizer(true)
                }
                Column(Modifier.padding(top = RiffHome.tileGap)) {
                    RiffText(card.title, style = RiffText.rowTitle.copy(fontSize = RiffHome.tileName),
                        color = RiffColors.white, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    RiffText(recordLine(card, page), style = RiffText.subtitle.copy(fontSize = RiffHome.shelfArtist),
                        color = RiffColors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.align(Alignment.BottomEnd).offset(y = -(RiffHome.tileLabelBlock)).padding(RiffSpace.tight)
                    .size(RiffDesktop.iconTarget).clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Play ${card.title}",
                        hover = HoverKind.None) { onPlay(0) }
                    .semantics { contentDescription = "Play ${card.title}" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffSearch.playGlyph))
                }
            }
        } else {
            RecordShelfBack(card, songs, allSongs, page, onPlay, onOpen) { flipped = false }
        }
    }
}

/** The flipped record: up to eight songs with plays and length, and "All N songs" for the rest. */
@Composable
private fun RecordShelfBack(card: ProviderHomeCard, songs: List<ProviderHomeCard>, allSongs: String,
    page: DesktopCatalogPage?, onPlay: (Int?) -> Unit, onOpen: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.width(RiffArtistUi.recordBack).height(RiffArtistUi.recordBackHeight)
        .clip(RoundedCornerShape(RiffRadius.artwork)).background(RiffColors.raised.copy(alpha = RiffOpacity.nearOpaque))
        .testTag("record_flip:${card.title}").padding(RiffSpace.item),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(card.title, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 1,
                modifier = Modifier.weight(1f))
            Box(Modifier.size(RiffDesktop.iconTarget).clip(CircleShape).riffClickable(focusShape = CircleShape,
                role = Role.Button, label = "Back to the cover", hover = HoverKind.None, onClick = onBack)
                .semantics { contentDescription = "Back to the cover" }, contentAlignment = Alignment.Center) {
                RiffIcon(RiffIcons.ChevronLeft, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.playGlyph))
            }
        }
        if (songs.isEmpty()) {
            RiffText(if (card.browseId != null && page == null) "Loading songs…" else "No songs listed",
                style = RiffText.subtitle, color = RiffColors.muted)
        } else {
            songs.take(8).forEachIndexed { index, song ->
                Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.tight + RiffArtistUi.recordSongArt)
                    .clip(RoundedCornerShape(RiffRadius.artwork))
                    .riffClickable(label = song.title) { onPlay(index) }
                    .padding(horizontal = RiffSpace.tight), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText("${index + 1}", style = RiffText.subtitle.copy(fontFeatureSettings = RiffText.TABULAR),
                        color = RiffColors.muted)
                    RiffText(song.title, style = RiffText.subtitle, color = RiffColors.white, maxLines = 1,
                        modifier = Modifier.weight(1f))
                    song.facts?.count?.let { RiffText(it, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1) }
                    song.durationMs?.takeIf { it > 0 }?.let {
                        RiffText(formatDuration(it), style = RiffText.subtitle.copy(fontFeatureSettings = RiffText.TABULAR),
                            color = RiffColors.muted)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RiffLink(allSongs, onOpen, Modifier.semantics { contentDescription = allSongs })
            Spacer(Modifier.weight(1f))
            RiffLink("Play", { onPlay(0) })
        }
    }
}

/** T6.2: the disc that peeks from behind a record while the pointer is over it, turning as a record does. */
@Composable
internal fun SpinningDisc(title: String, visible: Boolean, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val rotation = if (visible && !motion.reduced) {
        val transition = rememberInfiniteTransition(label = "record disc $title")
        transition.animateFloat(0f, 360f, infiniteRepeatable(tween(5_600, easing = LinearEasing)), label = "disc angle").value // motion: loop
    } else 0f
    if (!visible) return
    Box(modifier.size(RiffArtistUi.disc).graphicsLayer {
        this.rotationZ = rotation
    }.clip(CircleShape).background(Color.Black.copy(alpha = RiffOpacity.nearOpaque))
        .semantics { contentDescription = "Record disc" }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(RiffCollection.mark).clip(CircleShape)
            .background(RiffColors.white.copy(alpha = RiffOpacity.rim)))
    }
}

/**
 * T6.2: wide 16:9 videos and live performances. A click watches; "Play as a song" is always beside it, so a music video
 * can join the queue without opening the video player.
 */
@Composable
private fun ArtistOnScreen(sections: ArtistSections, owner: String, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    val videos = sections.videos
    val live = sections.live
    var liveShown by remember { mutableStateOf(videos == null) }
    val shelf = (if (liveShown) live else videos) ?: videos ?: live ?: return
    val both = videos != null && live != null
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(end = RiffCollection.overPad), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(if (both) "On screen" else shelf.title, style = RiffSearch.sectionHeading, modifier = Modifier.weight(1f))
            if (both) {
                RiffChip(sections.videos?.title ?: "Videos", !liveShown, onClick = { liveShown = false })
                RiffChip("Live shows", liveShown, onClick = { liveShown = true })
            }
        }
        val first = shelf.cards.firstOrNull() ?: return@Column
        Spacer(Modifier.height(RiffSpace.item))
        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Box(Modifier.weight(1f).aspectRatio(RiffArtistUi.wideAspect).clip(RoundedCornerShape(RiffRadius.artwork))
                .riffClickable(label = "Watch ${first.title}") { watchCard(first, owner, dispatch) }.testTag("artist_video")) {
                Box(Modifier.matchParentSize().trackArtwork(first.song(owner), requestPixels = 1024))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    .45f to Color.Transparent, 1f to Color.Black.copy(alpha = RiffOpacity.caption))))
                Column(Modifier.align(Alignment.BottomStart).padding(RiffArtistUi.videoTitlePad)) {
                    RiffText(first.title, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 2)
                    first.facts?.count?.let { RiffText(it, style = RiffText.subtitle, color = RiffColors.muted) }
                }
                PlayAsSongPill(first, owner, dispatch, Modifier.align(Alignment.BottomEnd).padding(RiffArtistUi.videoTitlePad))
            }
            Column(Modifier.width(RiffHome.tile)) {
                shelf.cards.drop(1).take(2).forEach { card ->
                    Box(Modifier.fillMaxWidth().aspectRatio(RiffArtistUi.wideAspect).clip(RoundedCornerShape(RiffRadius.artwork))
                        .riffClickable(label = "Watch ${card.title}") { watchCard(card, owner, dispatch) }
                        .testTag("artist_video_small")) {
                        Box(Modifier.matchParentSize().trackArtwork(card.song(owner), requestPixels = 384))
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            .35f to Color.Transparent, 1f to Color.Black.copy(alpha = RiffOpacity.caption))))
                        PlayAsSongPill(card, owner, dispatch, Modifier.align(Alignment.BottomEnd).padding(RiffSpace.tight))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayAsSongPill(card: ProviderHomeCard, owner: String, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    Box(modifier.height(RiffDesktop.iconTarget).clip(RoundedCornerShape(RiffRadius.pill))
        .riffGlass(RiffGlassRole.Pill, RoundedCornerShape(RiffRadius.pill))
        .riffClickable(focusShape = RoundedCornerShape(RiffRadius.pill), role = Role.Button,
            label = "Play as a song", hover = HoverKind.None) {
            dispatch(DesktopCommand.PlayTrack(card.song(owner)))
        }.semantics { contentDescription = "Play as a song" }.padding(horizontal = RiffSpace.item),
        contentAlignment = Alignment.Center) {
        RiffText("Play as a song", style = RiffText.subtitle, color = RiffColors.white)
    }
}

private fun watchCard(card: ProviderHomeCard, owner: String, dispatch: HostCommandSink) {
    dispatch(DesktopCommand.PlayTrack(card.song(owner).copy(isVideo = true)))
}

@Composable
private fun ArtistBiography(name: String, biography: String, views: String, modifier: Modifier = Modifier) {
    var open by remember(name) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().widthIn(max = RiffArtistUi.widest)) {
        RiffText("About", style = RiffSearch.sectionHeading)
        Spacer(Modifier.height(RiffSpace.item))
        if (biography.isNotBlank()) {
            RiffText(biography, style = RiffText.body, color = RiffColors.muted,
                maxLines = if (open) Int.MAX_VALUE else 3, modifier = Modifier.testTag("artist_about"))
            RiffLink(if (open) "Less" else "More", { open = !open })
        }
        if (views.isNotBlank()) RiffText(views, style = RiffText.subtitle, color = RiffColors.muted)
    }
}

/** The artist's own Songs shelf ("Songs", "Top songs"), whose cards are playable; null when the page has none. */
internal fun artistSongsShelf(shelves: List<ProviderHomeSection>): ProviderHomeSection? = shelves.firstOrNull { shelf ->
    shelf.title.contains("song", ignoreCase = true) && shelf.cards.any { it.videoId != null }
}

/**
 * The artist page's shelves start where its name and Top songs do; since the artist markup their rows run on to the
 * window's edge, so only the start is padded and the heading's end comes from the shelf's endPad.
 */
internal fun artistShelfPadding(lead: androidx.compose.ui.unit.Dp): PaddingValues =
    PaddingValues(start = lead + RiffCollection.overPad, top = RiffCollection.overPad)

/** 0 while the picture is in view, 1 once the name has gone under the bar. */
internal fun barShown(item: Int, offset: Int, hero: Float, bar: Float): Float =
    if (item > 0) 1f else ((offset - (hero - bar * 4f)) / bar).coerceIn(0f, 1f)

/** Crossfade curve for the large hero artist name: fades out over the first 75% of the bar transition. */
internal fun heroNameAlpha(shown: Float): Float = (1f - (shown / .75f)).coerceIn(0f, 1f)

/** Crossfade curve for the sticky bar title: fades in from 20% to 100%, overlapping the hero name with no blank gap. */
internal fun stickyTitleAlpha(shown: Float): Float = ((shown - .2f) / .8f).coerceIn(0f, 1f)

/**
 * T6.2: how much of the audience bar a stated monthly audience fills. Counts read by the provider's own units grow
 * logarithmically, so 1K, 1M and 100M stay readable against one another. Null for words without a count.
 */
internal fun audienceShare(text: String): Float? {
    val number = countNumber(text) ?: return null
    if (number <= 0) return null
    return (kotlin.math.log10(number.toDouble()) / 9.0).toFloat().coerceIn(.08f, 1f)
}

/** Width of an artist top-song colour bar starting at [startX] for play share [share] in 0..1. */
internal fun artistSongBarWidth(totalWidth: Float, startX: Float, share: Float): Float =
    (totalWidth - startX).coerceAtLeast(0f) * share.coerceIn(0f, 1f)

/** Smooth vertical gradient stops derived from a song's cover colour for anti-aliased round-rect bars. */
internal fun artistSongBarColors(cover: Color): List<Color> {
    val base = coverTint(cover)
    return listOf(
        lerp(base, RiffColors.white, .16f).copy(alpha = ARTIST_BAR_TOP_ALPHA),
        base.copy(alpha = ARTIST_BAR_MIDDLE_ALPHA),
        lerp(base, Color.Black, .18f).copy(alpha = ARTIST_BAR_BOTTOM_ALPHA),
    )
}

/** A cover colour pulled towards the page so a row's text stays readable; the phone's .38 shade. */
private fun coverTint(cover: Color): Color = lerp(cover, RiffColors.ink, .38f)

/** T6.2: the songs a record's back shows: the fetched page first, then whatever this page already knows. */
internal fun recordShelfTracks(card: ProviderHomeCard, page: DesktopCatalogPage?, localTracks: List<SongItem>): List<ProviderHomeCard> {
    val fromPage = page?.let { recordTracks(card, it) }.orEmpty()
    if (fromPage.isNotEmpty()) return fromPage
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
    return DesktopCatalogPage(cards = songs, next = null, title = card?.title.orEmpty(), albumTracks = songs,
        artistName = card?.subtitle.orEmpty(), artworkUrl = card?.artworkUrl)
}

/** The card a SongItem makes for a record's track list; its fields stay those the list already shows. */
private fun SongItem.recordCard(): ProviderHomeCard = ProviderHomeCard(
    title = title, subtitle = artist, artworkUrl = artworkUrl, videoId = accountVideoId(), kind = CatalogKind.Song,
    albumId = albumId, album = album, durationMs = durationMs, trackNumber = trackNumber,
)
