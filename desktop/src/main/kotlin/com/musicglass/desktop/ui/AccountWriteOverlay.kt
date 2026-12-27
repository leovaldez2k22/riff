package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable internal fun AccountWriteOverlay(view:AccountWriteView,dispatch:HostCommandSink){
    if(view.phase==AccountWritePhase.Idle)return
    EscapeLayer{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Dismiss))}
    Popup(alignment=Alignment.Center,onDismissRequest={dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Dismiss))},properties=PopupProperties(focusable=true)){
        androidx.compose.foundation.layout.Box(Modifier.comesAndGoes(sheet=true)){AccountWritePanel(view,dispatch)}
    }
}
@Composable internal fun AccountWritePanel(view:AccountWriteView,dispatch:HostCommandSink){
    val token=view.token?:return
    fun act(action:AccountWriteAction){dispatch(DesktopCommand.AccountWrite(action))}
    if (view.phase == AccountWritePhase.Playlists) {
        AccountPlaylistPicker(view, token, ::act)
        return
    }
        val shape=RoundedCornerShape(RiffDesktop.panelRadius)
        RiffLazyColumn(Modifier.widthIn(max=RiffDesktop.dialogWidth).fillMaxWidth().heightIn(max=RiffDesktop.dialogMaximumHeight).riffGlass(RiffGlassRole.Popup,shape).padding(RiffSpace.screenEdge).testTag("account_write_overlay"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            item{RiffText(when(view.phase){AccountWritePhase.Sources->"Copy a device playlist";AccountWritePhase.ConfirmCopy->"Copy to YouTube Music?";else->"YouTube Music"},style=RiffText.sectionHeading,color=RiffColors.white)}
            if(view.accountName.isNotBlank())item{RiffText("Account: ${view.accountName}",color=RiffColors.muted,maxLines=2)}
            view.message?.let{item{RiffText(it,color=RiffColors.muted,maxLines=7)}}
            when(view.phase){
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

@Composable
private fun AccountPlaylistPicker(
    view: AccountWriteView,
    token: AccountToken,
    act: (AccountWriteAction) -> Unit,
) {
    val playlists = remember(view.playlists) {
        view.playlists.filter { it.browseId != null }.distinctBy { it.browseId }
    }
    val totalTracks = view.tracks.size.coerceAtLeast(1)
    Column(
        Modifier.widthIn(max = RiffDesktop.dialogWidth).fillMaxWidth()
            .heightIn(max = RiffDesktop.dialogMaximumHeight)
            .riffGlass(RiffGlassRole.Popup)
            .padding(RiffSpace.screenEdge)
            .testTag("account_write_overlay"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.item),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            RiffText(
                if (view.choosingExisting) "Choose an existing playlist" else "YouTube Music playlists",
                style = RiffText.sectionHeading,
                color = RiffColors.white,
            )
            if (view.accountName.isNotBlank()) {
                RiffText("Account: ${view.accountName}", color = RiffColors.muted, style = RiffText.subtitle, maxLines = 2)
            }
            view.message?.let { RiffText(it, color = RiffColors.muted, maxLines = 3) }
        }
        if (playlists.isEmpty()) {
            RiffText("No editable playlists found.", color = RiffColors.muted)
        } else {
            RiffLazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).testTag("account_playlist_list"),
                wrapHeight = true,
            ) {
                items(playlists, key = { requireNotNull(it.browseId) }) { card ->
                    val id = requireNotNull(card.browseId)
                    val matched = if (view.choosingExisting) 0 else view.playlistMatches[id] ?: 0
                    val alreadyIn = matched >= totalTracks
                    val status = when {
                        alreadyIn -> "Already added"
                        matched > 0 -> "$matched of $totalTracks already added"
                        else -> null
                    }
                    AccountPlaylistRow(card, id, status, alreadyIn, view.choosingExisting) {
                        act(if (view.choosingExisting) AccountWriteAction.UseExisting(id, token) else AccountWriteAction.Add(id, token))
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
        ) {
            Box(Modifier.weight(1f)) {
                if (view.scanningPlaylists && !view.choosingExisting) {
                    RiffText("Checking for duplicates…", style = RiffText.subtitle, color = RiffColors.muted)
                }
            }
            RiffButton("Cancel", { act(AccountWriteAction.Dismiss) }, emphasis = ButtonEmphasis.Quiet)
        }
    }
}

@Composable
private fun AccountPlaylistRow(
    card: ProviderHomeCard,
    id: String,
    status: String?,
    alreadyIn: Boolean,
    choosingExisting: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(RiffDesktop.panelRadius)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .riffClickable(enabled = !alreadyIn, focusShape = shape, onClick = onClick)
            .testTag("account_playlist_$id")
            .padding(horizontal = RiffSpace.item, vertical = RiffSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
    ) {
        val tileShape = RoundedCornerShape(RiffDesktop.microInset)
        Box(
            Modifier.size(RiffDesktop.tableArtwork).clip(tileShape).background(RiffColors.raised),
            contentAlignment = Alignment.Center,
        ) {
            if (card.artworkUrl.isNullOrBlank()) {
                RiffIcon(RiffIcons.Queue, tint = RiffColors.muted, modifier = Modifier.size(RiffDesktop.rowInset))
            } else {
                val artwork = remember(id, card.artworkUrl) { EmptyDesktopTrack.copy(id = id, artworkUrl = card.artworkUrl) }
                Box(Modifier.matchParentSize().trackArtwork(artwork, requestPixels = 96))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            RiffText(card.title, color = if (alreadyIn) RiffColors.muted else RiffColors.white,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            status?.let { RiffText(it, style = RiffText.subtitle, color = RiffColors.muted) }
        }
        val action = when {
            alreadyIn -> RiffIcons.Check
            choosingExisting -> RiffIcons.ChevronRight
            else -> RiffIcons.Add
        }
        RiffIcon(action, tint = RiffColors.muted, modifier = Modifier.size(RiffDesktop.rowInset))
    }
}
