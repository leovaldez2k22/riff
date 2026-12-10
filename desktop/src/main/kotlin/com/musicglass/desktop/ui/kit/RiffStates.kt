package com.musicglass.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import com.musicglass.data.PageState

/**
 * One shimmer phase per page, so a hundred placeholders do not each run a transition. It is a [State] rather than a
 * `Float` so every placeholder reads `phase.value` only inside its draw pass: shimmer frames repaint, never recompose
 * (UI-01).
 */
internal val LocalShimmer = compositionLocalOf<State<Float>?> { null }

/** Test-only composition counter for [RiffPlaceholder]; null in the app, like [RecompositionProbes]. */
internal object ShimmerCompositionProbe {
    @Volatile var onCompose: (() -> Unit)? = null
}

/** R4.22 (M58): a flat white-8 % shape with one soft band sweeping across it; static under reduced motion. */
@Composable
internal fun RiffPlaceholder(shape: Shape = RoundedCornerShape(RiffRadius.artwork), modifier: Modifier = Modifier) {
    if (ShimmerCompositionProbe.onCompose != null) SideEffect { ShimmerCompositionProbe.onCompose?.invoke() }
    val phase = LocalShimmer.current ?: if (LocalMotionPolicy.current.reduced) remember { mutableStateOf(0f) } else rememberShimmerPhase()
    // motion: loop
    Box(modifier.clip(shape).background(RiffColors.white.copy(alpha = RiffHome.placeholder))
        .drawWithContent {
            drawContent()
            // The only read of the animation: a draw invalidation, not a recomposition.
            val at = phase.value
            if (at > 0f) {
                val band = size.width * .35f
                val x = -band + (size.width + band * 2) * at
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent,
                    RiffColors.white.copy(alpha = RiffOpacity.quiet), Color.Transparent),
                    startX = x, endX = x + band), size = Size(size.width, size.height))
            }
        })
}

@Composable
private fun rememberShimmerPhase(): State<Float> {
    val motion = LocalMotionPolicy.current
    if (motion.reduced || LocalPageHidden.current) return remember { mutableStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(0f, 1f, infiniteRepeatable(tween(GlassMotion.ambientMs, easing = GlassMotion.calmEasing),
        RepeatMode.Restart), label = "shimmer phase")
}

@Composable
internal fun RiffEmptyState(icon: ImageVector, heading: String, line: String, button: String?, onButton: () -> Unit,
    modifier: Modifier = Modifier, alignStart: Boolean = false) {
    Box(modifier.fillMaxWidth(), contentAlignment = if (alignStart) Alignment.TopStart else Alignment.Center) {
        Column(Modifier.widthIn(max = RiffStates.emptyMax).clip(RoundedCornerShape(RiffRadius.card))
            .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.section),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffIcon(icon, tint = RiffColors.muted, modifier = Modifier.size(RiffDesktop.iconTarget))
            RiffText(heading, style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle))
            // Feature 28 gallery: a wrapped line sat left-aligned under the centred heading; Android centres both.
            RiffText(line, style = RiffText.body, color = RiffColors.muted, maxLines = 3,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            // A null button is a state with nothing to offer here (the queue panel when History is not reachable).
            if (button != null) RiffButton(button, onButton)
        }
    }
}

@Composable
internal fun RiffOfflineState(onDownloads: () -> Unit, modifier: Modifier = Modifier) {
    RiffEmptyState(RiffIcons.Download, "You're offline", "Downloads and local files still play. Reconnect for Home, Search and your account.",
        "Go to Downloads", onDownloads, modifier)
}

@Composable
internal fun RiffFailedState(what: String, accountProblem: Boolean, onRetry: () -> Unit, onSignIn: () -> Unit,
    modifier: Modifier = Modifier) {
    RiffEmptyState(if (accountProblem) RiffIcons.Account else RiffIcons.Refresh, "Could not load $what",
        if (accountProblem) "Your YouTube Music session needs attention." else "Check the connection and try again.",
        if (accountProblem) "Sign in" else "Retry", if (accountProblem) onSignIn else onRetry, modifier)
}

/**
 * Feature 28: a page that failed because the machine has no network shows the offline state and leads to Downloads,
 * as Android's network-backed screens do; any other failure keeps Retry.
 */
@Composable
internal fun RiffFailedPage(failure: PageState.Failed, what: String, onRetry: () -> Unit, onDownloads: () -> Unit,
    onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    if (failure.offline) RiffOfflineState(onDownloads, modifier) else RiffFailedState(what, false, onRetry, onSignIn, modifier)
}

/** R4.22 (M59): one of loading, empty or the real content, cross-fading from the skeleton. */
@Composable
internal fun <T> RiffPageState(state: PageState<T>, loading: @Composable () -> Unit, empty: @Composable () -> Unit,
    modifier: Modifier = Modifier, content: @Composable (List<T>) -> Unit) {
    val motion = LocalMotionPolicy.current
    Crossfade(targetState = state::class to (state as? PageState.Ready)?.items?.size,
        animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion), label = "page state") {
        when (state) {
            PageState.Loading -> loading()
            PageState.Empty, PageState.NotFound -> empty()
            is PageState.Failed -> if (state.offline) RiffOfflineState({}, modifier) else RiffFailedState("this page", accountProblem = false, {}, {}, modifier)
            is PageState.Unsupported -> RiffFailedState("this page", false, {}, {}, modifier)
            is PageState.Ready -> content(state.items)
        }
    }
}

/**
 * Android ShelfSkeleton: a page's placeholder is announced once ("Loading Home"), politely, and its blocks are hidden
 * from screen readers.
 */
internal fun Modifier.riffLoading(label: String) = clearAndSetSemantics {
    contentDescription = label; liveRegion = LiveRegionMode.Polite
}

/** A page skeleton's one shimmer phase: still under reduced motion, as the single placeholder's and the phone's are. */
@Composable
private fun rememberPagePhase(label: String): State<Float> {
    if (LocalMotionPolicy.current.reduced || LocalPageHidden.current) return remember { mutableStateOf(0f) }
    return rememberInfiniteTransition(label = "shimmer")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(GlassMotion.ambientMs), RepeatMode.Restart), label = label)
}

@Composable
internal fun HomeSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberPagePhase("home shimmer")
    CompositionLocalProvider(LocalShimmer provides phase) {
        // Audit F16: only the feed is a placeholder. Home's own chips stay above it, and the page already supplies the
        // edges, so the shelves sit on the loaded shelves' grid: 200 dp tiles, 28 dp apart, overflowing to the right
        // rather than squeezing.
        Column(modifier.riffLoading("Loading Home").fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffHome.shelfGap)) {
            repeat(2) {
                Column(verticalArrangement = Arrangement.spacedBy(RiffHome.headerGap)) {
                    RiffPlaceholder(RoundedCornerShape(RiffRadius.pill), Modifier.width(RiffStates.chipHint * 2).height(RiffDesktop.iconTarget))
                    Row(Modifier.fillMaxWidth().clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true),
                        horizontalArrangement = Arrangement.spacedBy(RiffHome.tileGap)) {
                        repeat(RiffStates.skeletonTiles) {
                            Box(Modifier.width(RiffHome.tile).height(RiffHome.tile + RiffHome.tileLabelBlockLarge)) {
                                RiffPlaceholder(modifier = Modifier.size(RiffHome.tile))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibrarySkeleton(modifier: Modifier = Modifier) {
    val phase = rememberPagePhase("library shimmer")
    CompositionLocalProvider(LocalShimmer provides phase) {
        Column(modifier.riffLoading("Loading your library").fillMaxWidth().padding(RiffSpace.screenEdge), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                repeat(3) { RiffPlaceholder(RoundedCornerShape(RiffRadius.card), Modifier.weight(1f).height(RiffLibrary.shortcutHeight)) }
            }
            repeat(8) { RiffPlaceholder(RoundedCornerShape(RiffRadius.artwork), Modifier.fillMaxWidth().height(RiffLibrary.row)) }
        }
    }
}

/** R4.22: a collection page's cover square and rows, in the real split. */
@Composable
internal fun CollectionSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberPagePhase("collection shimmer")
    CompositionLocalProvider(LocalShimmer provides phase) {
        Row(modifier.riffLoading("Loading").fillMaxSize().padding(RiffSpace.screenEdge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.section)) {
            RiffPlaceholder(RoundedCornerShape(RiffRadius.artwork), Modifier.weight(.58f).fillMaxHeight())
            Column(Modifier.weight(.42f), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffPlaceholder(RoundedCornerShape(RiffRadius.card), Modifier.fillMaxWidth().height(RiffStates.headingHint))
                repeat(8) { RiffPlaceholder(RoundedCornerShape(RiffRadius.artwork), Modifier.fillMaxWidth().height(RiffLibrary.row)) }
            }
        }
    }
}

/** R4.22: search results' top card and four rows. */
@Composable
internal fun SearchSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberPagePhase("search shimmer")
    CompositionLocalProvider(LocalShimmer provides phase) {
        Column(modifier.riffLoading("Loading results").fillMaxWidth().padding(RiffSpace.screenEdge), verticalArrangement = Arrangement.spacedBy(RiffSpace.section)) {
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.section)) {
                RiffPlaceholder(RoundedCornerShape(RiffRadius.card), Modifier.width(RiffSearch.topCardArtwork).height(RiffSearch.topCardArtwork))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    repeat(4) { RiffPlaceholder(RoundedCornerShape(RiffRadius.artwork), Modifier.fillMaxWidth().height(RiffLibrary.row)) }
                }
            }
        }
    }
}

/** R4.22: a catalogue page's chips and two shelves. */
@Composable
internal fun CatalogSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberPagePhase("catalog shimmer")
    CompositionLocalProvider(LocalShimmer provides phase) {
        Column(modifier.riffLoading("Loading").fillMaxWidth().padding(RiffSpace.screenEdge), verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                repeat(5) { RiffPlaceholder(RoundedCornerShape(RiffRadius.pill), Modifier.width(RiffStates.chipHint).height(RiffDesktop.iconTarget)) }
            }
            repeat(2) { RiffPlaceholder(RoundedCornerShape(RiffRadius.artwork), Modifier.fillMaxWidth().height(RiffDesktop.providerTileWidth)) }
        }
    }
}

/** R4.22: Encore's number block and two cards. */
@Composable
internal fun EncoreSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberPagePhase("encore shimmer")
    CompositionLocalProvider(LocalShimmer provides phase) {
        Column(modifier.riffLoading("Loading Encore").fillMaxWidth().padding(RiffSpace.screenEdge), verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
            RiffPlaceholder(RoundedCornerShape(RiffRadius.card), Modifier.fillMaxWidth().height(RiffStates.headingHint))
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                repeat(2) { RiffPlaceholder(RoundedCornerShape(RiffRadius.card), Modifier.weight(1f).height(RiffHome.speedTile)) }
            }
        }
    }
}

/** R4.22: a downloads table's eight rows. */
@Composable
internal fun DownloadsSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberPagePhase("downloads shimmer")
    CompositionLocalProvider(LocalShimmer provides phase) {
        Column(modifier.riffLoading("Loading downloads").fillMaxWidth().padding(RiffSpace.screenEdge), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            repeat(8) { RiffPlaceholder(RoundedCornerShape(RiffRadius.artwork), Modifier.fillMaxWidth().height(RiffLibrary.row)) }
        }
    }
}
