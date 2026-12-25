package com.musicglass.personal

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.IntSize

/**
 * Counts the taps that come close together in time and place. The first of them is acted on at once instead of after the
 * time a second one could still come, and the second takes back what the first did (owner, 25 December 2026).
 */
internal class TapCount(private val withinMs: Long, private val most: Int = 2) {
    private var last = Offset.Zero; private var lastMs = 0L; private var count = 0
    fun goesOn(at: Offset, ms: Long, near: Float) = count in 1 until most && ms - lastMs <= withinMs && (at - last).getDistance() <= near
    /** The how-manieth tap this one, that ended at [ms], is. */
    fun tap(at: Offset, ms: Long, goesOn: Boolean): Int { count = if (goesOn) count + 1 else 1; last = at; lastMs = ms; return count }
    fun forget() { count = 0 }
}

/** The finger that came down as [id] goes up near where it came down; null when it went elsewhere. All of it is taken before anything below sees it. */
internal suspend fun AwaitPointerEventScope.takenTap(id: PointerId, from: Offset): Pair<Offset, Long>? {
    var strayed = false
    while (true) { val event = awaitPointerEvent(PointerEventPass.Initial); event.changes.forEach { it.consume() }; val own = event.changes.firstOrNull { it.id == id } ?: return null
        // Taps in quick succession roll a little; one that goes on is still a tap when a first one would no longer be.
        if ((own.position - from).getDistance() > viewConfiguration.touchSlop * 2) strayed = true
        if (!own.pressed) return if (strayed) null else own.position to own.uptimeMillis }
}

/**
 * Taps without the wait for a second one. [onTap] is told of each at once, with how many came together; [chains] says that
 * a tap there goes on with what the last ones did. Those that go on are taken before a button that has just come up under
 * the finger could have them.
 */
internal suspend fun PointerInputScope.quickTaps(taps: TapCount, chains: (Offset, IntSize) -> Boolean = { _, _ -> false }, onHold: (() -> Unit)? = null, onLift: () -> Unit = {}, onTap: (at: Offset, area: IntSize, count: Int) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val goesOn = taps.goesOn(down.position, down.uptimeMillis, size.width / 3f)
    if (goesOn || chains(down.position, size)) { down.consume(); takenTap(down.id, down.position)?.let { (at, ms) -> onTap(at, size, taps.tap(at, ms, goesOn)) }; onLift(); return@awaitEachGesture }
    if (awaitPointerEvent(PointerEventPass.Main).changes.any { it.id == down.id && it.isConsumed }) return@awaitEachGesture
    down.consume()
    val up = try { if (onHold == null) waitForUpOrCancellation() else withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() } }
        catch (_: PointerEventTimeoutCancellationException) { taps.forget(); onHold?.invoke(); while (true) { val event = awaitPointerEvent(); event.changes.forEach { it.consume() }; if (event.changes.none { it.pressed }) break }; null }
    if (up != null) { up.consume(); onTap(up.position, size, taps.tap(up.position, up.uptimeMillis, false)) } else taps.forget()
    onLift()
}
