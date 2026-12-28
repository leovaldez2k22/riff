package com.musicglass.personal.watch

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import com.musicglass.personal.PictureStill
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.blockTouchesBelow
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.pictureBare
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A video goes into full screen or out of it: its last picture stands over everything, the same both ways, until the phone's
 * screen lies as it should and, on the way in, the surface over the whole screen has a picture of its own. Without it the page
 * gave up its picture at once while full screen only faded in over it, which was black; and on the way out the page was seen
 * lying down for a moment (owner, 25 December 2026).
 */
@Composable internal fun WatchTurns(model: WatchModel, stage: WatchStage) {
    var was by remember { mutableStateOf(model.full) }; if (was != model.full) Turning(model, stage) { was = model.full } }

@Composable private fun Turning(model: WatchModel, stage: WatchStage, onDone: () -> Unit) {
    val shape = LocalConfiguration.current; val lies = shape.screenWidthDp > shape.screenHeightDp; val into = model.full; val state = model.playback.state
    // Only a phone turns, and only where Riff has the whole screen; an upright video stays as it is.
    val turns = turnsWide(model); val motion = LocalMotionPolicy.current
    val still = remember(into) { PictureStill.now }; val since = remember(into) { PictureStill.came }
    val done by rememberUpdatedState(if (into) (!turns || lies) && (still == null || !state.playing || PictureStill.came != since) else !turns || !lies)
    // What full screen has besides its picture comes in softly from under it.
    val seen = remember(into) { Animatable(1f) }
    LaunchedEffect(into) { withTimeoutOrNull(if (into) INTO_MS else OUT_MS) { snapshotFlow { done }.first { it }; if (into && still != null) delay(REACHES_MS) }; if (into && still != null) seen.animateTo(0f, GlassMotion.timed(GlassMotion.selectionMs, motion)); onDone() }
    if (if (into) still != null else turns && lies) Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen.value }.background(Color.Black).blockTouchesBelow().testTag("watch_turns")) {
        still?.let { Image(it.picture, null, Modifier.fillMaxSize().graphicsLayer {
            // Until the phone has turned it lies on its side, as the page left it; and so it does once the phone has turned back, before the page takes over again.
            val ratio = it.picture.width.toFloat() / it.picture.height; val lying = if (into) turns && !lies else size.height > size.width; val place = widePlace(size, size, ratio, lying)
            val large = if (into) place.scale * fillsBy(place, model) else if (lying) place.scale * it.scale else it.scale; scaleX = large; scaleY = large; if (lying) rotationZ = 90f * stage.quarter }, contentScale = ContentScale.Fit) } }
}

/** What full screen showed last, while it fades away without its surface: a phone that need not turn, and a tablet, would see black there. */
@Composable internal fun LeavingStill() { val still = remember { PictureStill.now } ?: return
    Image(still.picture, null, Modifier.fillMaxSize().graphicsLayer { scaleX = still.scale; scaleY = still.scale }.testTag("watch_leaving_still"), contentScale = ContentScale.Fit) }

/** A video that was opened wide before it had any picture: its thumbnail stands there until the first one comes, as it does on its page. */
@Composable internal fun FirstStill(playback: PlaybackGateway, video: WatchVideo) { if (pictureBare(playback)) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    WatchStill(video.id, Modifier.aspectRatio(if (video.short) 9f / 16f else 16f / 9f).testTag("watch_first_still")) } }

/** Nothing waits longer than this for the phone to lie down, or for a picture. */
private const val INTO_MS = 1_200L
/** The first picture was given to the surface; the screen shows it a little later. */
private const val REACHES_MS = 96L
