package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/** One Library tile: a playlist, album, podcast or (round) artist, with what it plays from its menu. */
internal data class LibraryTile(val key: String, val title: String, val detail: String, val artwork: SongItem?,
    val round: Boolean = false, val tracks: List<SongItem> = emptyList(), val account: Boolean = false)

internal fun playlistTiles(catalog: DesktopCatalog) = catalog.playlists.map { playlist ->
    LibraryTile(playlist.id, playlist.name, songCount(playlist.tracks.size), playlist.tracks.firstOrNull(), tracks = playlist.tracks)
}
internal fun albumTiles(catalog: DesktopCatalog) = catalog.albums.map { album ->
    LibraryTile(album.id, album.title, listOfNotNull(album.artist.takeIf { it.isNotBlank() },
        album.year.takeIf { it > 0 }?.toString()).joinToString(" · "), album.tracks.firstOrNull(), tracks = album.tracks)
}
internal fun artistTiles(catalog: DesktopCatalog) = catalog.artists.map { artist ->
    LibraryTile(artist.id, artist.name, songCount(artist.topTracks.size) /* the artist's tracks, grouped by DesktopCatalog (lag audit) */,
        artist.topTracks.firstOrNull(), round = true, tracks = artist.topTracks)
}
internal fun accountLibraryTiles(account: AccountLibraryView, kind: AccountLibraryKind, round: Boolean = false): List<LibraryTile> {
    val owner = account.owner ?: com.musicglass.data.Scopes.GUEST
    val page = account.pages[kind] as? com.musicglass.data.PageState.Ready ?: return emptyList()
    return page.items.mapNotNull { card ->
        card.browseId?.let { id ->
            LibraryTile(id, card.title, card.subtitle, card.song(owner), round = round, account = true)
        }
    }
}
internal fun mergedLibraryTiles(local: List<LibraryTile>, account: List<LibraryTile>): List<LibraryTile> =
    (local + account).distinctBy { it.key }
private fun songCount(count: Int) = counted(count, "song")

/**
 * Owner review, 19 November: Library's collection tabs are a grid of Home's tiles (the cover with its name and a grey
 * line below), artists round, instead of a table. The grid fills the width and scrolls clear of the player bar.
 */
@Composable
internal fun LibraryTileGrid(tiles: List<LibraryTile>, empty: LibraryEmpty, onOpen: (LibraryTile) -> Unit, modifier: Modifier = Modifier) {
    if (tiles.isEmpty()) {
        LibraryEmptyCard(empty, modifier)
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = ((maxWidth - RiffLibrary.scrollGutter + RiffLibrary.tileGap) / (RiffLibrary.tile + RiffLibrary.tileGap)).toInt().coerceAtLeast(1)
        RiffLazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(RiffLibrary.tileRowGap),
            contentPadding = PaddingValues(top = RiffSpace.item, end = RiffLibrary.scrollGutter,
                bottom = RiffPlayerBar.footprint + RiffSpace.block)) {
            items((tiles.size + columns - 1) / columns, key = { row -> tiles[row * columns].key }) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffLibrary.tileGap)) {
                    repeat(columns) { column ->
                        val tile = tiles.getOrNull(row * columns + column)
                        Box(Modifier.weight(1f)) { if (tile != null) LibraryTileCard(tile) { onOpen(tile) } }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryTileCard(tile: LibraryTile, onOpen: () -> Unit) {
    val host = LocalDesktopHost.current
    val actions = if (host == null) emptyList() else listOfNotNull(
        MenuAction("open", "Open", RiffIcons.Open) { onOpen() },
        if (tile.tracks.isNotEmpty()) MenuAction("play", "Play", RiffIcons.Play) {
            host.dispatch(DesktopCommand.PlayCollection(tile.tracks)) } else null)
    RiffContextMenu(actions) {
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        val shape = if (tile.round) CircleShape else RoundedCornerShape(RiffRadius.artwork)
        val align = if (tile.round) TextAlign.Center else null
        Column(Modifier.fillMaxWidth().hoverable(interaction).riffClickable(label = tile.title, onClick = onOpen)
            .semantics { contentDescription = tile.title }.testTag("library_tile:${tile.title}")) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
                .testTag(if (tile.round) "library_tile_round:${tile.title}" else "library_tile_square:${tile.title}")) {
                Box(Modifier.matchParentSize().background(RiffColors.white.copy(alpha = RiffHome.placeholder)))
                // Owner, 10 December 2026: an album or playlist without a picture shows one of the phone's stand-in covers.
                if (tile.artwork != null || !tile.round) Box(Modifier.matchParentSize().trackArtwork(tile.artwork ?: EmptyDesktopTrack, requestPixels = 256,
                    fallbackKey = tile.key.takeIf { !tile.round }))
                if (hovered) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = RiffHome.hoverDarken)))
            }
            Spacer(Modifier.height(RiffSpace.tight))
            RiffText(tile.title, style = RiffText.rowTitle.copy(fontSize = RiffHome.tileName, fontWeight = FontWeight.SemiBold),
                color = RiffColors.white, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align,
                modifier = Modifier.fillMaxWidth())
            if (tile.detail.isNotBlank()) RiffText(tile.detail, style = RiffText.subtitle.copy(fontSize = RiffHome.shelfArtist),
                color = RiffColors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align,
                modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Owner, 21 November 2026 (Library markup, change 6): an empty tab is the shared empty card, lined up at the left, with
 * a button that leads somewhere useful, instead of a grey sentence.
 */
internal data class LibraryEmpty(val heading: String, val line: String, val button: String, val onButton: () -> Unit)

@Composable internal fun LibraryEmptyCard(empty: LibraryEmpty, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(top = RiffSpace.item)) {
        RiffEmptyState(RiffIcons.Library, empty.heading, empty.line, empty.button, empty.onButton, alignStart = true)
    }
}
