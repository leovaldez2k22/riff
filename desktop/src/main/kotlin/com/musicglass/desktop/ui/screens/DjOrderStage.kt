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
        androidx.compose.foundation.layout.Box(Modifier.comesAndGoes(sheet=true)){DjOrderPanel(view,mode,dispatch)}
    }
}
/**
 * [embedded]: inside the full player's panel, which has its own "DJ order" heading and close button and sits on the player's
 * colour. Overnight audit (21 November 2026): it used to bring the dialog's black fill, a second heading and a Close.
 */
@Composable internal fun DjOrderPanel(view:DjView,mode:DjMode,dispatch:HostCommandSink,embedded:Boolean=false){
    fun act(action:DjAction)=dispatch(DesktopCommand.Dj(action))
    val frame=if(embedded)Modifier.fillMaxWidth().padding(top=RiffSpace.item)
        else Modifier.widthIn(max=RiffDesktop.dialogWidth).fillMaxWidth().heightIn(max=RiffDesktop.dialogMaximumHeight+RiffSpace.screenEdge*4)
            .riffGlass(RiffGlassRole.Popup,androidx.compose.foundation.shape.RoundedCornerShape(RiffDesktop.panelRadius),readPage=true).padding(RiffSpace.screenEdge)
    Column(frame.testTag("dj_order"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        if(!embedded)RiffText("DJ order",style=RiffText.sectionHeading,color=RiffColors.white)
        // Each chip as wide as its label: three equal thirds cut "Wind down" short in the player's column.
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.chipGap)){
            DjMode.entries.forEach{m->Box{RiffChip(when(m){DjMode.Steady->"Steady";DjMode.BuildUp->"Build up";DjMode.WindDown->"Wind down"},m==mode,{act(DjAction.Mode(m))})}}
        }
        view.message?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
        // Overnight wireframe, 22 November 2026: the two explanations went (misc plan M1); the order DJ would play fills the
        // panel, with the coverage count and Apply under it. What analysis reads is the Analyse button's tooltip.
        val progress=view.progress
        if(progress!=null){
            RiffText(if(progress.held)"Analysis paused for playback · ${progress.done} of ${progress.total}"else"Analysing ${minOf(progress.done+1,progress.total)} of ${progress.total}",maxLines=2)
            RiffButton("Stop analysis",{act(DjAction.Stop)})
        }else if(view.analysable>0)RiffButton("Analyse ${view.analysable} local songs",{act(DjAction.Analyse)},
            tooltip="Reads local files and completed downloads only, one at a time, and pauses while music plays")
        val p=view.preview
        if(p==null)RiffText("Reading saved analysis…",color=RiffColors.muted)
        val byId=p?.entries?.associateBy{it.queueId}.orEmpty()
        RiffLazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth().testTag("dj_preview")){
            items(view.order,key={it}){id->byId[id]?.let{entry->Column(Modifier.fillMaxWidth().padding(vertical=RiffSpace.tight)){
                RiffText(entry.song.title,maxLines=1)
                RiffText(listOf(entry.song.artist,djDetail(p?.facts?.get(id),id in p?.pinned.orEmpty())).filter{it.isNotBlank()}.joinToString(" · "),color=RiffColors.muted,maxLines=2)
            }}}
        }
        val at=p?.entries?.indexOfFirst{it.queueId==p.current}?:-1
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            if(p!=null&&progress==null&&view.order!=p.entries.drop(at+1).map{it.queueId})RiffButton("Apply DJ order",{act(DjAction.Apply)},emphasis=ButtonEmphasis.Primary)
            view.coverage?.let{c->RiffText("${c.withTempo} of ${counted(c.upcoming, "song")} analysed",color=RiffColors.muted,maxLines=1,modifier=Modifier.weight(1f).testTag("dj_coverage"))}
            if(!embedded)RiffButton("Close",{act(DjAction.Close)},emphasis=ButtonEmphasis.Quiet)
        }
    }
}
