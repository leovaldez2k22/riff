@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mockup 10: a page over Library, with your code beside the friend's image target. */
@Composable internal fun BlendStage(view:BlendView,dispatch:HostCommandSink){
    if(view.phase==BlendPhase.Idle)return
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
        ShellBackdrop({EmptyDesktopTrack},GlassQuality.Full,remember{mutableStateOf(LivingGlow(plumGlow,RiffOpacity.opaque))})
        BlendPanel(view,dispatch)
    }
}
@Composable internal fun BlendPanel(view:BlendView,dispatch:HostCommandSink,paste:(()->Unit)?=null){
    fun act(action:BlendAction){dispatch(DesktopCommand.Blend(action))}
    fun pasted(){if(paste!=null)paste()else pasteBlendImage(dispatch)}
    val scope=rememberCoroutineScope()
    val window=LocalDesktopWindow.current
    val canRead=view.phase in setOf(BlendPhase.Preview,BlendPhase.Code,BlendPhase.Problem)&&view.mine.size>=BLEND_MIN_SONGS
    val payload=remember(view.mine){if(view.mine.size>=BLEND_MIN_SONGS)encodeBlend(view.mine.map{it.id})else null}
    fun notice(message:String){dispatch(DesktopCommand.OsCapabilityNotice(message))}
    Column(Modifier.widthIn(max=RiffRevamp.blendMax).fillMaxWidth().heightIn(max=RiffRevamp.blendHeight).riffVerticalScroll(rememberScrollState())
        .padding(RiffSpace.screenEdge).testTag("blend_panel")
        .onPreviewKeyEvent{
            when {
                it.type==KeyEventType.KeyDown&&it.key==Key.Escape->{act(BlendAction.Close);true}
                canRead&&it.type==KeyEventType.KeyDown&&it.isCtrlPressed&&it.key==Key.V->{pasted();true}
                else->false
            }
        },verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            RiffText("Blend with a friend",style=RiffPage.title,modifier=Modifier.weight(1f),maxLines=2)
            RiffButton("Close",{act(BlendAction.Close)},emphasis=ButtonEmphasis.Quiet)
        }
        view.message?.let{RiffSectionCard {RiffText(it,color=RiffColors.muted,maxLines=4,modifier=Modifier.testTag("blend_problem"))}}
        when(view.phase) {
            BlendPhase.Loading->RiffSectionCard {RiffText("Reading listening history…",color=RiffColors.muted)}
            BlendPhase.Reading->RiffSectionCard {RiffText("Reading code image…",color=RiffColors.muted)}
            BlendPhase.Looking->RiffSectionCard {RiffText("Looking up your friend’s songs: ${view.done} of ${view.total}",maxLines=3)}
            BlendPhase.Saved->RiffSectionCard(tint=RiffSettingsHome.library) {
                RiffText("Saved ${view.name} · ${counted(view.count, "song")} · ${view.shared} you both play",maxLines=4)
                RiffText("Saved on this device, never to the account. Names still being looked up can fill in later.",color=RiffColors.muted,maxLines=4)
                RiffButton("Play saved Blend",{act(BlendAction.Play)})
            }
            else->if(payload==null)RiffSectionCard {
                RiffText("Play at least five eligible YouTube Music songs to make a Blend. Local files and Never play songs are left out.",color=RiffColors.muted,maxLines=5)
            }else{
                RiffBentoPair({m->RiffSectionCard("Your code",m) {
                    BlendQr(payload,Modifier.size(RiffRevamp.blendCode).align(Alignment.CenterHorizontally))
                    RiffText("${view.mine.size} top songs from the last 365 days",color=RiffColors.muted,maxLines=2)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                        RiffButton("Save image",{
                            val file=chooseDesktopSaveFile(window,"Save Blend code","riff-blend.png")
                            if(file!=null)scope.launch {
                                val ok=withContext(Dispatchers.IO){runCatching{javax.imageio.ImageIO.write(blendQrImage(payload),"png",file)}.getOrDefault(false)}
                                notice(if(ok)"Blend code saved"else"Could not save the code image")
                            }
                        })
                        RiffButton("Copy",{notice(if(copyBlendCodeImage(payload))"Blend code copied"else"Could not copy the code image")})
                        if(view.phase!=BlendPhase.Code)RiffButton("Show my code",{act(BlendAction.ShowCode)},emphasis=ButtonEmphasis.Quiet)
                    }
                }},{m->RiffDropZone("Drop or paste your friend's code","PNG, JPEG, BMP or GIF",m) {
                    if(canRead)RiffButton("Paste code image (Ctrl+V)",{pasted()})
                }})
                RiffText("The code contains only ordered song IDs. Anyone who sees it can read them. After you paste or drop a friend’s image, missing song names are looked up on YouTube Music. The merged playlist stays on this PC.",color=RiffColors.muted,maxLines=6)
            }
        }
    }
}

@Composable internal fun BlendQr(text:String,modifier:Modifier=Modifier.fillMaxWidth().aspectRatio(1f)){
    val matrix=remember(text){blendMatrix(text)}
    // Every module is a whole number of pixels, centred on white. Scaled as one bitmap, a 100-song code came out with
    // modules of 2 and 3 pixels that read or failed by where the panel put it (Satoshi moved it 8 px, 21 November 2026).
    Canvas(modifier.background(Color.White).testTag("blend_code").semantics{contentDescription="Your Riff Blend code"}){
        val cell=kotlin.math.floor(minOf(size.width,size.height)/matrix.width).coerceAtLeast(1f)
        val left=kotlin.math.floor((size.width-cell*matrix.width)/2);val top=kotlin.math.floor((size.height-cell*matrix.height)/2)
        for(y in 0 until matrix.height){
            var x=0
            while(x<matrix.width){
                if(!matrix[x,y]){x++;continue}
                val start=x;while(x<matrix.width&&matrix[x,y])x++
                drawRect(Color.Black,androidx.compose.ui.geometry.Offset(left+start*cell,top+y*cell),
                    androidx.compose.ui.geometry.Size((x-start)*cell,cell))
            }
        }
    }
}
