package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import java.io.File

@Composable internal fun ImportStage(state:PlaylistImportState,dispatch:HostCommandSink,modifier:Modifier=Modifier,chooseFile:(()->File?)?=null) {
    val window=LocalDesktopWindow.current
    var name by remember(state.id,state.owner,state.picked){mutableStateOf(state.name)}
    fun act(action:PlaylistImportAction){dispatch(DesktopCommand.PlaylistImport(action,state.id))}
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        item{RiffLink("Back to Library",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))})}
        item{RiffText("Import playlist",style=RiffText.largeTitle)}
        item{RiffText("CSV, Spotify account-data JSON, or M3U/M3U8 audio paths · 2 MB · 5,000 songs. Saved on this device for the current owner. Repeated songs stay in order.",color=RiffColors.muted,maxLines=5)}
        if(state.id.isBlank()||state.saved)item{RiffButton("Choose playlist file",{
            val file=chooseFile?.invoke()?:if(chooseFile==null)chooseDesktopOpenFile(window,"Import playlist","*.csv;*.m3u;*.m3u8;*.json")else null
            file?.let{act(PlaylistImportAction.Read(it))}
        })}
        state.message?.let{item{RiffText(it,color=RiffColors.muted,maxLines=6)}}
        if(state.busy)item{RiffText("Working… ${state.progress}",modifier=Modifier.testTag("import_matching"))}
        if(!state.saved&&state.id.isNotBlank()) {
            item{RiffButton("Cancel import",{act(PlaylistImportAction.Cancel)},emphasis=ButtonEmphasis.Quiet)}
            if(!state.busy&&state.picked==null) {
                item{RiffText("Choose a playlist",style=RiffText.sectionHeading)}
                items(state.lists.indices.toList()){i->RiffButton("${state.lists[i].name} · ${state.lists[i].rows.size} songs",{act(PlaylistImportAction.Pick(i))})}
            }
            if(!state.busy&&state.picked!=null) {
                item{RiffText(state.lists[state.picked].name,style=RiffText.sectionHeading)}
                item{RiffButton(if(state.matches.isEmpty())"Find songs"else"Match all again",{act(PlaylistImportAction.Match())})}
                if(state.matches.isNotEmpty()) {
                    item{RiffText("${state.matches.count{it.status==ImportStatus.Matched}} found · ${state.matches.count{it.status==ImportStatus.Ambiguous}} to choose · ${state.matches.count{it.status==ImportStatus.Missing}} not found",modifier=Modifier.testTag("import_summary"),maxLines=3)}
                    if(state.matches.any{it.failed})item{RiffButton("Retry failed searches",{act(PlaylistImportAction.Match(true))})}
                    item{RiffText("Playlist name",color=RiffColors.muted)}
                    item{BasicTextField(name,{name=it.filter{c->c>=' '}.take(300)},singleLine=true,textStyle=TextStyle(color=RiffColors.white,fontFamily=InterFamily,fontSize=RiffDesktopType.body),cursorBrush=SolidColor(RiffColors.pink),modifier=Modifier.fillMaxWidth().background(RiffColors.white.copy(alpha=RiffOpacity.card)).padding(RiffDesktop.rowInset).testTag("import_name").riffTypingField())}
                    val keep=state.matches.count{it.chosen!=null}
                    if(keep>0&&name.isNotBlank())item{RiffButton("Save $keep ${if(keep==1)"song"else"songs"} locally",{act(PlaylistImportAction.Save(name.trim()))})}
                    val unreadable=state.lists[state.picked].unreadable
                    if(unreadable>0)item{RiffText("$unreadable unreadable rows left out",color=RiffColors.muted)}
                    items(state.matches,key={it.row.position}) {m->
                        Column(Modifier.fillMaxWidth().testTag("import_row"),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                            RiffText("${m.row.position}. ${m.row.title} · ${m.row.artist}",maxLines=2)
                            RiffText(m.chosen?.let{"Will save: ${it.title} · ${it.artist}"}?:if(m.failed)"Search failed — retry available"else if(m.status==ImportStatus.Ambiguous)"Choose a recording or leave it out"else"Not selected",color=RiffColors.muted,maxLines=3)
                            m.options.forEachIndexed {i,t->if(t!=m.chosen)RiffButton("Choose ${t.title} · ${t.artist}",{act(PlaylistImportAction.Choose(m.row.position,i))})}
                            if(m.chosen!=null)RiffButton("Leave out row ${m.row.position}",{act(PlaylistImportAction.Choose(m.row.position,null))})
                        }
                    }
                }
            }
        }
        if(state.saved&&state.id.isNotBlank())item{
            val account=LocalDesktopHost.current?.state?.collectAsState()?.value
            if(account?.accountState is AccountState.SignedIn&&state.owner in setOf("guest",account.accountToken?.scope))RiffButton("Copy to YouTube Music",{account.accountToken?.let{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Copy(state.owner,state.id,it)))}})
        }
    }
}
