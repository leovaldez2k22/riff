@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.musicglass.data.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal val LocalDesktopHost=staticCompositionLocalOf<DesktopHost?>{null}

/** Collects a narrow derived slice of [DesktopHost.state], avoiding recomposition on unrelated snapshot changes. */
@Composable
internal fun <T> DesktopHost.collectSlice(selector:(HostSnapshot)->T):State<T> =
    remember(this){state.map(selector).distinctUntilChanged()}.collectAsState(selector(snapshot))

@Composable
internal fun <T> DesktopHost.collectSlice(key1:Any?,selector:(HostSnapshot)->T):State<T> =
    remember(this,key1){state.map(selector).distinctUntilChanged()}.collectAsState(selector(snapshot))

@Composable
internal fun <T> DesktopHost.collectSlice(key1:Any?,key2:Any?,selector:(HostSnapshot)->T):State<T> =
    remember(this,key1,key2){state.map(selector).distinctUntilChanged()}.collectAsState(selector(snapshot))

@Composable
internal fun <T> collectHostSlice(default:T,selector:(HostSnapshot)->T):T =
    LocalDesktopHost.current?.collectSlice(selector)?.value?:default

@Composable
internal fun <T> collectHostSlice(key1:Any?,default:T,selector:(HostSnapshot)->T):T =
    LocalDesktopHost.current?.collectSlice(key1,selector)?.value?:default

private data class LibraryToolsSlice(val libraryOffset:Long,val libraryTrackCount:Int,val libraryCount:Long,val scanStatus:String?,val scanIssues:List<Pair<String,String>>)

@Composable internal fun LibraryTools(){
    val host=LocalDesktopHost.current?:return
    val dialogOwner=LocalDesktopWindow.current
    val state by host.collectSlice{LibraryToolsSlice(it.libraryOffset,it.libraryTracks.size,it.libraryCount,it.scanStatus,it.scanIssues)}
    var creating by remember{mutableStateOf(false)}
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius),horizontalAlignment=Alignment.End){
        // Recovery R3.6: the tools live in the Library header now, so they wrap rather than overflow at a narrow width.
        FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item,Alignment.End),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            RiffButton("Add music folder",{javax.swing.SwingUtilities.invokeLater{val chooser=javax.swing.JFileChooser().apply{fileSelectionMode=javax.swing.JFileChooser.DIRECTORIES_ONLY;dialogTitle="Add music folder"};if(chooser.showOpenDialog(dialogOwner)==javax.swing.JFileChooser.APPROVE_OPTION)host.dispatch(DesktopCommand.RegisterLibraryRoot(chooser.selectedFile))}})
            RiffLink("Import playlist",{host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.ImportPlaylist))})
            RiffButton("New playlist",{creating=true})
            if(state.libraryOffset>0)RiffButton("Previous 500",{host.dispatch(DesktopCommand.PreviousLibraryPage)})
            if(state.libraryOffset+state.libraryTrackCount<state.libraryCount)RiffButton("Next 500 (${state.libraryOffset+state.libraryTrackCount}/${state.libraryCount})",{host.dispatch(DesktopCommand.LoadMoreLibrary)})
        }
        state.scanStatus?.let{RiffText(it, style=RiffText.subtitle, color=RiffColors.muted)}
        state.scanIssues.take(10).forEach{(path,reason)->RiffText("${java.io.File(path).name}: $reason", style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)}
    }
    if(creating)NameDialog("New local playlist", "", {creating=false}){host.dispatch(DesktopCommand.CreatePlaylist(it));creating=false}
}
@Composable internal fun NameDialog(title:String, initial:String, onDismiss:()->Unit, onSave:(String)->Unit){
    var text by remember(title,initial){mutableStateOf(initial)}
    val focus=remember{FocusRequester()}
    RiffGlassPopup(true,onDismiss,anchor=null,veil=true,width=RiffDialog.width,paneTitle=title,
        keyHandler={event->
            if(event.type!=KeyEventType.KeyDown)false else when(event.key){
                Key.Enter,Key.NumPadEnter->{if(text.isNotBlank())onSave(text.trim());true}
                Key.Escape->{onDismiss();true}
                else->false
            }
        }) {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)){
            RiffText(title,style=RiffText.sectionHeading,maxLines=2)
            BasicTextField(text,{text=it.filter{c->!c.isISOControl()}.take(300)},singleLine=true,
                textStyle=RiffText.body.copy(color=RiffColors.white),cursorBrush=SolidColor(LocalAccent.current),
                modifier=Modifier.fillMaxWidth().focusRequester(focus).riffGlass(RiffGlassRole.Field,RoundedCornerShape(RiffDesktop.controlRadius))
                    .padding(RiffDesktop.rowInset).riffTypingField())
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item,Alignment.End)){
                RiffButton("Cancel",onDismiss,emphasis=ButtonEmphasis.Quiet)
                RiffButton("Save",{onSave(text.trim())},enabled=text.isNotBlank(),emphasis=ButtonEmphasis.Primary)
            }
        }
        LaunchedEffect(Unit){withFrameNanos{};focus.requestFocus()}
    }
}
@Composable internal fun PlaylistEditTools(playlist:PlaylistItem,dispatch:HostCommandSink){
    var rename by remember{mutableStateOf(false)}
    val copyAccount=collectHostSlice<Pair<Boolean,AccountToken?>>(false to null){(it.accountState is AccountState.SignedIn) to it.accountToken}
    Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        if(copyAccount.first&&playlist.scope in setOf("local","guest",copyAccount.second?.scope))RiffButton("Copy to YouTube Music",{copyAccount.second?.let{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Copy(playlist.scope,playlist.storageId,it)))}})
        RiffButton("Rename",{rename=true})
        var sorting by remember{mutableStateOf(false)}
        RiffButton("Sort",{sorting=true})
        if(sorting)RiffMenuPopup(TrackSort.entries.map{sort->MenuAction(sort.name,sort.name.lowercase().replace('_',' ')){dispatch(DesktopCommand.SortPlaylist(playlist.id,sort));sorting=false}}){sorting=false}
        RiffButton("Delete local playlist",{dispatch(DesktopCommand.DeletePlaylist(playlist.id));dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))})
    }
    if(rename)NameDialog("Rename playlist", playlist.name, {rename=false}){dispatch(DesktopCommand.RenamePlaylist(playlist.id,it));rename=false}
}
@Composable internal fun TrackPlaylistAction(track:SongItem){
    val host=LocalDesktopHost.current?:return
    var selecting by remember{mutableStateOf(false)}
    RiffIconButton(RiffIcons.Add,"Add to playlist"){selecting=!selecting}
    if(selecting)PlaylistChooser(track,{selecting=false},host::dispatch)
}
@Composable internal fun HistoryPrivacyTools(){
    val host=LocalDesktopHost.current?:return
    val privacySlice by host.collectSlice{it.historyPrivacy to it.searchSuggestionsEnabled}
    val prefs=privacySlice.first;val searchSuggestionsEnabled=privacySlice.second
    val owner by host.accounts.token.collectAsState()
    var clearing by remember(owner){mutableStateOf(false)}
    if(clearing)RiffGlassDialog("Clear history and Encore on this PC?",
        "This removes this profile�s listening history and Encore statistics from this PC. Your songs and playlists stay available.",
        "Clear history",style=DialogStyle.Destructive,
        onConfirm={clearing=false;if(host.accounts.isCurrent(owner))host.dispatch(DesktopCommand.ClearHistory)},
        onDismiss={clearing=false})
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        // Overnight wireframe, 22 November 2026: the card's title already says this; no second heading in capitals.
        RiffSwitchRow("Public search suggestions",searchSuggestionsEnabled,{host.dispatch(DesktopCommand.SetSearchSuggestions(it))})
        RiffSwitchRow("Save listening history",prefs.saveHistory,{host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(saveHistory=it)))})
        val retentions=listOf(30,90,365,0)
        // Owner pass, 27 November 2026: at 150 % scale the chips ran past the card and hid "Forever"; the segmented
        // control shares the card's width, as Night mode's does.
        RiffSegmented(retentions.map{if(it==0)"Forever"else"$it days"},retentions.indexOf(prefs.retentionDays).coerceAtLeast(0),
            {host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(retentionDays=retentions[it])))},tag="settings-history-retention")
        RiffTooltip("Sends artist names to MusicBrainz on unmetered connections") {
            RiffSwitchRow("Find genres for your artists",prefs.genreLookup,{host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(genreLookup=it)))})
        }
        RiffSwitchRow("Preserve totals after retention",prefs.keepTotals,{host.dispatch(DesktopCommand.SetHistoryPrivacy(prefs.copy(keepTotals=it)))})
        RiffButton("Clear history and Encore",{clearing=true})
        RiffLink("Account",{host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})
    }
}

@Composable internal fun PlaylistOccurrenceTools(playlist:PlaylistItem, index:Int,dispatch:HostCommandSink){
    val entry=playlist.entryIds.getOrNull(index)?:return
    Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        if(playlist.entryOffset+index>0)RiffButton("Move up",{dispatch(DesktopCommand.MovePlaylistOccurrence(playlist.id,entry,true))})
        if(playlist.entryOffset+index<playlist.trackCount-1)RiffButton("Move down",{dispatch(DesktopCommand.MovePlaylistOccurrence(playlist.id,entry,false))})
        RiffButton("Remove occurrence",{dispatch(DesktopCommand.RemovePlaylistEntry(playlist.id,entry))})
    }
}
@Composable internal fun PlaylistPagingTools(playlist:PlaylistItem,dispatch:HostCommandSink){
    Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText("${playlist.entryOffset+playlist.tracks.size}/${playlist.trackCount} tracks", style=RiffText.subtitle, color=RiffColors.muted)
        if(playlist.entryOffset>0)RiffButton("Previous 500",{dispatch(DesktopCommand.PlaylistPage(playlist.id,(playlist.entryOffset-500).coerceAtLeast(0)))})
        if(playlist.entryOffset+playlist.tracks.size<playlist.trackCount)RiffButton("Next 500",{dispatch(DesktopCommand.PlaylistPage(playlist.id,playlist.entryOffset+500))})
    }
}

@Composable internal fun SleepTimerTools(remote: Boolean = false, labelled: Boolean = true){
    val host=LocalDesktopHost.current?:return
    val sleep by host.collectSlice{it.sleep}
    var fade by remember{mutableLongStateOf(if(sleep.mode==SleepMode.Off)15000L else sleep.fadeMs)}
    var customText by remember{mutableStateOf("")}
    val customMinutes=customText.toIntOrNull()?.takeIf{it in 1..1440}
    fun applyCustomMinutes(){
        val mins=customMinutes?:return
        host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline,System.currentTimeMillis()+mins*60000L,fadeMs=fade)))
        customText=""
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.SpaceBetween){
            Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)){
                // Owner pass, 27 November 2026: the Settings card already says "Sleep timer"; only the player's menu needs it.
                if(labelled)RiffText("SLEEP TIMER", style=RiffText.subtitle, color=RiffColors.muted)
                if (sleep.mode == SleepMode.Deadline) {
                    val left = ((sleep.deadlineMs - System.currentTimeMillis()).coerceAtLeast(0) + 59999) / 60000
                    RiffText("$left min left", style=RiffText.rowTitle, color=RiffColors.white)
                }
                RiffText(when(sleep.mode){SleepMode.Off->"Off";SleepMode.Deadline->"Stops at ${java.time.Instant.ofEpochMilli(sleep.deadlineMs).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0)}";SleepMode.Tracks->"${counted(sleep.songsLeft, "song")} left";SleepMode.Queue->"Stops at the end of this queue"}, style=RiffText.subtitle, color=RiffColors.muted)
            }
            // A greyed "Turn off" beside "Off" read as a broken button; it shows only while a timer runs.
            if(sleep.mode!=SleepMode.Off)RiffButton("Turn off",{host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan()))},emphasis=ButtonEmphasis.Quiet)
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            if (!remote) {
                RiffButton("Start calm sleep queue", { host.dispatch(DesktopCommand.StartCalmSleepQueue) }, emphasis = ButtonEmphasis.Secondary, modifier = Modifier.fillMaxWidth())
            }
            RiffText("By time", style=RiffText.subtitle, color=RiffColors.muted)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
                for(minutes in listOf(5,10,15,30,45,60,90))RiffButton("${minutes}m",{host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline,System.currentTimeMillis()+minutes*60000L,fadeMs=fade)))})
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            RiffText("Custom time", style=RiffText.subtitle, color=RiffColors.muted)
            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
                Box(Modifier.weight(1f).riffGlass(RiffGlassRole.Field,RoundedCornerShape(RiffDesktop.controlRadius)).padding(horizontal=RiffDesktop.rowInset,vertical=RiffSpace.tight),contentAlignment=Alignment.CenterStart){
                    if(customText.isEmpty())RiffText("Minutes (1\u20131440)", style=RiffText.body, color=RiffColors.muted)
                    BasicTextField(customText,{customText=it.filter(Char::isDigit).take(4)},singleLine=true,
                        textStyle=RiffText.body.copy(color=RiffColors.white),cursorBrush=SolidColor(LocalAccent.current),
                        modifier=Modifier.fillMaxWidth().riffTypingField().semantics{contentDescription="Custom minutes (1 to 1440)"}.onPreviewKeyEvent{event->
                            if(event.type==KeyEventType.KeyDown&&(event.key==Key.Enter||event.key==Key.NumPadEnter)&&customMinutes!=null){applyCustomMinutes();true}else false
                        })
                }
                RiffButton("Set timer",::applyCustomMinutes,emphasis=ButtonEmphasis.Primary,enabled=customMinutes!=null)
            }
        }
        if (!remote) Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            RiffText("By songs", style=RiffText.subtitle, color=RiffColors.muted)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
                for(count in listOf(1,2,3,5))RiffButton(if(count==1)"This song"else"${counted(count, "song")}",{host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Tracks,songsLeft=count,fadeMs=fade)))})
                RiffButton("Queue end",{host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Queue,fadeMs=fade)))})
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            RiffText("Fade out", style=RiffText.subtitle, color=RiffColors.muted)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
                for(seconds in listOf(0,5,15,30,60))RiffChip("Fade ${seconds}s",fade==seconds*1000L,{fade=seconds*1000L;if(sleep.mode!=SleepMode.Off)host.dispatch(DesktopCommand.SetSleepTimer(sleep.copy(fadeMs=fade)))})
            }
        }
    }
}

@Composable internal fun DownloadLibraryRow(item:DesktopDownloadItem, dispatch:HostCommandSink, onPlay:(SongItem)->Unit){
    val job=item.job
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffDesktop.rowInset)).background(RiffColors.white.copy(alpha=RiffOpacity.faint)).padding(RiffDesktop.rowInset),verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText(item.song.title, style=RiffText.body, color=RiffColors.white)
        RiffText("${item.song.artist} · ${downloadStatus(job)}", style=RiffText.subtitle, color=RiffColors.muted)
        Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
            if(job.state==DownloadState.Complete)RiffButton("Play offline",{onPlay(item.song)})
            if(job.state in setOf(DownloadState.Paused,DownloadState.Failed))RiffButton(if(job.state==DownloadState.Failed)"Retry"else"Resume",{dispatch(DesktopCommand.PauseDownload(job.scope,job.trackId,false))})
            if(job.state in setOf(DownloadState.Queued,DownloadState.Resolving,DownloadState.Transferring,DownloadState.Verifying))RiffButton("Pause",{dispatch(DesktopCommand.PauseDownload(job.scope,job.trackId,true))})
            if(job.state!=DownloadState.Removing)RiffButton("Remove",{dispatch(DesktopCommand.RemoveDownload(job.scope,job.trackId))})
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
