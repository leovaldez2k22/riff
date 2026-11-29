package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable internal fun AccountWriteOverlay(view:AccountWriteView,dispatch:HostCommandSink){
    if(view.phase==AccountWritePhase.Idle)return
    Popup(alignment=Alignment.Center,onDismissRequest={dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Dismiss))},properties=PopupProperties(focusable=true)){
        AccountWritePanel(view,dispatch)
    }
}
@Composable internal fun AccountWritePanel(view:AccountWriteView,dispatch:HostCommandSink){
    val token=view.token?:return
    fun act(action:AccountWriteAction){dispatch(DesktopCommand.AccountWrite(action))}
        val shape=RoundedCornerShape(RiffDesktop.panelRadius)
        RiffLazyColumn(Modifier.widthIn(max=RiffDesktop.dialogWidth).fillMaxWidth().heightIn(max=RiffDesktop.dialogMaximumHeight).riffGlass(RiffGlassRole.Popup,shape,readPage=true).padding(RiffSpace.screenEdge).testTag("account_write_overlay"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            item{RiffText(when(view.phase){AccountWritePhase.Playlists->"YouTube Music playlists";AccountWritePhase.Sources->"Copy a device playlist";AccountWritePhase.ConfirmCopy->"Copy to YouTube Music?";else->"YouTube Music"},style=RiffText.sectionHeading,color=RiffColors.white)}
            if(view.accountName.isNotBlank())item{RiffText("Account: ${view.accountName}",color=RiffColors.muted,maxLines=2)}
            view.message?.let{item{RiffText(it,color=RiffColors.muted,maxLines=7)}}
            when(view.phase){
                AccountWritePhase.Playlists->{
                    if(view.scanningPlaylists && !view.choosingExisting)item{RiffText("Checking playlists for duplicates…",style=RiffText.subtitle,color=RiffColors.muted)}
                    if(view.playlists.isEmpty())item{RiffText("No account playlists found. Check your account library and try again.",color=RiffColors.muted,maxLines=4)}
                    val totalTracks=view.tracks.size.coerceAtLeast(1)
                    items(view.playlists.size){i->val card=view.playlists[i];card.browseId?.let{id->
                        val matched=if(view.choosingExisting)0 else (view.playlistMatches[id]?:0)
                        val alreadyIn=!view.choosingExisting && matched>=totalTracks
                        val label=when {
                            alreadyIn -> "${card.title} · Already added"
                            matched>0 -> "${card.title} · $matched of $totalTracks already added"
                            else -> card.title
                        }
                        RiffButton(label,{act(if(view.choosingExisting)AccountWriteAction.UseExisting(id,token)else AccountWriteAction.Add(id,token))},enabled=!alreadyIn)
                    }}
                }
                AccountWritePhase.Sources->{
                    if(view.sources.isEmpty())item{RiffText("Save or import a playlist on this PC first.",color=RiffColors.muted)}
                    items(view.sources.size){i->val source=view.sources[i];RiffButton("${source.title} · ${counted(source.count, "song")}",{act(AccountWriteAction.Copy(source.scope,source.id,token))})}
                }
                AccountWritePhase.ConfirmCopy->{view.copy?.let{request->
                    item{RiffText("${request.title} · ${counted(request.count, "song")}",maxLines=3)}
                    item{RiffText(if(request.remote==null)"A new private playlist is created once, or the saved copy resumes."else"Into ${request.targetTitle?:"the saved account playlist"}. Songs are checked before resuming; its visibility stays the same.",color=RiffColors.muted,maxLines=4)}
                    item{RiffButton("Confirm copy",{act(AccountWriteAction.ConfirmCopy(token))})}
                    if(request.remote==null)item{RiffButton("Choose an existing account playlist",{act(AccountWriteAction.ChooseExisting(token))})}
                }}
                AccountWritePhase.Result->{view.copy?.let{request->
                    item{RiffButton("Review / resume copy",{act(AccountWriteAction.Copy(request.scope,request.id,token))})}
                    if(request.remote==null)item{RiffButton("Choose an existing account playlist",{act(AccountWriteAction.ChooseExisting(token))})}
                }}
                else->Unit
            }
            item{RiffButton(if(view.phase==AccountWritePhase.Result)"Close"else"Cancel",{act(AccountWriteAction.Dismiss)})}
        }
}
