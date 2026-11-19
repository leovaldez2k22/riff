package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

/**
 * Recovery R4.2: the one glass family every surface uses. The role decides the lens, blur, tint, rim and corner (see
 * [RiffGlassRoles]); the user's quality decides how much of it is drawn:
 *
 * - Full: bend with the colour fringe, vibrancy, blur and Kyant's highlight.
 * - Frost (and Reduced): no lens; blur and tint stay.
 * - Solid: an opaque surface with the same rim and corner, and no Kyant reader at all.
 *
 * When there is no Kyant backdrop (a surface outside the shell, such as a bare test), it falls back to Solid.
 *
 * Faces are drawn ABOVE the glass by the caller: this modifier only paints the glass, so nothing of the surface itself
 * is inside the layer the lens bends (the phone's chip rule, ae82ee2).
 */
@Composable
internal fun Modifier.riffGlass(role: RiffGlassRole, shape: Shape = RiffGlassRoles.shape(role), tint: Color? = null,
    readPage: Boolean = false): Modifier {
    val style = LocalGlassStyle.current
    val spec = RiffGlassRoles.of(role)
    val backdrop = LocalRiffBackdrop.current
    val density = LocalDensity.current.density
    // A pop-up bends the page under it, not the shell artwork: it reads the stage's layer when there is one.
    val readsPage = (role == RiffGlassRole.Popup || readPage) && backdrop?.page != null
    val layer = if (readsPage) backdrop!!.page else backdrop?.kyant
    if (style.quality == GlassQuality.Solid || backdrop == null || layer == null) {
        // A caller's tint still shows at Solid (a selected chip stays white with dark text); otherwise the role's solid.
        val fill = tint ?: spec.solid
        return this.clip(shape).background(fill, shape)
    }
    DisposableEffect(backdrop, readsPage) {
        if (readsPage) backdrop.pageReaders++ else backdrop.kyantReaders++
        onDispose { if (readsPage) backdrop.pageReaders-- else backdrop.kyantReaders-- }
    }
    val lensSpec = glassLensFor(role, style)
    val blurDp = glassBlurFor(role, style)
    val overlay = tint ?: spec.tint?.copy(alpha = spec.tintAlpha)
    // Start a fresh drawing modifier: using the extension receiver here repeats its padding/size chain.
    val glass = Modifier.drawBackdrop(layer, shape = { shape }, highlight = { Highlight.Default }, effects = {
        vibrancy()
        blur(blurDp * density)
        lensSpec?.let { (height, amount) ->
            val fitted = kyantProofLens(height * density, amount * density, size.width, size.height)
            lens(fitted.first, fitted.second, chromaticAberration = true)
        }
    })
    val tinted = if (overlay != null) glass.background(overlay, shape) else glass
    return this.clip(shape).then(tinted)
}

/**
 * A glass surface with children: the glass, then the content on top of it. Use this whenever the glass has faces; the
 * caller never needs to know which role's effects are behind it.
 */
@Composable
internal fun RiffGlassSurface(role: RiffGlassRole, modifier: Modifier = Modifier, shape: Shape = RiffGlassRoles.shape(role),
    tint: Color? = null, readPage: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.riffGlass(role, shape, tint, readPage), content = content)
}

/** A full-size glass surface, for a pop-up host that covers the window. */
@Composable
internal fun RiffGlassSurfaceFill(role: RiffGlassRole, modifier: Modifier = Modifier, tint: Color? = null,
    content: @Composable BoxScope.() -> Unit) {
    RiffGlassSurface(role, modifier.fillMaxSize(), tint = tint, content = content)
}
