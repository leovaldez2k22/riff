package com.musicglass.personal

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

/*
 * Phase 8.1: the window adapter. Menus, dialogs, sheets and the selection bar are windows of their own, so Kyant's
 * LayerBackdrop, which lines its layer up by positions in one window, cannot place the app beneath them. This Backdrop
 * keeps Riff's FrostedBackdrop as the source (its owner, its recording only while read, its refresh from the app's
 * window) and lines it up by screen positions instead; Kyant's own effects draw the glass.
 */

/**
 * The app's window, recorded by [frostedBackdropSource], as a Kyant [Backdrop] for a piece of glass in another window.
 * [frame] is read while drawing, so the popup draws again when the app's window does (bug 11, 29 Oct). Pop-outs pass no
 * layerBlock (they never scale their glass), so none is applied to the source.
 */
internal class ScreenBackdrop(private val source: FrostedBackdrop, private val frame: () -> Int) : Backdrop {
    override val isCoordinatesDependent: Boolean get() = true

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        frame()
        val at = coordinates?.takeIf { it.isAttached } ?: return
        val offset = screenOffset(source.origin, at.positionOnScreen())
        translate(offset.x, offset.y) { drawLayer(source.layer) }
    }
}

/** Where the source's top left sits in the glass's own drawing: the two screen positions apart. */
internal fun screenOffset(source: Offset, glass: Offset): Offset = source - glass

/**
 * A pop-out panel in Kyant glass over the app beneath it: the owner's frosted blur ([intensity], as before), the bend
 * of the Glass intensity setting with the colour fringe always on (Frost quality, Android 12: no bend), Kyant's
 * highlight, then Riff's neutral grey tint, sheen and hairline rim so menus stay readable over bright covers.
 */
@Composable internal fun Modifier.kyantPopupGlass(source: ScreenBackdrop, cornerRadius: Dp, intensity: Float, style: GlassStyle): Modifier {
    val look = kyantGlassLook(style.intensity, style.frosted, style.frostedIntensity)
    val bends = style.quality != GlassQuality.Frost
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val canvas = remember { CanvasProbe() }
    val fresh = rememberFreshGlass(source, RiffMenu.blur * intensity.coerceIn(0f, 1.5f))
    return probeCanvas(canvas).drawBackdrop(fresh ?: source, shape = { shape }, highlight = { canvas.highlight(Highlight.Default) }, shadow = null,
        effects = {
            if (fresh == null) { vibrancy(); blur(RiffMenu.blur.toPx() * intensity.coerceIn(0f, 1.5f)) }
            if (bends) {
                val lens = kyantProofLens(look.heightDp.dp.toPx(), look.amountDp.dp.toPx(), size.width, size.height)
                lens(lens.first, lens.second, chromaticAberration = true)
            }
        },
        onDrawSurface = {
            drawRect(RiffMenu.tint.copy(alpha = RiffMenu.tintAlpha))
            drawRect(Brush.linearGradient(listOf(White.copy(alpha = .04f + .08f * intensity.coerceIn(0f, 1.5f)), Color.Transparent)))
            val rim = RiffMenu.rimWidth.toPx()
            val corner = (cornerRadius.toPx() - rim / 2).coerceAtLeast(0f)
            drawRoundRect(RiffMenu.rim, Offset(rim / 2, rim / 2), Size(size.width - rim, size.height - rim), CornerRadius(corner), style = Stroke(rim))
        })
}
