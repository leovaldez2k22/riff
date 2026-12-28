/*
 * Adapted from Kyant0/AndroidLiquidGlass 2.0.1, catalog files components/LiquidBottomTabs.kt, components/LiquidBottomTab.kt
 * and utils/InteractiveHighlight.kt (https://github.com/Kyant0/AndroidLiquidGlass), licensed under the Apache License,
 * Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified for Riff (13 November 2026): Riff's bar (its tabs, detached Search button, selection model, haptics,
 * semantics, right to left) with Kyant's pill, bar growth, panel nudge, tinted magnified copy and interactive highlight;
 * Riff's pink for the demo's blue, dark theme only; the highlight's runtime shader is a radial gradient, and no
 * highlight is drawn on a software canvas. Solid controls and reduced motion keep Riff's own pill (ShellChrome.kt).
 */
package com.musicglass.personal

import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Kyant's bottom tabs over Riff's bar (owner, 13 Nov: the pill must behave as Kyant's does). The bar of Kyant glass grows
 * [RiffLiquidTabs.barGrow] while the pill is pressed and is nudged the way it is dragged; a hidden copy of the tabs, all
 * in Riff's pink and each magnified [RiffLiquidTabs.MAGNIFY] times about its own centre as the pill presses, is recorded
 * for the pill alone, so the chosen tab's pink is the pill's; the pill reads the page and that copy together.
 * [KyantTabMotion] moves it.
 */
@Composable internal fun KyantLiquidTabBar(model: ShellModel, height: Dp, page: RiffBackdrop, pageLayer: LayerBackdrop,
    collapseProgress: () -> Float = { 0f }, onExpandNav: () -> Unit = {}) =
    KyantLiquidTabBar(LISTEN_TABS, LISTEN_TABS.indexOfFirst { it.name == model.tab }.coerceAtLeast(0), height, page, pageLayer, { index ->
        val reset = model.selectFromTap(LISTEN_TABS[index].name, android.os.SystemClock.uptimeMillis())
        uiHaptic(if (reset) HapticCue.Confirm else HapticCue.Selection)
    }, collapseProgress = collapseProgress, onExpandNav = onExpandNav)

/** One tab of the liquid bar. [label] is asked for while it is drawn, so it follows the language. */
@Immutable internal class LiquidTab(val name: String, val icon: ImageVector, val tag: String, val chosen: ImageVector = icon, val label: () -> String)
private val LISTEN_TABS = listOf("Home", "Podcasts", "Radio", "Library", "Search").map { LiquidTab(it, NavIcons.forTab(it), "tab_${it.lowercase()}") { keyLabel(it) } }

/** The bar for any [tabs], of which the last is the round button of its own, Search. [onChoose] is given the tab's place. */
@Composable internal fun KyantLiquidTabBar(tabs: List<LiquidTab>, active: Int, height: Dp, page: RiffBackdrop, pageLayer: LayerBackdrop, onChoose: (Int) -> Unit,
    accent: Color = Pink, barTag: String = "navigation", searchTag: String = "nav_search", collapseProgress: () -> Float = { 0f }, onExpandNav: () -> Unit = {}) {
    val main = tabs.size - 1
    val choose by rememberUpdatedState(onChoose)
    val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val largeText = density.fontScale >= 1.6f
    val style = LocalGlassStyle.current
    val bends = style.quality != GlassQuality.Frost
    val motion = remember(main) { KyantTabMotion(main) }
    var tick by remember { mutableLongStateOf(0L) }
    var lastMain by remember(main) { mutableIntStateOf(0) }
    if (active < main) lastMain = active
    val latestCollapse by rememberUpdatedState(collapseProgress)
    val latestExpand by rememberUpdatedState(onExpandNav)
    val scope = rememberCoroutineScope()
    val frames = remember { arrayOfNulls<Job>(1) }
    fun animate() {
        if (frames[0]?.isActive == true) return
        frames[0] = scope.launch {
            var last = withFrameNanos { it }
            while (motion.moving) {
                withFrameNanos { now -> motion.step((now - last) / 1e9f); last = now }
                tick++
            }
        }
    }
    // Read while laying out and drawing: a bar that shrinks is not made anew for each frame of it.
    fun p() = latestCollapse().coerceIn(0f, 1f)
    fun expandedAlpha() = chromeCollapseExpandedTabsAlpha(p())
    fun collapsedAlpha() = chromeCollapseIconAlpha(p())
    val tabsShown by remember { derivedStateOf { expandedAlpha() > .01f } }
    val iconShown by remember { derivedStateOf { collapsedAlpha() > .01f } }
    val mostlyShut by remember { derivedStateOf { expandedAlpha() < .5f } }
    val tabsLayer = rememberLayerBackdrop()
    DisposableEffect(page) { page.kyantReaders++; onDispose { page.kyantReaders-- } }
    BoxWithConstraints(Modifier.fillMaxWidth().height(height).pointerInput(rightToLeft, density, height, main) {
        awaitEachGesture {
            val width = size.width.toFloat()
            fun logical(x: Float) = if (rightToLeft) width - x else x
            val down = awaitFirstDown(requireUnconsumed = false)
            if (latestCollapse() > .5f) {
                val lx = logical(down.position.x)
                val circlePx = height.toPx()
                val onLeft = lx <= circlePx
                val onSearch = lx >= width - circlePx
                if (!onLeft && !onSearch) return@awaitEachGesture
                var moved = false
                do {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (abs(change.position.x - down.position.x) > viewConfiguration.touchSlop ||
                        abs(change.position.y - down.position.y) > viewConfiguration.touchSlop) moved = true
                    if (!change.pressed) break
                } while (true)
                if (!moved) {
                    if (onLeft) {
                        uiHaptic(HapticCue.Selection)
                        latestExpand()
                    } else {
                        choose(main)
                        latestExpand()
                    }
                }
                return@awaitEachGesture
            }
            // Kyant: only the pill is dragged, and it presses the moment it is touched.
            val onPill = motion.down(logical(down.position.x)); animate()
            var x = down.position.x; var moved = false; var hover = motion.hovered()
            do {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                x = change.position.x
                if (!change.pressed) break
                if (abs(x - down.position.x) > viewConfiguration.touchSlop) moved = true
                if (onPill) {
                    motion.move(logical(x)); animate()
                    // A tick each time the pill comes over another tab.
                    val now = motion.hovered(); if (now != hover) { uiHaptic(HapticCue.Selection); hover = now }
                }
            } while (true)
            val index = when {
                onPill -> motion.up()
                !moved -> TabHitTest.indexAt(x, width, height.toPx(), RiffLiquidTabs.barGap.toPx(), rightToLeft, main)
                else -> null
            }
            animate()
            if (index != null) choose(index)
        }
    }) {
        val mainWidth = maxWidth - height - RiffLiquidTabs.barGap
        val slot = mainWidth / main
        val barWidth = with(density) { maxWidth.toPx() }
        val barHeight = with(density) { height.toPx() }
        val grow = with(density) { RiffLiquidTabs.barGrow.toPx() }
        with(density) {
            motion.layout(slot.toPx(), barWidth, barHeight, (mainWidth + RiffLiquidTabs.barGap + height / 2).toPx(), barHeight,
                RiffLiquidTabs.pillInset.toPx(), RiffLiquidTabs.panelShift.toPx(), active, false)
        }
        SideEffect { if (motion.moving) animate() }
        fun frame(): KyantTabFrame {
            tick
            val f = motion.frame()
            return if (rightToLeft) f.copy(centerX = barWidth - f.centerX, panelShift = -f.panelShift) else f
        }
        val capsule = RoundedCornerShape(height / 2)
        val copyHeight = height - RiffLiquidTabs.pillInset * 2
        val inset = with(density) { RiffLiquidTabs.pillInset.toPx() }
        // Where each piece starts physically, for its share of the glow (glow positions are in each piece's own pixels).
        val barLeft = if (rightToLeft) with(density) { (height + RiffLiquidTabs.barGap).toPx() } else 0f
        val searchLeft = if (rightToLeft) 0f else with(density) { (mainWidth + RiffLiquidTabs.barGap).toPx() }
        // The bar people see and touch: plain tabs on Kyant glass that grows while the pill is pressed, with Kyant's glow.
        Row(Modifier.fillMaxSize().graphicsLayer { translationX = frame().panelShift * expandedAlpha() }, horizontalArrangement = Arrangement.SpaceBetween) {
            Surface(shape = capsule, color = Color.Transparent, modifier = Modifier.movingWidth { lerpDp(mainWidth, height, p()) }.height(height).testTag(barTag)
                .riffGlass(GlassRole.Bar, kyant = true, kyantLayer = {
                    val s = lerp(1f, 1f + grow / size.width.coerceAtLeast(1f), frame().press * expandedAlpha()); scaleX = s; scaleY = s
                }).kyantGlow(barLeft) { frame() }) {
                Box(Modifier.fillMaxSize()) {
                    if (tabsShown) {
                        Row(Modifier.align(Alignment.CenterStart).requiredWidth(mainWidth).fillMaxHeight()
                            .graphicsLayer { alpha = expandedAlpha() }, verticalAlignment = Alignment.CenterVertically) {
                            tabs.take(main).forEachIndexed { index, tab ->
                                NavItem(tab, active == index, !largeText, Modifier.weight(1f), tinted = false, accent = accent) { choose(index) }
                            }
                        }
                    }
                    if (iconShown) {
                        Box(Modifier.fillMaxSize().testTag("nav_collapsed_expand")
                            .semantics {
                                contentDescription = string(R.string.expand_navigation_bar)
                                role = Role.Button
                                onClick { onExpandNav(); true }
                            }.graphicsLayer {
                                alpha = collapsedAlpha()
                                val s = lerp(.82f, 1f, collapsedAlpha()); scaleX = s; scaleY = s
                            }, contentAlignment = Alignment.Center) {
                            Icon(tabs[lastMain].icon, contentDescription = null,
                                tint = if (active < main) accent else White,
                                modifier = Modifier.size(RiffChromeCollapse.activeIconSize))
                        }
                    }
                }
            }
            Surface(shape = CircleShape, color = Color.Transparent, modifier = Modifier.size(height).testTag(searchTag).riffGlass(GlassRole.Button, kyant = true)
                .kyantGlow(searchLeft) { frame() }) {
                NavItem(tabs[main], active == main, false, Modifier.fillMaxSize(), tinted = mostlyShut, accent = accent) {
                    choose(main)
                    onExpandNav()
                }
            }
        }
        // Kyant's hidden copy: never seen on its own, recorded for the pill to read. As in the demo its glass is the
        // resting pill's height (56 of 64 dp there), so the popped pill, taller than the bar, bends that glass's lit top
        // and bottom edges into bands inside it; and it carries the bar's glow, so the light goes on inside the pill.
        // Of its two parts only the one the pill is on, or near, is drawn: glass that nobody reads costs as much as glass that is seen.
        fun near(left: Float, wide: Float): Boolean { val f = frame(); val reach = f.width / 2 * maxOf(f.scaleX, 1f) + barHeight / 2; val at = f.centerX - f.panelShift; return at + reach > left && at - reach < left + wide }
        val barWide = with(density) { mainWidth.toPx() }
        if (tabsShown) {
            Row(Modifier.fillMaxSize().clearAndSetSemantics {}.alpha(0f).layerBackdrop(tabsLayer).graphicsLayer { translationX = frame().panelShift },
                horizontalArrangement = Arrangement.spacedBy(RiffLiquidTabs.barGap), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(mainWidth).height(copyHeight).drawWithContent { if (near(barLeft, barWide)) drawContent() }.tabsCopyGlass(pageLayer, capsule, style, bends) { frame().press }.kyantGlow(barLeft) { frame() }) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        tabs.take(main).forEach { tab -> MagnifiedFace(tab, !largeText, accent, Modifier.weight(1f)) { frame().press } }
                    }
                }
                Box(Modifier.width(height).height(copyHeight).drawWithContent { if (near(searchLeft, barHeight)) drawContent() }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(copyHeight).tabsCopyGlass(pageLayer, CircleShape, style, bends) { frame().press }
                        .kyantGlow(searchLeft + inset) { frame() }) {
                        MagnifiedFace(tabs[main], false, accent, Modifier.fillMaxSize()) { frame().press }
                    }
                }
            }
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = expandedAlpha() }) {
                KyantBottomPill({ frame() }, pageLayer, tabsLayer, barHeight, bends)
            }
        }
    }
}

/** One tab of the hidden copy: Riff's pink, magnified about its own centre as the pill presses (Kyant's tab scale). */
@Composable private fun MagnifiedFace(tab: LiquidTab, showLabel: Boolean, accent: Color, modifier: Modifier, press: () -> Float) {
    Box(modifier.fillMaxHeight().graphicsLayer { val s = lerp(1f, RiffLiquidTabs.MAGNIFY, press()); scaleX = s; scaleY = s },
        contentAlignment = Alignment.Center) { NavFace(tab, accent, showLabel) }
}

/** Minimum frost blur radius (dp) for the bottom bar's active pill so underlying text never shows through sharp. */
internal const val BOTTOM_PILL_MIN_FROST_BLUR_DP = 16f

/** Blur radius (dp) applied beneath the active bottom-bar pill. */
internal fun bottomPillBlurDp(look: KyantGlassLook): Float = maxOf(look.blurDp, BOTTOM_PILL_MIN_FROST_BLUR_DP)

/** Frosted dark glass tint alpha and white specular sheen alpha for the active pill at [press] in 0..1. */
internal fun bottomPillSurfaceAlphas(press: Float): Pair<Float, Float> {
    val p = press.coerceIn(0f, 1f)
    return (.34f * (1f - p) + .04f * p) to (.16f * (1f - p))
}

/** The hidden copy's glass: always frosted and blurred at rest so page text never leaks unblurred through the pill. */
@Composable private fun Modifier.tabsCopyGlass(page: LayerBackdrop, shape: Shape, style: GlassStyle, bends: Boolean, press: () -> Float): Modifier {
    val look = kyantGlassLook(style.intensity, style.frosted, style.frostedIntensity)
    val canvas = remember { CanvasProbe() }
    // Without it Android 12 left the colours of an earlier page in the resting pill until the bar was touched.
    val fresh = rememberFreshGlass(page, bottomPillBlurDp(look).dp)
    return probeCanvas(canvas).drawBackdrop(fresh ?: page, shape = { shape }, highlight = { canvas.highlight(Highlight.Default.copy(alpha = press())) },
        effects = {
            val p = press()
            if (fresh == null) { vibrancy(); blur(bottomPillBlurDp(look).dp.toPx()) }
            if (p > 0.001f && bends) {
                val lens = kyantProofLens(RiffLiquidTabs.copyLens.toPx() * p, RiffLiquidTabs.copyLens.toPx() * p, size.width, size.height)
                lens(lens.first, lens.second)
            }
        },
        onDrawSurface = {
            val (frost, _) = bottomPillSurfaceAlphas(press())
            drawRect(Color.Black.copy(alpha = frost))
        })
}

/**
 * Kyant's interactive highlight on the bar while the pill is held: a faint lift of the whole bar and a soft light where
 * the pill is. A radial gradient stands in for the demo's runtime shader, so a software canvas draws it too.
 */
private fun Modifier.kyantGlow(left: Float, frame: () -> KyantTabFrame): Modifier = drawWithContent {
    val f = frame(); val p = f.glow
    if (p > 0f) {
        drawRect(White.copy(alpha = .08f * p), blendMode = BlendMode.Plus)
        // [left] is where this piece starts in the bar, so the light sits under the pill on the bar, the Search button
        // and the hidden copy alike.
        val at = Offset((f.centerX - f.panelShift - left).coerceIn(0f, size.width), size.height / 2f)
        val light = White.copy(alpha = .15f * p)
        drawRect(Brush.radialGradient(0f to light, .5f to light, 1f to Color.Transparent, center = at, radius = size.minDimension * 1.5f),
            blendMode = BlendMode.Plus)
    }
    drawContent()
}

/** Kyant's pill: a faint white pill at rest that presses out into clear glass over the page and the pink copy. */
@Composable private fun KyantBottomPill(frame: () -> KyantTabFrame, page: LayerBackdrop, tabs: LayerBackdrop, barHeight: Float, bends: Boolean) {
    val source = rememberCombinedBackdrop(page, tabs)
    val canvas = remember { CanvasProbe() }
    Box(Modifier.clearAndSetSemantics {}.layout { measurable, constraints ->
        val f = frame()
        val placeable = measurable.measure(Constraints.fixed(f.width.toInt().coerceAtLeast(1), f.height.toInt().coerceAtLeast(1)))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
    }.graphicsLayer {
        val f = frame()
        translationX = f.centerX - f.width.toInt() / 2f; translationY = barHeight / 2f - f.height.toInt() / 2f
    }.probeCanvas(canvas).drawBackdrop(
        backdrop = source,
        shape = { PILL_CAPSULE },
        effects = {
            val p = frame().press
            if (bends) lens(RiffLiquidTabs.lensHeight.toPx() * p, RiffLiquidTabs.lensAmount.toPx() * p, chromaticAberration = true)
        },
        highlight = { canvas.highlight(Highlight.Default.copy(alpha = lerp(.35f, 1f, frame().press))) },
        shadow = { Shadow(alpha = frame().press) },
        innerShadow = { val p = frame().press; InnerShadow(radius = RiffLiquidTabs.innerShadow * p, alpha = p) },
        layerBlock = { val f = frame(); scaleX = f.scaleX; scaleY = f.scaleY },
        onDrawSurface = {
            val p = frame().press
            val (_, sheen) = bottomPillSurfaceAlphas(p)
            drawRect(White.copy(alpha = sheen))
            drawRect(Color.Black.copy(alpha = .03f * p))
        }
    ))
}

private val PILL_CAPSULE = RoundedCornerShape(50)
