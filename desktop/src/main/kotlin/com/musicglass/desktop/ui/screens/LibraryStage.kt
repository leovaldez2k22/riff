package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicglass.data.PageState
import com.musicglass.data.Scopes

internal data class LibraryScreenState(val catalog:DesktopCatalog,val downloads:List<DesktopDownloadItem>,val pendingRemoval:Pair<String,String>?,val pages:LibraryPageSource?,val collections:CollectionPageSource?=null,val account:AccountLibraryView=AccountLibraryView(),val accountAvailable:Boolean=account.owner!=null)

/** R4.14: the phone's chips, in its order. */
internal val libraryChips=listOf("All","Songs","Liked songs","Playlists","Albums","Artists","Podcasts","History")

/**
 * T6.6: the Songs tab's three ways to look at this PC's songs. Table stays the default when the paged 50k-row
 * [LibraryTable] is available; Drift is Wave B's [DriftField], beside them rather than instead of them.
 */
internal enum class LibraryViewMode(val label:String){ List("List"), Table("Table"), Drift("Drift") }
internal fun libraryViewModes(hasTable:Boolean):List<LibraryViewMode> =
    if(hasTable) listOf(LibraryViewMode.List,LibraryViewMode.Table,LibraryViewMode.Drift)
    else listOf(LibraryViewMode.List,LibraryViewMode.Drift)

/**
 * Recovery R4.14 (vision 2.5): Library on the shared page title, the phone's chips, a three-card shortcut row and a
 * table for every tab. Songs keep R3.7's paged table; the other tabs use [LibraryDataTable]. Changing a tab or a sort
 * cross-fades the content (M6, M44); the header and shortcuts rise in once (M35).
 *
 * 0.50.0 Phase 6.3 (T6.6): the chips promise a 48 dp target (the `436f267a` fix), the playlists keep this PC's apart
 * from YouTube Music's, Liked songs holds each song once, and the Songs tab offers the Drift field beside List and Table.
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
    val likedSongs=remember(state.account){deduplicatedLikedSongs(state.account)}
    // Owner, 23 November 2026: signed-in YouTube Music playlists, albums and artists belong in Library alongside local
    // ones, matching the sidebar instead of disappearing when the user opens the Library screen. T6.6 keeps this PC's
    // playlists and YouTube Music's in separate shelves.
    val localPlaylists=remember(catalog){libraryPlaylistTiles(playlistTiles(catalog))}
    val accountPlaylists=remember(state.account){libraryPlaylistTiles(accountLibraryTiles(state.account,AccountLibraryKind.Playlists))}
    val albums=remember(catalog,state.account){
        mergedLibraryTiles(albumTiles(catalog),accountLibraryTiles(state.account,AccountLibraryKind.Albums))
    }
    val artists=remember(catalog,state.account){
        mergedLibraryTiles(artistTiles(catalog),accountLibraryTiles(state.account,AccountLibraryKind.Artists,round=true))
    }
    fun openTile(tile:LibraryTile,openLocal:(String)->Unit){
        if(tile.account)dispatch(DesktopCommand.BrowseProvider(tile.key,
            accountScope=state.account.owner?:Scopes.GUEST))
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
        // T6.6: the chip row enforces the 48 dp target the phone's ChoiceChip fix (436f267a) settled on.
        Box(Modifier.fillMaxWidth().then(edge).riseIn(1)) {
            LibraryChipRow(libraryChips,libraryChips.indexOf(selectedCategory).coerceAtLeast(0),onSelect={selectedCategory=libraryChips[it]})
        }
        LibraryShortcuts(downloadRows,songs=catalog.all.size,onDownloads={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},
            onThisPc={selectedCategory="Songs"},onEncore={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Encore))},
            modifier=edge.riseIn(2))
        Box(Modifier.weight(1f)) {
            AnimatedContent(targetState=selectedCategory,label="library tab",
                transitionSpec={fadeIn(GlassMotion.timed(GlassMotion.selectionMs,motion)) togetherWith
                    fadeOut(GlassMotion.exit(GlassMotion.selectionMs,motion))}) {tab->
                if(tab=="All"){
                    LibraryOverview(catalog,localPlaylists,accountPlaylists,albums,artists,dispatch,pageEnd,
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
                        var viewName by rememberSaveable(state.pages){mutableStateOf(if(state.pages!=null)LibraryViewMode.Table.name else LibraryViewMode.List.name)}
                        val view=LibraryViewMode.entries.firstOrNull{it.name==viewName}?:LibraryViewMode.List
                        Row(Modifier.fillMaxWidth().padding(top=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                            RiffButton("Add music folder",{javax.swing.SwingUtilities.invokeLater{
                                val chooser=javax.swing.JFileChooser().apply{fileSelectionMode=javax.swing.JFileChooser.DIRECTORIES_ONLY;dialogTitle="Add music folder"}
                                if(chooser.showOpenDialog(dialogOwner)==javax.swing.JFileChooser.APPROVE_OPTION)dispatch(DesktopCommand.RegisterLibraryRoot(chooser.selectedFile))
                            }},modifier=Modifier.testTag("library-add-folder"),
                                tooltip="Pick a folder of music on this PC; Riff keeps watching it for new songs")
                            Spacer(Modifier.weight(1f))
                            LibraryViewToggle(view,libraryViewModes(state.pages!=null)){picked->viewName=picked.name}
                        }
                        Box(Modifier.weight(1f)) {
                            when(view) {
                                LibraryViewMode.Drift -> LibraryDrift(catalog.all,onPlayTrack,Modifier.fillMaxSize())
                                LibraryViewMode.Table -> {
                                    val pages=state.pages
                                    if(pages!=null)LibraryTable(pages,dispatch,Modifier.fillMaxSize())
                                    else LibrarySongList(catalog,onPlayTrack)
                                }
                                LibraryViewMode.List -> LibrarySongList(catalog,onPlayTrack)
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
                        LibraryPlaylistShelves(localPlaylists,accountPlaylists,
                            LibraryEmpty("No playlists yet","Playlists you make or save show here.","Search",search),
                            {openTile(it,onOpenPlaylist)},Modifier.weight(1f))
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
 * T6.6: Library's chips, with the phone's `436f267a` fix - every pill is at least 48 dp wide and tall, so the signed-out
 * "All" is as easy to hit as any other. The row scrolls rather than wrapping, and the arrow keys walk it.
 */
@Composable private fun LibraryChipRow(labels:List<String>,selected:Int,onSelect:(Int)->Unit,modifier:Modifier=Modifier) {
    Box(modifier.onPreviewKeyEvent{event->
        if(event.type!=KeyEventType.KeyDown||labels.isEmpty())false else when(event.key){
            Key.DirectionRight,Key.DirectionDown->{onSelect((selected+1)%labels.size);true}
            Key.DirectionLeft,Key.DirectionUp->{onSelect((selected-1+labels.size)%labels.size);true}
            else->false
        }
    }.focusable()) {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.chipGap),verticalAlignment=Alignment.CenterVertically) {
                labels.forEachIndexed{index,label->
                    val on=index==selected
                    val shape=RoundedCornerShape(RiffRadius.pill)
                    Box(Modifier.widthIn(min=RiffSpace.touch).heightIn(min=RiffSpace.touch).clip(shape)
                        .background(if(on) RiffColors.white else RiffColors.white.copy(alpha=RiffHome.softFill))
                        .riffClickable(focusShape=shape,role=Role.RadioButton,label=label){onSelect(index)}
                        .semantics{this.selected=on;role=Role.RadioButton}
                        .padding(horizontal=RiffDesktop.compactInset),contentAlignment=Alignment.Center) {
                        RiffText(label,style=RiffText.subtitle,color=if(on)RiffColors.ink else RiffColors.white)
                    }
                }
            }
        }
    }
}

/** T6.6: the List / Table / Drift choice beside the Songs tab's Add music folder. */
@Composable private fun LibraryViewToggle(current:LibraryViewMode,modes:List<LibraryViewMode>,onPick:(LibraryViewMode)->Unit) {
    Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.chipGap),verticalAlignment=Alignment.CenterVertically) {
        modes.forEach{mode->
            val on=mode==current
            val shape=RoundedCornerShape(RiffRadius.pill)
            Box(Modifier.heightIn(min=RiffSpace.touch).clip(shape)
                .background(if(on) RiffColors.white else RiffColors.white.copy(alpha=RiffHome.softFill))
                .riffClickable(focusShape=shape,role=Role.RadioButton,label=mode.label){onPick(mode)}
                .semantics{selected=on;role=Role.RadioButton}
                .testTag("library_view:${mode.name.lowercase()}")
                .padding(horizontal=RiffDesktop.compactInset),contentAlignment=Alignment.Center) {
                RiffText(mode.label,style=RiffText.subtitle,color=if(on)RiffColors.ink else RiffColors.white)
            }
        }
    }
}

/** T6.6: the songs of this PC as a plain list, the fallback the tab had before the paged table. */
@Composable private fun LibrarySongList(catalog:DesktopCatalog,onPlayTrack:(SongItem)->Unit) {
    // UI-17: duplicate ids are possible; the occurrence keeps each row's key unique.
    val keys=remember(catalog.all){occurrenceKeys(catalog.all.map{songSelectionKey(it)})}
    RiffLazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance)){
        itemsIndexed(catalog.all,key={index,_->keys[index]},contentType={_,_->"library-song"}){_,track->
            TrackListRow(track=track){onPlayTrack(track)}
        }
    }
}

/** T6.6: Wave B's [DriftField] for this PC's songs, with the front song named and playable below the field. */
@Composable private fun LibraryDrift(songs:List<SongItem>,onPlayTrack:(SongItem)->Unit,modifier:Modifier=Modifier) {
    val shown=remember(songs){songs.take(LIBRARY_DRIFT_LIMIT)}
    val cards=remember(shown){shown.map(::libraryDriftCard)}
    val drift=rememberDriftState(shown.map{it.id})
    val front=shown.getOrNull(drift.middle)
    Box(modifier) {
        DriftField(drift,cards,Modifier.fillMaxSize(),round={false},anyOpens=true,
            describe={index->shown.getOrNull(index)?.let{"${it.title}, ${it.artist}"}.orEmpty()},
            onTap={index->shown.getOrNull(index)?.let(onPlayTrack)})
        if(front!=null)Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=RiffSpace.screenEdge,vertical=RiffSpace.block),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            Column(Modifier.weight(1f)) {
                RiffText(front.title,style=RiffText.rowTitle,maxLines=1)
                RiffText(front.artist,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
            }
            RiffButton("Play",{onPlayTrack(front)},emphasis=ButtonEmphasis.Primary)
        }
    }
}

/** A song as the drift field's card: the real cover when there is a URL, its own id so the field can tell them apart. */
internal fun libraryDriftCard(song:SongItem)=ProviderHomeCard(song.title,song.artist,song.artworkUrl?:song.artworkKey,
    browseId=song.id,kind=CatalogKind.Song,album=song.album,artistId=song.artistId,albumId=song.albumId)

/** The field holds a bounded slice; the paged table remains the way to all 50k rows. */
internal const val LIBRARY_DRIFT_LIMIT = 2_000

/** T6.6: "Liked songs" holds each song once, whatever the provider's page repeats. */
internal fun deduplicatedLikedSongs(account:AccountLibraryView):List<SongItem> {
    val page=account.pages[AccountLibraryKind.Favorites] as? PageState.Ready ?: return emptyList()
    val owner=account.owner?:Scopes.GUEST
    return page.items.filter{it.kind==CatalogKind.Song&&it.videoId!=null}.map{it.song(owner)}
        .distinctBy{it.scope to it.id}
}

/** YouTube Music's own "Liked songs" playlist is the chip, not a playlist: it is not repeated in the playlists shelves. */
internal const val LIKED_SONGS_PLAYLIST_ID="VLLM"
internal fun libraryPlaylistTiles(tiles:List<LibraryTile>)=tiles.filterNot{it.key==LIKED_SONGS_PLAYLIST_ID}.distinctBy{it.key}

/**
 * Change 4: All is an overview - the playlists, albums and artists as Home's rails (artists round), then the first
 * songs in two columns with a way on to the Songs tab - instead of one table where everything came after every song.
 * T6.6 keeps this PC's playlists under "On this PC" and YouTube's under "Playlists" (their account), so the two are
 * never mixed into one rail.
 */
private data class LibraryShelf(val title:String,val overline:String?,val tiles:List<LibraryTile>,val open:(LibraryTile)->Unit)

@Composable private fun LibraryOverview(catalog:DesktopCatalog,localPlaylists:List<LibraryTile>,accountPlaylists:List<LibraryTile>,
    albums:List<LibraryTile>,artists:List<LibraryTile>,dispatch:HostCommandSink,pageEnd:androidx.compose.ui.unit.Dp,
    onOpenAlbum:(LibraryTile)->Unit,onOpenArtist:(LibraryTile)->Unit,onOpenPlaylist:(LibraryTile)->Unit,
    onAllSongs:()->Unit,onSearch:()->Unit) {
    val shelves=buildList {
        if(localPlaylists.isNotEmpty())add(LibraryShelf("Playlists on this PC",null,localPlaylists,onOpenPlaylist))
        if(accountPlaylists.isNotEmpty())add(LibraryShelf("YouTube Music playlists",null,accountPlaylists,onOpenPlaylist))
        if(albums.isNotEmpty())add(LibraryShelf("Albums",null,albums,onOpenAlbum))
        if(artists.isNotEmpty())add(LibraryShelf("Artists",null,artists,onOpenArtist))
    }
    if(shelves.isEmpty()&&catalog.all.isEmpty()) {
        Box(Modifier.padding(end=pageEnd)){LibraryEmptyCard(LibraryEmpty("Your library is empty",
            "Import audio with Ctrl+O, or search YouTube Music and save what you like.","Search",onSearch))}
        return
    }
    RiffLazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(top=RiffSpace.item,bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        shelves.forEach{shelf->
            item(key="shelf-${shelf.title}-${shelf.overline.orEmpty()}") {
                // UI-17: a merged YouTube Music + local shelf can name the same id twice.
                val keys=remember(shelf.tiles){occurrenceKeys(shelf.tiles.map{it.key})}
                RiffShelf(shelf.title,height=RiffLibrary.tile,endPad=pageEnd,overline=shelf.overline,
                    titleStyle=RiffSearch.sectionHeading) {
                    itemsIndexed(shelf.tiles,key={index,_->keys[index]},contentType={_,_->"library-tile"}){_,tile->
                        Box(Modifier.width(RiffLibrary.tile)){LibraryTileCard(tile){shelf.open(tile)}}
                    }
                }
            }
        }
        if(catalog.all.isNotEmpty())item(key="songs") {
            // Change 5: the songs read as songs - artwork that plays on hover, artist, length - with no Type pill.
            Column(Modifier.fillMaxWidth().padding(end=pageEnd),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                RiffText("Songs",style=RiffSearch.sectionHeading)
                SearchSongColumns(catalog.all.take(LIBRARY_ALL_SONGS),dispatch){
                    name,id->openSearchArtist(name,id,dispatch)
                }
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

/** T6.6: the Playlists tab's two shelves, this PC's first, YouTube Music's after it. */
@Composable private fun LibraryPlaylistShelves(local:List<LibraryTile>,account:List<LibraryTile>,empty:LibraryEmpty,
    onOpen:(LibraryTile)->Unit,modifier:Modifier) {
    if(local.isEmpty()&&account.isEmpty()){LibraryEmptyCard(empty,modifier);return}
    RiffLazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(top=RiffSpace.item,bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        if(local.isNotEmpty())item(key="playlists-this-pc"){LibraryPlaylistShelf("Playlists on this PC",null,local,onOpen)}
        if(account.isNotEmpty())item(key="playlists-youtube"){LibraryPlaylistShelf("YouTube Music playlists",null,account,onOpen)}
    }
}

@Composable private fun LibraryPlaylistShelf(title:String,overline:String?,tiles:List<LibraryTile>,onOpen:(LibraryTile)->Unit) {
    val keys=remember(tiles){occurrenceKeys(tiles.map{it.key})}
    RiffShelf(title,height=RiffLibrary.tile,overline=overline,titleStyle=RiffSearch.sectionHeading) {
        itemsIndexed(tiles,key={index,_->keys[index]},contentType={_,_->"library-tile"}){_,tile->
            Box(Modifier.width(RiffLibrary.tile)){LibraryTileCard(tile){onOpen(tile)}}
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
