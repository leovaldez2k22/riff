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
import androidx.compose.runtime.saveable.rememberSaveable
import com.musicglass.data.LibraryCollectionKind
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

internal data class LibraryScreenState(val catalog:DesktopCatalog,val downloads:List<DesktopDownloadItem>,val pendingRemoval:Pair<String,String>?,val pages:LibraryPageSource?,val collections:CollectionPageSource?=null,val account:AccountLibraryView=AccountLibraryView(),val accountAvailable:Boolean=account.owner!=null)
@Composable
internal fun LibraryStage(state:LibraryScreenState,dispatch:HostCommandSink,onPlayTrack: (SongItem) -> Unit, onOpenAlbum: (String) -> Unit = {}, onOpenArtist: (String) -> Unit = {}, onOpenPlaylist: (String) -> Unit = {}, modifier: Modifier = Modifier) {
    LaunchedEffect(state.accountAvailable){if(state.accountAvailable)dispatch(DesktopCommand.LoadAccountLibrary)}
    val copyAccount=LocalDesktopHost.current?.state?.collectAsState()?.value
    val catalog=state.catalog
    val downloadRows=state.downloads.filter{(it.job.scope to it.job.trackId)!=state.pendingRemoval}
    var selectedCategory by rememberSaveable { mutableStateOf("Playlists") }
    val categories = listOf("Playlists", "Songs", "Albums", "Artists", "Downloads")+if(state.accountAvailable)listOf("Account")else emptyList()
    if(selectedCategory=="Account"){Column(modifier.fillMaxSize()){RiffButton("Local collections",{selectedCategory="Playlists"});AccountLibraryStage(state.account,dispatch,Modifier.weight(1f),state.accountAvailable)};return}

    val pages=state.pages
    if(selectedCategory=="Songs"&&pages!=null) {
        Column(modifier.fillMaxSize().padding(RiffDesktop.screenHorizontalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffButton("Back to collections",{selectedCategory="Playlists"})
            LibraryTable(pages,dispatch,Modifier.weight(1f))
        }
        return
    }
    if(selectedCategory in listOf("Albums","Artists")&&state.collections!=null) {
        Column(modifier.fillMaxSize().padding(RiffDesktop.screenHorizontalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffButton("Back to collections",{selectedCategory="Playlists"})
            LibraryCollectionGrid(state.collections,if(selectedCategory=="Albums")LibraryCollectionKind.ALBUM else LibraryCollectionKind.ARTIST,dispatch,Modifier.weight(1f))
        }
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
    val columns=adaptiveGridColumns(maxWidth-RiffDesktop.screenHorizontalInset*2)
    RiffTrackSelectionScope(if(selectedCategory=="Songs")catalog.all.map(::songSelectionKey)else emptyList(),catalog.all.associateBy(::songSelectionKey),listKey=selectedCategory,dispatch=dispatch) {
    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = RiffDesktop.screenHorizontalInset, vertical = RiffDesktop.screenVerticalInset),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.screenEdge)
    ) {
        item {
            RiffText("Your Library", style=RiffText.largeTitle, color=RiffColors.white)
            Spacer(Modifier.height(RiffSpace.tight))
            RiffText("Your collections, playlists, and offline music", style=RiffText.body, color=RiffColors.muted)
            RiffButton("Blend with a friend",{dispatch(DesktopCommand.Blend(BlendAction.Open))})
            if(copyAccount?.accountState is AccountState.SignedIn)RiffButton("Copy a device playlist to YouTube Music",{copyAccount.accountToken?.let{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Sources(it)))}})
        }

        item { LibraryTools() }
        // Category Filter Tabs
        item {
            RiffLazyRow(Modifier.height(RiffDesktop.desktopRowHeight),horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                items(categories) { cat ->
                    val isSelected = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RiffDesktop.largeArtworkRadius))
                            .background(if (isSelected) RiffColors.pink else RiffColors.white.copy(alpha = RiffOpacity.card))
                            .riffClickable { selectedCategory = cat }
                            .padding(horizontal = RiffSpace.block, vertical = RiffSpace.item)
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
            "Albums" -> riffGridRows(catalog.albums,columns,{it.id}){album->AlbumCard(album){onOpenAlbum(album.id)}}
            "Artists" -> riffGridRows(catalog.artists,columns,{it.id}){artist->ArtistCard(artist){onOpenArtist(artist.id)}}
            "Downloads" -> {
                item { RiffText("Downloads", style=RiffText.sectionHeading, color=RiffColors.white) }
                if(downloadRows.isEmpty())item{RiffText("Save a track offline from its + menu. Imported files stay in Songs.", style=RiffText.subtitle, color=RiffColors.muted)}
                items(downloadRows,key={it.job.scope+":"+it.job.trackId}){DownloadLibraryRow(it,dispatch,onPlayTrack)}
            }
        }
    }
    }
}
}
