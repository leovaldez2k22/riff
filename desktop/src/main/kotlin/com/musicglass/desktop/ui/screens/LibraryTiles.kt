package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** One Library tile: a playlist, album, podcast or (round) artist, with what it plays from its menu. */
internal data class LibraryTile(val key: String, val title: String, val detail: String, val artwork: SongItem?,
    val round: Boolean = false, val tracks: List<SongItem> = emptyList(), val account: Boolean = false)

internal fun playlistTiles(catalog: DesktopCatalog) = catalog.playlists.map { playlist ->
    // A playlist not on screen brings one track for its cover (DesktopLibraryController); its count is trackCount.
    LibraryTile(playlist.id, playlist.name, counted(playlist.trackCount, "song"), playlist.tracks.firstOrNull(), tracks = playlist.tracks)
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
            LibraryTile(id, card.title, inRiffDots(card.subtitle), card.song(owner), round = round, account = true)
        }
    }
}
internal fun mergedLibraryTiles(local: List<LibraryTile>, account: List<LibraryTile>): List<LibraryTile> =
    (local + account).distinctBy { it.key }
private fun songCount(count: Int) = counted(count, "song")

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
