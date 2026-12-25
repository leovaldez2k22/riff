package com.musicglass.personal

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Placeholder for Home while the first feed loads (W3), where its parts will stand: speed dial ([dial]), a shelf of covers and one of
 * songs, so nothing jumps when content arrives. One shared pulse for the whole screen; static under reduced motion. Announced once as
 * "Loading Home"; the blocks themselves are hidden from accessibility services.
 */
@Composable
internal fun HomeFeedSkeleton(modifier: Modifier = Modifier, dial: Boolean = true) {
    val pulse = rememberSkeletonPulse()
    Column(modifier.fillMaxWidth().testTag("home_skeleton").clearAndSetSemantics {
        contentDescription = string(R.string.loading_home); liveRegion = LiveRegionMode.Polite
    }) {
        if (dial) Column(Modifier.padding(horizontal = RiffArtist.edge), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            repeat(3) { Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) { repeat(3) { SkeletonBlock(pulse, Modifier.weight(1f).aspectRatio(1f), RiffSpace.rowGap) } } }
            Spacer(Modifier.height(RiffSpace.screenEdge))
        }
        Column(Modifier.padding(top = RiffHome.between), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            SkeletonHeading(pulse)
            Row(Modifier.padding(start = RiffArtist.edge).wrapContentWidth(Alignment.Start, unbounded = true), horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap)) { repeat(2) { SkeletonCard(pulse, RiffHome.large) } }
        }
        Column(Modifier.padding(top = RiffHome.between), verticalArrangement = Arrangement.spacedBy(RiffSpace.rowPad)) {
            SkeletonHeading(pulse)
            repeat(HOME_ROWS) { Row(Modifier.padding(start = RiffArtist.edge), verticalAlignment = Alignment.CenterVertically) {
                SkeletonBlock(pulse, Modifier.size(RiffSearch.cover), RiffSearch.coverCorner)
                Column(Modifier.padding(start = RiffLibrary.coverGap), verticalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) { SkeletonBlock(pulse, Modifier.width(170.dp).height(12.dp), 6.dp); SkeletonBlock(pulse, Modifier.width(110.dp).height(10.dp), 5.dp) }
            } }
        }
    }
}

/** A square card with its title and subtitle lines, the size of a HomeCardShelf card [width] wide. */
@Composable
private fun SkeletonCard(pulse: State<Float>, width: Dp) {
    Column(Modifier.width(width)) {
        SkeletonBlock(pulse, Modifier.fillMaxWidth().aspectRatio(1f), 15.dp)
        Spacer(Modifier.height(9.dp))
        SkeletonBlock(pulse, Modifier.width(120.dp).height(12.dp), 6.dp)
        Spacer(Modifier.height(6.dp))
        SkeletonBlock(pulse, Modifier.width(80.dp).height(10.dp), 5.dp)
    }
}

/** Feature 28: one card shelf still loading, in place of the "Loading from YouTube Music" line. */
@Composable
internal fun CardShelfSkeleton(width: Dp, modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulse()
    Row(modifier.padding(start = RiffSpace.screenEdge).testTag("card_shelf_skeleton").clearAndSetSemantics {
        contentDescription = string(R.string.loading_from_youtube_music); liveRegion = LiveRegionMode.Polite
    }, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) { repeat(3) { SkeletonCard(pulse, width) } }
}

/** One shared pulse for a whole placeholder; a fixed value under reduced motion. */
@Composable
private fun rememberSkeletonPulse(): State<Float> = if (LocalMotionPolicy.current.reduced) remember { mutableFloatStateOf(0.09f) } else
    rememberInfiniteTransition(label = "skeleton").animateFloat(0.06f, 0.12f,
        infiniteRepeatable(tween(GlassMotion.breatheMs, easing = GlassMotion.breathEasing), RepeatMode.Reverse), label = "skeleton-alpha")

/**
 * Placeholder rows while a list loads (Q12). Each is the size of a real list row, so the first rows of
 * content arrive where the placeholders were. Announced once as [label]; the blocks are hidden from
 * accessibility services.
 */
@Composable
internal fun ListSkeleton(label: String, modifier: Modifier = Modifier, rows: Int = 6) {
    val pulse = rememberSkeletonPulse()
    Column(modifier.fillMaxWidth().testTag("list_skeleton").clearAndSetSemantics {
        contentDescription = label; liveRegion = LiveRegionMode.Polite
    }, verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        repeat(rows) {
            Row(Modifier.fillMaxWidth().height(RiffSpace.listRow), verticalAlignment = Alignment.CenterVertically) {
                SkeletonBlock(pulse, Modifier.size(RiffSpace.listArtwork), RiffRadius.artwork)
                Column(Modifier.padding(start = RiffSpace.rowGap), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBlock(pulse, Modifier.width(170.dp).height(12.dp), 6.dp)
                    SkeletonBlock(pulse, Modifier.width(110.dp).height(10.dp), 5.dp)
                }
            }
        }
    }
}

/** Lines of a song still being looked for. The words that say so stand beneath, so this says nothing itself. */
@Composable
internal fun LinesSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulse()
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
        listOf(.82f, .56f, .7f).forEach { SkeletonBlock(pulse, Modifier.fillMaxWidth(it).height(RiffSpace.screenEdge), RiffSpace.item) }
    }
}

@Composable
private fun SkeletonHeading(pulse: State<Float>) {
    Box(Modifier.padding(horizontal = 20.dp)) { SkeletonBlock(pulse, Modifier.width(180.dp).height(24.dp), 8.dp) }
}

/** Reads the pulse in the draw phase only, so the animation never recomposes the screen. */
@Composable
private fun SkeletonBlock(pulse: State<Float>, modifier: Modifier, corner: Dp) {
    Box(modifier.graphicsLayer { alpha = pulse.value / 0.12f }.background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(corner)))
}
