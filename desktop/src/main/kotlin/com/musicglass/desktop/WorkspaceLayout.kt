package com.musicglass.desktop

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Responsive desktop spatial configuration computed from available content dimensions. */
internal data class WorkspaceConstraints(
    val windowWidth: Dp,
    val windowHeight: Dp,
    val isCompactRail: Boolean,
    val sidebarWidth: Dp,
    val mainStageWidth: Dp,
    val isInspectorVisible: Boolean,
    val isNarrowInspectorOverlay: Boolean,
    val inspectorWidth: Dp,
    val mainContentMaxWidth: Dp,
    val sidebarDividerWidth: Dp = RiffDesktop.smallRadius,
    val inspectorDividerWidth: Dp = RiffDesktop.smallRadius,
    val dockHeight: Dp = RiffDesktop.dockHeight,
    val titlebarHeight: Dp = RiffDesktop.transportCompact
)

internal object WorkspaceLayoutCalculator {
    const val MIN_WINDOW_WIDTH = 800
    const val MIN_WINDOW_HEIGHT = 600
    const val MIN_MAIN_STAGE_WIDTH = 480
    const val EXPANDED_MAIN_STAGE_MIN_WIDTH = 640
    /** R4.6 (M11): the narrow rail is 72 dp, and the sidebar narrows below 900 dp or a drag to the minimum. */
    const val RAIL_WIDTH = 72
    const val NARROW_BELOW = 900
    const val SIDEBAR_DEFAULT_WIDTH = 224
    const val SIDEBAR_MIN_WIDTH = 180
    const val SIDEBAR_MAX_WIDTH = 320
    const val INSPECTOR_DEFAULT_WIDTH = 360
    const val INSPECTOR_MIN_WIDTH = 280
    const val INSPECTOR_MAX_WIDTH = 480
    const val DIVIDER_WIDTH = 8
    const val MAX_CENTER_CONTENT_WIDTH = 1280

    /**
     * Audit F5 (owner, 20 November): in a wide window the sidebar collapsed by hand keeps its divider. Any widening of
     * the rail (a drag right, an arrow key) reopens it at a usable width; a wide sidebar collapses only when the drag is
     * released at the minimum, so the divider never vanishes under the pointer mid-drag.
     */
    fun sidebarCommit(next: Dp, collapsed: Boolean): Dp =
        if (collapsed && next.value > RAIL_WIDTH) next.coerceAtLeast((SIDEBAR_MIN_WIDTH + DIVIDER_WIDTH).dp) else next
    fun sidebarPreview(next: Dp, collapsed: Boolean): Dp =
        if (collapsed) sidebarCommit(next, true) else next.coerceAtLeast((SIDEBAR_MIN_WIDTH + 1).dp)
    /** The window itself is too narrow for the sidebar; the rail then has no divider. */
    fun narrowWindow(windowWidth: Dp) = windowWidth.value < NARROW_BELOW

    fun calculate(
        windowWidth: Dp,
        windowHeight: Dp,
        desiredInspectorTab: InspectorTab,
        userSidebarWidth: Dp = SIDEBAR_DEFAULT_WIDTH.dp,
        userInspectorWidth: Dp = INSPECTOR_DEFAULT_WIDTH.dp
    ): WorkspaceConstraints {
        val widthPx = windowWidth.value
        val isCompactRail = widthPx < NARROW_BELOW || userSidebarWidth.value <= SIDEBAR_MIN_WIDTH

        val effectiveSidebarWidth = if (isCompactRail) {
            RAIL_WIDTH.dp
        } else {
            userSidebarWidth.coerceIn(SIDEBAR_MIN_WIDTH.dp, SIDEBAR_MAX_WIDTH.dp)
        }

        val sidebarDividerWidth = if (isCompactRail) RiffDesktop.zero else DIVIDER_WIDTH.dp

        // Required main stage minimum depends on window scale (640dp on >=1440dp, 480dp otherwise)
        val requiredStageMin = if (widthPx >= 1440f) EXPANDED_MAIN_STAGE_MIN_WIDTH else MIN_MAIN_STAGE_WIDTH

        // R4.9: the queue and lyrics live in the full player; the inspector column is gone for good. The tab is kept in
        // the snapshot only so old settings and saved sessions still load.
        val wantsInspector = false
        val clampedInspectorWidth = userInspectorWidth.coerceIn(INSPECTOR_MIN_WIDTH.dp, INSPECTOR_MAX_WIDTH.dp)

        // Potential main stage width including divider allocations
        val potentialStageWidth = widthPx - effectiveSidebarWidth.value - sidebarDividerWidth.value -
                (if (wantsInspector) (clampedInspectorWidth.value + DIVIDER_WIDTH) else 0f)

        // Docked inspector is allowed if the remaining stage meets or exceeds required threshold
        val canShowDockedInspector = wantsInspector && (potentialStageWidth >= requiredStageMin)

        // If inspector cannot be docked due to width constraints, activate narrow overlay sheet
        val isNarrowInspectorOverlay = wantsInspector && !canShowDockedInspector

        val actualInspectorWidth = if (canShowDockedInspector) clampedInspectorWidth else RiffDesktop.zero
        val inspectorDividerWidth = if (canShowDockedInspector) DIVIDER_WIDTH.dp else RiffDesktop.zero

        val actualMainStageWidth = (widthPx - effectiveSidebarWidth.value - sidebarDividerWidth.value -
                actualInspectorWidth.value - inspectorDividerWidth.value).coerceAtLeast(MIN_MAIN_STAGE_WIDTH.toFloat()).dp

        val contentMaxWidth = if (widthPx >= 1920f) {
            MAX_CENTER_CONTENT_WIDTH.dp
        } else {
            Dp.Unspecified
        }

        return WorkspaceConstraints(
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            isCompactRail = isCompactRail,
            sidebarWidth = effectiveSidebarWidth,
            mainStageWidth = actualMainStageWidth,
            isInspectorVisible = canShowDockedInspector,
            isNarrowInspectorOverlay = isNarrowInspectorOverlay,
            inspectorWidth = actualInspectorWidth,
            mainContentMaxWidth = contentMaxWidth,
            sidebarDividerWidth = sidebarDividerWidth,
            inspectorDividerWidth = inspectorDividerWidth
        )
    }
}
