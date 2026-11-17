package com.musicglass.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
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
    Column(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.item).testTag("headphone_profile"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Headphone profile",style=RiffText.sectionHeading)
        applied?.let{RiffText("Applied: ${it.name} · %.1f dB error".format(java.util.Locale.ROOT,it.errorDb),color=RiffColors.muted,maxLines=3)}
        RiffText("Find your headphones or import an AutoEq ParametricEQ or GraphicEQ text file. Seven bands approximate the measured profile; the fit error is shown.",color=RiffColors.muted,maxLines=5)
        RiffText("Search headphones",color=RiffColors.muted)
        BasicTextField(query,{query=it.take(80)},singleLine=true,textStyle=TextStyle(color=RiffColors.white,fontFamily=InterFamily,fontSize=RiffDesktopType.body),cursorBrush=SolidColor(RiffColors.pink),modifier=Modifier.fillMaxWidth().background(RiffColors.white.copy(alpha=RiffOpacity.card)).padding(RiffSpace.item).testTag("headphone_profile_search").riffTypingField())
        if(query.isNotBlank()&&preview==null)when {
            library==null->RiffText("Loading profiles…")
            matches.isEmpty()->RiffText("No matching headphones",color=RiffColors.muted)
            else->matches.forEach{entry->Column(Modifier.fillMaxWidth().riffClickable{preview=ProfilePreview(entry.fit(),entry=entry)}.padding(RiffSpace.tight).testTag("headphone_profile_match")){
                RiffText(entry.name,maxLines=2);RiffText("Measured by ${entry.source} · ${entry.rig}",color=RiffColors.muted,maxLines=3)
            }}
        }
        RiffText("AutoEq · © 2018–2022 Jaakko Pasanen · MIT · Measurements credited above",color=RiffColors.muted,maxLines=3)
        if(reading)RiffText("Reading and fitting…")else RiffButton("Import AutoEq file",{
            val file=chooseFile?.invoke()?:if(chooseFile==null)chooseDesktopOpenFile(window,"Import AutoEq profile","*.txt")else null
            if(file!=null){reading=true;scope.launch{try{val result=withContext(Dispatchers.IO){readPickedAutoEq(file)}
                if(result==null)notice="This is not a readable AutoEq profile (maximum 256 KiB)"else{notice=null;preview=ProfilePreview(result.second,result.first.curve,result.first.skipped)}
            }finally{reading=false}}}
        })
        if(applied!=null)RiffButton("Revert to my curve",{revert()})
        notice?.let{RiffText(it,color=RiffColors.pink,maxLines=4)}
        preview?.let{shown->Column(Modifier.fillMaxWidth().testTag("headphone_profile_preview"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            RiffText(shown.entry?.name?:shown.fit.name,style=RiffText.sectionHeading,maxLines=3)
            shown.entry?.let{RiffText("Measured by ${it.source} · ${it.rig}",color=RiffColors.muted,maxLines=3)}
            AutoEqFitPreview(shown.target,eqCurve(eqSections(config.copy(enabled=true,mode=EqMode.Manual,manual=shown.fit.gains))))
            RiffText(fitQualityLabel(shown.fit),color=if(shown.fit.quality==FitQuality.Poor)RiffColors.pink else RiffColors.white)
            RiffText(if(shown.target==null)"The fitted curve is shown; the bundled list stores seven gains, not the original filters."else"White is the imported target; pink is the seven-band fit. Riff sets its own headroom.",color=RiffColors.muted,maxLines=4)
            if(shown.skipped>0)RiffText("${shown.skipped} unsupported filter lines skipped",color=RiffColors.muted)
            RiffButton("Apply headphone profile",{apply(shown.fit);preview=null},emphasis=ButtonEmphasis.Primary)
            RiffButton("Cancel preview",{preview=null},emphasis=ButtonEmphasis.Quiet)
        }}
    }
}
@Composable private fun AutoEqFitPreview(target:FloatArray?,fitted:FloatArray){
    Canvas(Modifier.fillMaxWidth().height(RiffDesktop.mediumArtwork)){
        fun draw(curve:FloatArray,color:androidx.compose.ui.graphics.Color){
            val mean=curve.indices.filter{eqProbeFrequencies[it]<=10000}.map{curve[it]}.average().toFloat()
            val path=androidx.compose.ui.graphics.Path();curve.forEachIndexed{i,db->val x=i*size.width/(curve.size-1);val y=size.height/2-(db-mean).coerceIn(-15f,15f)*size.height/30;if(i==0)path.moveTo(x,y)else path.lineTo(x,y)}
            drawPath(path,color,style=androidx.compose.ui.graphics.drawscope.Stroke(RiffDesktop.detailGap.toPx()))
        }
        target?.let{draw(it,RiffColors.muted)};draw(fitted,RiffColors.pink)
    }
}
