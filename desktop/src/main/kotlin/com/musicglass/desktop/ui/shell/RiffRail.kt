package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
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
import androidx.compose.ui.unit.dp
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
    requestStartFocus: Boolean = true,
) {
    recompositionProbe("sidebar")
    var dropped by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    val firstEntryFocus = remember { FocusRequester() }
    val input = androidx.compose.ui.platform.LocalInputModeManager.current
    LaunchedEffect(requestStartFocus) {
        if (!requestStartFocus) return@LaunchedEffect
        withFrameNanos {}
        runCatching { firstEntryFocus.requestFocus() }
        // The keyboard starts at Home, but Riff opened with a ring round it before anyone had touched a key. The first key brings the ring.
        input.requestInputMode(androidx.compose.ui.input.InputMode.Touch)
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
            onDropSongs = { dropped = it },
            modifier = Modifier.offset(x = RiffRedesignShell.railLeft, y = railTop),
            firstEntryFocus = firstEntryFocus,
        )
        RiffSearchButton(
            selected = activeSection == RailSection.Search,
            onClick = { onNavigate(WorkspaceRoute.Search) },
            modifier = Modifier.offset(x = RiffRedesignShell.railLeft, y = searchTop),
        )
    }
    // Feature 34: songs dropped on Library ask for the playlist.
    if (dropped.isNotEmpty()) LocalDesktopHost.current?.let { SongsPlaylistChooser(dropped, { dropped = emptyList() }, it::dispatch) }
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
    firstEntryFocus: FocusRequester? = null,
    onDropSongs: ((List<SongItem>) -> Unit)? = null,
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
                            .onGloballyPositioned { tabBounds[index] = it.boundsInParent() }
                            .then(if (section == RailSection.Library && onDropSongs != null) Modifier.riffSongDropTarget("Add to a playlist", onDropSongs) else Modifier),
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
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val tint by animateColorAsState(
        targetValue = when {
            selected -> accent
            hovered -> RiffColors.white
            else -> RiffColors.white.copy(alpha = RiffRedesignShell.railTabInactiveAlpha)
        },
        animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "rail tab ${route.label}",
    )
    val iconScale by animateFloatAsState(
        targetValue = when {
            motion.reduced -> 1f
            selected -> 1.10f
            hovered -> 1.05f
            else -> 1f
        },
        animationSpec = GlassMotion.settle(motion),
        label = "rail tab scale ${route.label}",
    )
    val iconLiftPx by animateFloatAsState(
        targetValue = if (!motion.reduced && (selected || hovered)) -1.25f else 0f,
        animationSpec = GlassMotion.settle(motion),
        label = "rail tab lift ${route.label}",
    )
    Column(
        modifier = modifier
            .clip(tabShape)
            .hoverable(hoverSource)
            .riffClickable(
                role = Role.Tab,
                onClickLabel = route.label,
                hover = HoverKind.None,
                focusShape = tabShape,
                onClick = onClick,
            )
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
            icon = RailIcons.forRoute(route, active = selected),
            tint = tint,
            modifier = Modifier
                .size(RiffRedesignShell.railTabIcon)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    translationY = iconLiftPx
                },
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
    // D12 (23 December 2026): the glide is only drawn; it changed the lens's layout size on every frame.
    Box(
        Modifier
            .offset { IntOffset(to.left.roundToInt(), to.top.roundToInt()) }
            .layout { measurable, _ ->
                val width = to.width.roundToInt().coerceAtLeast(1)
                val height = to.height.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val frame = tabLensStep(progress.value, from, to)
                translationY = frame.rect.center.y - to.center.y
                scaleY = (1f + frame.stretchY) * (if (to.height > 0f) frame.rect.height / to.height else 1f)
                scaleX = 1f - frame.stretchY / 4f
            }
            .railLensFill()
            .testTag("rail_lens"),
    )
}

/**
 * The lens's fill and the light line along its top, as one rounded rectangle. The line used to be cut to the lens by a clip;
 * while the lens glides it is stretched, and the graphics card had to prepare that clip anew for each kind of outline it met:
 * the first click on Library froze for 47, 50 and 37 ms (24 December 2026). Nothing here may clip.
 */
internal fun Modifier.railLensFill(): Modifier = drawWithCache {
    val stroke = RiffDesktop.hairline.toPx()
    val fill = RiffRedesignShell.railTabActiveFillAlpha
    val line = RiffRedesignShell.railTabActiveTopHighlightAlpha
    val lit = Color.White.copy(alpha = fill + line * (1f - fill))
    val plain = Color.White.copy(alpha = fill)
    // Half a pixel to either side of the line's lower edge, so a line of 1.25 pixels covers a quarter of the second one.
    val brush = Brush.verticalGradient(
        0f to lit,
        ((stroke - 0.5f) / size.height).coerceIn(0f, 1f) to lit,
        ((stroke + 0.5f) / size.height).coerceIn(0f, 1f) to plain,
        1f to plain,
    )
    val corner = CornerRadius(minOf(RiffRedesignShell.railTabCorner.toPx(), size.minDimension / 2f))
    onDrawBehind { drawRoundRect(brush, cornerRadius = corner) }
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
) {
    val motion = LocalMotionPolicy.current
    val accent = LocalAccent.current
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val tint by animateColorAsState(
        targetValue = if (selected) accent else RiffColors.white,
        animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "rail search icon",
    )
    val searchScale by animateFloatAsState(
        targetValue = when {
            motion.reduced -> 1f
            selected -> 1.08f
            hovered -> 1.06f
            else -> 1f
        },
        animationSpec = GlassMotion.settle(motion),
        label = "rail search scale",
    )
    val rimColor = Color.White.copy(alpha = RiffRedesignShell.glassRimAlpha)
    val glassTint = RiffRedesignColors.railGlass.copy(alpha = RiffRedesignShell.glassTintAlpha)
    val activeOverlay = Color.White.copy(alpha = RiffRedesignShell.searchButtonActiveFillAlpha)

    // Place positioning modifier outside RiffTooltip so TooltipArea anchors to the button itself rather than (0, 0).
    Box(modifier) {
        RiffTooltip("Search", "Ctrl+F") {
            RiffGlassSurface(
                role = RiffGlassRole.Dock,
                modifier = Modifier
                    .size(RiffRedesignShell.searchButtonSize)
                    .border(RiffDesktop.hairline, rimColor, CircleShape)
                    .hoverable(hoverSource)
                    .blockInputBehind()
                    .riffClickable(
                        role = Role.Button,
                        label = "Search",
                        hover = HoverKind.None,
                        focusShape = CircleShape,
                        onClick = onClick,
                    )
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        this.selected = selected
                        contentDescription = "Search"
                    }
                    .testTag("rail_search"),
                shape = CircleShape,
                tint = glassTint,
            ) {
                if (selected) {
                    Box(Modifier.matchParentSize().background(activeOverlay, CircleShape))
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    RiffIcon(
                        icon = RailIcons.search(active = selected),
                        tint = tint,
                        modifier = Modifier
                            .size(RiffRedesignShell.searchButtonIcon)
                            .graphicsLayer {
                                scaleX = searchScale
                                scaleY = searchScale
                            },
                    )
                }
            }
        }
    }
}

/**
 * Owner (#7): modern two-tone rounded navigation icons for [RiffRail] and [RiffSearchButton] on a 32-unit grid,
 * matching [PlayerIcons]'s soft-fill + crisp rounded-stroke language with richer filled active states.
 */
private object RailIcons {
    private const val GRID = 32f
    private val ink = SolidColor(Color.Black)

    fun forRoute(route: WorkspaceRoute, active: Boolean): ImageVector = when (route) {
        WorkspaceRoute.Home -> if (active) HomeActive else HomeIdle
        WorkspaceRoute.Podcasts -> if (active) PodcastsActive else PodcastsIdle
        WorkspaceRoute.Radio -> if (active) RadioActive else RadioIdle
        WorkspaceRoute.Library -> if (active) LibraryActive else LibraryIdle
        else -> RiffIcons.route(route)
    }

    fun search(active: Boolean): ImageVector = if (active) SearchActive else SearchIdle

    private fun twoTone(
        name: String,
        bodies: List<String> = emptyList(),
        fillAlpha: Float = 0.22f,
        strokes: List<String> = emptyList(),
        strokeWidth: Float = 2.2f,
        accents: List<String> = emptyList(),
        accentWidth: Float = 2.0f,
        solids: List<String> = emptyList(),
    ): ImageVector = ImageVector.Builder("Rail.$name", RiffRedesignShell.railTabIcon, RiffRedesignShell.railTabIcon, GRID, GRID).apply {
        fun nodes(path: String) = PathParser().parsePathString(path).toNodes()
        bodies.forEach { path ->
            addPath(nodes(path), fill = ink, fillAlpha = fillAlpha)
            addPath(nodes(path), stroke = ink, strokeLineWidth = strokeWidth, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        strokes.forEach { path ->
            addPath(nodes(path), stroke = ink, strokeLineWidth = strokeWidth, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        accents.forEach { path ->
            addPath(nodes(path), stroke = ink, strokeLineWidth = accentWidth, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        solids.forEach { path ->
            addPath(nodes(path), fill = ink)
        }
    }.build()

    // Soft-arch modern house with an inner doorway pill.
    private const val HOME_SHELL = "M5.5 13.8L14.2 6.2a2.7 2.7 0 0 1 3.6 0l8.7 7.6c.7.6 1 1.4 1 2.3v8.1a3.3 3.3 0 0 1-3.3 3.3H7.8a3.3 3.3 0 0 1-3.3-3.3v-8.1c0-.9.4-1.7 1-2.3z"
    private const val HOME_ARCH = "M13.2 27.5v-5.8a2.8 2.8 0 0 1 5.6 0v5.8"
    private val HomeIdle: ImageVector by lazy {
        twoTone("HomeIdle", bodies = listOf(HOME_SHELL), fillAlpha = 0.16f, accents = listOf(HOME_ARCH))
    }
    private val HomeActive: ImageVector by lazy {
        twoTone("HomeActive", bodies = listOf(HOME_SHELL), fillAlpha = 0.42f, strokes = listOf(HOME_ARCH), strokeWidth = 2.3f)
    }

    // Studio capsule microphone with sweeping twin broadcast arcs.
    private const val POD_CAPSULE = "M16 5.5a4 4 0 0 1 4 4v5.5a4 4 0 0 1-8 0V9.5a4 4 0 0 1 4-4z"
    private val POD_CRADLE = listOf("M9.4 14.8a6.6 6.6 0 0 0 13.2 0", "M16 21.4v4.8", "M12.2 26.2h7.6")
    private val POD_WAVES_INNER = listOf("M6.4 10.6a9.8 9.8 0 0 0 0 7.2", "M25.6 10.6a9.8 9.8 0 0 1 0 7.2")
    private val POD_WAVES_OUTER = listOf("M3.8 8.6a13 13 0 0 0 0 11.2", "M28.2 8.6a13 13 0 0 1 0 11.2")
    private val PodcastsIdle: ImageVector by lazy {
        twoTone("PodcastsIdle", bodies = listOf(POD_CAPSULE), fillAlpha = 0.20f, strokes = POD_CRADLE, accents = POD_WAVES_INNER, accentWidth = 1.9f)
    }
    private val PodcastsActive: ImageVector by lazy {
        twoTone("PodcastsActive", bodies = listOf(POD_CAPSULE), fillAlpha = 0.55f, strokes = POD_CRADLE + POD_WAVES_INNER, accents = POD_WAVES_OUTER, accentWidth = 1.85f)
    }

    // Modern radial signal transmitter + concentric live broadcast waves (replaces boxy AM radio).
    private const val RADIO_CORE = "M16 12.2a3.2 3.2 0 1 1 0 6.4 3.2 3.2 0 0 1 0-6.4z"
    private val RADIO_INNER = listOf("M10.4 9.8a7.9 7.9 0 0 0 0 11.2", "M21.6 9.8a7.9 7.9 0 0 1 0 11.2")
    private val RADIO_OUTER = listOf("M6.6 6.2a13.2 13.2 0 0 0 0 18.4", "M25.4 6.2a13.2 13.2 0 0 1 0 18.4")
    private val RADIO_STEM = listOf("M16 18.6v8.2", "M12.2 26.8h7.6")
    private val RadioIdle: ImageVector by lazy {
        twoTone("RadioIdle", bodies = listOf(RADIO_CORE), fillAlpha = 0.24f, strokes = RADIO_INNER + RADIO_STEM, accents = RADIO_OUTER, accentWidth = 1.9f)
    }
    private val RadioActive: ImageVector by lazy {
        twoTone("RadioActive", solids = listOf(RADIO_CORE), strokes = RADIO_INNER + RADIO_OUTER + RADIO_STEM, strokeWidth = 2.3f)
    }

    // Layered vinyl/album card stack with a floating note.
    private const val LIB_FRONT = "M11.5 5.5h13a3 3 0 0 1 3 3v13a3 3 0 0 1-3 3h-13a3 3 0 0 1-3-3v-13a3 3 0 0 1 3-3z"
    private val LIB_BACK = listOf("M5.5 11.5v11.5a4.5 4.5 0 0 0 4.5 4.5h11.5")
    private val LIB_NOTE_STEM = listOf("M19 10.2v7.3", "M19 10.2l3.8-.9")
    private const val LIB_NOTE_HEAD = "M16.8 15.6a2.3 2.3 0 1 1 0 4.6 2.3 2.3 0 0 1 0-4.6z"
    private val LibraryIdle: ImageVector by lazy {
        twoTone("LibraryIdle", bodies = listOf(LIB_FRONT), fillAlpha = 0.16f, strokes = LIB_BACK + LIB_NOTE_STEM, solids = listOf(LIB_NOTE_HEAD))
    }
    private val LibraryActive: ImageVector by lazy {
        twoTone("LibraryActive", bodies = listOf(LIB_FRONT), fillAlpha = 0.42f, strokes = LIB_BACK + LIB_NOTE_STEM, strokeWidth = 2.3f, solids = listOf(LIB_NOTE_HEAD))
    }

    // Sculpted modern lens with subtle glass glint and tapered handle.
    private const val SEARCH_LENS = "M14.2 5.2a9 9 0 1 1 0 18 9 9 0 0 1 0-18z"
    private val SEARCH_HANDLE = listOf("M20.8 20.8l5.8 5.8")
    private val SEARCH_GLINT = listOf("M10.4 10.6a5.4 5.4 0 0 1 4.2-2.2")
    private val SearchIdle: ImageVector by lazy {
        twoTone("SearchIdle", bodies = listOf(SEARCH_LENS), fillAlpha = 0.14f, strokes = SEARCH_HANDLE, strokeWidth = 2.4f, accents = SEARCH_GLINT, accentWidth = 1.8f)
    }
    private val SearchActive: ImageVector by lazy {
        twoTone("SearchActive", bodies = listOf(SEARCH_LENS), fillAlpha = 0.36f, strokes = SEARCH_HANDLE, strokeWidth = 2.6f, accents = SEARCH_GLINT, accentWidth = 2.0f)
    }
}
