package com.musicglass.personal

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.ViewTreeObserver
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.kyant.backdrop.Backdrop
import kotlin.math.ceil

/*
 * 0.46.0 item 14: glass on Android 12 and 12L (API 31 and 32).
 *
 * These two keep the blurred picture of a layer and use it again until the blur effect itself is another object; that the
 * layer was drawn anew does not count (shown by StaleGlassDeviceTest: red glass stayed over a blue page, even when the layer
 * was recorded again before every frame; Android 16 passes). Kyant keeps its layer to itself, so on these two versions Riff
 * blurs the page in a layer of its own and hands Kyant the finished picture: its shape, highlight and shadow stay as they are.
 */

@ChecksSdkIntAtLeast(api = 31)
internal fun glassKeepsOldPage(sdk: Int): Boolean = sdk == 31 || sdk == 32

/** [source] blurred by [blur] with Kyant's vibrancy, new for every frame the window draws; null where Android needs no help. */
@Composable internal fun rememberFreshGlass(source: Backdrop, blur: Dp): Backdrop? {
    if (!glassKeepsOldPage(Build.VERSION.SDK_INT)) return null
    val layer = rememberGraphicsLayer()
    val fresh = remember(source, layer, blur) { FreshGlass(source, layer, blur) }
    val view = LocalView.current
    DisposableEffect(fresh, view) {
        // Only when the window draws a frame anyway: a still screen draws none, so this costs nothing at rest.
        val listener = ViewTreeObserver.OnPreDrawListener { fresh.turn(); fresh.read(); true }
        view.viewTreeObserver.addOnPreDrawListener(listener)
        onDispose { if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(listener) }
    }
    return fresh
}

@RequiresApi(31)
private class FreshGlass(private val source: Backdrop, private val layer: GraphicsLayer, private val blur: Dp) : Backdrop {
    override val isCoordinatesDependent: Boolean get() = source.isCoordinatesDependent
    private var at: LayoutCoordinates? = null
    private var block: (GraphicsLayerScope.() -> Unit)? = null
    private var density: Density? = null
    private var area = IntSize.Zero
    private var reach = 0
    private var effects: List<androidx.compose.ui.graphics.RenderEffect> = emptyList()
    private var turn = 0

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        val radius = blur.toPx()
        if (effects.isEmpty() || this@FreshGlass.density != Density(this.density, fontScale)) effects = blurPair(radius)
        this@FreshGlass.density = Density(this.density, fontScale)
        at = coordinates; block = layerBlock
        reach = ceil(radius).toInt() + 1
        area = IntSize(ceil(size.width).toInt() + 2 * reach, ceil(size.height).toInt() + 2 * reach)
        read()
        translate(-reach.toFloat(), -reach.toFloat()) { drawLayer(layer) }
    }

    /**
     * The next frame's effect, not the one of the frame before. Once a frame, before it draws: a piece that is itself drawn
     * in that frame reads the page a second time, and turning then as well came back to the old effect and the old page.
     */
    fun turn() { turn = 1 - turn }

    /** The page as it is now. */
    fun read() {
        val scale = density ?: return
        if (area == IntSize.Zero || effects.isEmpty()) return
        if (at?.isAttached == false) return
        layer.renderEffect = effects[turn]
        layer.record(scale, LayoutDirection.Ltr, area) {
            translate(reach.toFloat(), reach.toFloat()) { with(source) { drawBackdrop(scale, at, block) } }
        }
    }

    /** Two effects of the same look: Android only asks whether it is the same object, so a radius a hundredth of a pixel apart will do. */
    private fun blurPair(radius: Float): List<androidx.compose.ui.graphics.RenderEffect> {
        // Kyant's vibrancy: saturation 1.5 with its own luminance weights.
        val s = 1.5f; val r = .213f * (1 - s); val g = .715f * (1 - s); val b = .072f * (1 - s)
        val vivid = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(floatArrayOf(
            r + s, g, b, 0f, 0f, r, g + s, b, 0f, 0f, r, g, b + s, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        return listOf(0f, .01f).map {
            (if (radius <= 0f) RenderEffect.createOffsetEffect(it, 0f, vivid)
            else RenderEffect.createBlurEffect(radius + it, radius + it, vivid, Shader.TileMode.CLAMP)).asComposeRenderEffect()
        }
    }
}
