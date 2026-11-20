package com.musicglass.desktop
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

@Composable internal fun RouteHost(entry:NavEntry,content:@Composable (NavEntry)->Unit) {
    val policy=LocalMotionPolicy.current
    AnimatedContent(targetState=entry,contentKey={it.scrollKey},transitionSpec={
        // R4.5: the phone's page transitions: a root change fades, a deeper page slides in from the end, Back mirrors it.
        RiffTransitions.page(pageDirection(targetState.move), policy)
    },label="route") {shown->content(shown)}
}

/** The direction [RiffTransitions.page] takes: 0 fades, 1 arrives from the end, −1 from the start. */
internal fun pageDirection(move: NavMove): Int = when (move) {
    NavMove.Root -> 0
    NavMove.Deeper -> 1
    NavMove.Back -> -1
}
/** Android EdgeFade.kt's twelve-stop smoothstep ramp, without phone system-bar insets. */
internal const val EDGE_FADE_STOPS=12
internal fun edgeFadeStops(peak:Float,color:Color=Color.Black):Array<Pair<Float,Color>> = Array(EDGE_FADE_STOPS) {index->
    val x=index/(EDGE_FADE_STOPS-1f);val left=1f-x
    x to color.copy(alpha=peak*left*left*(3f-2f*left))
}
/**
 * Fades the content's own alpha at the edges, as the lyrics panel does, so the ambient backdrop shows through. Painting
 * black over the content (before recovery R1.9) left dark bands above and below every scrolling stage.
 */
internal fun Modifier.riffEdgeFade():Modifier=graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}.drawWithContent {
    drawContent()
    val top=RiffEdgeFade.topExtra.toPx().coerceAtMost(size.height/4)
    val bottom=RiffEdgeFade.bottomHeight.toPx().coerceAtMost(size.height/4)
    drawRect(Brush.verticalGradient(*edgeFadeStops(RiffEdgeFade.topPeak),startY=0f,endY=top),size=androidx.compose.ui.geometry.Size(size.width,top),blendMode=BlendMode.DstOut)
    drawRect(Brush.verticalGradient(*edgeFadeStops(RiffEdgeFade.bottomPeak).map {(x,color)->(1f-x) to color}.reversed().toTypedArray(),startY=size.height-bottom,endY=size.height),
        topLeft=androidx.compose.ui.geometry.Offset(0f,size.height-bottom),size=androidx.compose.ui.geometry.Size(size.width,bottom),blendMode=BlendMode.DstOut)
}