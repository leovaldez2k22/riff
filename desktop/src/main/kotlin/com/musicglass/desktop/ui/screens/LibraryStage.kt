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
/**
 * Recovery R3.6 (finding F1): a fixed header holds the title, the tab row and the tab's tools, and each tab's content
 * sits below it, so switching tabs never drills down and never shows a Back control. The tab is remembered for the
 * session by `rememberSaveable`.
 */
@Composable
internal fun LibraryStage(state:LibraryScreenState,dispatch:HostCommandSink,onPlayTrack: (SongItem) -> Unit, onOpenAlbum: (String) -> Unit = {}, onOpenArtist: (String) -> Unit = {}, onOpenPlaylist: (String) -> Unit = {}, modifier: Modifier = Modifier, initialTab: String = "Playlists") {
    LaunchedEffect(state.accountAvailable){if(state.accountAvailable)dispatch(DesktopCommand.LoadAccountLibrary)}
    val copyAccount=LocalDesktopHost.current?.state?.collectAsState()?.value
    val catalog=state.catalog
    val downloadRows=state.downloads.filter{(it.job.scope to it.job.trackId)!=state.pendingRemoval}
    var selectedCategory by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    val categories = listOf("Playlists", "Songs", "Albums", "Artists", "Downloads")+if(state.accountAvailable)listOf("Account")else emptyList()
    // Recovery R3.6: the account tab disappears on sign-out, so a selected Account falls back to Playlists.
    LaunchedEffect(state.accountAvailable){if(!state.accountAvailable&&selectedCategory=="Account")selectedCategory="Playlists"}
    Column(modifier.fillMaxSize().padding(horizontal=RiffDesktop.screenHorizontalInset,vertical=RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                RiffText("Library", style=RiffText.largeTitle, color=RiffColors.white)
                if(selectedCategory=="Playlists")Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                    RiffButton("Blend with a friend",{dispatch(DesktopCommand.Blend(BlendAction.Open))})
                    if(copyAccount?.accountState is AccountState.SignedIn)RiffLink("Copy a device playlist to YouTube Music",{copyAccount.accountToken?.let{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Sources(it)))}})
                }
            }
            if(selectedCategory=="Playlists")Column(Modifier.weight(1.4f),horizontalAlignment=Alignment.End){LibraryTools()}
        }
        RiffTabs(categories,categories.indexOf(selectedCategory),{selectedCategory=categories[it]},"library_tabs")
        Box(Modifier.weight(1f)) {
        RiffTrackSelectionScope(if(selectedCategory=="Songs")catalog.all.map(::songSelectionKey)else emptyList(),catalog.all.associateBy(::songSelectionKey),listKey=selectedCategory,dispatch=dispatch) {
            when(selectedCategory){
                "Songs"->{
                    val pages=state.pages
                    if(pages!=null)LibraryTable(pages,dispatch,Modifier.fillMaxSize())
                    else RiffLazyColumn(Modifier.fillMaxSize()){items(catalog.all){track->TrackListRow(track=track,onClick={onPlayTrack(track)})}}
                }
                "Albums","Artists"->{
                    val collections=state.collections
                    if(collections!=null)LibraryCollectionGrid(collections,if(selectedCategory=="Albums")LibraryCollectionKind.ALBUM else LibraryCollectionKind.ARTIST,dispatch,Modifier.fillMaxSize())
                    else BoxWithConstraints(Modifier.fillMaxSize()) {
                        val columns=adaptiveGridColumns(maxWidth)
                        RiffLazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                            if(selectedCategory=="Albums")riffGridRows(catalog.albums,columns,{it.id}){album->AlbumCard(album){onOpenAlbum(album.id)}}
                            else riffGridRows(catalog.artists,columns,{it.id}){artist->ArtistCard(artist){onOpenArtist(artist.id)}}
                        }
                    }
                }
                "Downloads"->RiffLazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    item { RiffText("Downloads", style=RiffText.sectionHeading, color=RiffColors.white) }
                    if(downloadRows.isEmpty())item{RiffText("Save a track offline from its + menu. Imported files stay in Songs.", style=RiffText.subtitle, color=RiffColors.muted)}
                    items(downloadRows,key={it.job.scope+":"+it.job.trackId}){DownloadLibraryRow(it,dispatch,onPlayTrack)}
                }
                "Account"->AccountLibraryStage(state.account,dispatch,Modifier.fillMaxSize(),state.accountAvailable)
                else->RiffLazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    items(catalog.playlists){playlist->PlaylistRow(playlist=playlist,onClick={onOpenPlaylist(playlist.id)})}
                }
            }
        }
        }
    }
}
