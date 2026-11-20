package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.musicglass.data.PageState

internal data class LibraryScreenState(val catalog:DesktopCatalog,val downloads:List<DesktopDownloadItem>,val pendingRemoval:Pair<String,String>?,val pages:LibraryPageSource?,val collections:CollectionPageSource?=null,val account:AccountLibraryView=AccountLibraryView(),val accountAvailable:Boolean=account.owner!=null)

/** R4.14: the phone's chips, in its order. */
internal val libraryChips=listOf("All","Songs","Liked songs","Playlists","Albums","Artists","Podcasts","History")

/**
 * Recovery R4.14 (vision 2.5): Library on the shared page title, the phone's chips, a three-card shortcut row and a
 * table for every tab. Songs keep R3.7's paged table; the other tabs use [LibraryDataTable]. Changing a tab or a sort
 * cross-fades the content (M6, M44); the header and shortcuts rise in once (M35).
 */
@Composable
internal fun LibraryStage(state:LibraryScreenState,dispatch:HostCommandSink,onPlayTrack:(SongItem)->Unit,
    onOpenAlbum:(String)->Unit={},onOpenArtist:(String)->Unit={},onOpenPlaylist:(String)->Unit={},
    modifier:Modifier=Modifier,initialTab:String="All") {
    LaunchedEffect(state.accountAvailable){if(state.accountAvailable)dispatch(DesktopCommand.LoadAccountLibrary)}
    val motion=LocalMotionPolicy.current
    val catalog=state.catalog
    val downloadRows=state.downloads.filter{(it.job.scope to it.job.trackId)!=state.pendingRemoval}
    var selectedCategory by rememberSaveable(initialTab){
        // Owner, 21 November 2026: Library opens on All.
        mutableStateOf(if(initialTab in libraryChips)initialTab else "All")
    }
    val likedSongs=remember(state.account){
        val page=state.account.pages[AccountLibraryKind.Favorites]
        (page as? PageState.Ready)?.items.orEmpty().filter{it.kind==CatalogKind.Song&&it.videoId!=null}
            .map{it.song(state.account.owner ?: com.musicglass.data.Scopes.GUEST)}
    }
    Column(modifier.fillMaxSize().padding(horizontal=RiffSpace.screenEdge,vertical=RiffSpace.screenEdge),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.fillMaxWidth().riseIn(0),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                RiffText("Library",style=RiffPage.title)
                RiffText("Your YouTube Music collection",style=RiffText.body.copy(fontSize=RiffLibrary.subtitle),
                    color=RiffColors.muted)
            }
            RiffIconButton(RiffIcons.History,"History"){selectedCategory="History"}
        }
        // Owner review, 19 November: New playlist lives in the sidebar only, as in the guide.
        Box(Modifier.fillMaxWidth().riseIn(1)) {
            RiffChipGroup(libraryChips,libraryChips.indexOf(selectedCategory).coerceAtLeast(0),
                onSelect={selectedCategory=libraryChips[it]})
        }
        LibraryShortcuts(downloadRows,songs=catalog.all.size,onDownloads={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},
            onThisPc={selectedCategory="Songs"},onEncore={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Encore))},
            modifier=Modifier.riseIn(2))
        Box(Modifier.weight(1f)) {
            AnimatedContent(targetState=selectedCategory,label="library tab",
                transitionSpec={fadeIn(GlassMotion.timed(GlassMotion.selectionMs,motion)) togetherWith
                    fadeOut(GlassMotion.exit(GlassMotion.selectionMs,motion))}) {tab->
                when(tab) {
                    "Songs" -> {
                        val pages=state.pages
                        if(pages!=null)LibraryTable(pages,dispatch,Modifier.fillMaxSize())
                        else RiffLazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance)){items(catalog.all){track->TrackListRow(track=track){onPlayTrack(track)}}}
                    }
                    "Liked songs" -> SongLibraryTable(likedSongs,onPlayTrack)
                    // Owner review, 19 November: the collection tabs are tiles, like Home; artists are round.
                    "Playlists" -> LibraryTileGrid(playlistTiles(catalog),"Playlists you make or save will show here.",
                        onOpen={onOpenPlaylist(it.key)})
                    "Albums" -> LibraryTileGrid(albumTiles(catalog),"Albums in your library will show here.",
                        onOpen={onOpenAlbum(it.key)})
                    "Artists" -> LibraryTileGrid(artistTiles(catalog),"Artists in your library will show here.",
                        onOpen={onOpenArtist(it.key)})
                    "Podcasts" -> LibraryTileGrid(emptyList(),"Podcasts in your account library will show here once the account sends them.",
                        onOpen={})
                    "History" -> EmptyLibraryTab("Your listening history is in Encore; a Library history list is not stored yet.")
                    else -> LibraryDataTable(allRows(catalog),libraryAllColumns,
                        onOpen={row->when(row.type){ "Playlist"->onOpenPlaylist(row.key);"Album"->onOpenAlbum(row.key);
                            "Artist"->onOpenArtist(row.key);else->row.song?.let(onPlayTrack)}},
                        onPlay={row->row.song?.let(onPlayTrack)},modifier=Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable private fun EmptyLibraryTab(message:String) {
    Box(Modifier.fillMaxSize().padding(RiffSpace.section)) { RiffText(message,color=RiffColors.muted,maxLines=3) }
}

/** G27: the three shortcut cards, equal height, over every tab. */
@Composable private fun LibraryShortcuts(downloads:List<DesktopDownloadItem>,songs:Int,onDownloads:()->Unit,
    onThisPc:()->Unit,onEncore:()->Unit,modifier:Modifier=Modifier) {
    Row(modifier.fillMaxWidth().height(RiffLibrary.shortcutHeight),
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        ShortcutCard(Modifier.weight(1f),onDownloads) {
            Row(Modifier.fillMaxSize().padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                // Owner review, 19 November: with nothing downloaded the card shows its icon, not grey squares.
                if(downloads.isEmpty())Box(Modifier.size(RiffLibrary.collage),contentAlignment=Alignment.CenterStart) {
                    RiffIcon(RiffIcons.Download,tint=RiffColors.white,modifier=Modifier.size(RiffLibrary.shortcutArt))
                } else Row(Modifier.size(RiffLibrary.collage),horizontalArrangement=Arrangement.spacedBy(RiffLibrary.shortcutGap)) {
                    repeat(2){column->
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffLibrary.shortcutGap)) {
                            repeat(2){index->
                                val song=downloads.getOrNull(column*2+index)?.song
                                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(RiffRadius.artwork))) {
                                    if(song!=null)Box(Modifier.matchParentSize().trackArtwork(song,requestPixels=128))
                                    else Box(Modifier.matchParentSize().background(RiffColors.white.copy(alpha=RiffHome.placeholder)))
                                }
                            }
                        }
                    }
                }
                Column {
                    RiffText("Downloads",style=RiffText.rowTitle.copy(fontSize=RiffLibrary.shortcutTitle))
                    RiffText("${counted(downloads.size, "song")}",style=RiffText.subtitle.copy(fontSize=RiffLibrary.shortcutDetail),
                        color=RiffColors.muted)
                }
            }
        }
        ShortcutCard(Modifier.weight(1f),onThisPc) {
            Column(Modifier.fillMaxSize().padding(RiffSpace.block),verticalArrangement=Arrangement.SpaceBetween) {
                RiffIcon(RiffIcons.Computer,tint=RiffColors.white,modifier=Modifier.size(RiffLibrary.shortcutArt))
                Column {
                    RiffText("On this PC",style=RiffText.rowTitle.copy(fontSize=RiffLibrary.shortcutTitle))
                    RiffText("${counted(songs, "song")}",style=RiffText.subtitle.copy(fontSize=RiffLibrary.shortcutDetail),color=RiffColors.muted)
                }
            }
        }
        ShortcutCard(Modifier.weight(1f),onEncore) {
            Column(Modifier.fillMaxSize().padding(RiffSpace.block),verticalArrangement=Arrangement.SpaceBetween) {
                RiffIcon(RiffIcons.Encore,tint=RiffColors.white,modifier=Modifier.size(RiffLibrary.shortcutArt))
                Column {
                    RiffText("Encore",style=RiffText.rowTitle.copy(fontSize=RiffLibrary.shortcutTitle))
                    RiffText("What you came back to",style=RiffText.subtitle.copy(fontSize=RiffLibrary.shortcutDetail),
                        color=RiffColors.muted)
                }
            }
        }
    }
}

@Composable private fun ShortcutCard(modifier:Modifier,onClick:()->Unit,content:@Composable ()->Unit) {
    Box(modifier.clip(RoundedCornerShape(RiffRadius.card)).riffGlass(RiffGlassRole.Card,RoundedCornerShape(RiffRadius.card))
        .riffClickable(role=Role.Button,onClick=onClick),contentAlignment=Alignment.TopStart) { content() }
}

// ---- Rows and columns -------------------------------------------------------------------------------------------

internal fun songRow(song:SongItem,type:String?=null,by:String=song.artist)=LibraryRow(songSelectionKey(song),song.title,
    type=type,by=by,artwork=song,round=false,song=song,values=mapOf(
        "artist" to song.artist,"album" to song.album,"length" to formatDuration(song.durationMs),
        "added" to ""))

internal fun playlistRows(catalog:DesktopCatalog)=catalog.playlists.map{playlist->
    LibraryRow(playlist.id,playlist.name,type="Playlist",by=playlist.description,artwork=playlist.tracks.firstOrNull(),
        values=mapOf("songs" to "${playlist.tracks.size}","length" to formatDuration(playlist.tracks.sumOf{it.durationMs}),
            "by" to playlist.description,"updated" to ""))
}
internal fun albumRows(catalog:DesktopCatalog)=catalog.albums.map{album->
    LibraryRow(album.id,album.title,type="Album",by=album.artist,artwork=album.tracks.firstOrNull(),
        values=mapOf("artist" to album.artist,"year" to album.year.takeIf{it>0}?.toString().orEmpty(),
            "songs" to "${album.tracks.size}","added" to ""))
}
internal fun artistRows(catalog:DesktopCatalog)=catalog.artists.map{artist->
    LibraryRow(artist.id,artist.name,type="Artist",by="",artwork=artist.topTracks.firstOrNull(),round=true,
        values=mapOf("songs" to "${catalog.all.count{it.artist==artist.name}}","followed" to ""))
}
internal fun allRows(catalog:DesktopCatalog):List<LibraryRow> =
    catalog.all.map{songRow(it,type="Song")}+playlistRows(catalog)+albumRows(catalog)+artistRows(catalog)

private val libraryAllColumns=listOf(
    LibraryColumn("Title",2f,{it.title}),
    LibraryColumn("Type",.8f,{it.type},{it.type},pill=true),
    LibraryColumn("By",1.4f,{it.by},{it.by}),
    LibraryColumn("Added",.8f,{it.values["added"]}))

/** Liked songs use the same table shape as the other non-song tabs; a click on a song row plays it. */
@Composable private fun SongLibraryTable(songs:List<SongItem>,onPlay:(SongItem)->Unit) {
    val rows=songs.map{songRow(it,type="Song")}
    val columns=listOf(
        LibraryColumn("Title",2.2f,{it.title}),
        LibraryColumn("Artist",1.3f,{it.values["artist"]},{it.values["artist"]}),
        LibraryColumn("Album",1.3f,{it.values["album"]},{it.values["album"]}),
        LibraryColumn("Time",.5f,{it.values["length"]}))
    if(rows.isEmpty())EmptyLibraryTab("Songs you like on YouTube Music will list here after the account library loads.")
    else LibraryDataTable(rows,columns,onOpen={row->row.song?.let(onPlay)},onPlay={row->row.song?.let(onPlay)},
        modifier=Modifier.fillMaxSize())
}
