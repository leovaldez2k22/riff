package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt

private val RAIL_TABS: List<Pair<RailSection, WorkspaceRoute>> = listOf(
    RailSection.Home to WorkspaceRoute.Home,
    RailSection.Podcasts to WorkspaceRoute.Podcasts,
    RailSection.Radio to WorkspaceRoute.Radio,
    RailSection.Library to WorkspaceRoute.Library,
)

/**
 * Redesign v2 (T1.4, LOCKED.md Shell, shell.css .rail & .searchbtn):
 * Vertically centred floating glass rail (Home, Podcasts, Radio, Library) lifted 42 dp above centre,
 * with the separate 76 dp round glass Search button underneath.
 */
@Composable
internal fun RiffRailAndSearch(
    activeSection: RailSection?,
    onNavigate: (WorkspaceRoute) -> Unit,
    modifier: Modifier = Modifier,
    readsPage: Boolean = true,
    requestStartFocus: Boolean = true,
) {
    recompositionProbe("sidebar")
    val firstEntryFocus = remember { FocusRequester() }
    LaunchedEffect(requestStartFocus) {
        if (!requestStartFocus) return@LaunchedEffect
        withFrameNanos {}
        runCatching { firstEntryFocus.requestFocus() }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = maxHeight < RiffRedesignShell.searchButtonCompactThreshold
        val railTop = if (compact) {
            val totalHeight = RiffRedesignShell.railHeight + RiffRedesignShell.searchButtonCompactGap + RiffRedesignShell.searchButtonSize
            ((maxHeight - totalHeight) / 2).coerceAtLeast(RiffRedesignShell.topRowMarginTop)
        } else {
            ((maxHeight - RiffRedesignShell.railHeight) / 2 - RiffRedesignShell.railLift)
                .coerceAtLeast(RiffRedesignShell.topRowMarginTop)
        }
        val searchTop = if (compact) {
            railTop + RiffRedesignShell.railHeight + RiffRedesignShell.searchButtonCompactGap
        } else {
            maxHeight / 2 + RiffRedesignShell.searchButtonOffsetFromCenter
        }
        RiffRail(
            activeSection = activeSection,
            onNavigate = onNavigate,
            modifier = Modifier.offset(x = RiffRedesignShell.railLeft, y = railTop),
            readsPage = readsPage,
            firstEntryFocus = firstEntryFocus,
        )
        RiffSearchButton(
            selected = activeSection == RailSection.Search,
            onClick = { onNavigate(WorkspaceRoute.Search) },
            modifier = Modifier.offset(x = RiffRedesignShell.railLeft, y = searchTop),
            readsPage = readsPage,
        )
    }
}

/**
 * Floating 76 dp vertical glass rail (`shell.css .rail`).
 * The chosen tab sits on a lighter glass lens with a 1 px top highlight and pink icon + label.
 */
@Composable
internal fun RiffRail(
    activeSection: RailSection?,
    onNavigate: (WorkspaceRoute) -> Unit,
    modifier: Modifier = Modifier,
    readsPage: Boolean = true,
    firstEntryFocus: FocusRequester? = null,
) {
    val railShape = RoundedCornerShape(RiffRedesignShell.railCorner)
    val selectedIndex = RAIL_TABS.indexOfFirst { it.first == activeSection }
    val tabBounds = remember { mutableStateMapOf<Int, Rect>() }
    val rimColor = Color.White.copy(alpha = RiffRedesignShell.glassRimAlpha)
    val glassTint = RiffRedesignColors.railGlass.copy(alpha = RiffRedesignShell.glassTintAlpha)

    RiffGlassSurface(
        role = RiffGlassRole.Dock,
        modifier = modifier
            .width(RiffRedesignShell.railWidth)
            .height(RiffRedesignShell.railHeight)
            .border(RiffDesktop.hairline, rimColor, railShape)
            .blockInputBehind()
            .testTag("riff_rail"),
        shape = railShape,
        tint = glassTint,
        readPage = readsPage,
    ) {
        Box(Modifier.fillMaxSize().padding(RiffRedesignShell.railPadding)) {
            if (selectedIndex >= 0) {
                val boundsList = RAIL_TABS.indices.map { tabBounds[it] ?: Rect.Zero }
                if (boundsList[selectedIndex].height > 0f) {
                    RiffRailLens(boundsList, selectedIndex)
                }
            }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.railTabGap),
            ) {
                RAIL_TABS.forEachIndexed { index, (section, route) ->
                    val isSelected = section == activeSection
                    RailTab(
                        route = route,
                        selected = isSelected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RiffRedesignShell.railTabHeight)
                            .then(if (index == 0 && firstEntryFocus != null) Modifier.focusRequester(firstEntryFocus) else Modifier)
                            .onGloballyPositioned { tabBounds[index] = it.boundsInParent() },
                        onClick = { onNavigate(route) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RailTab(
    route: WorkspaceRoute,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val motion = LocalMotionPolicy.current
    val accent = LocalAccent.current
    val tabShape = RoundedCornerShape(RiffRedesignShell.railTabCorner)
    val tint by animateColorAsState(
        targetValue = if (selected) accent else RiffColors.white.copy(alpha = RiffRedesignShell.railTabInactiveAlpha),
        animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "rail tab ${route.label}",
    )
    Column(
        modifier = modifier
            .clip(tabShape)
            .riffClickable(
                role = Role.Tab,
                onClickLabel = route.label,
                hover = HoverKind.None,
                focusShape = tabShape,
                onClick = onClick,
            )
            .focusable()
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                contentDescription = route.label
            }
            .testTag("rail_tab_${route.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.railTabIconGap, Alignment.CenterVertically),
    ) {
        RiffIcon(
            icon = RiffIcons.route(route),
            tint = tint,
            modifier = Modifier.size(RiffRedesignShell.railTabIcon),
        )
        RiffText(
            text = route.label,
            style = RiffRedesignShell.railTabStyle,
            color = tint,
            tracked = false,
            maxLines = 1,
        )
    }
}

/**
 * Gliding selection lens inside [RiffRail] (`shell.css .tab.on`).
 * Reuses [tabLensStep] and [GlassMotion.settle] for liquid vertical travel and stretch.
 */
@Composable
private fun RiffRailLens(bounds: List<Rect>, selected: Int) {
    val target = bounds.getOrNull(selected) ?: return
    val motion = LocalMotionPolicy.current
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(selected, target, motion.reduced) {
        if (target == to && progress.value >= 1f) return@LaunchedEffect
        from = tabLensStep(progress.value, from, to).rect
        to = target
        if (motion.reduced) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(1f, GlassMotion.settle(motion))
        }
    }
    val shape = RoundedCornerShape(RiffRedesignShell.railTabCorner)
    val fill = Color.White.copy(alpha = RiffRedesignShell.railTabActiveFillAlpha)
    val topHighlight = Color.White.copy(alpha = RiffRedesignShell.railTabActiveTopHighlightAlpha)
    Box(
        Modifier
            .offset {
                val frame = tabLensStep(progress.value, from, to)
                IntOffset(target.left.roundToInt(), frame.rect.top.roundToInt())
            }
            .layout { measurable, _ ->
                val frame = tabLensStep(progress.value, from, to)
                val width = target.width.roundToInt().coerceAtLeast(1)
                val height = frame.rect.height.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val stretchY = TAB_LENS_STRETCH * (1f - abs(2f * progress.value - 1f))
                scaleY = 1f + stretchY
                scaleX = 1f - stretchY / 4f
            }
            .clip(shape)
            .background(fill, shape)
            .drawBehind {
                val stroke = RiffDesktop.hairline.toPx()
                drawLine(
                    color = topHighlight,
                    start = Offset(0f, stroke / 2f),
                    end = Offset(size.width, stroke / 2f),
                    strokeWidth = stroke,
                )
            }
            .testTag("rail_lens"),
    )
}

/**
 * Separate 76 dp round glass Search button below the rail (`shell.css .searchbtn`).
 * Lights up (pink icon, white 20 % fill) when Search or a Search-launched page is open.
 */
@Composable
internal fun RiffSearchButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    readsPage: Boolean = true,
) {
    val motion = LocalMotionPolicy.current
    val accent = LocalAccent.current
    val tint by animateColorAsState(
        targetValue = if (selected) accent else RiffColors.white,
        animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "rail search icon",
    )
    val rimColor = Color.White.copy(alpha = RiffRedesignShell.glassRimAlpha)
    val glassTint = RiffRedesignColors.railGlass.copy(alpha = RiffRedesignShell.glassTintAlpha)
    val activeOverlay = Color.White.copy(alpha = RiffRedesignShell.searchButtonActiveFillAlpha)

    // Place positioning modifier outside RiffTooltip so TooltipArea anchors to the button itself rather than (0, 0).
    Box(modifier) {
        RiffTooltip("Search", "Ctrl+K") {
            RiffGlassSurface(
                role = RiffGlassRole.Dock,
                modifier = Modifier
                    .size(RiffRedesignShell.searchButtonSize)
                    .border(RiffDesktop.hairline, rimColor, CircleShape)
                    .blockInputBehind()
                    .riffClickable(
                        role = Role.Button,
                        label = "Search",
                        hover = HoverKind.None,
                        focusShape = CircleShape,
                        onClick = onClick,
                    )
                    .focusable()
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        this.selected = selected
                        contentDescription = "Search"
                    }
                    .testTag("rail_search"),
                shape = CircleShape,
                tint = glassTint,
                readPage = readsPage,
            ) {
                if (selected) {
                    Box(Modifier.matchParentSize().background(activeOverlay, CircleShape))
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    RiffIcon(
                        icon = RiffIcons.Search,
                        tint = tint,
                        modifier = Modifier.size(RiffRedesignShell.searchButtonIcon),
                    )
                }
            }
        }
    }
}
