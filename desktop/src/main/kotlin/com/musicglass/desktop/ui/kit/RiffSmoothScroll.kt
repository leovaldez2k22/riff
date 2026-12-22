@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.musicglass.desktop

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import java.awt.event.MouseWheelEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.round
import kotlin.math.sign

/**
 * Exponential decay rate (s^-1) for discrete mouse-wheel smooth scrolling.
 * 13.5 s^-1 reaches ~50% in 51 ms, ~90% in 170 ms, and settles cleanly in ~260 ms
 * across 60 Hz, 120 Hz, 144 Hz, and 240 Hz displays without frame-rate dependence.
 */
private const val SMOOTH_SCROLL_DECAY_PER_SEC = 13.5f
private const val SMOOTH_SCROLL_SETTLE_PX = 0.35f
private const val SMOOTH_SCROLL_STREAK_WINDOW_NS = 150_000_000L
private const val SMOOTH_SCROLL_MAX_MOMENTUM = 1.45f

/** Diagnostics: with RIFF_SCROLL_PROBE=1 each wheel scroll logs its frame gaps (ms) as RIFF_SCROLL_FRAMES. */
private val SCROLL_PROBE = System.getenv("RIFF_SCROLL_PROBE") == "1"

/** Diagnostics: with RIFF_SCROLL_PROBE=1 the UI thread is sampled every 5 ms; every 15 s its busiest frames are logged. */
private val EDT_SAMPLER: Unit = if (SCROLL_PROBE) {
    Thread({
        val counts = HashMap<String, Int>(); val riff = HashMap<String, Int>(); var busy = 0; var total = 0
        var last = System.nanoTime()
        var found: Thread? = null
        while (true) {
            Thread.sleep(5)
            if (found?.isAlive != true) found = Thread.getAllStackTraces().keys.firstOrNull { it.name.startsWith("AWT-EventQueue") }
            val edt = found ?: continue
            val st = edt.stackTrace
            total++
            val top = st.firstOrNull()
            val idle = edt.state != Thread.State.RUNNABLE || top == null ||
                (top.className.startsWith("jdk.internal.misc.Unsafe") || top.methodName == "park" || top.methodName == "wait")
            if (idle && top != null && st.none { it.methodName == "getNextEvent" }) {
                val key = "WAIT " + st.take(14).filterNot { it.className.startsWith("java.") || it.className.startsWith("jdk.") }
                    .take(6).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName }
                counts.merge(key, 1, Int::plus)
            }
            if (!idle) {
                busy++
                val key = st.take(4).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName }
                counts.merge(key, 1, Int::plus)
                st.firstOrNull { it.className.startsWith("com.musicglass") }?.let { f ->
                    riff.merge(f.className.substringAfterLast('.') + "." + f.methodName + ":" + f.lineNumber, 1, Int::plus)
                }
            }
            if (System.nanoTime() - last > 15_000_000_000L) {
                last = System.nanoTime()
                System.err.println("RIFF_EDT_SAMPLES busy=$busy of $total")
                counts.entries.sortedByDescending { it.value }.take(16).forEach { System.err.println("RIFF_EDT_TOP ${it.value} ${it.key}") }
                riff.entries.sortedByDescending { it.value }.take(12).forEach { System.err.println("RIFF_EDT_RIFF ${it.value} ${it.key}") }
                counts.clear(); riff.clear(); busy = 0; total = 0
            }
        }
    }, "RiffEdtSampler").apply { isDaemon = true; start() }
    Unit
} else Unit

/**
 * Distinguishes notched discrete mouse-wheel events (whole-number wheel rotations) from continuous
 * high-precision trackpad / free-spin wheel events (fractional `preciseWheelRotation`).
 * High-precision trackpads should pass straight through 1:1 with zero added latency.
 */
internal fun isDiscreteWheelEvent(preciseWheelRotation: Double?): Boolean {
    if (preciseWheelRotation == null) return true
    if (preciseWheelRotation == 0.0) return false
    return abs(preciseWheelRotation - round(preciseWheelRotation)) <= 1e-3
}

/**
 * Computes the frame-rate-independent exponential-smoothing step for a frame duration [dtSeconds].
 */
internal fun smoothScrollStep(remainingPx: Float, dtSeconds: Float, decayPerSec: Float = SMOOTH_SCROLL_DECAY_PER_SEC): Float {
    if (abs(remainingPx) <= SMOOTH_SCROLL_SETTLE_PX) return remainingPx
    val clampedDt = dtSeconds.coerceIn(0.001f, 0.05f)
    val fraction = 1f - exp(-decayPerSec * clampedDt)
    val step = remainingPx * fraction
    return if (abs(remainingPx) < 1f) remainingPx else step
}

/**
 * Computes the momentum multiplier for consecutive wheel detents in the same direction within [SMOOTH_SCROLL_STREAK_WINDOW_NS].
 */
internal fun wheelMomentumMultiplier(consecutiveNotches: Int): Float =
    (1f + ((consecutiveNotches - 1).coerceAtLeast(0) * 0.12f)).coerceAtMost(SMOOTH_SCROLL_MAX_MOMENTUM)

internal class SmoothScrollController {
    var remainingPx: Float = 0f
    private var job: Job? = null
    private var lastWheelNanos: Long = 0L
    private var lastDirection: Float = 0f
    private var streak: Int = 0

    fun enqueue(
        deltaPx: Float,
        nowNanos: Long,
        scope: CoroutineScope,
        scrollable: ScrollableState,
        onUserScroll: (() -> Unit)? = null,
    ) {
        if (deltaPx == 0f || !deltaPx.isFinite()) return
        val dir = sign(deltaPx)
        // Instant direction reversal with zero overshoot lag.
        if (lastDirection != 0f && dir != lastDirection) {
            remainingPx = 0f
            streak = 1
        } else if (nowNanos - lastWheelNanos <= SMOOTH_SCROLL_STREAK_WINDOW_NS) {
            streak = (streak + 1).coerceAtMost(6)
        } else {
            streak = 1
        }
        lastDirection = dir
        lastWheelNanos = nowNanos

        val boosted = deltaPx * wheelMomentumMultiplier(streak)
        remainingPx = (remainingPx + boosted).coerceIn(-6000f, 6000f)
        onUserScroll?.invoke()

        if (job?.isActive == true) return
        job = scope.launch {
            try {
                scrollable.scroll(MutatePriority.UserInput) {
                    var prevNanos = withFrameNanos { it }
                    val gaps = if (SCROLL_PROBE) { EDT_SAMPLER; ArrayList<Long>() } else null
                    while (abs(remainingPx) > SMOOTH_SCROLL_SETTLE_PX) {
                        val now = withFrameNanos { it }
                        gaps?.add((now - prevNanos) / 1_000_000L)
                        val dtSec = (now - prevNanos).coerceIn(1_000_000L, 50_000_000L) / 1_000_000_000f
                        prevNanos = now
                        val rem = remainingPx
                        val step = smoothScrollStep(rem, dtSec)
                        val consumed = scrollBy(step)
                        remainingPx -= step
                        // Stop cleanly at scroll boundaries so reversing direction responds on the very first frame.
                        if (abs(consumed) < 0.1f && abs(step) > 0.5f) {
                            remainingPx = 0f
                            break
                        }
                    }
                    if (gaps != null && gaps.isNotEmpty()) {
                        val sorted = gaps.sorted()
                        System.err.println("RIFF_SCROLL_FRAMES n=${sorted.size} p50=${sorted[sorted.size / 2]} " +
                            "p95=${sorted[(sorted.size * 95 / 100).coerceAtMost(sorted.size - 1)]} max=${sorted.last()} " +
                            "over20=${sorted.count { it > 20 }} over34=${sorted.count { it > 34 }}")
                    }
                    if (abs(remainingPx) <= SMOOTH_SCROLL_SETTLE_PX && remainingPx != 0f) {
                        scrollBy(remainingPx)
                        remainingPx = 0f
                    }
                }
            } catch (cancel: CancellationException) {
                remainingPx = 0f
                throw cancel
            } finally {
                if (abs(remainingPx) <= SMOOTH_SCROLL_SETTLE_PX) remainingPx = 0f
                job = null
            }
        }
    }

    fun cancel() {
        remainingPx = 0f
        job?.cancel()
        job = null
    }
}

private fun wheelDeltaToPixels(
    rawDelta: Float,
    event: PointerEvent,
    lineHeightPx: Float,
    viewportPx: Float,
): Float {
    val awt = event.awtEventOrNull as? MouseWheelEvent
    if (awt?.scrollType == MouseWheelEvent.WHEEL_BLOCK_SCROLL) {
        val pagePx = if (viewportPx > 0f) viewportPx * 0.85f else lineHeightPx * 12f
        return rawDelta * pagePx
    }
    val lines = (awt?.scrollAmount ?: 3).coerceIn(1, 12)
    return rawDelta * lines * lineHeightPx
}

/**
 * Intercepts discrete mouse-wheel events on [scrollable] and drives them with a frame-synced
 * exponential-ease momentum loop (adapting cleanly to 60/120/144/240 Hz displays).
 * Continuous precision-touchpad events pass straight through 1:1 with zero added latency,
 * and reduced-motion mode falls back to standard platform scrolling.
 */
@Composable
internal fun Modifier.riffSmoothWheelScroll(
    scrollable: ScrollableState,
    horizontal: Boolean = false,
    enabled: Boolean = true,
    canScrollForward: () -> Boolean = { true },
    canScrollBackward: () -> Boolean = { true },
    onUserScroll: (() -> Unit)? = null,
): Modifier {
    val reduced = LocalMotionPolicy.current.reduced
    val scope = rememberCoroutineScope()
    val controller = remember(scrollable) { SmoothScrollController() }
    val lineHeightPx = with(LocalDensity.current) { RiffScrolling.lineDistance.toPx() }
    var viewportPx by remember(scrollable) { mutableFloatStateOf(0f) }
    val latestForward by rememberUpdatedState(canScrollForward)
    val latestBackward by rememberUpdatedState(canScrollBackward)
    val latestOnUserScroll by rememberUpdatedState(onUserScroll)
    val latestReduced by rememberUpdatedState(reduced)
    DisposableEffect(controller) {
        onDispose { controller.cancel() }
    }
    if (!enabled) return this
    return this
        .onSizeChanged { size ->
            viewportPx = (if (horizontal) size.width else size.height).toFloat()
        }
        // Intercept on Initial pass so we run before LazyColumn/Scrollable's internal Main-pass 100ms wheel tween.
        .onPointerEvent(PointerEventType.Scroll, pass = PointerEventPass.Initial) { event ->
            val change = event.changes.firstOrNull() ?: return@onPointerEvent
            if (change.isConsumed) return@onPointerEvent
            val shift = event.keyboardModifiers.isShiftPressed
            val rawDelta = if (horizontal) {
                if (shift && change.scrollDelta.y != 0f) change.scrollDelta.y
                else change.scrollDelta.x
            } else {
                if (shift) 0f else change.scrollDelta.y
            }
            if (rawDelta == 0f || WheelClaim.held) return@onPointerEvent
            val awt = event.awtEventOrNull as? MouseWheelEvent
            if (latestReduced) {
                // In reduced-motion mode, only translate Shift+vertical-wheel into direct horizontal shelf scrolls.
                if (horizontal && shift && change.scrollDelta.y != 0f) {
                    val deltaPx = wheelDeltaToPixels(rawDelta, event, lineHeightPx, viewportPx)
                    event.changes.forEach { it.consume() }
                    scope.launch { scrollable.scroll(MutatePriority.UserInput) { scrollBy(deltaPx) } }
                }
                return@onPointerEvent
            }
            if (!isDiscreteWheelEvent(awt?.preciseWheelRotation)) return@onPointerEvent
            val canMove = if (rawDelta > 0f) latestForward() else latestBackward()
            if (!canMove && controller.remainingPx == 0f) return@onPointerEvent
            val deltaPx = wheelDeltaToPixels(rawDelta, event, lineHeightPx, viewportPx)
            event.changes.forEach { it.consume() }
            controller.enqueue(deltaPx, System.nanoTime(), scope, scrollable, latestOnUserScroll)
        }
}

/**
 * Desktop list G1 (23 December 2026): a page takes the wheel before anything on it, so a control that wants the wheel for
 * itself while the pointer is over it says so with [claimWheel]. Ordinary sliders do not: the page scrolls past them.
 */
internal object WheelClaim {
    private val holders = HashSet<Any>()
    val held: Boolean get() = holders.isNotEmpty()
    fun take(holder: Any) { holders += holder }
    fun release(holder: Any) { holders -= holder }
}

@Composable
internal fun Modifier.claimWheel(): Modifier {
    val holder = remember { Any() }
    DisposableEffect(holder) { onDispose { WheelClaim.release(holder) } }
    return onPointerEvent(PointerEventType.Enter) { WheelClaim.take(holder) }
        .onPointerEvent(PointerEventType.Exit) { WheelClaim.release(holder) }
}
