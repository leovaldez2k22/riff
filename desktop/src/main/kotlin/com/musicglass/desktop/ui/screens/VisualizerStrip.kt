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
private fun visualizerStillArray()=FloatArray(24){i->(.25f+.5f*sin(i/23f*PI.toFloat())*(.6f+.4f*cos(i*1.7f))).coerceIn(.1f,.9f)}

/**
 * UI-18: the strip's levels live in one `State<FloatArray>`; [VisualizerBars] reads it only inside the `Canvas` draw
 * lambda. A visualizer frame therefore invalidates the draw, not the composition, and the 29 Hz frames no longer
 * allocate a `List(24)` or recompose the player around the strip.
 */
@Composable internal fun VisualizerStrip(shown:Boolean,modifier:Modifier=Modifier,preview:List<Float>?=null){
    val host=LocalDesktopHost.current
    val visible=LocalLyricsVisible.current
    val reduced=LocalMotionPolicy.current.reduced
    val active=visualizerRuns(shown,visible,reduced)
    val demand=remember(host?.audioBridge){host?.audioBridge?.let(::visualizerDemandFor)}
    DisposableEffect(demand,active){
        if(active)demand?.acquire()
        onDispose{if(active)demand?.release()}
    }
    if(!shown)return
    val live=rememberVisualizerLevels(if(active&&preview==null)host?.audioBridge?.visualizer else null)
    val previewState=remember(preview){preview?.let{values->mutableStateOf(values.toFloatArray(),neverEqualPolicy())}}
    val still=remember{mutableStateOf(visualizerStillArray(),neverEqualPolicy())}
    val levels:State<FloatArray> = when {
        reduced -> still
        previewState!=null -> previewState
        else -> live
    }
    VisualizerBars(levels,reduced,modifier)
}

/** Draw-phase bars: [levels] is read inside the draw lambda only, so the surrounding player never recomposes. */
@Composable internal fun VisualizerBars(levels:State<FloatArray>,still:Boolean,modifier:Modifier=Modifier){
    recompositionProbe("visualizer")
    val description=if(still)"Visualizer · still picture"else"Visualizer · Riff audio"
    val accent=LocalAccent.current
    Canvas(modifier.fillMaxWidth().height(RiffVisualizer.height).semantics{contentDescription=description}){
        val values=levels.value
        val gap=RiffVisualizer.gap.toPx()
        val width=((size.width-gap*23)/24).coerceAtLeast(1f)
        for(i in 0 until 24){
            val level=values.getOrElse(i){0f}.coerceIn(0f,1f)
            val height=(size.height*level).coerceAtLeast(RiffVisualizer.leastBar.toPx())
            drawRoundRect(accent.copy(alpha=(if(still).35f else 1f)*(.45f+.55f*level)),Offset(i*(width+gap),size.height-height),Size(width,height),CornerRadius(width/2))
        }
    }
}

/** Gallery and preview overload; it publishes a fixed array so the draw-phase reader is the same one the player uses. */
@Composable internal fun VisualizerBars(levels:List<Float>,still:Boolean,modifier:Modifier=Modifier){
    val state=remember(levels){mutableStateOf(levels.toFloatArray(),neverEqualPolicy())}
    VisualizerBars(state,still,modifier)
}
