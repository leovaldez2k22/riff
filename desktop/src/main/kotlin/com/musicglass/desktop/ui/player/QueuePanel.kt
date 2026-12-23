@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.*
import kotlin.math.abs

/** Edge-scroll velocity parameters in dp/second (frame-rate independent via withFrameNanos). */
private const val QUEUE_EDGE_SCROLL_MIN_DP_PER_SEC = 180f
private const val QUEUE_EDGE_SCROLL_MAX_DP_PER_SEC = 920f
private const val QUEUE_EDGE_SCROLL_OVERSHOOT_DP_PER_SEC = 360f
private const val QUEUE_EDGE_SCROLL_CAP_DP_PER_SEC = 1100f
private const val QUEUE_EDGE_SCROLL_MAX_ZONE_FRACTION = 0.25f

/**
 * Computes vertical auto-scroll velocity in px/sec when dragging a queue row near the upper or lower bounds
 * of the queue viewport. Negative scrolls upward (toward earlier items); positive scrolls downward (toward
 * later items); `0f` inside the middle dead zone.
 */
internal fun queueEdgeScrollVelocityPxPerSec(
    pointerYInViewport: Float,
    viewportHeightPx: Float,
    edgeZonePx: Float,
    density: Float,
): Float {
    if (viewportHeightPx <= 0f || edgeZonePx <= 0f || density <= 0f) return 0f
    val effectiveZone = minOf(edgeZonePx, viewportHeightPx * QUEUE_EDGE_SCROLL_MAX_ZONE_FRACTION)
    if (effectiveZone <= 0f) return 0f
    val penetration: Float
    val sign: Float
    when {
        pointerYInViewport < effectiveZone -> {
            penetration = (effectiveZone - pointerYInViewport) / effectiveZone
            sign = -1f
        }
        pointerYInViewport > viewportHeightPx - effectiveZone -> {
            penetration = (pointerYInViewport - (viewportHeightPx - effectiveZone)) / effectiveZone
            sign = 1f
        }
        else -> return 0f
    }
    val normalized = penetration.coerceIn(0f, 1f)
    val overshoot = (penetration - 1f).coerceIn(0f, 1f)
    val speedDp = (
        QUEUE_EDGE_SCROLL_MIN_DP_PER_SEC +
            (QUEUE_EDGE_SCROLL_MAX_DP_PER_SEC - QUEUE_EDGE_SCROLL_MIN_DP_PER_SEC) * normalized * normalized +
            QUEUE_EDGE_SCROLL_OVERSHOOT_DP_PER_SEC * overshoot
        ).coerceAtMost(QUEUE_EDGE_SCROLL_CAP_DP_PER_SEC)
    return sign * speedDp * density
}

/**
 * Computes the floating dragged row's top Y in viewport pixels so it stays strictly synced with the pointer
 * during active scrolling and queue mutations. Anchors pointer reference at `[0f, viewportHeightPx]` only when
 * the pointer moves outside the viewport bounds.
 */
internal fun queueDraggedRowTopPx(
    pointerYInViewport: Float,
    grabOffsetY: Float,
    viewportHeightPx: Float,
): Float {
    val anchoredPointerY = if (viewportHeightPx > 0f) {
        pointerYInViewport.coerceIn(0f, viewportHeightPx)
    } else {
        pointerYInViewport
    }
    return anchoredPointerY - grabOffsetY
}

/** A visible queue row's place in the list, in pixels. */
internal data class QueueRowPlace(val id: String, val top: Int, val height: Int)

/**
 * Resolves the drop target from the dragged row's centre in viewport coordinates against currently visible rows.
 * T6.1: each row contributes its own height, so the taller songs near the player and the compact ones further down
 * are measured as they really are. Works even when the dragged row's original slot has scrolled off-screen.
 */
internal fun queueDropTargetAtViewportY(
    draggedId: String,
    draggedCentreY: Float,
    rows: List<QueueRowPlace>,
): String? {
    if (rows.isEmpty()) return null
    val target = rows.firstOrNull { it.height > 0 && draggedCentreY >= it.top && draggedCentreY < it.top + it.height }
        ?: rows.minByOrNull { abs(it.top + it.height / 2f - draggedCentreY) }
    return target?.id?.takeIf { it != draggedId }
}
