package com.musicglass.desktop

import androidx.compose.ui.input.key.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ==========================================
// 1. HOME STAGE
// ==========================================
@Composable
internal fun HomeStage(onPlayTrack: (SongItem) -> Unit, onOpenAlbum: (String) -> Unit = {}, onOpenArtist: (String) -> Unit = {}, modifier: Modifier = Modifier) {
    recompositionProbe("stage")
    val catalog = LocalDesktopCatalog.current
    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        // Hero Greeting
        item {
            Column {
                RiffText(when(java.time.LocalTime.now().hour){in 5..11->"Good morning";in 12..17->"Good afternoon";else->"Good evening"}, style=RiffText.largeTitle, color=RiffColors.white)
                Spacer(Modifier.height(4.dp))
                RiffText("Your music stream, live in fluid glass", style=RiffText.body, color=RiffColors.muted)
            }
        }

        if(catalog.all.isEmpty()) item { RiffText("Drop an audio file, Ctrl+O to import, or Ctrl+K to find a track.", style=RiffText.body, color=RiffColors.muted) }
        item { LocalDesktopHost.current?.let{host->DataAction("Discover music"){host.dispatch(DesktopCommand.BrowseProvider())}} }
        // Speed Dial / Quick Picks Shelves
        item {
            RiffText("QUICK PICKS", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                catalog.all.take(3).forEach { track ->
                    Box(modifier = Modifier.weight(1f)) {
                        SpeedDialCard(track = track, onClick = { onPlayTrack(track) })
                    }
                }
            }
        }

        // Listen Again Album Cards
        item {
            RiffText("YOUR ALBUMS", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(12.dp))
            RiffLazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(catalog.albums) { album ->
                    AlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                }
            }
        }

        // Artists Shelf
        item {
            RiffText("FEATURED ARTISTS", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(12.dp))
            RiffLazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(catalog.artists) { artist ->
                    ArtistCard(artist = artist, onClick = { onOpenArtist(artist.id) })
                }
            }
        }

        // Recent Tracks Rows
        item {
            RiffText("LIBRARY TRACKS", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                catalog.all.forEach { track ->
                    TrackListRow(track = track, onClick = { onPlayTrack(track) })
                }
            }
        }
    }
}

// ==========================================
// 2. SEARCH STAGE
// ==========================================
@Composable
internal fun SearchStage(query: String, searchFocusRequester: FocusRequester, onQueryChange: (String) -> Unit, onPlayTrack: (SongItem) -> Unit, onOpenAlbum: (String) -> Unit = {}, focusRequestToken:Int=0, modifier: Modifier = Modifier) {
    val catalog = LocalDesktopCatalog.current
    val host=LocalDesktopHost.current
    val hostState=host?.state?.collectAsState()?.value
    val authority=host?.accounts?.token?.collectAsState()?.value
    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Songs", "Artists", "Albums")

    val matchingTracks = remember(query, catalog) {
        if (query.isBlank()) catalog.all
        else (catalog.searchResults + catalog.all.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true) ||
            it.album.contains(query, ignoreCase = true)
        }).distinctBy { it.scope to it.id }
    }

    val matchingAlbums = remember(query, catalog) {
        if (query.isBlank()) catalog.albums
        else catalog.albums.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true)
        }
    }

    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Search Input Bar
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(RiffColors.white.copy(alpha = 0.08f))
                    .border(1.dp, RiffColors.white.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    RiffText("Search music or paste a YouTube link (Ctrl+K)…", style=RiffText.body, color=RiffColors.muted)
                }
                BasicTextField(value = query, onValueChange = onQueryChange, modifier = ( Modifier.fillMaxWidth().focusRequester(searchFocusRequester).onPreviewKeyEvent{event->if(event.type==KeyEventType.KeyDown&&event.key==Key.Enter){host?.dispatch(DesktopCommand.SubmitSearch(query));true}else false}).riffTypingField(), textStyle = androidx.compose.ui.text.TextStyle(
                        color = RiffColors.white,
                        fontSize = 15.sp,
                        fontFamily = InterFamily
                    ), cursorBrush = SolidColor(RiffColors.pink), singleLine = true)
                LaunchedEffect(focusRequestToken){withFrameNanos{};searchFocusRequester.requestFocus()}
            }
        }

        item { LocalDesktopHost.current?.state?.collectAsState()?.value?.searchStatus?.let{RiffText(it, style=RiffText.subtitle, color=RiffColors.muted)} }
        if(query.isBlank()){
            items(hostState?.recentSearches?.get(authority?.scope).orEmpty()){recent->DataAction(recent){host?.dispatch(DesktopCommand.SubmitSearch(recent))}}
        }else{
            items(hostState?.suggestions?.results.orEmpty()){card->
                DataAction("${card.title} · ${card.subtitle}"){if(card.videoId!=null)host?.dispatch(DesktopCommand.PlayTrack(card.song()))else card.browseId?.let{host?.dispatch(DesktopCommand.BrowseProvider(it))}}
            }
            items(hostState?.suggestions?.queries.orEmpty()){suggestion->DataAction(suggestion){host?.dispatch(DesktopCommand.SubmitSearch(suggestion))}}
        }
        // Category Filter Chips
        item {
            RiffLazyRow(Modifier.height(RiffDesktop.desktopRowHeight),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filters) { filter ->
                    val isSelected = selectedFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isSelected) RiffColors.pink else RiffColors.white.copy(alpha = 0.06f))
                            .riffClickable { selectedFilter = filter }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        RiffText(filter, style=RiffText.subtitle, color=if (isSelected) RiffColors.ink else RiffColors.muted)
                    }
                }
            }
        }

        if(selectedFilter=="All")hostState?.searchTopResult?.let{card->item{
            RiffProviderCardContextMenu(card) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.raised).riffClickable(role=Role.Button){if(card.videoId!=null)host?.dispatch(DesktopCommand.PlayTrack(card.song()))else card.browseId?.let{host?.dispatch(DesktopCommand.BrowseProvider(it))}}.padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)){
                Box(Modifier.size(RiffTopResult.artwork).clip(if(card.kind==CatalogKind.Artist)CircleShape else RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song()))
                Column{RiffText("TOP RESULT", style=RiffText.subtitle, color=RiffColors.muted);RiffText(card.title, style=RiffText.headline.copy(fontSize=RiffTopResult.title), color=RiffColors.white);RiffText("${card.kind.name} · ${card.subtitle}", style=RiffText.body, color=RiffColors.muted, maxLines=3)}
            }
            }
        }}
        val remoteCollections=hostState?.searchCards.orEmpty().filter{it.browseId!=null&&when(selectedFilter){"Artists"->it.kind==CatalogKind.Artist;"Albums"->it.kind==CatalogKind.Album;"All"->it.kind in setOf(CatalogKind.Artist,CatalogKind.Album,CatalogKind.Playlist,CatalogKind.Podcast);else->false}}
        items(remoteCollections){card->RiffProviderCardContextMenu(card) {DataAction("${card.kind.name} · ${card.title} · ${card.subtitle}"){card.browseId?.let{host?.dispatch(DesktopCommand.BrowseProvider(it))}}}}
        // Results Section or Empty State
        if (query.isNotBlank() && matchingTracks.isEmpty() && matchingAlbums.isEmpty() && remoteCollections.isEmpty() && hostState?.searchStatus==null) {
            item {
                StageStateView(title = "No results found", message = "Could not find anything matching \"$query\". Try a different search term.")
            }
        } else {
            if (selectedFilter in listOf("All", "Songs")) {
                item {
                    RiffText("SONGS (${matchingTracks.size})", style=RiffText.subtitle, color=RiffColors.muted)
                }
                items(matchingTracks) { track ->
                    TrackListRow(track = track, onClick = { onPlayTrack(track) })
                }
            }

            if (selectedFilter in listOf("All", "Albums") && matchingAlbums.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(12.dp))
                    RiffText("ALBUMS (${matchingAlbums.size})", style=RiffText.subtitle, color=RiffColors.muted)
                }
                item {
                    RiffLazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(matchingAlbums) { album ->
                            AlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// 3. LIBRARY STAGE
// ==========================================
@Composable
internal fun LibraryStage(onPlayTrack: (SongItem) -> Unit, onOpenAlbum: (String) -> Unit = {}, onOpenArtist: (String) -> Unit = {}, onOpenPlaylist: (String) -> Unit = {}, modifier: Modifier = Modifier) {
    val catalog = LocalDesktopCatalog.current
    val downloadState=LocalDesktopHost.current?.state?.collectAsState()?.value
    val downloadRows=downloadState?.downloads.orEmpty().filter{(it.job.scope to it.job.trackId)!=downloadState?.pendingDownloadRemoval}
    var selectedCategory by remember { mutableStateOf("Playlists") }
    val categories = listOf("Playlists", "Songs", "Albums", "Artists", "Downloads")

    RiffTrackSelectionScope(catalog.all.map(::songSelectionKey)) {
    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            RiffText("Your Library", style=RiffText.largeTitle, color=RiffColors.white)
            Spacer(Modifier.height(4.dp))
            RiffText("Your collections, playlists, and offline music", style=RiffText.body, color=RiffColors.muted)
        }

        item { LibraryTools() }
        // Category Filter Tabs
        item {
            RiffLazyRow(Modifier.height(RiffDesktop.desktopRowHeight),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    val isSelected = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isSelected) RiffColors.pink else RiffColors.white.copy(alpha = 0.06f))
                            .riffClickable { selectedCategory = cat }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        RiffText(cat, style=RiffText.body, color=if (isSelected) RiffColors.ink else RiffColors.muted)
                    }
                }
            }
        }

        // Content dynamically changes with selected category
        when (selectedCategory) {
            "Playlists" -> {
                items(catalog.playlists) { playlist ->
                    PlaylistRow(playlist = playlist, onClick = { onOpenPlaylist(playlist.id) })
                }
            }
            "Songs" -> {
                items(catalog.all) { track ->
                    TrackListRow(track = track, onClick = { onPlayTrack(track) })
                }
            }
            "Albums" -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        catalog.albums.forEach { album ->
                            Box(modifier = Modifier.weight(1f)) {
                                AlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                            }
                        }
                    }
                }
            }
            "Artists" -> {
                items(catalog.artists) { artist ->
                    ArtistRow(artist = artist, onClick = { onOpenArtist(artist.id) })
                }
            }
            "Downloads" -> {
                item { RiffText("Downloads", style=RiffText.sectionHeading, color=RiffColors.white) }
                if(downloadRows.isEmpty())item{RiffText("Save a track offline from its + menu. Imported files stay in Songs.", style=RiffText.subtitle, color=RiffColors.muted)}
                items(downloadRows,key={it.job.scope+":"+it.job.trackId}){DownloadLibraryRow(it, onPlayTrack)}
            }
        }
    }
    }
}

// ==========================================
// 4. PODCASTS STAGE
// ==========================================
@Composable
internal fun PodcastsStage(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(32.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        RiffText("Podcasts", style=RiffText.largeTitle, color=RiffColors.white)
        RiffText("Subscribed podcast collections need a supported YouTube Music account session. Public podcast videos are available through search.", style=RiffText.body, color=RiffColors.muted, maxLines=3)
        LocalDesktopHost.current?.let{host->DataAction("Search public podcast videos"){host.dispatch(DesktopCommand.BrowseProvider(query="podcast"))}}
    }
}

// ==========================================
// 5. RADIO STAGE
// ==========================================
@Composable
internal fun RadioStage(onPlayTrack: (SongItem) -> Unit, modifier: Modifier = Modifier) {
    val host=LocalDesktopHost.current
    val current=host?.state?.collectAsState()?.value?.currentTrack
    Column(modifier.fillMaxSize().padding(32.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        RiffText("Radio", style=RiffText.largeTitle, color=RiffColors.white)
        if(current?.playbackSource?.startsWith("youtube:")==true){
            RiffText("Start recommendations from ${current.title}", style=RiffText.body, color=RiffColors.muted)
            DataAction("Start radio"){host.dispatch(DesktopCommand.BrowseProvider(radioVideoId=current.playbackSource.removePrefix("youtube:")))}
        }else{RiffText("Choose a provider track to start radio.", style=RiffText.body, color=RiffColors.muted);if(host!=null)DataAction("Find a track"){host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))}}
    }
}

// ==========================================
// 6. ALBUM DETAIL STAGE
// ==========================================
@Composable
internal fun AlbumDetailStage(albumId: String, onPlayTrack: (SongItem) -> Unit, onPlayCollection: (List<SongItem>, Int) -> Unit = { list, idx -> }, onBack: () -> Unit, modifier: Modifier = Modifier) {
    if(LocalCollectionStatus(albumId))return
    val catalog = LocalDesktopCatalog.current
    val album = catalog.albums.firstOrNull { it.id == albumId } ?: run { RiffText("Album unavailable", style=RiffText.body, color=RiffColors.muted); return }

    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Back navigation
        item {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .riffClickable(role = Role.Button, onClick = onBack)
                    .padding(vertical = 4.dp, horizontal = 8.dp)
            ) {
                RiffText("Back", style=RiffText.body, color=RiffColors.pink)
            }
        }

        // Album Header Banner
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RiffColors.white.copy(alpha = 0.04f))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(140.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .trackArtwork(album.tracks.firstOrNull()?:EmptyDesktopTrack)
                )
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    RiffText("ALBUM", style=RiffText.subtitle, color=RiffColors.muted)
                    Spacer(Modifier.height(4.dp))
                    RiffText(album.title, style=RiffText.headline, color=RiffColors.white)
                    Spacer(Modifier.height(4.dp))
                    RiffText(listOfNotNull(album.artist,album.year.takeIf{it>0}?.toString(),"${album.tracks.size} loaded tracks").joinToString(" • "), style=RiffText.body, color=RiffColors.muted)
                    Spacer(Modifier.height(14.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(RiffColors.pink)
                                .riffClickable { onPlayCollection(album.tracks, 0) }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                        ) {
                            RiffText("Play Album", style=RiffText.body, color=RiffColors.white)
                        }
                    }
                }
            }
        }

        // Tracks in Album
        item {
            LocalCollectionTools()
            RiffText("TRACKS", style=RiffText.subtitle, color=RiffColors.muted)
        }

        itemsIndexed(album.tracks) { index, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .riffClickable { onPlayTrack(track) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RiffText("${index + 1}", style=RiffText.body, color=RiffColors.muted)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    RiffText(track.title, style=RiffText.body, color=RiffColors.white)
                    Spacer(Modifier.height(2.dp))
                    RiffText(track.artist, style=RiffText.subtitle, color=RiffColors.muted)
                }
                TrackPlaylistAction(track)
        Spacer(Modifier.width(8.dp))
        RiffText(formatDuration(track.durationMs), style=RiffText.subtitle, color=RiffColors.muted)
            }
        }
    }
}

// ==========================================
// 7. ARTIST DETAIL STAGE
// ==========================================
@Composable
internal fun ArtistDetailStage(artistId: String, onPlayTrack: (SongItem) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    if(LocalCollectionStatus(artistId))return
    val catalog = LocalDesktopCatalog.current
    val artist = catalog.artists.firstOrNull { it.id == artistId } ?: run { RiffText("Artist unavailable", style=RiffText.body, color=RiffColors.muted); return }

    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .riffClickable(role = Role.Button, onClick = onBack)
                    .padding(vertical = 4.dp, horizontal = 8.dp)
            ) {
                RiffText("Back", style=RiffText.body, color=RiffColors.pink)
            }
        }

        // Artist Hero Banner
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RiffColors.white.copy(alpha = 0.04f))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(CircleShape)
                        .trackArtwork(artist.topTracks.firstOrNull()?:EmptyDesktopTrack)
                )
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    RiffText("ARTIST", style=RiffText.subtitle, color=RiffColors.muted)
                    Spacer(Modifier.height(4.dp))
                    RiffText(artist.name, style=RiffText.largeTitle, color=RiffColors.white)
                    Spacer(Modifier.height(4.dp))
                    RiffText(artist.monthlyListeners, style=RiffText.body, color=RiffColors.muted)
                }
            }
        }

        item {
            LocalCollectionTools()
            RiffText("TOP TRACKS", style=RiffText.subtitle, color=RiffColors.muted)
        }

        items(artist.topTracks) { track ->
            TrackListRow(track = track, onClick = { onPlayTrack(track) })
        }

        item {
            Spacer(Modifier.height(10.dp))
            RiffText("DISCOGRAPHY", style=RiffText.subtitle, color=RiffColors.muted)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                artist.albums.forEach { albTitle ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(RiffColors.white.copy(alpha = 0.06f))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        RiffText(albTitle, style=RiffText.body, color=RiffColors.white)
                    }
                }
            }
        }
    }
}

// ==========================================
// 8. PLAYLIST DETAIL STAGE
// ==========================================
@Composable
internal fun PlaylistDetailStage(playlistId: String, onPlayTrack: (SongItem) -> Unit, onPlayCollection: (List<SongItem>, Int) -> Unit = { list, idx -> }, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val catalog = LocalDesktopCatalog.current
    val playbackHost=LocalDesktopHost.current
    val playlist = catalog.playlists.firstOrNull { it.id == playlistId } ?: run { RiffText("Playlist unavailable", style=RiffText.body, color=RiffColors.muted); return }

    RiffTrackSelectionScope(playlist.tracks.mapIndexed{index,song->playlist.entryIds.getOrNull(index)?:songSelectionKey(song)+":"+index}) {
    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .riffClickable(role = Role.Button, onClick = onBack)
                    .padding(vertical = 4.dp, horizontal = 8.dp)
            ) {
                RiffText("Back", style=RiffText.body, color=RiffColors.pink)
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RiffColors.white.copy(alpha = 0.04f))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .trackArtwork(playlist.tracks.firstOrNull()?:EmptyDesktopTrack)
                )
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    RiffText("PLAYLIST", style=RiffText.subtitle, color=RiffColors.muted)
                    Spacer(Modifier.height(4.dp))
                    RiffText(playlist.name, style=RiffText.headline, color=RiffColors.white)
                    Spacer(Modifier.height(4.dp))
                    RiffText(playlist.description, style=RiffText.body, color=RiffColors.muted, maxLines=3)
                    Spacer(Modifier.height(14.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(RiffColors.pink)
                                .riffClickable { if(playbackHost!=null)playbackHost.dispatch(DesktopCommand.PlayPlaylist(playlist.id))else onPlayCollection(playlist.tracks,0) }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                        ) {
                            RiffText("Play All", style=RiffText.body, color=RiffColors.white)
                        }
                    }
                }
            }
        }

        item {
            PlaylistEditTools(playlist)
            PlaylistPagingTools(playlist)
            Spacer(Modifier.height(12.dp))
            RiffText("PLAYLIST SONGS (${playlist.trackCount})", style=RiffText.subtitle, color=RiffColors.muted)
        }

        itemsIndexed(playlist.tracks) { index,track ->
            Column {
                TrackListRow(track = track, selectionKey=playlist.entryIds.getOrNull(index)?:songSelectionKey(track)+":"+index, onClick = { onPlayTrack(track) })
                PlaylistOccurrenceTools(playlist, index)
            }
        }
    }
    }
}

// ==========================================
// 9. FOCUSED PLAYER STAGE
// ==========================================
@Composable
internal fun FocusedPlayerStage(currentTrack: SongItem, isPlaying: Boolean, isBuffering: Boolean = false, position: State<Long>, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    RiffSongContextMenu(currentTrack) {
    // PLAN.md Task 3.4: the stage passes the position on to the lyrics, which read it; the stage itself never does.
    recompositionProbe("stage")
    Row(
        modifier = modifier.fillMaxSize().riffGlassPanel().padding(32.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp)
    ) {
        // Left Column: Large Bounded Artwork & Controls
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Start)
                    .clip(RoundedCornerShape(8.dp))
                    .riffClickable(role = Role.Button, onClick = onBack)
                    .padding(vertical = 4.dp, horizontal = 8.dp)
            ) {
                RiffText("Back to workspace", style=RiffText.body, color=RiffColors.pink)
            }

            Spacer(Modifier.height(16.dp))

            // Bounded Album Art
            Box(
                modifier = Modifier
                    .sizeIn(maxWidth = 360.dp, maxHeight = 360.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .trackArtwork(currentTrack)
                    .riffArtworkSeek({position.value},currentTrack.durationMs,onSeek)
                    .border(1.dp, RiffColors.white.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
            )

            Spacer(Modifier.height(24.dp))

            RiffText(currentTrack.title, style=RiffText.headline, color=RiffColors.white)
            Spacer(Modifier.height(4.dp))
            RiffText("${currentTrack.artist} • ${currentTrack.album}", style=RiffText.body, color=RiffColors.muted)

            Spacer(Modifier.height(20.dp))

            // Transport Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                RiffTooltip("Previous track","Ctrl+Left") { Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .riffClickable(onClick = onPrevious),
                    contentAlignment = Alignment.Center
                ) {
                    RiffIcon(RiffIcons.Previous,"Previous track",tint=RiffColors.white)
                } }

                RiffTooltip("Play or pause","Space") { Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(RiffColors.white)
                        .riffClickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    RiffIcon(if(isPlaying) RiffIcons.Pause else RiffIcons.Play,if(isPlaying) "Pause" else "Play",tint=RiffColors.ink)
                } }

                RiffTooltip("Next track","Ctrl+Right") { Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .riffClickable(onClick = onNext),
                    contentAlignment = Alignment.Center
                ) {
                    RiffIcon(RiffIcons.Next,"Next track",tint=RiffColors.white)
                } }
            }
        }

        // Right Column: Lyrics View
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight()
        ) {
            RiffText("SYNCHRONIZED LYRICS", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.weight(1f)) {
                LyricsView(currentTrack = currentTrack, position = position, onSeek = onSeek)
            }
        }
    }
}
}

// ==========================================
// 10. SETTINGS STAGE
// ==========================================
@Composable
internal fun SettingsStage(glassQuality: GlassQuality, reducedMotion: Boolean, eqPreset: String, volumeBoost: Boolean, crossfadeEnabled: Boolean, onSetGlassQuality: (GlassQuality) -> Unit, onSetReducedMotion: (Boolean) -> Unit, onSetEqPreset: (String) -> Unit = {}, onSetVolumeBoost: (Boolean) -> Unit = {}, onSetCrossfade: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {RiffText("Keyboard shortcuts",style=RiffText.sectionHeading)}
        items(ShortcutRegistry.all.size){index->val shortcut=ShortcutRegistry.all[index];RiffText(ShortcutRegistry.describe(shortcut)+"  ·  "+shortcut.label,style=RiffText.subtitle)}

        item {
            RiffText("Settings", style=RiffText.largeTitle, color=RiffColors.white)
            Spacer(Modifier.height(4.dp))
            RiffText("Visual physics, appearance, and audio DSP preferences", style=RiffText.body, color=RiffColors.muted)
        }

        item {
            val host=LocalDesktopHost.current
            if(host!=null) {
                val settings by host.state.collectAsState()
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    DataAction("Close to tray: ${if(settings.closeToTray) "On" else "Off"}") { host.dispatch(DesktopCommand.SetCloseToTray(!settings.closeToTray)) }
                    DataAction("Global shortcuts: ${if(settings.globalShortcutsEnabled) "On" else "Off"}") { host.dispatch(DesktopCommand.SetGlobalShortcuts(!settings.globalShortcutsEnabled)) }
                    RiffText("Ctrl+Alt+P: play/pause; arrows: previous/next; Ctrl+Alt+R: restore", style=RiffText.subtitle, color=RiffColors.muted)
                }
            }
        }
        item { HistoryPrivacyTools() }
        item { SleepTimerTools() }
        // PLAN.md Task 3.5: the mood filter was removed (nothing read it); Task 6.4 brings moods back working.

        // Look and feel Section
        item {
            RiffText("LOOK AND FEEL", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RiffColors.white.copy(alpha = 0.05f))
                    .border(1.dp, RiffColors.white.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                RiffText("Glass Quality Mode", style=RiffText.rowTitle, color=RiffColors.white)
                RiffText("Riff's Skia shader: Full (dispersion & glints), Reduced (no dispersion), Frost, or Solid.", style=RiffText.subtitle, color=RiffColors.muted)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassQuality.entries.forEach { q ->
                        val isSelected = glassQuality == q
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) RiffColors.pink else RiffColors.white.copy(alpha = 0.1f))
                                .riffClickable { onSetGlassQuality(q) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            RiffText(q.name, style=RiffText.body, color=if (isSelected) RiffColors.ink else RiffColors.muted)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        RiffText("Reduced Motion", style=RiffText.rowTitle, color=RiffColors.white)
                        Spacer(Modifier.height(2.dp))
                        RiffText("Disables non-essential springs and animations for instant transitions.", style=RiffText.subtitle, color=RiffColors.muted)
                    }
                    Box(Modifier.riffClickable { onSetReducedMotion(!reducedMotion) }) {
                        GlassSwitch(checked = reducedMotion)
                    }
                }
            }
        }

        // Audio DSP Controls Section
        item {
            RiffText("AUDIO DSP & ENGINE", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RiffColors.white.copy(alpha = 0.05f))
                    .border(1.dp, RiffColors.white.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        RiffText("Crossfade", style=RiffText.rowTitle, color=RiffColors.white)
                        RiffText("Blend the final two seconds into the next track.", style=RiffText.subtitle, color=RiffColors.muted)
                    }
                    Box(Modifier.riffClickable{onSetCrossfade(!crossfadeEnabled)}){GlassSwitch(checked=crossfadeEnabled)}
                }
                PlaybackSpeedControls()
                CanonicalEqualizerPanel()
                val normalizationHost=checkNotNull(LocalDesktopHost.current)
                val normalizationState by normalizationHost.state.collectAsState()
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    Column(Modifier.weight(1f)){RiffText("Normalize volume", style=RiffText.rowTitle, color=RiffColors.white);RiffText("Provider loudness, attenuation only (up to 12 dB). Unknown/local recordings stay unchanged.", style=RiffText.subtitle, color=RiffColors.muted)}
                    Box(Modifier.riffClickable{normalizationHost.dispatch(DesktopCommand.SetNormalization(!normalizationState.normalizationEnabled))}){GlassSwitch(checked=normalizationState.normalizationEnabled)}
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        RiffText("Volume Boost (1.5x with Limiter)", style=RiffText.rowTitle, color=RiffColors.white)
                        Spacer(Modifier.height(2.dp))
                        RiffText("Dynamic peak limiter prevents digital clipping when boosted.", style=RiffText.subtitle, color=RiffColors.muted)
                    }
                    Box(Modifier.riffClickable { onSetVolumeBoost(!volumeBoost) }) {
                        GlassSwitch(checked = volumeBoost)
                    }
                }
            }
        }

        // About Section
        item {
            RiffText("ABOUT", style=RiffText.subtitle, color=RiffColors.muted)
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RiffColors.white.copy(alpha = 0.05f))
                    .border(1.dp, RiffColors.white.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RiffText("${DesktopBuildIdentity.displayName}", style=RiffText.rowTitle, color=RiffColors.white)
                RiffText("${DesktopBuildIdentity.platformName}", style=RiffText.subtitle, color=RiffColors.muted)
                RiffText("Bundled Inter 4.1 variable font (opsz=14/32) with AGSL-to-SkSL shader parity.", style=RiffText.subtitle, color=RiffColors.muted)
            }
        }
    }
}

// ==========================================
// 11. ENCORE STAGE
// ==========================================
@Composable
internal fun EncoreStage(modifier: Modifier = Modifier) = DesktopEncoreStage(modifier)

// ==========================================
// REUSABLE SUBCOMPONENTS
// ==========================================
@Composable
private fun SpeedDialCard(track: SongItem, onClick: () -> Unit) {
    RiffSongContextMenu(track) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(RiffColors.white.copy(alpha = 0.06f))
            .border(1.dp, RiffColors.white.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .trackArtwork(track)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            RiffText(track.title, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(2.dp))
            RiffText(track.artist, style=RiffText.subtitle, color=RiffColors.muted)
        }
    }
}
}

@Composable
private fun AlbumCard(album: AlbumItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenAlbumDetail(album.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayCollection(album.tracks))})) {
    Column(
        modifier = Modifier
            .width(160.dp)
            .clip(RoundedCornerShape(14.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(12.dp))
                .trackArtwork(album.tracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.height(8.dp))
        RiffText(album.title, style=RiffText.body, color=RiffColors.white)
        Spacer(Modifier.height(2.dp))
        RiffText(album.artist, style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}

@Composable
private fun ArtistCard(artist: ArtistItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenArtistDetail(artist.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayCollection(artist.topTracks))})) {
    Column(
        modifier = Modifier
            .width(130.dp)
            .clip(RoundedCornerShape(14.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(110.dp)
                .clip(CircleShape)
                .trackArtwork(artist.topTracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.height(8.dp))
        RiffText(artist.name, style=RiffText.body, color=RiffColors.white)
    }
}
}

@Composable
private fun PlaylistRow(playlist: PlaylistItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenPlaylistDetail(playlist.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayPlaylist(playlist.id))})) {
    Row(
        modifier = Modifier
            .fillMaxWidth().riffSongDropTarget {song->menuHost?.dispatch(DesktopCommand.AddToPlaylist(playlist.id,song))}
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .trackArtwork(playlist.tracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            RiffText(playlist.name, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(2.dp))
            RiffText(playlist.description, style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)
        }
        RiffText("${playlist.trackCount} tracks", style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}

@Composable
private fun ArtistRow(artist: ArtistItem, onClick: () -> Unit) {
    val menuHost=LocalDesktopHost.current
    RiffContextMenu(if(menuHost==null)emptyList() else listOf(MenuAction("open","Open",RiffIcons.Open){menuHost.dispatch(DesktopCommand.OpenArtistDetail(artist.id))},MenuAction("play","Play",RiffIcons.Play){menuHost.dispatch(DesktopCommand.PlayCollection(artist.topTracks))})) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .riffClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .trackArtwork(artist.topTracks.firstOrNull()?:EmptyDesktopTrack)
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            RiffText(artist.name, style=RiffText.body, color=RiffColors.white)
            Spacer(Modifier.height(2.dp))
            RiffText(artist.monthlyListeners, style=RiffText.subtitle, color=RiffColors.muted)
        }
    }
}
}

@Composable
private fun TrackListRow(track: SongItem, isDownloaded: Boolean = false, selectionKey:String=songSelectionKey(track), onClick: () -> Unit) {
    RiffSongContextMenu(track) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(12.dp))
            .riffSelectableSong(selectionKey){if(track.available)onClick()}.riffSongDragSource(track)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .trackArtwork(track)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            RiffText(track.title, style=RiffText.body, color=if(track.available)RiffColors.white else RiffColors.muted)
            Spacer(Modifier.height(2.dp))
            RiffText(if(track.available)track.artist else "File unavailable · ${track.artist}", style=RiffText.subtitle, color=RiffColors.muted)
        }
        if (isDownloaded) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(RiffColors.white.copy(alpha = 0.1f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                RiffText("Offline", style=RiffText.subtitle, color=RiffColors.pink)
            }
            Spacer(Modifier.width(12.dp))
        }
        TrackPlaylistAction(track)
        Spacer(Modifier.width(8.dp))
        RiffText(formatDuration(track.durationMs), style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}

@Composable
private fun StageStateView(title: String, message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RiffText(title, style=RiffMenu.title, color=RiffColors.white)
            Spacer(Modifier.height(6.dp))
            RiffText(message, style=RiffText.body, color=RiffColors.muted, maxLines=3)
        }
    }
}
