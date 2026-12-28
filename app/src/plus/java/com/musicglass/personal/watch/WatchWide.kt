package com.musicglass.personal.watch

import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.musicglass.personal.Edition
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.PictureStill
import com.musicglass.personal.fillsWell
import com.musicglass.personal.uiHaptic
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How large a picture stands in full screen: [scale] of what it is in its box on the page, and [fill] more to leave no edge of the screen free. */
internal class WidePlace(val scale: Float, val fill: Float)

/** Where a picture of [ratio] in the page's [box] goes on a [screen], which lies down for it when [turned]. */
internal fun widePlace(box: Size, screen: Size, ratio: Float, turned: Boolean): WidePlace {
    val across = if (turned) screen.height else screen.width; val down = if (turned) screen.width else screen.height
    val now = minOf(box.width, box.height * ratio).coerceAtLeast(1f); val then = minOf(across, down * ratio).coerceAtLeast(1f)
    return WidePlace(then / now, maxOf(across / then, down / (then / ratio)))
}

/** Whether the phone lies down for full screen: not for a tall video, a tablet, half a screen, or a video that was pulled there upright. */
@Composable internal fun turnsWide(model: WatchModel, stands: Boolean = model.stands): Boolean =
    LocalConfiguration.current.smallestScreenWidthDp < WatchLook.tabletFrom && LocalActivity.current.fillsTheScreen() && !stands && model.playback.state.videoAspectRatio >= UPRIGHT

/**
 * The way between a video's page and full screen, the same both ways (owner, 26 December 2026): the picture goes on playing while
 * it grows to its place on the whole screen, turning with it where the phone lies down for it, and the page slides away
 * under it. Only once it is there does full screen take over; the phone's own turning is then not to be seen, for the
 * picture already lies as it will.
 */
@Composable internal fun Widens(stage: WatchStage, model: WatchModel) {
    val motion = LocalMotionPolicy.current; val activity = LocalActivity.current; val shape = LocalConfiguration.current; val view = LocalView.current
    val turns by rememberUpdatedState(turnsWide(model)); val lies by rememberUpdatedState(shape.screenWidthDp > shape.screenHeightDp)
    DisposableEffect(model) { model.staged = true; onDispose { model.staged = false; model.swaps() } }
    // On its way in, back turns it round.
    BackHandler(model.wide && !model.full) { model.full = false }
    fun jumps(on: Boolean) { activity?.window?.let { w -> w.attributes = w.attributes.apply { rotationAnimation = if (on) WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT else WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE } } }
    // Full screen that was turned later has to leave without the phone's own turning, too.
    LaunchedEffect(model.full, lies, turns) { if (model.full && lies && turns && !motion.reduced) jumps(true) }
    LaunchedEffect(model, model.wide) {
        val bars = activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
        suspend fun goes(to: Float) = animate(stage.wide, to, animationSpec = GlassMotion.timed((GlassMotion.screenMs * (SHORTEST + (1f - SHORTEST) * abs(to - stage.wide))).toInt(), motion)) { at, _ -> stage.wide = at }
        if (model.wide) {
            if (model.full) { stage.wide = 1f; return@LaunchedEffect }
            stage.quarter = if (turns && !lies) 1 else 0; stage.grown = 0f
            if (!motion.reduced && turns) jumps(true)
            // The phone was turned: the way there has been seen already.
            if (model.turned) stage.wide = 1f else { bars?.hide(WindowInsetsCompat.Type.systemBars()); goes(1f) }
            model.swaps()
        } else {
            if (lies && turns) stage.quarter = if (view.display?.rotation == Surface.ROTATION_270) -1 else 1
            snapshotFlow { model.full }.first { !it }; if (stage.wide == 1f) stage.grown = PictureStill.now?.scale?.let(::abs) ?: 0f
            // Held sideways it may well stay as it is.
            if (turns) withTimeoutOrNull(OUT_MS) { snapshotFlow { lies }.first { !it } }
            // The page is made anew in the first of these frames; the way back begins only once it is there to be seen.
            if (stage.wide > 0f) { repeat(PAGE_COMES) { withFrameNanos { } }; goes(0f); bars?.show(if (Edition.statusBar) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.navigationBars()); jumps(false) }
            stage.quarter = 0
        }
    }
}

/** Lets go of the page's picture once full screen has one of its own, and the phone lies as it should. */
@Composable internal fun HandsOver(model: WatchModel) {
    if (!model.hands) return
    val turns by rememberUpdatedState(turnsWide(model)); val lies by rememberUpdatedState(LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }); val before = remember { PictureStill.came }
    LaunchedEffect(model) { withTimeoutOrNull(HANDS_MS) { snapshotFlow { PictureStill.came != before && (!turns || lies) }.first { it }; delay(REACHES_MS) }; model.handed() }
}
/** So little is seen of full screen while it is made ready; at nothing at all its surface would not be placed. */
internal const val UNDER = .01f
/** The page's picture plays on for so long; only a phone that never lies down, or a video that stalls, takes it. The phone lies before full screen asks for the video, which is slow to come while everything turns. */
private const val HANDS_MS = 3_000L; private const val REACHES_MS = 64L; private const val PAGE_COMES = 3

/**
 * The page of a video pulled down from its top (owner, 26 December 2026, as YouTube has it): the page follows the finger and
 * fades, the picture comes down to the middle at half its pace, and let go it fills the screen, upright. Drawn back, or
 * let go early, everything returns.
 */
internal class PullsWide(private val stage: WatchStage, private val model: WatchModel, private val scope: CoroutineScope, private val motion: MotionPolicy, private val fast: Float) : NestedScrollConnection {
    /** The finger that is down has moved the list, so it is not meant for this. */
    private var scrolled = false; private var pulling = false; private var back: Job? = null
    private fun moves(by: Float) { back?.cancel(); val was = stage.wide; stage.wide = (was + by / stage.wideReach().coerceAtLeast(1f)).coerceIn(0f, 1f)
        if (was < ENOUGH && stage.wide >= ENOUGH) uiHaptic(HapticCue.Threshold) }
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!pulling || source != NestedScrollSource.UserInput || available.y >= 0f || stage.wide == 0f) return Offset.Zero
        moves(available.y); return Offset(0f, available.y)
    }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y != 0f) scrolled = true
        if (available.y <= 0f || scrolled || model.wide || !model.open || stage.at < SETTLED || !model.choices.on(WatchSwitch.PullOpens)) return Offset.Zero
        pulling = true; moves(available.y); return Offset(0f, available.y)
    }
    override suspend fun onPreFling(available: Velocity): Velocity {
        scrolled = false; if (!pulling) return Velocity.Zero; pulling = false
        if (available.y > -fast && (stage.wide >= ENOUGH || available.y > fast && stage.wide > 0f)) { uiHaptic(HapticCue.PlayerOpen); model.fillUpright() }
        else back = scope.launch { animate(stage.wide, 0f, animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion)) { at, _ -> if (!model.wide) stage.wide = at } }
        return available
    }
}

@Composable internal fun rememberPullsWide(stage: WatchStage, model: WatchModel): NestedScrollConnection {
    val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; val fast = with(LocalDensity.current) { WatchLook.touch.toPx() } * FAST
    return remember(stage, model, motion, fast) { PullsWide(stage, model, scope, motion, fast) }
}

/** How much more than the whole picture fills the screen by itself, where that is wanted and cuts little away. */
internal fun fillsBy(place: WidePlace, model: WatchModel) = if (place.fill.let(::fillsWell) && model.choices.on(WatchSwitch.Pinch) && model.choices.on(WatchSwitch.Fills)) place.fill else 1f

/** Pulled this far, letting go opens full screen. */
internal const val ENOUGH = .2f
/** This many of a button's height in a second is a throw. */
private const val FAST = 10f
/** What is left of the way takes at least this part of its time. */
private const val SHORTEST = .5f
/** Nothing waits longer than this for the phone to stand up. */
internal const val OUT_MS = 700L
