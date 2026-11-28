package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

internal fun visualizerRuns(shown:Boolean,visible:Boolean,reduced:Boolean)=shown&&visible&&!reduced
internal fun visualizerStill()=List(24){i->(.25f+.5f*sin(i/23f*PI.toFloat())*(.6f+.4f*cos(i*1.7f))).coerceIn(.1f,.9f)}

@Composable internal fun VisualizerStrip(shown:Boolean,modifier:Modifier=Modifier,preview:List<Float>?=null){
    val host=LocalDesktopHost.current
    val visible=LocalLyricsVisible.current
    val reduced=LocalMotionPolicy.current.reduced
    val active=visualizerRuns(shown,visible,reduced)
    DisposableEffect(host,active){
        host?.audioBridge?.setVisualizerEnabled(active)
        onDispose{host?.audioBridge?.setVisualizerEnabled(false)}
    }
    if(!shown)return
    val frame=if(active)host?.audioBridge?.visualizer?.collectAsState()?.value else null
    val still=remember{visualizerStill()}
    val values=if(reduced)still else preview?:frame?.levels?:List(24){0f}
    VisualizerBars(values,reduced,modifier)
}

@Composable internal fun VisualizerBars(levels:List<Float>,still:Boolean,modifier:Modifier=Modifier){
    val description=if(still)"Visualizer · still picture"else"Visualizer · Riff audio"
    val accent=LocalAccent.current
    Canvas(modifier.fillMaxWidth().height(RiffVisualizer.height).semantics{contentDescription=description}){
        val gap=RiffVisualizer.gap.toPx()
        val width=((size.width-gap*23)/24).coerceAtLeast(1f)
        for(i in 0 until 24){
            val level=levels.getOrElse(i){0f}.coerceIn(0f,1f)
            val height=(size.height*level).coerceAtLeast(RiffVisualizer.leastBar.toPx())
            drawRoundRect(accent.copy(alpha=(if(still).35f else 1f)*(.45f+.55f*level)),Offset(i*(width+gap),size.height-height),Size(width,height),CornerRadius(width/2))
        }
    }
}
