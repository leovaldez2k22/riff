package com.musicglass.desktop
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Owner, 10 December 2026: "the initial lag is still there ... how about opening a template page and then loading all
 * the stuff in the page?" A page was built from nothing on every visit (each visit is a new entry), and building one
 * froze the window for 100–600 ms. The sidebar's main sections ([KEPT_ROUTES]) are now built once and kept: Home when
 * it is first shown, the others in the background a few seconds after start ([KEEP_PREBUILD_DELAY_MS]), each filling
 * its rows over several frames (RevealStage.kt). A kept page that is not shown stays laid out off the window, is not
 * drawn, takes no clicks and runs no endless animations ([LocalPageHidden]); showing it is a fade, not a build.
 * Every other page comes and goes as before.
 */
internal val KEPT_ROUTES = listOf(WorkspaceRoute.Home, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Library, WorkspaceRoute.Search)

/** True inside a kept page that is not on screen: endless animations hold still there. */
internal val LocalPageHidden = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Lag audit (11 December 2026): what a hidden kept page is drawn from. A hidden page holds the state it last had and takes
 * a new one only when its own content changes (its feed, the library), so playback, other pages' feeds and every other
 * change no longer recompose the pages that are not on screen; it takes the live state again when shown.
 */
internal fun keptPageContent(route:WorkspaceRoute,snapshot:HostSnapshot):Any? = when(route){
    WorkspaceRoute.Home -> listOf(snapshot.homeFeed,snapshot.homeMood,snapshot.homeMoods,snapshot.speedDialPins,snapshot.accountState,snapshot.notInterestedEntries)
    WorkspaceRoute.Podcasts -> listOf(snapshot.podcastFeed,snapshot.podcastGenre,snapshot.accountState)
    WorkspaceRoute.Radio -> listOf(snapshot.radioFeed,snapshot.radioCategory,snapshot.accountState)
    WorkspaceRoute.Library -> listOf(snapshot.accountLibrary,snapshot.accountState,snapshot.initialized,snapshot.downloads,snapshot.savedPodcasts)
    WorkspaceRoute.Search -> listOf(snapshot.searchQuery,snapshot.suggestions,snapshot.searchStatus,snapshot.searchTopResult,snapshot.searchCards,snapshot.searchMode,snapshot.exploreMoods,snapshot.exploreNewReleases,snapshot.chartsData,snapshot.accountState)
    else -> snapshot
}

/** [RouteHost] for pages that read no host state (galleries and tests). */
private val NO_SNAPSHOT=HostSnapshot()
@Composable internal fun RouteHost(entry:NavEntry,content:@Composable (NavEntry)->Unit)=RouteHost(entry,NO_SNAPSHOT){page,_->content(page)}

/** [RouteHost] given the state as a plain value (tests and galleries). */
@Composable internal fun RouteHost(entry:NavEntry,snapshot:HostSnapshot,content:@Composable (NavEntry,HostSnapshot)->Unit)=
    RouteHost(entry,rememberUpdatedState(snapshot)){page,state->content(page,state.value)}

/**
 * State split step 1 (11 December 2026): the host state arrives as a [State], so a change does not rerun this host; each
 * page gets a [State] of its own and reruns only where it reads it. A hidden kept page's [State] keeps its last value
 * until its own content changes ([keptPageContent]).
 */
@Composable internal fun RouteHost(entry:NavEntry,snapshot:State<HostSnapshot>,content:@Composable (NavEntry,State<HostSnapshot>)->Unit) {
    val policy=LocalMotionPolicy.current
    val shownKept=entry.route.takeIf{it in KEPT_ROUTES&&entry.args.copy(origin=null)==RouteArgs()}
    val kept=remember{mutableStateListOf<WorkspaceRoute>()}
    if(shownKept!=null&&shownKept !in kept)SideEffect{if(shownKept !in kept)kept+=shownKept}
    // Lag audit (11 December 2026) + first-visit GPU warm-up (13 December 2026): prebuild secondary sidebar routes
    // shortly after startup settles, and submit 2 invisible ModulateAlpha GPU draw frames behind the active page so
    // Skia Direct3D shaders, glyph atlases and decoded textures are warm before the first click.
    var warmingRoute by remember { mutableStateOf<WorkspaceRoute?>(null) }
    val prebuiltRoutes = remember { mutableSetOf<WorkspaceRoute>() }
    LaunchedEffect(Unit){
        snapshotFlow { startupCoveringState.value }.first { !it }
        delay(KEEP_PREBUILD_DELAY_MS)
        for(route in KEPT_ROUTES){
            if(route !in kept){
                // Don't prebuild a background section on the UI thread while the Full Player is open or animating in.
                snapshotFlow { snapshot.value.playerOpen }.first { !it }
                if(route !in kept){
                    prebuiltRoutes += route
                    kept += route
                    // Let the newly composed page settle its reveal rows, then run 2 invisible GPU draw frames.
                    repeat(5) { withFrameNanos {} }
                    if (snapshot.value.currentRoute != route && !snapshot.value.playerOpen) {
                        warmingRoute = route
                        withFrameNanos {}
                        withFrameNanos {}
                        warmingRoute = null
                    }
                    delay(KEEP_PREBUILD_GAP_MS)
                }
            }
        }
    }
    // A section clicked before it was built shows its empty ground for one frame and is built on the next, so the rail
    // answers the click at once (lag audit, 11 December 2026). The first page of all (on launch) is built at once.
    var pending by remember{mutableStateOf<WorkspaceRoute?>(null)}
    val deferred=shownKept!=null&&shownKept !in kept&&kept.isNotEmpty()
    if(deferred&&pending!=shownKept)SideEffect{pending=shownKept}
    LaunchedEffect(pending){val waiting=pending?:return@LaunchedEffect;withFrameNanos{};if(waiting !in kept)kept+=waiting;pending=null}
    val built=if(shownKept!=null&&shownKept !in kept&&!deferred)kept+shownKept else kept.toList()
    val titleFocus=LocalPageTitleFocus.current
    val quietTitle=remember{PageTitleFocusClaim(0)}
    Layout(content={
        for(route in built)key(route){
            val shown=route==shownKept
            val warming=!shown && route==warmingRoute
            val pageEntry=remember(route){NavEntry(route,RouteArgs(),"kept-${route.name}")}
            val shownNow=rememberUpdatedState(shown)
            val pageSnapshot=remember(route,snapshot){
                val held=arrayOfNulls<HostSnapshot>(1)
                derivedStateOf(referentialEqualityPolicy()){
                    val live=snapshot.value
                    held[0].let{last->
                        if(shownNow.value||last==null||keptPageContent(route,last)!=keptPageContent(route,live))live.also{held[0]=it} else last
                    }
                }
            }
            val fade=remember(route){Animatable(1f)}
            LaunchedEffect(shown){if(shown&&!policy.reduced){fade.snapTo(0f);fade.animateTo(1f,GlassMotion.timed(GlassMotion.screenMs,policy))}}
            CompositionLocalProvider(LocalPageHidden provides !shown,LocalPageTitleFocus provides if(shown)titleFocus else quietTitle) {
                RevealedRowsScope(prebuilt = remember { route in prebuiltRoutes }) {
                Box(Modifier.fillMaxSize()
                    // Keep focusProperties/focusGroup structurally stable across shown toggles so the modifier chain
                    // (and its graphicsLayer) is never detached & rebuilt on the first frame of a tab switch.
                    .focusProperties{canFocus=shown;onEnter={if(!shown)cancelFocusChange()}}
                    .focusGroup()
                    .then(if(shown)Modifier else Modifier.clearAndSetSemantics{})
                    .drawWithContent{if(shown||warming)drawContent()}
                    // Owner, 12 December 2026 + 13 December 2026: ModulateAlpha avoids allocating/tearing down a
                    // full-window Direct3D offscreen FBO on every kept-page entrance animation.
                    .graphicsLayer{
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        if (warming) {
                            alpha = 0.002f
                        } else {
                            val p=fade.value
                            alpha=p
                            if(p<1f){
                                val s=RiffMotionTokens.keptPageEnterScale+(1f-RiffMotionTokens.keptPageEnterScale)*p
                                scaleX=s;scaleY=s
                                translationY=(1f-p)*RiffMotionTokens.keptPageRise.toPx()
                            }
                        }
                    }) {content(pageEntry,pageSnapshot)}
                }
            }
        }
        // Every other page, with the phone's transitions; it is empty while a kept page shows, so going from a kept
        // page to another page (or back) still fades or slides.
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(targetState=entry.takeIf{shownKept==null},contentKey={it?.scrollKey},transitionSpec={
                // R4.5: the phone's page transitions: a root change fades, a deeper page slides in from the end, Back mirrors it.
                RiffTransitions.page(pageDirection((targetState?:entry).move), policy)
            },label="route") {page->if(page!=null)content(page,snapshot) else Box(Modifier.fillMaxSize())}
        }
    }) {measurables,constraints->
        val placeables=measurables.map{it.measure(constraints)}
        layout(constraints.maxWidth,constraints.maxHeight){
            placeables.forEachIndexed{index,placeable->
                val route = built.getOrNull(index)
                // A kept page warming on the GPU sits at (0,0) behind the active page at alpha=0.002f for 2 frames;
                // otherwise hidden kept pages stay off-window so they receive no pointer events.
                val onScreen = index >= built.size || route == shownKept
                val isWarming = route != null && route == warmingRoute && route != shownKept
                val x = if (onScreen || isWarming) 0 else constraints.maxWidth + placeable.width
                val z = if (isWarming) -1f else 0f
                placeable.placeRelative(x, 0, zIndex = z)
            }
        }
    }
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

/**
 * Lag audit (11 December 2026): a kept page's first-visit row ramp, read in its own scope. Read in [RouteHost]'s content,
 * its 24 frames recomposed every kept page's wrapper, not just the one being built.
 */
@Composable private fun RevealedRowsScope(prebuilt: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalRevealedRows provides rememberRevealedRows(firstVisit = remember { !startupCovering }, step = if (prebuilt) 6 else 3),
        content = content,
    )
}
