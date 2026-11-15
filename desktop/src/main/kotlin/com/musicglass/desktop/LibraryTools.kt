package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.musicglass.data.*

internal val LocalDesktopHost=staticCompositionLocalOf<DesktopHost?>{null}

@Composable internal fun LibraryTools(){
    val host=LocalDesktopHost.current?:return
    val dialogOwner=LocalDesktopWindow.current
    val state by host.state.collectAsState()
    var creating by remember{mutableStateOf(false)}
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.rowInset)){
            DataAction("Add music folder"){javax.swing.SwingUtilities.invokeLater{val chooser=javax.swing.JFileChooser().apply{fileSelectionMode=javax.swing.JFileChooser.DIRECTORIES_ONLY;dialogTitle="Add music folder"};if(chooser.showOpenDialog(dialogOwner)==javax.swing.JFileChooser.APPROVE_OPTION)host.dispatch(DesktopCommand.RegisterLibraryRoot(chooser.selectedFile))}}
            DataAction("Import playlist"){host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.ImportPlaylist))}
            DataAction("New playlist"){creating=true}
            if(state.libraryOffset>0)DataAction("Previous 500"){host.dispatch(DesktopCommand.PreviousLibraryPage)}
            if(state.libraryOffset+state.libraryTracks.size<state.libraryCount)DataAction("Next 500 (${state.libraryOffset+state.libraryTracks.size}/${state.libraryCount})"){host.dispatch(DesktopCommand.LoadMoreLibrary)}
        }
        state.scanStatus?.let{RiffText(it, style=RiffText.subtitle, color=RiffColors.muted)}
        state.scanIssues.take(10).forEach{(path,reason)->RiffText("${java.io.File(path).name}: $reason", style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)}
    }
    if(creating)NameDialog("New local playlist", "", {creating=false}){host.dispatch(DesktopCommand.CreatePlaylist(it));creating=false}
}
@Deprecated("Use RiffButton, RiffChip, RiffTabs or RiffLink (recovery R3.1)", level = DeprecationLevel.WARNING)
@Composable internal fun DataAction(text:String, selected:Boolean=false, textColor:Color=if(selected)RiffColors.white else RiffColors.pink, onClick:()->Unit){
    Row(Modifier.clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha=if(selected).16f else .08f)).riffClickable(role=Role.Button,label=text,onClick=onClick).semantics {this.selected=selected}.padding(horizontal=RiffDesktop.rowInset,vertical=RiffDesktop.smallRadius),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
        if(selected)RiffIcon(RiffIcons.Check,tint=RiffColors.pink,modifier=Modifier.size(RiffDesktop.selectionIcon))
        RiffText(text,style=RiffText.subtitle,color=textColor)
    }
}
@Composable internal fun NameDialog(title:String, initial:String, onDismiss:()->Unit, onSave:(String)->Unit){
    var text by remember{mutableStateOf(initial)}
    val focus=remember{FocusRequester()}
    Popup(alignment=Alignment.Center,onDismissRequest=onDismiss,properties=PopupProperties(focusable=true)){
        LaunchedEffect(Unit){withFrameNanos{};focus.requestFocus()}
        Column(Modifier.width(RiffDesktop.dialogWidth).onPreviewKeyEvent{event->
            if(event.type!=KeyEventType.KeyDown)false else when(event.key){
                Key.Enter,Key.NumPadEnter->{if(text.isNotBlank())onSave(text.trim());true}
                Key.Escape->{onDismiss();true}
                else->false
            }
        }.clip(RoundedCornerShape(RiffDesktop.panelRadius)).background(RiffColors.ink).border(RiffDesktop.hairline,RiffColors.white.copy(alpha=RiffOpacity.selectionWash),RoundedCornerShape(RiffDesktop.panelRadius)).padding(RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffDesktop.panelRadius)){
            RiffText(title, style=RiffText.sectionHeading, color=RiffColors.white)
            BasicTextField(text, {text=it.take(300)}, singleLine=true, textStyle=TextStyle(color=RiffColors.white,fontFamily = InterFamily,fontSize=RiffDesktopType.body), cursorBrush=SolidColor(RiffColors.pink), modifier = (Modifier.fillMaxWidth().focusRequester(focus).background(RiffColors.white.copy(alpha=RiffOpacity.card)).padding(RiffDesktop.rowInset)).riffTypingField())
            Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.rowInset)){DataAction("Cancel", onClick=onDismiss);if(text.isNotBlank())DataAction("Save"){onSave(text.trim())}}
        }
    }
}
@Composable internal fun PlaylistEditTools(playlist:PlaylistItem,dispatch:HostCommandSink){
    var rename by remember{mutableStateOf(false)}
    val copyState=LocalDesktopHost.current?.state?.collectAsState()?.value
    Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        if(copyState?.accountState is AccountState.SignedIn&&playlist.scope in setOf("local","guest",copyState.accountToken?.scope))DataAction("Copy to YouTube Music"){copyState.accountToken?.let{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Copy(playlist.scope,playlist.storageId,it)))}}
        DataAction("Rename"){rename=true}
        var sorting by remember{mutableStateOf(false)}
        DataAction("Sort"){sorting=true}
        if(sorting)RiffMenuPopup(TrackSort.entries.map{sort->MenuAction(sort.name,sort.name.lowercase().replace('_',' ')){dispatch(DesktopCommand.SortPlaylist(playlist.id,sort));sorting=false}}){sorting=false}
        DataAction("Delete local playlist"){dispatch(DesktopCommand.DeletePlaylist(playlist.id));dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))}
    }
    if(rename)NameDialog("Rename playlist", playlist.name, {rename=false}){dispatch(DesktopCommand.RenamePlaylist(playlist.id,it));rename=false}
}
@Composable internal fun TrackPlaylistAction(track:SongItem){
    val host=LocalDesktopHost.current?:return
    val state by host.state.collectAsState()
    var selecting by remember{mutableStateOf(false)}
    val eligiblePlaylists=state.libraryPlaylists.filter{!track.scope.startsWith("account_")||it.scope==track.scope}
    RiffIconButton(RiffIcons.Add,"Add to playlist"){selecting=!selecting}
    if(selecting)Popup(alignment=Alignment.Center,onDismissRequest={selecting=false},properties=PopupProperties(focusable=true)){
        RiffLazyColumn(Modifier.width(RiffDesktop.dialogWidth).heightIn(max=RiffDesktop.dialogMaximumHeight).clip(RoundedCornerShape(RiffDesktop.panelRadius)).background(RiffColors.ink).padding(RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
            item{RiffText("Add to playlist", style=RiffText.sectionHeading, color=RiffColors.white)}
            if(canLikeOnAccount(track,state))item{DataAction("Add to playlist (account)"){state.accountToken?.let{host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Playlists(listOf(track),it)))};selecting=false}}
            if(track.scope in setOf(Scopes.LOCAL,Scopes.GUEST)&&track.playbackSource.startsWith("youtube:"))item{DataAction("Save offline"){host.dispatch(DesktopCommand.DownloadTrack(track));selecting=false}}
            if(eligiblePlaylists.isEmpty())item{RiffText("Create a playlist in Your Library first.", style=RiffText.body, color=RiffColors.muted)}
            items(eligiblePlaylists.size){index->val p=eligiblePlaylists[index];DataAction(p.name){host.dispatch(DesktopCommand.AddToPlaylist(p.id,track));selecting=false}}
        }
    }
}
@Composable internal fun HistoryPrivacyTools(){
    val host=LocalDesktopHost.current?:return
    val state by host.state.collectAsState();val prefs=state.historyPrivacy
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText("LISTENING HISTORY & PRIVACY", style=RiffText.subtitle, color=RiffColors.muted)
        DataAction("Public search suggestions: ${if(state.searchSuggestionsEnabled)"On"else"Off"}"){host.dispatch(DesktopCommand.SetSearchSuggestions(!state.searchSuggestionsEnabled))}
        DataAction(if(prefs.saveHistory)"Save listening history: On"else"Save listening history: Off"){host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(saveHistory=!prefs.saveHistory)))}
        Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){for(days in listOf(30,90,365,0))DataAction(if(days==0)"Forever"else"$days days"){host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(retentionDays=days)))}}
        RiffText("Retention: ${if(prefs.retentionDays==0)"Forever"else "${prefs.retentionDays} days"}. Genres: ${if(prefs.genreLookup)"On"else"Off"}.", style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)
        DataAction("Find genres for your artists: ${if(prefs.genreLookup)"On"else"Off"}"){host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(genreLookup=!prefs.genreLookup)))}
        RiffText("When enabled, sends artist names to MusicBrainz on unmetered connections; cached for 90 days.", style=RiffText.subtitle, color=RiffColors.muted)
        DataAction("Preserve totals after retention: ${if(prefs.keepTotals)"On"else"Off"}"){host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(keepTotals=!prefs.keepTotals)))}
        DataAction("Clear history and Encore"){host.dispatch(DesktopCommand.ClearHistory)}
        DataAction("Account"){host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))}
        RiffText("Connect YouTube Music from Account. Public discovery and local music work without sign-in.", style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)
    }
}

@Composable internal fun PlaylistOccurrenceTools(playlist:PlaylistItem, index:Int,dispatch:HostCommandSink){
    val entry=playlist.entryIds.getOrNull(index)?:return
    Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        if(playlist.entryOffset+index>0)DataAction("Move up"){dispatch(DesktopCommand.MovePlaylistOccurrence(playlist.id,entry,true))}
        if(playlist.entryOffset+index<playlist.trackCount-1)DataAction("Move down"){dispatch(DesktopCommand.MovePlaylistOccurrence(playlist.id,entry,false))}
        DataAction("Remove occurrence"){dispatch(DesktopCommand.RemovePlaylistEntry(playlist.id,entry))}
    }
}
@Composable internal fun PlaylistPagingTools(playlist:PlaylistItem,dispatch:HostCommandSink){
    Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText("${playlist.entryOffset+playlist.tracks.size}/${playlist.trackCount} tracks", style=RiffText.subtitle, color=RiffColors.muted)
        if(playlist.entryOffset>0)DataAction("Previous 500"){dispatch(DesktopCommand.PlaylistPage(playlist.id,(playlist.entryOffset-500).coerceAtLeast(0)))}
        if(playlist.entryOffset+playlist.tracks.size<playlist.trackCount)DataAction("Next 500"){dispatch(DesktopCommand.PlaylistPage(playlist.id,playlist.entryOffset+500))}
    }
}

@Composable internal fun SleepTimerTools(){
    val host=LocalDesktopHost.current?:return
    val state by host.state.collectAsState()
    var fade by remember{mutableLongStateOf(15000)}
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText("SLEEP TIMER", style=RiffText.subtitle, color=RiffColors.muted)
        RiffText(when(state.sleep.mode){SleepMode.Off->"Off";SleepMode.Deadline->"Stops at ${java.time.Instant.ofEpochMilli(state.sleep.deadlineMs).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0)}";SleepMode.Tracks->"${state.sleep.songsLeft} songs left";SleepMode.Queue->"Stops at the end of this queue"}, style=RiffText.body, color=RiffColors.white)
        Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            for(minutes in listOf(15,30,60))DataAction("${minutes}m"){host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline,System.currentTimeMillis()+minutes*60000L,fadeMs=fade)))}
            DataAction("Cancel"){host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan()))}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            for(count in listOf(1,2,3,5))DataAction(if(count==1)"This song"else"$count songs"){host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Tracks,songsLeft=count,fadeMs=fade)))}
            DataAction("Queue end"){host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Queue,fadeMs=fade)))}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            for(seconds in listOf(0,5,15,30,60))DataAction("Fade ${seconds}s",selected=fade==seconds*1000L){fade=seconds*1000L;if(state.sleep.mode!=SleepMode.Off)host.dispatch(DesktopCommand.SetSleepTimer(state.sleep.copy(fadeMs=fade)))}
        }
    }
}

@Composable internal fun DownloadLibraryRow(item:DesktopDownloadItem, dispatch:HostCommandSink, onPlay:(SongItem)->Unit){
    val job=item.job
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffDesktop.rowInset)).background(RiffColors.white.copy(alpha=RiffOpacity.faint)).padding(RiffDesktop.rowInset),verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText(item.song.title, style=RiffText.body, color=RiffColors.white)
        RiffText("${item.song.artist} · ${downloadStatus(job)}", style=RiffText.subtitle, color=RiffColors.muted)
        Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
            if(job.state==DownloadState.Complete)DataAction("Play offline"){onPlay(item.song)}
            if(job.state in setOf(DownloadState.Paused,DownloadState.Failed))DataAction(if(job.state==DownloadState.Failed)"Retry"else"Resume"){dispatch(DesktopCommand.PauseDownload(job.scope,job.trackId,false))}
            if(job.state in setOf(DownloadState.Queued,DownloadState.Resolving,DownloadState.Transferring,DownloadState.Verifying))DataAction("Pause"){dispatch(DesktopCommand.PauseDownload(job.scope,job.trackId,true))}
            if(job.state!=DownloadState.Removing)DataAction("Remove"){dispatch(DesktopCommand.RemoveDownload(job.scope,job.trackId))}
        }
    }
}
private fun downloadStatus(job:DownloadJob):String=when(job.state){
    DownloadState.Queued->"Queued"
    DownloadState.Resolving->"Finding audio"
    DownloadState.Transferring->if(job.total>0)"${job.bytes*100/job.total}% saved"else"${job.bytes/1024} KB saved"
    DownloadState.Paused->"Paused"
    DownloadState.Verifying->"Checking audio"
    DownloadState.Complete->"Available offline · ${job.bytes/1024} KB"
    DownloadState.Removing->"Waiting to remove files in use"
    DownloadState.Failed->when(job.errorCode){"STORAGE_LIMIT"->"Free some disk space, then retry";"TRACK_TOO_LARGE","DURATION_LIMIT"->"Track exceeds the download limit";"REPRESENTATION_CHANGED"->"The source changed. Retry to start a fresh copy";"INTEGRITY_FAILED","CORRUPT_AUDIO"->"Saved audio failed its check. Retry to replace it";else->"Download stopped. Check the connection and retry"}
}
