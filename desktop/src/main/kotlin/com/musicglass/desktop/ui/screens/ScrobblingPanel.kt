package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

internal fun ScrobbleService.label()=if(this==ScrobbleService.ListenBrainz)"ListenBrainz"else"Last.fm"
@Composable internal fun ScrobblingPanel(state:ScrobblingState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    var askToken by remember{mutableStateOf(false)}
    var token by remember{mutableStateOf("")}
    var leaving by remember{mutableStateOf<ScrobbleService?>(null)}
    fun act(a:ScrobbleAction){dispatch(DesktopCommand.Scrobble(a))}
    RiffLazyColumn(modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        item{RiffText("Scrobbling",style=RiffText.largeTitle)}
        item{RiffText("Send heard songs to a connected service. Connections belong to this Windows device. Time skipped by seeking does not count.",color=RiffColors.muted,maxLines=5)}
        if(!state.historyOn)item{RiffText("Listening history is off. Nothing is queued or sent.",modifier=Modifier.testTag("scrobble_history_off"),maxLines=3)}
        state.message?.let{item{RiffText(it,color=RiffColors.muted,maxLines=5)}}
        if(state.busy)item{RiffText("Updating connection…")}
        items(state.services.size){i->val s=state.services[i]
            Column(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.item).testTag("scrobble_"+s.service.key),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                RiffText(s.service.label(),style=RiffText.sectionHeading)
                RiffText(if(s.broken)"Reconnect: the service refused or Windows could not open the connection"else if(s.connected)"Connected as ${s.user}"else"Not connected",color=RiffColors.muted,maxLines=3)
                if(s.pending>0)RiffText("${counted(s.pending, "play")} waiting · kept up to seven days",color=RiffColors.muted)
                if(!state.busy){
                    if(s.connected&&!s.broken)RiffSwitchRow("Send plays",s.enabled,{act(ScrobbleAction.Enable(s.service,it))})
                    if(!s.connected||s.broken)RiffButton((if(s.broken)"Reconnect "else"Connect ")+s.service.label(),{
                        if(s.service==ScrobbleService.ListenBrainz)askToken=true else act(ScrobbleAction.BeginLastFm)
                    })
                    if(s.connected||s.broken)RiffButton("Disconnect "+s.service.label(),{leaving=s.service})
                }
            }
        }
        if(!state.busy){
            item{RiffSwitchRow("Send now playing",state.nowPlaying,{act(ScrobbleAction.NowPlaying(it))})}
            item{RiffSwitchRow("Include local files",state.localFiles,{act(ScrobbleAction.LocalFiles(it))})}
        }
        item{RiffText("Now playing and local files are separate opt-ins. Disconnecting removes that service's saved token and pending plays. A lost reply can cause a duplicate; exactly-once delivery is not promised.",color=RiffColors.muted,maxLines=7)}
        if(state.finishLastFm&&!state.busy)item{RiffButton("I have allowed Riff",{act(ScrobbleAction.FinishLastFm)})}
    }
    if(askToken)Popup(alignment=Alignment.Center,onDismissRequest={askToken=false;token=""},properties=PopupProperties(focusable=true)) {
        Column(Modifier.widthIn(max=RiffDesktop.dialogWidth).background(RiffColors.ink).padding(RiffSpace.block),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("Connect ListenBrainz",style=RiffText.sectionHeading)
            RiffText("Paste your ListenBrainz user token. Windows protects it for your current user; it is excluded from backups and diagnostics.",maxLines=5)
            BasicTextField(token,{token=it.trim().take(200)},singleLine=true,visualTransformation=PasswordVisualTransformation(),textStyle=TextStyle(color=RiffColors.white,fontFamily=InterFamily,fontSize=RiffDesktopType.body),cursorBrush=SolidColor(RiffColors.pink),modifier=Modifier.fillMaxWidth().background(RiffColors.white.copy(alpha=RiffOpacity.card)).padding(RiffSpace.item).testTag("scrobble_token").riffTypingField())
            if(token.isNotBlank())RiffButton("Check and connect",{val chosen=token;token="";askToken=false;act(ScrobbleAction.ConnectListenBrainz(chosen))})
            RiffButton("Cancel",{token="";askToken=false})
        }
    }
    leaving?.let{s->Popup(alignment=Alignment.Center,onDismissRequest={leaving=null},properties=PopupProperties(focusable=true)){
        Column(Modifier.widthIn(max=RiffDesktop.dialogWidth).background(RiffColors.ink).padding(RiffSpace.block),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("Disconnect ${s.label()}?",style=RiffText.sectionHeading)
            RiffText("This removes its saved token and all pending plays on this device.",maxLines=4)
            RiffButton("Confirm disconnect",{leaving=null;act(ScrobbleAction.Disconnect(s,true))})
            RiffButton("Cancel",{leaving=null})
        }
    }}
}
