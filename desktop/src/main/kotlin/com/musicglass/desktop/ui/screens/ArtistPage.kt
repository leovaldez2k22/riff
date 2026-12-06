package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

/**
 * Recovery R4.16 (vision 2.7, G33, M45), rebuilt on the owner's list of 20 November 2026 and the artist markup of
 * 21 November. A real photo fills the top half, runs under the floating sidebar dock (the words keep clear of it) and
 * fades into the page's own colour with no seam; with no photo, a shorter band of that colour carries a round portrait
 * beside the name instead of a stretched cover. The "ARTIST" eyebrow, the name, the subscriber line and Play, Shuffle and
 * Radio sit over its foot. Then Top songs in two columns (the artist's Songs shelf, not every playable card on the page),
 * and every other shelf in YouTube's order, videos included, with Home's headings, tiles and More pills.
 * The whole page scrolls, photo included.
 */
@Composable
internal fun ArtistPage(state: CollectionScreenState, albums: List<AlbumItem>, dispatch: HostCommandSink,
    modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val songsShelf = remember(state.shelves) { artistSongsShelf(state.shelves) }
    val tracks = remember(state.tracks, songsShelf, state.owner) {
        songsShelf?.cards?.filter { it.videoId != null }?.map { it.song(state.owner) }?.ifEmpty { null } ?: state.tracks
    }
    // Change 6: only the artist's own picture is a photo; a song's cover stands in as a round portrait.
    val realPhoto = state.artwork?.takeIf { it.artworkUrl != null || it.artworkKey != null }
    val photo = realPhoto ?: tracks.firstOrNull()
    val tone by rememberArtworkTone(photo ?: EmptyDesktopTrack)
    // Owner, 20 November 2026: the photo's foot and the page below it are one colour (the tone under the name's scrim),
    // so the picture melts into the list instead of ending on a darker band.
    val ground = Color.Black.copy(alpha = RiffOpacity.photoScrim).compositeOver(tone)
    val entrance = remember { androidx.compose.animation.core.Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduced) entrance.animateTo(1f, GlassMotion.timed(GlassMotion.artworkMs, motion))
    }
    val scale by animateFloatAsState(if (motion.reduced) 1f else 1.03f - .03f * entrance.value,
        GlassMotion.timed(GlassMotion.ambientMs, motion), label = "artist photo scale")
    val lead = LocalSidebarClearance.current
    val moreScope = state.owner.takeIf { it.startsWith("account_") }
    ShareToneWithTopBar(tone)
    // The page's colour and the artist's photo, recorded for the glass buttons over them.
    val surfaces = rememberSurfaceBackdrops(2)
    CompositionLocalProvider(LocalPageTint provides tone, LocalSurfaceBackdrops provides surfaces) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().background(ground).kyantBackdropSource(surfaces.parts[0]))
            val photoHeight = if (realPhoto != null) (maxHeight * .5f).coerceAtLeast(RiffCollection.photoMin)
                else RiffCollection.photoMin
            val topColumns = if (maxWidth - lead < RiffRevamp.bentoBreak) 1 else 2
            val words = Modifier.padding(start = lead + RiffCollection.overPad, end = RiffCollection.overPad)
            val top = tracks.take(ARTIST_TOP_SONGS)
            RiffLazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = RiffPlayerBar.clearance)) {
                item(key = "artist-photo") {
                    Box(Modifier.fillMaxWidth().height(photoHeight).testTag("artist_photo")) {
                        Box(Modifier.matchParentSize().kyantBackdropSource(surfaces.parts[1])) {
                        if (realPhoto != null) {
                            Box(Modifier.matchParentSize().graphicsLayer {
                                scaleX = scale; scaleY = scale; alpha = entrance.value
                            }.trackArtwork(realPhoto, requestPixels = 2048))
                            // The photo fades into the page colour over its lower part.
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                RiffCollection.fadeStart to Color.Transparent,
                                .82f to tone.copy(alpha = RiffOpacity.strong), 1f to tone)))
                        } else Box(Modifier.matchParentSize().background(tone))
                        // A white photo would leave the white name unreadable; this scrim keeps 4.6:1 over any photo, and
                        // it ends exactly on [ground].
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            .45f to Color.Transparent, 1f to Color.Black.copy(alpha = RiffOpacity.photoScrim))))
                        }
                        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().then(words)
                            .padding(bottom = RiffCollection.overPad), verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(RiffCollection.titlePad)) {
                            if (realPhoto == null && photo != null) Box(Modifier.size(RiffCollection.portrait).clip(CircleShape)
                                .graphicsLayer { alpha = entrance.value }.trackArtwork(photo, requestPixels = 512)
                                .testTag("artist_portrait"))
                            ArtistHeading(state, tracks, dispatch, Modifier.weight(1f))
                        }
                    }
                }
                if (top.isNotEmpty()) {
                    item(key = "artist-top") {
                        Row(Modifier.fillMaxWidth().then(words).padding(top = RiffCollection.overPad, bottom = RiffSpace.item),
                            verticalAlignment = Alignment.CenterVertically) {
                            RiffText("Top songs", style = RiffSearch.sectionHeading, modifier = Modifier.weight(1f))
                            songsShelf?.more?.let { more ->
                                RiffMorePill("Top songs") {
                                    dispatch(DesktopCommand.BrowseProvider(more.browseId, params = more.params, accountScope = moreScope))
                                }
                            }
                        }
                    }
                    item(key = "artist-top-rows") {
                        val rows = top.indices.toList().chunked(ARTIST_TOP_SONGS / topColumns + ARTIST_TOP_SONGS % topColumns)
                        // Down the first column, then the second, as YouTube Music numbers them.
                        val byRow = (0 until (rows.maxOfOrNull { it.size } ?: 0)).map { r -> rows.mapNotNull { it.getOrNull(r) } }
                        Column(Modifier.fillMaxWidth().then(words)
                            .semantics { contentDescription = "top_song_rows:${byRow.size}" },
                            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                            byRow.forEachIndexed { rowIndex, row ->
                                Row(Modifier.fillMaxWidth().testTag("artist_top_row"),
                                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                                    row.forEach { index ->
                                        Box(Modifier.weight(1f)) {
                                            ArtistSongRow(top[index], index, tracks, dispatch, Modifier.riseIn(3 + rowIndex))
                                        }
                                    }
                                    repeat(topColumns - row.size) { Box(Modifier.weight(1f)) {} }
                                }
                            }
                        }
                    }
                }
                // Overnight audit (21 November 2026): the shelves start where the name and Top songs do. Artist markup
                // (21 November, change 3): their rows run on to the window's edge, the headings keep the page's margin.
                if (albums.isNotEmpty()) item(key = "artist-albums") {
                    // UI-17: albums can repeat an id across the local and provider lists; the occurrence keeps keys unique.
                    val keys = remember(albums) { occurrenceKeys(albums.map { it.id }) }
                    Box(Modifier.padding(artistShelfPadding(lead))) {
                        RiffShelf("Albums", height = RiffHome.tile, endPad = RiffCollection.overPad,
                            titleStyle = RiffSearch.sectionHeading) {
                            itemsIndexed(albums, key = { index, _ -> keys[index] }, contentType = { _, _ -> "album" }) { _, album ->
                                // Change 2: the album's own cover, not a blank square.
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
                state.shelves.forEachIndexed { index, shelf ->
                    if (shelf !== songsShelf && shelf.cards.isNotEmpty()) item(key = "artist-provider-shelf:$index") {
                        // UI-17: a shelf can name one browseId twice; the occurrence keeps every card key unique.
                        val keys = remember(shelf.cards) { occurrenceKeys(shelf.cards.map { it.key() }) }
                        Box(Modifier.padding(artistShelfPadding(lead))) {
                            RiffShelf(shelf.title, height = RiffHome.tile, endPad = RiffCollection.overPad,
                                titleStyle = RiffSearch.sectionHeading, more = shelf.more?.let { more -> {
                                    dispatch(DesktopCommand.BrowseProvider(more.browseId, params = more.params, accountScope = moreScope))
                                } }) {
                                itemsIndexed(shelf.cards, key = { cardIndex, _ -> keys[cardIndex] },
                                    contentType = { _, _ -> "artist-card" }) { _, card ->
                                    ProviderTile(card, false, dispatch, owner = state.owner, size = RiffHome.tile,
                                        nameSize = RiffHome.tileName)
                                }
                            }
                        }
                    }
                }
                state.onLoadMore?.let { load ->
                    item(key = "artist-more") { RiffButton("Load more", load, modifier = words.padding(vertical = RiffCollection.overPad)) }
                }
            }
        }
    }
}

/**
 * The eyebrow, name, subscriber line and buttons over the band's foot (artist markup, changes 1 and 5). A long name
 * takes the smaller title and may wrap to two lines instead of being cut.
 */
@Composable
private fun ArtistHeading(state: CollectionScreenState, tracks: List<SongItem>, dispatch: HostCommandSink,
    modifier: Modifier = Modifier) {
    val long = state.title.length > RiffCollection.longName
    Column(modifier, verticalArrangement = Arrangement.spacedBy(RiffCollection.detailGap)) {
        RiffText("ARTIST", style = RiffHome.eyebrowName, color = RiffColors.white, modifier = Modifier.riseIn(0))
        RiffText(state.title, style = if (long) RiffPage.collectionTitle else RiffPage.artistName,
            maxLines = if (long) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.riseIn(0))
        if (state.subtitle.isNotBlank()) RiffText(state.subtitle,
            style = RiffText.body.copy(fontSize = RiffCollection.detailSize), color = RiffColors.white,
            maxLines = 2, modifier = Modifier.riseIn(1))
        Row(Modifier.riseIn(2).padding(top = RiffSpace.item), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffCollection.buttonGap)) {
            ArtistPlay(tracks, dispatch)
            ArtistRound("Shuffle", RiffIcons.Shuffle, enabled = tracks.isNotEmpty()) {
                dispatch(DesktopCommand.PlayCollection(tracks.shuffled(), 0))
            }
            ArtistRound("Radio", RiffIcons.Radio, enabled = tracks.any { it.accountVideoId() != null }) {
                tracks.firstNotNullOfOrNull { it.accountVideoId() }?.let { dispatch(DesktopCommand.BrowseProvider(radioVideoId = it)) }
            }
        }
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

/** How many songs Top songs lists: ten, five to a column. */
internal const val ARTIST_TOP_SONGS = 10

/** The artist's own Songs shelf ("Songs", "Top songs"), whose cards are playable; null when the page has none. */
internal fun artistSongsShelf(shelves: List<ProviderHomeSection>): ProviderHomeSection? = shelves.firstOrNull { shelf ->
    shelf.title.contains("song", ignoreCase = true) && shelf.cards.any { it.videoId != null }
}

/**
 * A Top songs row: its rank, a cover that shows Play on hover, the title (pink while it plays) and album or artist, the
 * length and the shared song menu (artist markup, change 4). A click plays Top songs from it.
 */
@Composable
private fun ArtistSongRow(song: SongItem, index: Int, all: List<SongItem>, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val playAlpha by animateFloatAsState(if (hovered) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "artist song play")
    val host = LocalDesktopHost.current
    val playing = collectHostSlice(song.id, false) { it.currentTrack.id == song.id && it.currentTrack.scope == song.scope }
    var menu by remember { mutableStateOf(false) }
    var menuButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val play = { dispatch(DesktopCommand.PlayCollection(all, index)) }
    RiffSongContextMenu(song) {
        Row(modifier.fillMaxWidth().height(RiffCollection.row).clip(RoundedCornerShape(RiffRadius.artwork)).hoverable(interaction)
            .riffClickable(role = Role.Button, label = song.title, onClick = play)
            .padding(horizontal = RiffSpace.item),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("${index + 1}", style = RiffText.subtitle.copy(fontFeatureSettings = RiffText.TABULAR),
                color = if (playing) LocalAccent.current else RiffColors.muted, modifier = Modifier.width(RiffSpace.block))
            Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
                .riffClickable(label = "Play ${song.title}", hover = HoverKind.None, onClick = play)) {
                Box(Modifier.matchParentSize().trackArtwork(song, requestPixels = 96))
                if (playAlpha > 0f) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = RiffOpacity.selected))
                    .graphicsLayer { alpha = playAlpha }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffSearch.playGlyph))
                }
            }
            Column(Modifier.weight(1f)) {
                RiffText(song.title, style = RiffText.body, color = if (playing) LocalAccent.current else RiffColors.white,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                RiffText(song.album.ifBlank { song.artist }, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            if (song.durationMs > 0) RiffText(formatDuration(song.durationMs), style = RiffText.subtitle, color = RiffColors.muted)
            Box {
                Box(Modifier.size(RiffCollection.more).onGloballyPositioned { menuButton = it.boundsInWindow() }.clip(CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${song.title}",
                        hover = HoverKind.None) { if (host != null) menu = true }
                    .semantics { contentDescription = "More for ${song.title}" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.More, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.playGlyph))
                }
                if (menu && host != null) {
                    val snapshot = host.snapshot
                    val actions = songActions(song, ActionContext(host::dispatch, neverPlay = snapshot.neverPlayEntries,
                        accountToken = snapshot.accountToken, accountConnected = canLikeOnAccount(song, snapshot),
                        accountLiked = snapshot.accountLikes[song.accountVideoId()],
                        saved = if (playing) snapshot.isCurrentTrackSaved else null))
                    if (actions.isNotEmpty()) RiffMenuPopup(actions, buttonAnchor = menuButton, expanded = true, onDismiss = { menu = false })
                }
            }
        }
    }
}

/**
 * The artist page's shelves start where its name and Top songs do (the overnight audit); since the artist markup their
 * rows run on to the window's edge, so only the start is padded and the heading's end comes from the shelf's endPad.
 */
internal fun artistShelfPadding(lead: androidx.compose.ui.unit.Dp): PaddingValues =
    PaddingValues(start = lead + RiffCollection.overPad, top = RiffCollection.overPad)
