package com.musicglass.personal

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

internal data class MotionPolicy(val reduced: Boolean, val scale: Float)

internal val LocalMotionPolicy = compositionLocalOf { MotionPolicy(false, 1f) }

/** The platform animator setting can change while the app is open. */
@Composable
internal fun rememberMotionPolicy(preferenceReduced: Boolean, pace: MotionPace = MotionPace.Calm): MotionPolicy {
    val context = LocalContext.current
    fun readScale(): Float = runCatching {
        Settings.Global.getFloat(context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f).coerceIn(0f, 10f)
    var scale by remember(context) { mutableFloatStateOf(readScale()) }
    DisposableEffect(context) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { scale = readScale() }
        }
        context.contentResolver.registerContentObserver(uri, false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return MotionPolicy(preferenceReduced || scale == 0f, scale * pace.factor)
}

/** Smooth alpha ramps with zero slope at both ends, also safe during reversal. */
internal fun motionRamp(progress: Float, start: Float, end: Float): Float {
    val t = ((progress - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Select a supported rate without changing display resolution or pinning a mode. */
internal fun preferredUiRefreshRate(rates: List<Float>): Float {
    val valid = rates.filter { it.isFinite() && it > 0f }
    return valid.filter { it <= 120.5f }.maxOrNull() ?: valid.minOrNull() ?: 0f
}

/**
 * Feature 35: the app moves at one calm pace, set here. Things that follow a finger or the music keep their own
 * timing (marked `// motion: gesture` or `// motion: music-timed` where they are declared).
 */
internal object GlassMotion {
    const val pressMs = 130
    const val selectionMs = 260
    const val screenMs = 420
    const val sheetMs = 450
    const val playerMs = 520
    /**
     * The full-screen player opening and closing, slower at the owner's request (phone checks 29 Oct, item 18). Closing
     * is not a quarter quicker here, and [playerEasing] starts gently and lands softly, so nothing jumps.
     */
    const val playerOpenMs = 700
    const val playerCloseMs = 600
    val playerEasing = CubicBezierEasing(.32f, 0f, .12f, 1f)
    fun <T> player(open: Boolean, policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else tween(((if (open) playerOpenMs else playerCloseMs) * policy.scale).toInt().coerceAtLeast(1),
            easing = playerEasing)
    /** After a drag of the player is let go: a softer spring than [settle], to match the player's pace. */
    fun <T> playerSettle(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(dampingRatio = 1f,
            stiffness = Spring.StiffnessLow / (policy.scale * policy.scale).coerceAtLeast(.01f))
    const val artworkMs = 520
    const val ambientMs = 1200
    /** The dot on Wi-Fi sync's link arc breathes once each way in this time. */
    const val linkBreatheMs = 900

    /** Material 3 "standard": starts promptly and spends longer settling, which is what reads as calm. */
    val calmEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

    fun <T> timed(ms: Int, policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else tween((ms * policy.scale).toInt().coerceAtLeast(1),
            easing = calmEasing)

    /** What leaves goes a quarter quicker than what arrives, so the eye follows the arrival. */
    fun <T> exit(ms: Int, policy: MotionPolicy): FiniteAnimationSpec<T> = timed(exitMs(ms), policy)

    fun exitMs(ms: Int): Int = ms * 3 / 4

    /** The page of a Short in Watch, as measured on YouTube's app: off at full speed, landing softly, both ways alike. */
    fun <T> shortPage(open: Boolean, policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else tween(((if (open) 220 else 240) * policy.scale).toInt().coerceAtLeast(1), easing = { 1 - (1 - it) * (1 - it) * (1 - it) })

    fun <T> settle(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(
            dampingRatio = .9f,
            stiffness = Spring.StiffnessMediumLow / (policy.scale * policy.scale).coerceAtLeast(.01f))

    /** A card that was thrown comes to rest: a touch past its place, with the finger's speed (owner, 25 December). */
    fun <T> tossed(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(dampingRatio = .78f, stiffness = 380f / (policy.scale * policy.scale).coerceAtLeast(.01f))

    /** A settings icon as its switch turns on or off: a quick springy pop, a little past and back (owner, 30 Oct). */
    fun <T> pop(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(
            dampingRatio = .42f,
            stiffness = Spring.StiffnessMedium / (policy.scale * policy.scale).coerceAtLeast(.01f))
    /** A button giving way under a finger and coming back; it can be turned round at any moment. */
    fun <T> press(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(dampingRatio = .6f, stiffness = Spring.StiffnessMedium / (policy.scale * policy.scale).coerceAtLeast(.01f))
    /** Placeholders breathe once each way in this time, slowing at both ends. */
    const val breatheMs = 900
    val breathEasing = CubicBezierEasing(.45f, 0f, .55f, 1f)
    /** Player cover art and video zooming out gradually while paused and restoring calmly when playback resumes. */
    fun artworkPause(policy: MotionPolicy): FiniteAnimationSpec<Float> =
        if (policy.reduced) snap() else spring(
            dampingRatio = 1f,
            stiffness = 115f / (policy.scale * policy.scale).coerceAtLeast(.01f),
            visibilityThreshold = ARTWORK_PAUSE_THRESHOLD)

    /** Sub-pixel settle threshold for [artworkPause] so the 5 % zoom never snaps across Compose's default 0.01f cutoff. */
    const val ARTWORK_PAUSE_THRESHOLD = .0005f
    /** Scroll-driven morph between stacked mini-player + tab bar and single compact docked row. */
    fun chromeCollapse(policy: MotionPolicy): FiniteAnimationSpec<Float> =
        if (policy.reduced) snap() else spring(
            dampingRatio = .92f,
            stiffness = 320f / (policy.scale * policy.scale).coerceAtLeast(.01f),
            visibilityThreshold = .001f)
    /** Settings tiles come in one after another, this far apart. */
    /** Something thrown along a row by a finger: it goes on and settles on a place. */
    fun <T> thrown(policy: MotionPolicy): FiniteAnimationSpec<T> = if (policy.reduced) snap() else spring(dampingRatio = .87f, stiffness = 190f)
    /** A field of covers that comes to rest on one of them. */
    fun <T> drifts(policy: MotionPolicy): FiniteAnimationSpec<T> = if (policy.reduced) snap() else spring(dampingRatio = .91f, stiffness = 120f)
    /** The same field opening from its middle. */
    fun <T> unfolds(policy: MotionPolicy): FiniteAnimationSpec<T> = if (policy.reduced) snap() else tween((900 * policy.scale).toInt(), easing = calmEasing)
    /** The clock of a field whose covers change places. */
    fun gathers(seconds: Float, policy: MotionPolicy): FiniteAnimationSpec<Float> = if (policy.reduced) snap() else tween((seconds * 1000 * policy.scale).toInt(), easing = LinearEasing)
    /** Bars that grow in one after the other. */
    fun <T> grown(place: Int, policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else tween((ambientMs * policy.scale).toInt(), (place * staggerMs * 2 * policy.scale).toInt(), calmEasing)
    /** Search: the cover of the best match grows to the page's width, and another one takes its place. */
    const val bestGrowMs = 420
    /** Home: a forgotten favourite gets its colour back. */
    const val rememberedMs = 700
    const val bestSwapMs = 340
    /** One turn of a record. */
    const val discMs = 3_600
    /** Watch's sign-in: a light crosses the page, one runs round the edge of the screen in its middle, that screen turns over to a face, and it goes out like an old television. */
    const val trailsMs = 11_000; const val edgeRunMs = 2_800; const val screenTurnMs = 900; const val screenOffMs = 950
    /** A reaction on its way up beside a live chat. */
    const val reactionRiseMs = 3_200
    const val staggerMs = 35
    /** And no tile waits longer than this, however far down the page. */
    const val staggerMaxMs = 280
}

/** Settings → Appearance → Motion. Quick restores the pace Riff had before Feature 35. */
internal enum class MotionPace(val key: String, val factor: Float) { Calm("calm", 1f), Quick("quick", .7f) }

internal fun motionPaceFrom(key: String?): MotionPace = MotionPace.entries.firstOrNull { it.key == key } ?: MotionPace.Calm

/** Pure release rule shared by mini and expanded player gestures. */
internal fun playerReleaseOpens(progress: Float, upwardVelocityPxPerSecond: Float): Boolean =
    when {
        upwardVelocityPxPerSecond > 650f -> true
        upwardVelocityPxPerSecond < -650f -> false
        else -> progress >= .5f
    }
