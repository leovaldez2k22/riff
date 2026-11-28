package com.musicglass.desktop
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
private val TOP_EDGE_FADE_STOPS: Array<Pair<Float, Color>> = edgeFadeStops(RiffEdgeFade.topPeak)
private val BOTTOM_EDGE_FADE_STOPS: Array<Pair<Float, Color>> =
    edgeFadeStops(RiffEdgeFade.bottomPeak).map { (x, color) -> (1f - x) to color }.reversed().toTypedArray()

/**
 * No-op on desktop: wrapping every scrolling stage in `CompositingStrategy.Offscreen` allocated a full-viewport
 * offscreen render target and blitted it on every scroll/hover frame. Stages now render directly over the ambient
 * backdrop without offscreen-buffer churn.
 */
internal fun Modifier.riffEdgeFade():Modifier=this