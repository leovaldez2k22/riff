package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * Recovery R4.3 (M46, M47, M49): the one host every glass pop-up uses. It draws the `Popup` role over the page's own
 * layer, unfolds from the anchor and folds back, and can sit over a veil for dialogs. The spike (Step 3, Part 1) proved
 * Compose Desktop draws `androidx.compose.ui.window.Popup` inside the same scene, so a `LayerBackdrop` recorded from the
 * stage lines up under it directly: Path A, no screen-alignment adapter needed.
 */
internal enum class PopupPlacement { Below, Above, End, Centre }

/** Where the unfold starts, in the pop-up's own coordinates. */
internal enum class UnfoldOrigin { AnchorCentre, AnchorTopEdge, AnchorBottomEdge, AnchorEndEdge }

/**
 * At most one glass pop-up is open; a sub-menu may sit over its parent by naming the same [parent]. Opening a second one
 * closes the first, as the phone does: the newcomer dismisses whoever held the slot, then takes it.
 */
internal object RiffPopupRegistry {
    private var owner by mutableStateOf<String?>(null)
    private var ownerDismiss: (() -> Unit)? = null
    /** Whether a menu, sheet or dialog is open; what opens by itself waits for it. */
    val open: Boolean get() = owner != null
    fun claim(id: String, dismiss: () -> Unit) {
        if (owner != id) {
            ownerDismiss?.invoke()
            owner = id
            ownerDismiss = dismiss
        } else if (ownerDismiss == null) ownerDismiss = dismiss
    }
    fun release(id: String) {
        if (owner == id) { owner = null; ownerDismiss = null }
    }
}

/**
 * Where the pop-up goes, clamped like the phone's `playerMenuPosition`: 12 dp from the window's edges, flipped from
 * Below to Above when there is no room, and kept above the player bar when asked.
 */
internal fun popupOffset(anchor: Rect, window: IntSize, panel: IntSize, placement: PopupPlacement,
    margin: Int, topInset: Int, bottomInset: Int): IntOffset {
    val minX = margin
    val maxX = (window.width - panel.width - margin).coerceAtLeast(minX)
    val minY = topInset + margin
    val maxY = (window.height - bottomInset - margin - panel.height).coerceAtLeast(minY)
    val x = when (placement) {
        PopupPlacement.End -> (anchor.right - panel.width).toInt()
        PopupPlacement.Centre -> (window.width - panel.width) / 2
        else -> anchor.left.toInt()
    }.coerceIn(minX, maxX)
    val below = anchor.bottom.toInt()
    val above = (anchor.top - panel.height).toInt()
    val y = when (placement) {
        PopupPlacement.Below -> if (below <= maxY) below else above
        PopupPlacement.Above -> if (above >= minY) above else below
        PopupPlacement.Centre -> (window.height - panel.height) / 2
        PopupPlacement.End -> anchor.top.toInt()
    }
    return IntOffset(x, y.coerceIn(minY, maxY))
}

/**
 * The unfold: from a 40 dp rounded footprint around [anchor] to the full rectangle with the panel's corner, without
 * laying the rows out again (the phone's `UnfoldShape`). Returns the rectangle and the corner radius, both in pixels.
 */
internal fun unfoldRect(progress: Float, anchor: Offset, width: Float, height: Float, cornerPx: Float, radiusPx: Float): Pair<Rect, Float> {
    val p = progress.coerceIn(0f, 1f)
    val r = radiusPx.coerceAtMost(minOf(width, height) / 2)
    val x = anchor.x.coerceIn(r, (width - r).coerceAtLeast(r))
    val y = anchor.y.coerceIn(r, (height - r).coerceAtLeast(r))
    val rect = Rect((x - r) * (1 - p), (y - r) * (1 - p), (x + r) * (1 - p) + width * p, (y + r) * (1 - p) + height * p)
    return rect to (r * (1 - p) + cornerPx * p)
}

private class RiffUnfoldShape(private val progress: Float, private val anchor: Offset) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val radius = with(density) { RiffGlassRoles.unfoldFootprint.toPx() }
        val corner = with(density) { RiffMenu.corner.toPx() }
        val (rect, cornerRadius) = unfoldRect(progress, anchor, size.width, size.height, corner, radius)
        return Outline.Rounded(androidx.compose.ui.geometry.RoundRect(rect, androidx.compose.ui.geometry.CornerRadius(cornerRadius)))
    }
}

/**
 * Shows [content] in `Popup`-role glass when [expanded], unfolding from [anchor] (window coordinates; null centres it).
 * The pop-up stays composed until the fold finishes. With [veil] it is a centred dialog over a 50 % black veil instead.
 * [clearPlayerBar] keeps it above the player bar; [paneTitle] names it for accessibility; [returnFocus] takes focus back
 * on close.
 */
@Composable
internal fun RiffGlassPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchor: Rect?,
    placement: PopupPlacement = PopupPlacement.Below,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    veil: Boolean = false,
    unfoldFrom: UnfoldOrigin = UnfoldOrigin.AnchorCentre,
    clearPlayerBar: Boolean = true,
    paneTitle: String,
    /** A search drop-down keeps the text field's focus, so it does not take it from the window. */
    takeFocus: Boolean = true,
    /** A drop-down's own keys (arrows, Enter) work even if the pop-up's layer receives them. */
    keyHandler: ((KeyEvent) -> Boolean)? = null,
    returnFocus: FocusRequester? = null,
    parent: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val seed = remember { java.util.UUID.randomUUID().toString() }
    val id = parent ?: seed
    val progress = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val veilAlpha = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    // A pop-up torn down while open (its owner navigates away) must not keep the registry for ever.
    DisposableEffect(id) { onDispose { RiffPopupRegistry.release(id) } }
    LaunchedEffect(expanded, motion.reduced) {
        if (expanded) {
            RiffPopupRegistry.claim(id) { onDismissRequest() }
            visible = true
        }
        if (motion.reduced) {
            progress.snapTo(if (expanded) 1f else 0f)
            veilAlpha.snapTo(if (expanded) 1f else 0f)
        } else if (expanded) {
            // The veil and the unfold run together, so the card is never shown empty while the veil fades.
            val arrive = if (veil) GlassMotion.sheetMs else GlassMotion.menuMs
            if (veil) launch { veilAlpha.animateTo(1f, GlassMotion.timed(arrive, motion)) }
            else veilAlpha.snapTo(1f)
            progress.animateTo(1f, GlassMotion.timed(arrive, motion))
        } else {
            launch { veilAlpha.animateTo(0f, GlassMotion.leaving(GlassMotion.menuOutMs, motion)) }
            progress.animateTo(0f, GlassMotion.leaving(GlassMotion.menuOutMs, motion))
        }
        if (!expanded) {
            visible = false
            RiffPopupRegistry.release(id)
            returnFocus?.requestFocus()
        }
    }
    EscapeLayer(expanded) { onDismissRequest() }
    if (!expanded && !visible) return
    val margin = with(density) { RiffGlassRoles.popupMargin.roundToPx() }
    // Audit S6 (owner, 20 November): one usable height, from the visible 72 dp bar, both to place the panel and to cap it.
    val bottomInset = if (clearPlayerBar) with(density) { (RiffPlayerBar.footprint + RiffDesktop.panelRadius).roundToPx() } else 0
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val position = remember(anchor, placement, window, clearPlayerBar, veil, unfoldFrom, margin, bottomInset) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                popupContentSize: IntSize): IntOffset {
                // A dialog covers the window; its panel is centred inside the layer, so the layer sits at 0, 0.
                if (veil) { origin = Offset.Zero; return IntOffset.Zero }
                val at = anchor ?: Rect(anchorBounds.left.toFloat(), anchorBounds.top.toFloat(), anchorBounds.right.toFloat(), anchorBounds.bottom.toFloat())
                val offset = popupOffset(at, windowSize, popupContentSize, placement, margin, 0, bottomInset)
                origin = when (unfoldFrom) {
                    UnfoldOrigin.AnchorCentre -> Offset(at.center.x - offset.x, at.center.y - offset.y)
                    UnfoldOrigin.AnchorTopEdge -> Offset(at.center.x - offset.x, at.top - offset.y)
                    UnfoldOrigin.AnchorBottomEdge -> Offset(at.center.x - offset.x, at.bottom - offset.y)
                    UnfoldOrigin.AnchorEndEdge -> Offset(at.right - offset.x, at.center.y - offset.y)
                }
                return offset
            }
        }
    }
    // The panel is the pop-up's whole content for a menu: its own size is what the position provider measures.
    val panel: @Composable (Modifier) -> Unit = { panelModifier ->
        Box(
            panelModifier
                .width(width ?: RiffMenu.maxWidth)
                .widthIn(min = if (width == null) RiffMenu.minWidth else Dp(0f))
                .then(if (window.height > 0) Modifier.heightIn(max = with(density) { (window.height - 2 * margin - if (veil) 0 else bottomInset).coerceAtLeast(1).toDp() }) else Modifier)
                .onGloballyPositioned { panelSize = it.size }
                .semantics { this.paneTitle = paneTitle }
                .graphicsLayer {
                    shape = if (veil) RoundedCornerShape(RiffMenu.corner) else RiffUnfoldShape(progress.value, origin)
                    clip = true
                    val p = progress.value
                    if (veil) { scaleX = .94f + .06f * p; scaleY = scaleX }
                    shadowElevation = with(density) { RiffGlassRoles.popupShadow.toPx() } * p.coerceIn(0f, 1f)
                }
                .riffGlass(RiffGlassRole.Popup)
                .then(if (takeFocus) Modifier.focusRequester(focus).focusable() else Modifier)
                .onPreviewKeyEvent { event ->
                    if (keyHandler?.invoke(event) == true) true
                    else if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) { onDismissRequest(); true }
                    else false
                }
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(vertical = RiffGlassRoles.menuPadding)
                    .graphicsLayer {
                        alpha = if (veil) progress.value else motionRamp(progress.value, .18f, .85f)
                        translationY = (1 - progress.value) * with(density) { RiffMotionTokens.menuRise.toPx() }
                    },
                content = content)
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = onDismissRequest, properties = PopupProperties(focusable = takeFocus)) {
        if (veil) {
            Box(Modifier.fillMaxSize().leavesSoftly(expanded)) {
                // UI-04: the veil's alpha is read in the draw pass, so its fade repaints the scrim instead of
                // recomposing the whole pop-up (~37 full recompositions per open/close).
                Box(Modifier.matchParentSize()
                    .drawBehind { drawRect(Color.Black.copy(alpha = RiffOpacity.popupVeil * veilAlpha.value)) }
                    .clickable(remember { MutableInteractionSource() }, null) { onDismissRequest() })
                panel(modifier.align(Alignment.Center))
            }
        } else panel(modifier.leavesSoftly(expanded))
    }
    LaunchedEffect(Unit) { if (takeFocus) focus.requestFocus() }
}

/** A menu row: a 24 dp icon 20 dp from the edge, 16 dp before the words, the row 48 dp tall (or compact 36 dp / 13.5 sp). */
@Composable
internal fun RiffGlassMenuRow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    detail: String? = null, enabled: Boolean = true, reserveIcon: Boolean = false, compact: Boolean = false,
    onClick: () -> Unit) {
    val rowHeight = if (compact) RiffCompactMenu.row else RiffMenu.row
    val edgePad = if (compact) RiffCompactMenu.edge else RiffMenu.edge
    val iconSize = if (compact) RiffCompactMenu.icon else RiffMenu.icon
    val iconGap = if (compact) RiffCompactMenu.iconGap else RiffMenu.iconGap
    val textStyle = if (compact) {
        RiffMenu.text.copy(fontSize = RiffCompactMenu.fontSize, lineHeight = RiffCompactMenu.lineHeight)
    } else {
        RiffMenu.text
    }
    Row(Modifier.fillMaxWidth().height(rowHeight).clip(RoundedCornerShape(RiffDesktop.controlRadius))
        .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null,
            role = Role.Button, onClick = onClick)
        .padding(horizontal = edgePad), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(iconGap)) {
        if (icon != null) RiffIcon(icon, tint = if (enabled) RiffColors.white else RiffColors.muted,
            modifier = Modifier.size(iconSize))
        // Audit F14: single-choice menus keep the check's slot on every row, so the words never move.
        else if (reserveIcon) Spacer(Modifier.size(iconSize))
        Column(Modifier.weight(1f)) {
            // Live audit (21 November 2026): a label too long for the row ends in "…" instead of being cut mid-word.
            androidx.compose.foundation.text.BasicText(label,
                style = textStyle.copy(color = if (enabled) RiffColors.white else RiffColors.muted, platformStyle = RiffClearType), maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            detail?.let {
                androidx.compose.foundation.text.BasicText(it, style = RiffMenu.detail.copy(color = RiffColors.muted, platformStyle = RiffClearType), maxLines = 2)
            }
        }
    }
}

/** A hairline between groups, inset 16 dp from the panel's sides (the phone's `RiffMenu.dividerInset`). */
@Composable
internal fun RiffGlassMenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = RiffMenu.dividerInset, vertical = RiffDesktop.detailGap)
        .height(RiffDesktop.hairline).background(RiffMenu.dividerColor))
}

/** A menu's small title, the phone's display style at 20 sp. */
@Composable
internal fun RiffGlassMenuTitle(text: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = RiffMenu.edge, vertical = RiffDesktop.detailGap)) {
        androidx.compose.foundation.text.BasicText(text, style = RiffMenu.title.copy(color = RiffColors.white, platformStyle = RiffClearType), maxLines = 1)
    }
}
