package com.musicglass.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.*
import java.io.File

internal fun fitQualityLabel(fit:AutoEqFit)="${when(fit.quality){FitQuality.Good->"Good";FitQuality.Fair->"Fair";FitQuality.Poor->"Rough"}} fit · %.1f dB RMS error".format(java.util.Locale.ROOT,fit.errorDb)
internal data class ProfilePreview(val fit:AutoEqFit,val target:FloatArray?=null,val skipped:Int=0,val entry:AutoEqEntry?=null)
@Composable internal fun HeadphoneProfileCard(config:EqualizerConfig,applied:HeadphoneProfileState?,apply:(AutoEqFit)->Unit,revert:()->Unit,initialQuery:String="",chooseFile:(()->File?)?=null) {
    val window=LocalDesktopWindow.current;val scope=rememberCoroutineScope()
    var query by remember{mutableStateOf(initialQuery)};var library by remember{mutableStateOf<List<AutoEqEntry>?>(null)}
    var matches by remember{mutableStateOf<List<AutoEqEntry>>(emptyList())};var reading by remember{mutableStateOf(false)}
    var preview by remember{mutableStateOf<ProfilePreview?>(null)};var notice by remember{mutableStateOf<String?>(null)}
    LaunchedEffect(query.isNotBlank()){if(query.isNotBlank()&&library==null)library=withContext(Dispatchers.IO){AutoEqLibrary.load()}}
    LaunchedEffect(query,library){val entries=library;matches=if(entries==null)emptyList()else withContext(Dispatchers.Default){AutoEqLibrary.search(entries,query)}}
    Column(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.block).testTag("headphone_profile"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Headphone profile",style=RiffText.rowTitle)
        applied?.let{RiffText("Applied: ${it.name} · %.1f dB error".format(java.util.Locale.ROOT,it.errorDb),color=RiffColors.muted,maxLines=3)}
        val fieldShape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRedesignSettings.findCorner)
        Row(Modifier.fillMaxWidth().height(RiffRedesignSettings.findHeight).riffGlass(RiffGlassRole.Field,fieldShape)
            .border(RiffRedesignShell.hairline,RiffColors.white.copy(alpha=RiffRedesignSettings.tileRimAlpha),fieldShape).padding(horizontal=RiffRedesignSettings.findPadX),
            verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffRedesignSettings.findGap)){
            RiffIcon(RiffIcons.Search,tint=RiffColors.muted,modifier=Modifier.size(RiffRedesignSettings.findIcon))
            Box(Modifier.weight(1f),contentAlignment=androidx.compose.ui.Alignment.CenterStart){
                if(query.isEmpty())RiffText("Search your headphones",style=RiffRedesignSettings.findStyle,color=RiffColors.muted,tracked=false,maxLines=1)
                BasicTextField(query,{query=it.take(80)},singleLine=true,textStyle=RiffRedesignSettings.findStyle.copy(color=RiffColors.white),cursorBrush=SolidColor(LocalAccent.current),
                    modifier=Modifier.fillMaxWidth().testTag("headphone_profile_search").riffTypingField().semantics{contentDescription="Search your headphones"})
            }
        }
        if(query.isNotBlank()&&preview==null)when {
            library==null->RiffText("Loading profiles…")
            matches.isEmpty()->RiffText("No matching headphones",color=RiffColors.muted)
            else->matches.forEach{entry->Column(Modifier.fillMaxWidth().riffClickable{preview=ProfilePreview(entry.fit(),entry=entry)}.padding(RiffSpace.tight).testTag("headphone_profile_match")){
                RiffText(entry.name,maxLines=2);RiffText("Measured by ${entry.source} · ${entry.rig}",color=RiffColors.muted,maxLines=3)
            }}
        }
        RiffText("Profiles from AutoEq · © 2018–2022 Jaakko Pasanen · MIT"+if(matches.isNotEmpty()&&query.isNotBlank())" · Measurements credited above" else "",style=RiffText.subtitle,color=RiffColors.muted,maxLines=3)
        if(reading)RiffText("Reading and fitting…")else RiffButton("Import AutoEq file",{
            val file=chooseFile?.invoke()?:if(chooseFile==null)chooseDesktopOpenFile(window,"Import AutoEq profile","*.txt")else null
            if(file!=null){reading=true;scope.launch{try{val result=withContext(Dispatchers.IO){readPickedAutoEq(file)}
                if(result==null)notice="This is not a readable AutoEq profile (maximum 256 KiB)"else{notice=null;preview=ProfilePreview(result.second,result.first.curve,result.first.skipped)}
            }finally{reading=false}}}
        })
        if(applied!=null)RiffButton("Revert to my curve",{revert()})
        notice?.let{RiffText(it,color=LocalAccent.current,maxLines=4)}
        preview?.let{shown->Column(Modifier.fillMaxWidth().testTag("headphone_profile_preview"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            RiffText(shown.entry?.name?:shown.fit.name,style=RiffText.sectionHeading,maxLines=3)
            shown.entry?.let{RiffText("Measured by ${it.source} · ${it.rig}",color=RiffColors.muted,maxLines=3)}
            AutoEqFitPreview(shown.target,eqCurve(eqSections(config.copy(enabled=true,mode=EqMode.Manual,manual=shown.fit.gains))))
            RiffText(fitQualityLabel(shown.fit),color=if(shown.fit.quality==FitQuality.Poor)LocalAccent.current else RiffColors.white)
            if(shown.skipped>0)RiffText("${shown.skipped} unsupported filter lines skipped",color=RiffColors.muted)
            RiffButton("Apply headphone profile",{apply(shown.fit);preview=null},emphasis=ButtonEmphasis.Primary)
            RiffButton("Cancel preview",{preview=null},emphasis=ButtonEmphasis.Quiet)
        }}
    }
}
@Composable private fun AutoEqFitPreview(target:FloatArray?,fitted:FloatArray){
    val accent=LocalAccent.current
    Canvas(Modifier.fillMaxWidth().height(RiffDesktop.mediumArtwork)){
        fun draw(curve:FloatArray,color:androidx.compose.ui.graphics.Color){
            val mean=curve.indices.filter{eqProbeFrequencies[it]<=10000}.map{curve[it]}.average().toFloat()
            val path=androidx.compose.ui.graphics.Path();curve.forEachIndexed{i,db->val x=i*size.width/(curve.size-1);val y=size.height/2-(db-mean).coerceIn(-15f,15f)*size.height/30;if(i==0)path.moveTo(x,y)else path.lineTo(x,y)}
            drawPath(path,color,style=androidx.compose.ui.graphics.drawscope.Stroke(RiffDesktop.detailGap.toPx()))
        }
        target?.let{draw(it,RiffColors.muted)};draw(fitted,accent)
    }
}
