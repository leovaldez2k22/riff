package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

/**
 * Desktop list B1 to B4 (23 December 2026): most dialogs and menus are written as `if (open) Menu(...)`, so closing one took
 * it off the screen in a single frame. What such a part last looked like is kept here for a moment and fades out where it
 * stood, so every caller closes softly without having to stay mounted, and none can be written the wrong way.
 */
internal class LeavingParts(val context: GraphicsContext) {
    class Part(val picture: GraphicsLayer, val at: Offset) { val alpha = Animatable(1f) }
    val parts = ArrayList<Part>()
    internal var stage: LeavingStage? = null
    fun leave(picture: GraphicsLayer, at: Offset, veil: Boolean) {
        val stage = stage ?: return context.releaseGraphicsLayer(picture)
        // A handful at most: a burst of menus must not pile up pictures.
        while (parts.size >= 4) finish(parts.first())
        val part = Part(picture, at)
        if (veil) parts.add(0, part) else parts += part
        stage.fadeOut(part)
    }
    fun finish(part: Part) { if (parts.remove(part)) context.releaseGraphicsLayer(part.picture) }
}

internal val LocalLeavingParts = staticCompositionLocalOf<LeavingParts?> { null }

/** Goes round the content whose menus and sheets may leave; draws what is leaving above it, and takes no clicks. */
@Composable
internal fun LeavingPartsHost(zIndex: Float = 0f, content: @Composable () -> Unit) {
    val context = LocalGraphicsContext.current
    val leaving = remember(context) { LeavingParts(context) }
    val motion = LocalMotionPolicy.current
    DisposableEffect(leaving) { onDispose { leaving.parts.toList().forEach(leaving::finish) } }
    androidx.compose.runtime.CompositionLocalProvider(LocalLeavingParts provides leaving, content = content)
    Box(Modifier.zIndex(zIndex).fillMaxSize().then(LeavingStageElement(leaving, motion)))
}

private data class LeavingStageElement(val leaving: LeavingParts, val motion: MotionPolicy) : ModifierNodeElement<LeavingStage>() {
    override fun create() = LeavingStage(leaving, motion)
    override fun update(node: LeavingStage) { node.leaving.stage = null; node.leaving = leaving; node.motion = motion; leaving.stage = node }
    override fun InspectorInfo.inspectableProperties() { name = "leavingParts" }
}

/**
 * Draws the parts that are leaving. It is told of one while the frame that takes the part away is still being made, and marks
 * itself for drawing in that same frame: built as ordinary UI it came one frame later, so every menu blinked out first.
 */
internal class LeavingStage(var leaving: LeavingParts, var motion: MotionPolicy) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var mine = Offset.Zero
    override fun onAttach() { leaving.stage = this }
    override fun onDetach() { if (leaving.stage === this) leaving.stage = null }
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) { mine = coordinates.positionInWindow() }
    fun fadeOut(part: LeavingParts.Part) {
        invalidateDraw()
        coroutineScope.launch {
            try { part.alpha.animateTo(0f, GlassMotion.leaving(GlassMotion.menuOutMs, motion)) } finally { leaving.finish(part); if (isAttached) invalidateDraw() }
        }
    }
    override fun ContentDrawScope.draw() {
        drawContent()
        for (part in leaving.parts) {
            part.picture.alpha = part.alpha.value
            translate(part.at.x - mine.x, part.at.y - mine.y) { drawLayer(part.picture) }
        }
    }
}

/** Keeps a picture of what this draws, and hands it over to fade out if this is taken away while [shown]. */
@Composable
internal fun Modifier.leavesSoftly(shown: Boolean = true, veil: Boolean = false): Modifier {
    val leaving = LocalLeavingParts.current ?: return this
    if (LocalMotionPolicy.current.reduced) return this
    val picture = remember(leaving) { leaving.context.createGraphicsLayer() }
    val at = remember { arrayOf<Offset?>(null) }
    val latest = rememberUpdatedState(shown)
    DisposableEffect(picture) {
        onDispose {
            val where = at[0]
            if (latest.value && where != null && picture.size.width > 0) leaving.leave(picture, where, veil)
            else leaving.context.releaseGraphicsLayer(picture)
        }
    }
    return onGloballyPositioned { at[0] = it.positionInWindow() }.drawWithContent {
        picture.record { this@drawWithContent.drawContent() }
        drawLayer(picture)
    }
}

/** Fades in once, growing a little from [origin] when it [grows]; for something that is only composed while it is open. */
@Composable
internal fun Modifier.arrives(origin: TransformOrigin = TransformOrigin.Center, sheet: Boolean = false, grows: Boolean = true): Modifier {
    val motion = LocalMotionPolicy.current
    val arrived = remember { Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(Unit) { arrived.animateTo(1f, GlassMotion.timed(if (sheet) GlassMotion.sheetMs else GlassMotion.menuMs, motion)) }
    return graphicsLayer {
        val p = arrived.value
        alpha = p
        if (grows && p < 1f) {
            transformOrigin = origin
            val scale = MENU_FROM_SCALE + (1f - MENU_FROM_SCALE) * p
            scaleX = scale; scaleY = scale
        }
    }
}

/** [arrives], and fades out where it stood when it is taken away. A [veil] leaves under the card it belongs to. */
@Composable
internal fun Modifier.comesAndGoes(origin: TransformOrigin = TransformOrigin.Center, sheet: Boolean = false, grows: Boolean = true,
    veil: Boolean = false): Modifier = leavesSoftly(veil = veil).arrives(origin, sheet, grows)

/** Where a menu that hangs from a button at the end of a row, or under the middle of a row, starts from. */
internal val MENU_FROM_END = TransformOrigin(1f, 0f)
internal val MENU_FROM_ROW = TransformOrigin(.5f, 0f)
private const val MENU_FROM_SCALE = .96f
