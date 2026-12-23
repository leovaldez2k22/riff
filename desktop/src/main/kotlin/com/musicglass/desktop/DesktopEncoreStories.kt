package com.musicglass.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import com.musicglass.data.encore.*
import kotlinx.coroutines.*
import kotlin.math.*

private val LocalEncoreStoryFont=staticCompositionLocalOf{InterFamily}

@Composable private fun Text(text:String,color:Color=White,fontSize:TextUnit=RiffType.body,fontWeight:FontWeight=FontWeight.Normal,textAlign:TextAlign=TextAlign.Start,maxLines:Int=Int.MAX_VALUE,overflow:TextOverflow=TextOverflow.Clip,modifier:Modifier=Modifier){
    BasicText(text,modifier,style=TextStyle(color=color,fontFamily=if(fontSize.value>=20)InterDisplayFamily else LocalEncoreStoryFont.current,fontSize=fontSize,fontWeight=fontWeight,textAlign=textAlign),maxLines=maxLines,overflow=overflow)
}
private fun encoreHourLabel(hour:Int)="%02d:00".format(hour)
