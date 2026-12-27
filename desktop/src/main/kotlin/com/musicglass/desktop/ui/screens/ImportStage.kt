@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import java.io.File

/** The playlists an import saved ([PlaylistImportRepository.save] marks them), the latest three. The library lists playlists
 * most recently changed first (PlaylistRepository.list). */
internal fun recentImports(playlists:List<PlaylistItem>):List<PlaylistItem> =
    playlists.filter{it.description.startsWith("Imported playlist")}.take(3)

/** Mockup 20: a real drop target, a review of every match, then the saved playlist's actions. */
@Composable internal fun ImportStage(state:PlaylistImportState,dispatch:HostCommandSink,modifier:Modifier=Modifier,chooseFile:(()->File?)?=null,link:PlaylistLinkView=PlaylistLinkView()) {
    val clipboard=androidx.compose.ui.platform.LocalClipboardManager.current
    // While a pasted playlist is looked through, the file part steps back; an import that is going on keeps its place.
    val fileFree=state.id.isBlank()||state.saved
    val looking=fileFree&&link.list!=null
    val window=LocalDesktopWindow.current
    val recent=collectHostSlice(emptyList<PlaylistItem>()){recentImports(it.libraryPlaylists)}
    var name by remember(state.id,state.owner,state.picked){mutableStateOf(state.name)}
    fun act(action:PlaylistImportAction){dispatch(DesktopCommand.PlaylistImport(action,state.id))}
    val keep=state.matches.count{it.chosen!=null}
    val chosen=state.lists.getOrNull(state.picked?:-1)
    Box(modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
    RiffLazyColumn(Modifier.widthIn(max=RiffRevamp.readingWidth).fillMaxSize().padding(RiffSpace.screenEdge),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        // Overnight wireframe, 22 November 2026: the title bar's back arrow replaces "Back to Library"; one taller drop area
        // with the formats under its title; the file limit shows only when a file is refused (the host's message).
        item{RiffText("Import playlist",style=RiffPage.title)}
        if(fileFree)playlistLinkItems(link,{dispatch(DesktopCommand.PlaylistLink(it))},{dispatch(it)}){runCatching{clipboard.getText()?.text}.getOrNull()}
        if(fileFree&&!looking)item{
            RiffDropZone("Drop a playlist file","CSV · Spotify JSON · M3U · M3U8 · up to 5,000 songs",Modifier.heightIn(min=RiffRevamp.importDropHeight).testTag("import_drop")) {
                RiffButton("Choose playlist file",{
                    val file=chooseFile?.invoke()?:if(chooseFile==null)chooseDesktopOpenFile(window,"Import playlist","*.csv;*.m3u;*.m3u8;*.json")else null
                    file?.let{act(PlaylistImportAction.Read(it))}
                },emphasis=ButtonEmphasis.Primary,icon=RiffIcons.Open)
            }
        }
        if(fileFree&&!looking){
            if(recent.isNotEmpty())item{RiffSectionCard("Recent imports",Modifier.testTag("recent_imports")) {
                recent.forEach{playlist->Row(Modifier.fillMaxWidth().riffClickable(label="Open ${playlist.name}"){dispatch(DesktopCommand.OpenPlaylistDetail(playlist.id))}
                    .padding(vertical=RiffSpace.tight),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    RiffIcon(RiffIcons.ListBulleted,tint=RiffColors.muted)
                    RiffText(playlist.name,style=RiffText.rowTitle,modifier=Modifier.weight(1f),maxLines=1)
                    RiffText(counted(playlist.trackCount,"song"),color=RiffColors.muted)
                }}
            }}
        }
        state.message?.let{item{RiffSectionCard {RiffText(it,color=RiffColors.muted,maxLines=6)}}}
        if(state.busy)item{RiffSectionCard {RiffText("Working… ${state.progress}",modifier=Modifier.testTag("import_matching"));RiffPlaceholder(modifier=Modifier.fillMaxWidth().height(RiffDesktop.progressThickness))
            if(state.id.isNotBlank())FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                RiffButton("Stop",{act(PlaylistImportAction.Stop)},emphasis=ButtonEmphasis.Secondary,modifier=Modifier.testTag("import_stop"))
                RiffButton("Cancel import",{act(PlaylistImportAction.Cancel)},emphasis=ButtonEmphasis.Quiet)
            }
        }}
        if(!state.saved&&state.id.isNotBlank()) {
            if(!state.busy&&chosen==null) {
                item{RiffSectionCard("Choose a playlist") {
                    state.lists.forEachIndexed{i,list->RiffButton("${list.name} · ${counted(list.rows.size, "song")}",{act(PlaylistImportAction.Pick(i))})}
                    RiffButton("Cancel import",{act(PlaylistImportAction.Cancel)},emphasis=ButtonEmphasis.Quiet)
                }}
            }
            if(!state.busy&&chosen!=null) {
                item{RiffSectionCard(chosen.name) {
                    if(state.matches.isNotEmpty())RiffText("${state.matches.count{it.status==ImportStatus.Matched}} found · ${state.matches.count{it.status==ImportStatus.Ambiguous}} to choose · ${state.matches.count{it.status==ImportStatus.Missing}} not found",modifier=Modifier.testTag("import_summary"),maxLines=3)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                        RiffButton("Cancel import",{act(PlaylistImportAction.Cancel)},emphasis=ButtonEmphasis.Quiet)
                        RiffButton(if(state.matches.isEmpty())"Find songs"else if(state.unmatched>0)"Find the other ${state.unmatched}"else"Match all again",{act(PlaylistImportAction.Match())},emphasis=ButtonEmphasis.Secondary)
                        if(keep>0&&name.isNotBlank())RiffButton("Save $keep ${if(keep==1)"song"else"songs"} locally",{act(PlaylistImportAction.Save(name.trim()))},emphasis=ButtonEmphasis.Primary)
                    }
                    if(state.matches.isNotEmpty()) {
                        RiffText("Playlist name",color=RiffColors.muted)
                        BasicTextField(name,{name=it.filter{c->c>=' '}.take(300)},singleLine=true,
                            textStyle=RiffText.body.copy(color=RiffColors.white),cursorBrush=SolidColor(LocalAccent.current),
                            modifier=Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Field,RoundedCornerShape(RiffDesktop.controlRadius))
                                .padding(RiffDesktop.rowInset).testTag("import_name").riffTypingField())
                    }
                    if(state.matches.any{it.failed})RiffButton("Retry failed searches",{act(PlaylistImportAction.Match(true))})
                    if(chosen.unreadable>0)RiffText("${chosen.unreadable} unreadable rows left out",color=RiffColors.muted)
                }}
                items(state.matches,key={it.row.position}) { match->
                    RiffSectionCard(modifier=Modifier.testTag("import_row"),tint=if(match.chosen!=null)RiffSettingsHome.library else RiffSettingsHome.lyrics) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                            RiffIcon(if(match.chosen!=null)RiffIcons.Check else RiffIcons.Search,
                                tint=if(match.chosen!=null)RiffSettingsHome.library else RiffColors.muted)
                            Column(Modifier.weight(1f)) {
                                RiffText("${match.row.position}. ${match.row.title}",style=RiffText.rowTitle,maxLines=2)
                                RiffText(match.row.artist,color=RiffColors.muted,maxLines=2)
                            }
                            RiffText(if(match.chosen!=null)"Found"else if(match.status==ImportStatus.Ambiguous)"Choose"else"Not found",
                                style=RiffText.subtitle,color=RiffColors.muted)
                        }
                        RiffText(match.chosen?.let{"Will save: ${it.title} · ${it.artist}"}?:if(match.failed)"Search failed — retry available"else if(match.status==ImportStatus.Ambiguous)"Choose a recording or leave it out"else"Not found on YouTube Music. Left out.",color=RiffColors.muted,maxLines=3)
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                            match.options.forEachIndexed{i,track->RiffChip("${track.title} · ${track.artist}",track==match.chosen,
                                {act(PlaylistImportAction.Choose(match.row.position,i))})}
                            if(match.chosen!=null)RiffButton("Leave out row ${match.row.position}",{act(PlaylistImportAction.Choose(match.row.position,null))},emphasis=ButtonEmphasis.Quiet)
                        }
                    }
                }
            }
        }
        if(state.saved&&state.id.isNotBlank()&&!looking)item{
            val account=collectHostSlice<Pair<Boolean,AccountToken?>>(false to null){(it.accountState is AccountState.SignedIn) to it.accountToken}
            RiffSectionCard("Saved on this PC",tint=RiffSettingsHome.library) {
                RiffText(state.name,style=RiffText.rowTitle)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                    RiffButton("Open playlist",{dispatch(DesktopCommand.OpenPlaylistDetail(state.id))})
                    if(account.first&&state.owner in setOf("guest",account.second?.scope))RiffButton("Copy to YouTube Music",{account.second?.let{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Copy(state.owner,state.id,it)))}})
                }
            }
        }
    }
    }
}
