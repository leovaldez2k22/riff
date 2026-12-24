package com.musicglass.desktop
import androidx.compose.animation.core.*
internal data class MotionPolicy(val reduced: Boolean, val scale: Float)
internal object GlassMotion {
    // Desktop list C1 (owner, 23 December 2026): about half of the phone's numbers. A pointer is quicker than a thumb, and
    // on a large window the long ones read as lag.
    const val pressMs = 90
    const val selectionMs = 160
    const val screenMs = 220
    /** A page that leaves is gone before the new one has settled. */
    const val pageOutMs = 90
    const val menuMs = 150
    const val menuOutMs = 90
    const val sheetMs = 240
    const val playerMs = 380
    /**
     * The full-screen player opening and closing. It leaves at once and lands softly, so a click is answered on the first
     * frame and nothing jumps at the end.
     */
    const val playerOpenMs = 380
    const val playerCloseMs = 280
    val playerEasing = CubicBezierEasing(.2f, .2f, .1f, 1f)
    fun <T> player(open: Boolean, policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else tween(((if (open) playerOpenMs else playerCloseMs) * policy.scale).toInt().coerceAtLeast(1),
            easing = playerEasing)
    /** After a drag of the player is let go: a softer spring than [settle], to match the player's pace. */
    fun <T> playerSettle(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(dampingRatio = 1f,
            stiffness = Spring.StiffnessLow / (policy.scale * policy.scale).coerceAtLeast(.01f))
    const val artworkMs = 180
    const val ambientMs = 1200

    /**
     * C2: moves at full speed from the first frame and spends its time settling. The former curve showed almost nothing for
     * its first three frames, which read as lag.
     */
    val calmEasing = CubicBezierEasing(.1f, .6f, .2f, 1f)

    fun <T> timed(ms: Int, policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else tween((ms * policy.scale).toInt().coerceAtLeast(1),
            easing = calmEasing)

    /** What leaves goes a quarter quicker than what arrives, so the eye follows the arrival. */
    fun <T> exit(ms: Int, policy: MotionPolicy): FiniteAnimationSpec<T> = timed(exitMs(ms), policy)

    fun exitMs(ms: Int): Int = ms * 3 / 4

    /** What leaves for exactly [ms], where the time is its own and not a share of an arrival's. */
    fun <T> leaving(ms: Int, policy: MotionPolicy): FiniteAnimationSpec<T> = timed(ms, policy)

    fun <T> settle(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(
            dampingRatio = .9f,
            stiffness = Spring.StiffnessMediumLow / (policy.scale * policy.scale).coerceAtLeast(.01f))

    /** A settings icon as its switch turns on or off: a quick springy pop, a little past and back (owner, 30 Oct). */
    fun <T> pop(policy: MotionPolicy): FiniteAnimationSpec<T> =
        if (policy.reduced) snap() else spring(
            dampingRatio = .42f,
            stiffness = Spring.StiffnessMedium / (policy.scale * policy.scale).coerceAtLeast(.01f))
    /** Settings tiles come in one after another, this far apart. */
    const val staggerMs = 35
    /** And no tile waits longer than this, however far down the page. */
    const val staggerMaxMs = 280
}

/** Settings → Appearance → Motion. Quick restores the pace Riff had before Feature 35. */
/** Settings, Look: one choice for every animation (it replaced "Calm transitions" and "Reduce motion"). */
internal enum class Animations(val key: String, val label: String) {
    System("system", "As Windows"), On("on", "On"), Off("off", "Off");
    fun reduced(system: Boolean): Boolean = when (this) { System -> system; On -> false; Off -> true }
    companion object { fun of(key: String?): Animations = entries.firstOrNull { it.key == key } ?: System }
}
internal enum class MotionPace(val key: String, val factor: Float) { Calm("calm", 1f), Quick("quick", .7f) }

internal fun motionPaceFrom(key: String?): MotionPace = MotionPace.entries.firstOrNull { it.key == key } ?: MotionPace.Calm

internal val LocalMotionPolicy = androidx.compose.runtime.staticCompositionLocalOf { MotionPolicy(false,1f) }
