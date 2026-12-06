package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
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
    // Owner, 23 November 2026: signed-in YouTube Music playlists, albums and artists belong in Library alongside local
    // ones, matching the sidebar instead of disappearing when the user opens the Library screen.
    val playlists=remember(catalog,state.account){
        mergedLibraryTiles(playlistTiles(catalog),accountLibraryTiles(state.account,AccountLibraryKind.Playlists))
    }
    val albums=remember(catalog,state.account){
        mergedLibraryTiles(albumTiles(catalog),accountLibraryTiles(state.account,AccountLibraryKind.Albums))
    }
    val artists=remember(catalog,state.account){
        mergedLibraryTiles(artistTiles(catalog),accountLibraryTiles(state.account,AccountLibraryKind.Artists,round=true))
    }
    fun openTile(tile:LibraryTile,openLocal:(String)->Unit){
        if(tile.account)dispatch(DesktopCommand.BrowseProvider(tile.key,
            accountScope=state.account.owner?:com.musicglass.data.Scopes.GUEST))
        else openLocal(tile.key)
    }
    // Owner, 21 November 2026 (Library markup, change 1): the window's full width; the subtitle (wrong for songs on this
    // PC) and the History button (the History chip does the same) are gone. Shelves on All run on to the window's edge.
    val pageEnd=RiffSpace.screenEdge+RiffHome.pageEnd
    val edge=Modifier.padding(end=pageEnd)
    val search={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))}
    Column(modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,top=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        RiffText("Library",style=RiffPage.title,modifier=Modifier.riseIn(0))
        // Owner review, 19 November: New playlist lives in the sidebar only, as in the guide. Change 2: soft chips.
        Box(Modifier.fillMaxWidth().then(edge).riseIn(1)) {
            RiffChipGroup(libraryChips,libraryChips.indexOf(selectedCategory).coerceAtLeast(0),
                onSelect={selectedCategory=libraryChips[it]},soft=true)
        }
        LibraryShortcuts(downloadRows,songs=catalog.all.size,onDownloads={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},
            onThisPc={selectedCategory="Songs"},onEncore={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Encore))},
            modifier=edge.riseIn(2))
        Box(Modifier.weight(1f)) {
            AnimatedContent(targetState=selectedCategory,label="library tab",
                transitionSpec={fadeIn(GlassMotion.timed(GlassMotion.selectionMs,motion)) togetherWith
                    fadeOut(GlassMotion.exit(GlassMotion.selectionMs,motion))}) {tab->
                if(tab=="All"){
                    LibraryOverview(catalog,playlists,albums,artists,dispatch,pageEnd,
                        onOpenAlbum={openTile(it,onOpenAlbum)},onOpenArtist={openTile(it,onOpenArtist)},
                        onOpenPlaylist={openTile(it,onOpenPlaylist)},
                        onAllSongs={selectedCategory="Songs"},onSearch=search)
                    return@AnimatedContent
                }
                Box(Modifier.fillMaxSize().then(edge)) { when(tab) {
                    // 28 November 2026: the 17 November Library rework (0afbc804) had also dropped "Add music folder",
                    // the only way to add songs on this PC; it comes back on the Songs tab, as Blend did on Playlists.
                    "Songs" -> Column(Modifier.fillMaxSize()) {
                        val dialogOwner=com.musicglass.desktop.LocalDesktopWindow.current
                        RiffButton("Add music folder",{javax.swing.SwingUtilities.invokeLater{
                            val chooser=javax.swing.JFileChooser().apply{fileSelectionMode=javax.swing.JFileChooser.DIRECTORIES_ONLY;dialogTitle="Add music folder"}
                            if(chooser.showOpenDialog(dialogOwner)==javax.swing.JFileChooser.APPROVE_OPTION)dispatch(DesktopCommand.RegisterLibraryRoot(chooser.selectedFile))
                        }},modifier=Modifier.padding(top=RiffSpace.item).testTag("library-add-folder"),
                            tooltip="Pick a folder of music on this PC; Riff keeps watching it for new songs")
                        Box(Modifier.weight(1f)) {
                            val pages=state.pages
                            if(pages!=null)LibraryTable(pages,dispatch,Modifier.fillMaxSize())
                            else {
                                // UI-17: duplicate ids are possible; the occurrence keeps each row's key unique.
                                val keys=remember(catalog.all){occurrenceKeys(catalog.all.map{songSelectionKey(it)})}
                                RiffLazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance)){
                                    itemsIndexed(catalog.all,key={index,_->keys[index]},contentType={_,_->"library-song"}){_,track->
                                        TrackListRow(track=track){onPlayTrack(track)}
                                    }
                                }
                            }
                        }
                    }
                    "Liked songs" -> SongLibraryTable(likedSongs,onPlayTrack,LibraryEmpty("No liked songs yet",
                        "Songs you like on YouTube Music list here once your account library loads.","Search",search))
                    // Owner review, 19 November: the collection tabs are tiles, like Home; artists are round.
                    // Owner, 27 November 2026: Blend with a friend goes back on the Playlists tab, as on the phone's
                    // playlists screen. The 17 November Library rework (0afbc804) had dropped its only button.
                    "Playlists" -> Column(Modifier.fillMaxSize()) {
                        RiffButton("Blend with a friend",{dispatch(DesktopCommand.Blend(BlendAction.Open))},
                            modifier=Modifier.padding(top=RiffSpace.item).testTag("library-blend"),
                            tooltip="Swap code images with a friend to make a playlist you both like")
                        LibraryTileGrid(playlists,LibraryEmpty("No playlists yet",
                            "Playlists you make or save show here.","Search",search),onOpen={openTile(it,onOpenPlaylist)},
                            modifier=Modifier.weight(1f))
                    }
                    "Albums" -> LibraryTileGrid(albums,LibraryEmpty("No albums yet",
                        "Albums in your library show here.","Search",search),onOpen={openTile(it,onOpenAlbum)})
                    "Artists" -> LibraryTileGrid(artists,LibraryEmpty("No artists yet",
                        "Artists in your library show here.","Search",search),onOpen={openTile(it,onOpenArtist)})
                    "Podcasts" -> LibraryTileGrid(emptyList(),LibraryEmpty("No saved podcasts yet",
                        "Shows you save on YouTube Music show here once the account sends them.","Browse podcasts",
                        {dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))}),onOpen={})
                    else -> LibraryEmptyCard(LibraryEmpty("No history here yet","Encore keeps what you've played.",
                        "Open Encore",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Encore))}))
                } }
            }
        }
    }
}

/**
 * Change 4: All is an overview - the playlists, albums and artists as Home's rails (artists round), then the first
 * songs in two columns with a way on to the Songs tab - instead of one table where everything came after every song.
 */
@Composable private fun LibraryOverview(catalog:DesktopCatalog,playlists:List<LibraryTile>,albums:List<LibraryTile>,
    artists:List<LibraryTile>,dispatch:HostCommandSink,pageEnd:androidx.compose.ui.unit.Dp,
    onOpenAlbum:(LibraryTile)->Unit,onOpenArtist:(LibraryTile)->Unit,onOpenPlaylist:(LibraryTile)->Unit,
    onAllSongs:()->Unit,onSearch:()->Unit) {
    val shelves=remember(playlists,albums,artists){listOf(
        Triple("Playlists",playlists,onOpenPlaylist),
        Triple("Albums",albums,onOpenAlbum),
        Triple("Artists",artists,onOpenArtist)).filter{it.second.isNotEmpty()}}
    if(shelves.isEmpty()&&catalog.all.isEmpty()) {
        Box(Modifier.padding(end=pageEnd)){LibraryEmptyCard(LibraryEmpty("Your library is empty",
            "Import audio with Ctrl+O, or search YouTube Music and save what you like.","Search",onSearch))}
        return
    }
    RiffLazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(top=RiffSpace.item,bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        shelves.forEach{(title,tiles,open)->
            item(key="shelf-$title") {
                // UI-17: a merged YouTube Music + local shelf can name the same id twice.
                val keys=remember(tiles){occurrenceKeys(tiles.map{it.key})}
                RiffShelf(title,height=RiffLibrary.tile,endPad=pageEnd,titleStyle=RiffSearch.sectionHeading) {
                    itemsIndexed(tiles,key={index,_->keys[index]},contentType={_,_->"library-tile"}){_,tile->
                        Box(Modifier.width(RiffLibrary.tile)){LibraryTileCard(tile){open(tile)}}
                    }
                }
            }
        }
        if(catalog.all.isNotEmpty())item(key="songs") {
            // Change 5: the songs read as songs - artwork that plays on hover, artist, length - with no Type pill.
            Column(Modifier.fillMaxWidth().padding(end=pageEnd),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                RiffText("Songs",style=RiffSearch.sectionHeading)
                SearchSongColumns(catalog.all.take(LIBRARY_ALL_SONGS),dispatch)
                if(catalog.all.size>LIBRARY_ALL_SONGS)Box(Modifier.height(RiffHome.arrow)
                    .riffGlass(RiffGlassRole.Pill,RoundedCornerShape(RiffRadius.pill),tint=RiffColors.white.copy(alpha=RiffHome.softFill))
                    .riffClickable(focusShape=RoundedCornerShape(RiffRadius.pill),role=Role.Button,
                        label="See all ${catalog.all.size} songs",onClick=onAllSongs)
                    .padding(horizontal=RiffHome.morePad),contentAlignment=Alignment.Center) {
                    RiffText("See all ${catalog.all.size} songs",style=RiffText.subtitle,color=RiffColors.white)
                }
            }
        }
    }
}

/** The songs All shows before "See all": two columns of four. */
internal const val LIBRARY_ALL_SONGS = 8

/** G27: the three shortcut cards, equal height, over every tab. */
@Composable private fun LibraryShortcuts(downloads:List<DesktopDownloadItem>,songs:Int,onDownloads:()->Unit,
    onThisPc:()->Unit,onEncore:()->Unit,modifier:Modifier=Modifier) {
    Row(modifier.fillMaxWidth().height(RiffLibrary.shortcutHeight),
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        ShortcutCard(Modifier.weight(1f),onDownloads,"Downloads",counted(downloads.size,"song")) {
                // Owner review, 19 November: with nothing downloaded the card shows its icon, not grey squares.
                if(downloads.isEmpty())ShortcutIcon(RiffIcons.Download)
                else Row(Modifier.size(RiffLibrary.collage),horizontalArrangement=Arrangement.spacedBy(RiffLibrary.shortcutGap)) {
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
        }
        ShortcutCard(Modifier.weight(1f),onThisPc,"On this PC",counted(songs,"song")){ShortcutIcon(RiffIcons.Computer)}
        ShortcutCard(Modifier.weight(1f),onEncore,"Encore","What you came back to"){ShortcutIcon(RiffIcons.Encore)}
    }
}

/** Change 3: every shortcut is laid out alike - its picture on the left, then its name and count. */
@Composable private fun ShortcutCard(modifier:Modifier,onClick:()->Unit,title:String,detail:String,art:@Composable ()->Unit) {
    Row(modifier.fillMaxHeight().clip(RoundedCornerShape(RiffRadius.card)).riffGlass(RiffGlassRole.Card,RoundedCornerShape(RiffRadius.card))
        .riffClickable(role=Role.Button,label=title,onClick=onClick).padding(horizontal=RiffSpace.block),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.size(RiffLibrary.collage)){art()}
        Column {
            RiffText(title,style=RiffText.rowTitle.copy(fontSize=RiffLibrary.shortcutTitle))
            RiffText(detail,style=RiffText.subtitle.copy(fontSize=RiffLibrary.shortcutDetail),color=RiffColors.muted)
        }
    }
}

@Composable private fun ShortcutIcon(icon:androidx.compose.ui.graphics.vector.ImageVector) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(RiffRadius.artwork)).background(RiffColors.white.copy(alpha=RiffHome.softFill)),
        contentAlignment=Alignment.Center) {
        RiffIcon(icon,tint=RiffColors.white,modifier=Modifier.size(RiffLibrary.shortcutArt))
    }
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
@Composable private fun SongLibraryTable(songs:List<SongItem>,onPlay:(SongItem)->Unit,empty:LibraryEmpty) {
    val rows=songs.map{songRow(it,type="Song")}
    val columns=listOf(
        LibraryColumn("Title",2.2f,{it.title}),
        LibraryColumn("Artist",1.3f,{it.values["artist"]},{it.values["artist"]}),
        LibraryColumn("Album",1.3f,{it.values["album"]},{it.values["album"]}),
        LibraryColumn("Time",.5f,{it.values["length"]}))
    if(rows.isEmpty())LibraryEmptyCard(empty)
    else LibraryDataTable(rows,columns,onOpen={row->row.song?.let(onPlay)},onPlay={row->row.song?.let(onPlay)},
        modifier=Modifier.fillMaxSize())
}
