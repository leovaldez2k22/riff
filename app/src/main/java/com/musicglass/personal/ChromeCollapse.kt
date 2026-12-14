package com.musicglass.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.util.lerp
import kotlin.math.abs

/** Computed frame geometry for the morphing bottom chrome at a given [progress] in 0..1. */
internal data class ChromeCollapseGeometry(
    val leftNavWidth: Float,
    val leftNavHeight: Float,
    val searchSize: Float,
    val searchX: Float,
    val miniX: Float,
    val miniY: Float,
    val miniWidth: Float,
    val miniHeight: Float,
    val navY: Float,
    val totalHeight: Float,
    val expandedTabsAlpha: Float,
    val collapsedIconAlpha: Float,
    val skipButtonFraction: Float,
)

/** Alpha of the 4-tab row and selection pill; fades out early so labels never crowd while shrinking. */
internal fun chromeCollapseExpandedTabsAlpha(progress: Float): Float =
    1f - motionRamp(progress.coerceIn(0f, 1f), 0f, .38f)

/** Alpha of the single active-tab icon centered inside the collapsed left circular button. */
internal fun chromeCollapseIconAlpha(progress: Float): Float =
    motionRamp(progress.coerceIn(0f, 1f), .48f, .92f)

/** Width and opacity factor for the mini-player's secondary skip button as it docks inline. */
internal fun chromeCollapseSkipFraction(progress: Float): Float =
    1f - motionRamp(progress.coerceIn(0f, 1f), 0f, .45f)

/** Active destination shown inside the collapsed left nav circle (falls back to [lastMainTab] when Search is active). */
internal fun collapsedNavTabName(activeTab: String, lastMainTab: String): String =
    if (activeTab == "Search") lastMainTab.ifBlank { "Home" } else activeTab

/**
 * Pure layout interpolation between the expanded two-row chrome (`progress = 0f`) and the single compact docked row
 * (`progress = 1f`). Anchored at the bottom edge: the nav row stays fixed at the bottom while [totalHeight] shrinks
 * from `miniExpandedHeight + gap + navHeight` down to `navHeight`, letting the mini-player glide down inline between
 * the collapsed left nav circle and the right Search circle without leaving a dead touch zone above the bar.
 */
internal fun chromeCollapseLayout(
    rowWidth: Float,
    miniExpandedHeight: Float,
    navHeight: Float,
    gap: Float,
    progress: Float,
): ChromeCollapseGeometry {
    val p = progress.coerceIn(0f, 1f)
    val safeRow = rowWidth.coerceAtLeast(navHeight)
    val expandedMainWidth = (safeRow - navHeight - gap).coerceAtLeast(navHeight)
    val collapsedMiniWidth = (safeRow - navHeight * 2f - gap * 2f).coerceAtLeast(navHeight)
    val expandedTotalHeight = miniExpandedHeight + gap + navHeight
    val totalHeight = lerp(expandedTotalHeight, navHeight, p)
    val navY = (totalHeight - navHeight).coerceAtLeast(0f)
    val leftNavWidth = lerp(expandedMainWidth, navHeight, p)
    val miniX = lerp(0f, navHeight + gap, p)
    val miniWidth = lerp(safeRow, collapsedMiniWidth, p)
    val miniHeight = lerp(miniExpandedHeight, navHeight, p)
    return ChromeCollapseGeometry(
        leftNavWidth = leftNavWidth,
        leftNavHeight = navHeight,
        searchSize = navHeight,
        searchX = (safeRow - navHeight).coerceAtLeast(0f),
        miniX = miniX,
        miniY = 0f,
        miniWidth = miniWidth,
        miniHeight = miniHeight,
        navY = navY,
        totalHeight = totalHeight,
        expandedTabsAlpha = chromeCollapseExpandedTabsAlpha(p),
        collapsedIconAlpha = chromeCollapseIconAlpha(p),
        skipButtonFraction = chromeCollapseSkipFraction(p),
    )
}

/**
 * Tracks vertical scroll across the active shell screen and toggles [collapsed] once directional travel exceeds a
 * small threshold. Never consumes scroll offsets, ignores horizontal-dominant gestures (carousels), and requires
 * genuine downward content scroll to collapse while also allowing upward pull at top-of-list to expand.
 */
internal class ChromeCollapseController(
    collapseThresholdPx: Float = 120f,
    expandThresholdPx: Float = 76f,
) {
    var collapsed by mutableStateOf(false)
        private set

    var enabled: Boolean = true
        set(value) {
            field = value
            if (!value) reset()
        }

    private var collapseThreshold = collapseThresholdPx.coerceAtLeast(1f)
    private var expandThreshold = expandThresholdPx.coerceAtLeast(1f)
    private var accumulatedPx = 0f

    fun setThresholds(collapsePx: Float, expandPx: Float) {
        collapseThreshold = collapsePx.coerceAtLeast(1f)
        expandThreshold = expandPx.coerceAtLeast(1f)
    }

    fun expand() {
        collapsed = false
        accumulatedPx = 0f
    }

    fun reset() {
        collapsed = false
        accumulatedPx = 0f
    }

    /**
     * Processes one scroll delta: [consumedY] is actual scrolled content (`< 0` scrolling down, `> 0` scrolling up);
     * [unconsumedUpY] is positive upward overscroll from direct user drag at top-of-list so short lists never trap
     * the chrome collapsed.
     */
    fun onScroll(consumedX: Float, consumedY: Float, unconsumedUpY: Float = 0f) {
        if (!enabled) {
            if (collapsed) reset()
            return
        }
        val effectiveY = when {
            consumedY < -0.5f -> consumedY
            consumedY > 0.5f -> consumedY
            unconsumedUpY > 0.5f -> unconsumedUpY
            else -> return
        }
        if (abs(effectiveY) <= abs(consumedX)) return
        if (effectiveY < 0f) {
            if (accumulatedPx > 0f) accumulatedPx = 0f
            accumulatedPx += effectiveY
            if (!collapsed && -accumulatedPx >= collapseThreshold) {
                collapsed = true
                accumulatedPx = 0f
            }
        } else {
            if (accumulatedPx < 0f) accumulatedPx = 0f
            accumulatedPx += effectiveY
            if (collapsed && accumulatedPx >= expandThreshold) {
                collapsed = false
                accumulatedPx = 0f
            }
        }
    }

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            val upOverscroll = if (source == NestedScrollSource.UserInput && available.y > 0f) available.y else 0f
            onScroll(consumed.x, consumed.y, upOverscroll)
            return Offset.Zero
        }
    }
}
