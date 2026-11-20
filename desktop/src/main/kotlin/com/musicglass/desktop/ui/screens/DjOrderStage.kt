package com.musicglass.desktop

import com.musicglass.desktop.automix.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

internal fun djDetail(facts:DjFacts?,stays:Boolean):String {
    if(stays||facts?.bpm==null)return "Stays in place"
    return listOfNotNull("${Math.round(facts.bpm)} BPM",facts.key?.let{"${it.noteName} ${if(it.minor)"minor"else"major"} (${it.camelotLabel})"}).joinToString(" · ")
}
@Composable internal fun DjOrderStage(view:DjView,mode:DjMode,dispatch:HostCommandSink){
    if(!view.open)return
    Popup(alignment=Alignment.Center,onDismissRequest={dispatch(DesktopCommand.Dj(DjAction.Close))},properties=PopupProperties(focusable=true)){
        DjOrderPanel(view,mode,dispatch)
    }
}
@Composable internal fun DjOrderPanel(view:DjView,mode:DjMode,dispatch:HostCommandSink){
    fun act(action:DjAction)=dispatch(DesktopCommand.Dj(action))
    Column(Modifier.widthIn(max=RiffDesktop.dialogWidth).fillMaxWidth().heightIn(max=RiffDesktop.dialogMaximumHeight+RiffSpace.screenEdge*4)
        .background(RiffColors.ink).padding(RiffSpace.screenEdge).testTag("dj_order"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        RiffText("DJ order",style=RiffText.sectionHeading,color=RiffColors.white)
        RiffText("Order upcoming songs by tempo and key. Play next entries and songs without tempo stay in place.",color=RiffColors.muted,maxLines=3)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            DjMode.entries.forEach{m->Box(Modifier.weight(1f)){RiffChip(when(m){DjMode.Steady->"Steady";DjMode.BuildUp->"Build up";DjMode.WindDown->"Wind down"},m==mode,{act(DjAction.Mode(m))})}}
        }
        view.message?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
        view.coverage?.let{c->RiffText("${c.withTempo} of ${counted(c.upcoming, "song")} analysed · ${c.withKey} with key · ${c.pinned} pinned",maxLines=2,modifier=Modifier.testTag("dj_coverage"))}
        RiffText("Analysis reads local files and completed downloads only, one at a time. It pauses while playback is active.",color=RiffColors.muted,maxLines=3)
        val progress=view.progress
        if(progress!=null){
            RiffText(if(progress.held)"Analysis paused for playback · ${progress.done} of ${progress.total}"else"Analysing ${minOf(progress.done+1,progress.total)} of ${progress.total}",maxLines=2)
            RiffButton("Stop analysis",{act(DjAction.Stop)})
        }else if(view.analysable>0)RiffButton("Analyse ${view.analysable} local songs",{act(DjAction.Analyse)})
        val p=view.preview
        if(p==null)RiffText("Reading saved analysis…",color=RiffColors.muted)
        val at=p?.entries?.indexOfFirst{it.queueId==p.current}?:-1
        if(p!=null&&progress==null&&view.order!=p.entries.drop(at+1).map{it.queueId})RiffButton("Apply DJ order",{act(DjAction.Apply)},emphasis=ButtonEmphasis.Primary)
        RiffButton("Close",{act(DjAction.Close)},emphasis=ButtonEmphasis.Quiet)
        val byId=p?.entries?.associateBy{it.queueId}.orEmpty()
        RiffLazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth().testTag("dj_preview")){
            items(view.order,key={it}){id->byId[id]?.let{entry->Column(Modifier.fillMaxWidth().padding(vertical=RiffSpace.tight)){
                RiffText(entry.song.title,maxLines=1)
                RiffText(listOf(entry.song.artist,djDetail(p?.facts?.get(id),id in p?.pinned.orEmpty())).filter{it.isNotBlank()}.joinToString(" · "),color=RiffColors.muted,maxLines=2)
            }}}
        }
    }
}
