package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable internal fun BlendStage(view:BlendView,dispatch:HostCommandSink){
    if(view.phase==BlendPhase.Idle)return
    Popup(alignment=Alignment.Center,onDismissRequest={dispatch(DesktopCommand.Blend(BlendAction.Close))},properties=PopupProperties(focusable=true)){
        BlendPanel(view,dispatch)
    }
}
@Composable internal fun BlendPanel(view:BlendView,dispatch:HostCommandSink,paste:(()->Unit)?=null){
    fun act(action:BlendAction){dispatch(DesktopCommand.Blend(action))}
    fun pasted(){if(paste!=null)paste()else pasteBlendImage(dispatch)}
    val canRead=view.phase in setOf(BlendPhase.Preview,BlendPhase.Code,BlendPhase.Problem)&&view.mine.size>=BLEND_MIN_SONGS
    Column(Modifier.widthIn(max=RiffDesktop.dialogWidth).fillMaxWidth().heightIn(max=RiffDesktop.dialogMaximumHeight+RiffSpace.screenEdge*4)
        .background(RiffColors.ink).padding(RiffSpace.screenEdge).testTag("blend_panel")
        .onPreviewKeyEvent{if(canRead&&it.type==KeyEventType.KeyDown&&it.isCtrlPressed&&it.key==Key.V){pasted();true}else false},verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        RiffText("Blend with a friend",style=RiffText.sectionHeading,color=RiffColors.white)
        view.message?.let{RiffText(it,color=RiffColors.muted,maxLines=4,modifier=Modifier.testTag("blend_problem"))}
        when(view.phase){
            BlendPhase.Loading->RiffText("Reading listening history…",color=RiffColors.muted)
            BlendPhase.Reading->RiffText("Reading code image…",color=RiffColors.muted)
            BlendPhase.Looking->RiffText("Looking up your friend’s songs: ${view.done} of ${view.total}",maxLines=3)
            BlendPhase.Saved->{
                RiffText("Saved ${view.name} · ${view.count} songs · ${view.shared} you both play",maxLines=4)
                RiffText("Saved on this device, never to the account. Names still being looked up can fill in later.",color=RiffColors.muted,maxLines=4)
                RiffButton("Play saved Blend",{act(BlendAction.Play)})
            }
            BlendPhase.Code->{
                RiffText("Only ordered song IDs · anyone who sees this code can read it.",color=RiffColors.muted,maxLines=2)
                BoxWithConstraints(Modifier.weight(1f,fill=false).fillMaxWidth(),contentAlignment=Alignment.Center){
                    BlendQr(encodeBlend(view.mine.map{it.id}),Modifier.size(minOf(maxWidth,maxHeight)))
                }
            }
            else->{
                if(view.mine.size<BLEND_MIN_SONGS)RiffText("Play at least five eligible YouTube Music songs to make a Blend. Local files and Never play songs are left out.",color=RiffColors.muted,maxLines=5)
                else{
                    RiffText("${view.mine.size} top songs from the last 365 days",maxLines=2)
                    RiffText("The code contains only ordered song IDs. Anyone who sees it can read them. After you paste or drop a friend’s image, missing song names are looked up on YouTube Music. The merged playlist stays on this PC.",color=RiffColors.muted,maxLines=8)
                    Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                        RiffButton("Show my code",{act(BlendAction.ShowCode)})
                        RiffButton("Paste code image (Ctrl+V)",{pasted()})
                    }
                    RiffText("Or drop one PNG, JPEG, BMP or GIF code image here. No webcam; text and links are never opened.",color=RiffColors.muted,maxLines=3)
                    RiffLazyColumn(Modifier.weight(1f,fill=false).heightIn(max=RiffBlend.previewMax).fillMaxWidth(),contentPadding=PaddingValues(bottom=RiffSpace.block)){
                        items(view.mine.size){i->val row=view.mine[i];RiffText("${i+1}. ${row.title.ifBlank{row.id}} · ${row.artist}",color=RiffColors.muted,maxLines=1)}
                    }
                }
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            if(view.phase==BlendPhase.Code)RiffButton("Paste code image (Ctrl+V)",{pasted()})
            RiffButton("Close",{act(BlendAction.Close)},emphasis=ButtonEmphasis.Quiet)
        }
    }
}

@Composable internal fun BlendQr(text:String,modifier:Modifier=Modifier.fillMaxWidth().aspectRatio(1f)){
    val bitmap=remember(text){val m=blendMatrix(text);opaqueArtworkBitmap(IntArray(m.width*m.height){if(m[it%m.width,it/m.width])0xff000000.toInt()else 0xffffffff.toInt()},m.width,m.height)}
    Image(bitmap,"Your Riff Blend code",modifier.background(Color.White).testTag("blend_code"),filterQuality=FilterQuality.None)
}
