package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * Recovery R4.16 (vision 2.7, G33, M45), rebuilt on the owner's list of 20 November 2026. The photo fills the top half,
 * runs under the floating sidebar dock (the words keep clear of it) and fades into the page's own colour with no seam;
 * the name, the subscriber line and Play/Shuffle/Subscribe/Radio sit over its foot. Then Top songs in two columns (the
 * artist's Songs shelf, not every playable card on the page), and every other shelf in YouTube's order, videos included.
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
    val photo = state.artwork?.takeIf { it.artworkUrl != null || it.artworkKey != null } ?: tracks.firstOrNull()
    val tone by rememberArtworkTone(photo ?: EmptyDesktopTrack)
    // Owner, 20 November 2026: the photo's foot and the page below it are one colour (the tone under the name's scrim),
    // so the picture melts into the list instead of ending on a darker band.
    val ground = Color.Black.copy(alpha = RiffOpacity.photoScrim).compositeOver(tone)
    val snapshot = LocalDesktopHost.current?.state?.collectAsState()?.value
    var showSubscribe by remember { mutableStateOf(false) }
    val entrance = remember { androidx.compose.animation.core.Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduced) entrance.animateTo(1f, GlassMotion.timed(GlassMotion.artworkMs, motion))
    }
    val scale by animateFloatAsState(if (motion.reduced) 1f else 1.03f - .03f * entrance.value,
        GlassMotion.timed(GlassMotion.ambientMs, motion), label = "artist photo scale")
    val lead = LocalSidebarClearance.current
    ShareToneWithTopBar(tone)
    // The page's colour and the artist's photo, recorded for the glass buttons over them.
    val surfaces = rememberSurfaceBackdrops(2)
    CompositionLocalProvider(LocalPageTint provides tone, LocalSurfaceBackdrops provides surfaces) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().background(ground).kyantBackdropSource(surfaces.parts[0]))
            val photoHeight = (maxHeight * .5f).coerceAtLeast(RiffCollection.photoMin)
            val topColumns = if (maxWidth - lead < RiffRevamp.bentoBreak) 1 else 2
            val words = Modifier.padding(start = lead + RiffCollection.overPad, end = RiffCollection.overPad)
            val top = tracks.take(ARTIST_TOP_SONGS)
            RiffLazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = RiffPlayerBar.clearance)) {
                item(key = "artist-photo") {
                    Box(Modifier.fillMaxWidth().height(photoHeight).testTag("artist_photo")) {
                        Box(Modifier.matchParentSize().kyantBackdropSource(surfaces.parts[1])) {
                        if (photo != null) Box(Modifier.matchParentSize().graphicsLayer {
                            scaleX = scale; scaleY = scale; alpha = entrance.value
                        }.trackArtwork(photo, requestPixels = 2048))
                        else Box(Modifier.matchParentSize().background(RiffColors.raised))
                        // The photo fades into the page colour over its lower part.
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            RiffCollection.fadeStart to Color.Transparent,
                            .82f to tone.copy(alpha = RiffOpacity.strong), 1f to tone)))
                        // A white photo would leave the white name unreadable; this scrim keeps 4.6:1 over any photo, and
                        // it ends exactly on [ground].
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            .45f to Color.Transparent, 1f to Color.Black.copy(alpha = RiffOpacity.photoScrim))))
                        }
                        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().then(words)
                            .padding(bottom = RiffCollection.overPad),
                            verticalArrangement = Arrangement.spacedBy(RiffCollection.detailGap)) {
                            RiffText(state.title, style = RiffPage.artistName, maxLines = 1, modifier = Modifier.riseIn(0))
                            if (state.subtitle.isNotBlank()) RiffText(state.subtitle,
                                style = RiffText.body.copy(fontSize = RiffCollection.detailSize), color = RiffColors.white,
                                maxLines = 2, modifier = Modifier.riseIn(1))
                            Row(Modifier.riseIn(2), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(RiffCollection.buttonGap)) {
                                ArtistPlay(tracks, dispatch)
                                ArtistPill("Shuffle", RiffIcons.Shuffle, enabled = tracks.isNotEmpty()) {
                                    dispatch(DesktopCommand.PlayCollection(tracks.shuffled(), 0))
                                }
                                ArtistPill("Subscribe", RiffIcons.Add,
                                    enabled = snapshot?.accountState is AccountState.SignedIn) { showSubscribe = true }
                                ArtistPill("Radio", RiffIcons.Radio, enabled = tracks.any { it.accountVideoId() != null }) {
                                    tracks.firstNotNullOfOrNull { it.accountVideoId() }?.let { dispatch(DesktopCommand.BrowseProvider(radioVideoId = it)) }
                                }
                            }
                        }
                    }
                }
                if (top.isNotEmpty()) {
                    item(key = "artist-top") {
                        Row(Modifier.fillMaxWidth().then(words).padding(top = RiffCollection.overPad, bottom = RiffSpace.item),
                            verticalAlignment = Alignment.CenterVertically) {
                            RiffText("Top songs", style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle),
                                modifier = Modifier.weight(1f))
                            songsShelf?.more?.let { more ->
                                RiffLink("See all", { dispatch(DesktopCommand.BrowseProvider(more.browseId, params = more.params,
                                    accountScope = state.owner.takeIf { it.startsWith("account_") })) })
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
                // Overnight audit (21 November 2026): the shelves start where the name and Top songs do; they sat 32 dp
                // further left, at the dock's clearance alone.
                // Live audit (21 November 2026): and they end where those do, so a shelf's › arrow is not cut by the window's edge.
                if (albums.isNotEmpty()) item(key = "artist-albums") {
                    Box(Modifier.padding(artistShelfPadding(lead))) {
                        RiffShelf("Albums", height = RiffDesktop.providerTileWidth) {
                            items(albums, key = { it.id }) { album ->
                                ProviderTile(ProviderHomeCard(album.title, album.artist, null, browseId = album.id,
                                    kind = CatalogKind.Album, albumId = album.id), false, dispatch)
                            }
                        }
                    }
                }
                state.shelves.forEachIndexed { index, shelf ->
                    if (shelf !== songsShelf && shelf.cards.isNotEmpty()) item(key = "artist-provider-shelf:$index") {
                        Box(Modifier.padding(artistShelfPadding(lead))) {
                            RiffShelf(shelf.title, height = RiffDesktop.providerTileWidth, trailing = { shelf.more?.let { more ->
                                RiffLink("See all", { dispatch(DesktopCommand.BrowseProvider(more.browseId, params = more.params,
                                    accountScope = state.owner.takeIf { it.startsWith("account_") })) })
                            } }) { items(shelf.cards, key = { it.key() }) { card -> ProviderTile(card, false, dispatch, owner = state.owner) } }
                        }
                    }
                }
                state.onLoadMore?.let { load ->
                    item(key = "artist-more") { RiffButton("Load more", load, modifier = words.padding(vertical = RiffCollection.overPad)) }
                }
            }
            if (showSubscribe) RiffGlassPopup(true, { showSubscribe = false }, anchor = null, veil = true,
                paneTitle = "Subscribe") {
                RiffGlassMenuTitle("Subscribe to ${state.title}?")
                Box(Modifier.padding(horizontal = RiffMenu.edge, vertical = RiffSpace.item)) {
                    RiffText("Subscribing writes to your YouTube Music account; this desktop build has no subscribe command yet.",
                        color = RiffColors.muted, maxLines = 3)
                }
                RiffGlassMenuRow("Close") { showSubscribe = false }
            }
        }
    }
}

/** How many songs Top songs lists: ten, five to a column. */
internal const val ARTIST_TOP_SONGS = 10

/** The artist's own Songs shelf ("Songs", "Top songs"), whose cards are playable; null when the page has none. */
internal fun artistSongsShelf(shelves: List<ProviderHomeSection>): ProviderHomeSection? = shelves.firstOrNull { shelf ->
    shelf.title.contains("song", ignoreCase = true) && shelf.cards.any { it.videoId != null }
}

@Composable
private fun ArtistPlay(tracks: List<SongItem>, dispatch: HostCommandSink) {
    Box(Modifier.clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white)
        .riffClickable(focusShape = RoundedCornerShape(RiffRadius.pill), role = Role.Button, label = "Play",
            enabled = tracks.isNotEmpty(), onClick = { dispatch(DesktopCommand.PlayCollection(tracks, 0)) })
        .padding(horizontal = RiffRadius.pill, vertical = RiffSpace.item).semantics { contentDescription = "Play" }) {
        RiffText("Play", style = RiffText.body, color = LocalPageTint.current)
    }
}

@Composable
private fun ArtistPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean = true,
    onClick: () -> Unit) {
    val tint = if (enabled) RiffColors.white else RiffColors.muted
    Box(Modifier.size(RiffLibrary.row).clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
        .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, enabled = enabled, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffSearch.playGlyph))
    }
}

/** A Top songs row: its rank, cover, title and album or artist, and length. A click plays Top songs from it. */
@Composable
private fun ArtistSongRow(song: SongItem, index: Int, all: List<SongItem>, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    RiffSongContextMenu(song) {
        Row(modifier.fillMaxWidth().height(RiffCollection.row).clip(RoundedCornerShape(RiffRadius.artwork))
            .riffClickable(role = Role.Button, label = song.title) { dispatch(DesktopCommand.PlayCollection(all, index)) }
            .padding(horizontal = RiffSpace.item),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("${index + 1}", style = RiffText.subtitle.copy(fontFeatureSettings = RiffText.TABULAR), color = RiffColors.muted,
                modifier = Modifier.width(RiffSpace.block))
            Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
                .trackArtwork(song, requestPixels = 96))
            Column(Modifier.weight(1f)) {
                RiffText(song.title, style = RiffText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                RiffText(song.album.ifBlank { song.artist }, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            if (song.durationMs > 0) RiffText(formatDuration(song.durationMs), style = RiffText.subtitle, color = RiffColors.muted)
        }
    }
}

/** The artist page's shelves line up with its name and Top songs on both sides (the overnight and live audits). */
internal fun artistShelfPadding(lead: androidx.compose.ui.unit.Dp): PaddingValues =
    PaddingValues(start = lead + RiffCollection.overPad, end = RiffCollection.overPad)
