package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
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
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

private val LIGHTWEIGHT_GLASS_ROLES = setOf(
    RiffGlassRole.Card,
    RiffGlassRole.Chip,
    RiffGlassRole.Pill,
    RiffGlassRole.Field,
    RiffGlassRole.Control,
)

private val GLASS_HIGHLIGHT_PROVIDER: () -> Highlight = { Highlight.Default }
private val DOCK_POPUP_SHADOW_PROVIDER: () -> Shadow = { Shadow(radius = RiffGlassShadows.dockRadius, color = RiffGlassShadows.dockColor) }
private val CONTROL_SHADOW_PROVIDER: () -> Shadow = { Shadow(radius = RiffGlassShadows.controlRadius, color = RiffGlassShadows.controlColor) }
private val CARD_INNER_SHADOW_PROVIDER: () -> InnerShadow = { InnerShadow(radius = RiffGlassShadows.cardInnerRadius, alpha = RiffGlassShadows.cardInnerAlpha) }

/**
 * Lag fix #8: under Frost / Reduced, high-count cards, chips, pills, fields and controls use lightweight
 * tinted + rimmed surfaces instead of per-node backdrop blur/lens shaders. Dock, Popup and Chrome keep backdrop glass.
 */
internal fun usesLightweightGlass(role: RiffGlassRole, quality: GlassQuality): Boolean =
    (quality == GlassQuality.Frost || quality == GlassQuality.Reduced) && role in LIGHTWEIGHT_GLASS_ROLES

/**
 * UI-16: the liquid switch/slider thumb keeps Kyant's lens only at Full. Frost and Reduced draw the cheap tinted face
 * instead; Solid keeps its opaque white thumb. Never changes Full's Kyant 2.0.1 drawing (D18).
 */
internal fun liquidThumbUsesKyant(quality: GlassQuality): Boolean =
    quality != GlassQuality.Solid && !usesLightweightGlass(RiffGlassRole.Control, quality)

/**
 * The lightweight tinted + rimmed face of a glass role: the same fill, rim width and corner as [riffGlass] at Frost /
 * Reduced, with no Kyant reader and no per-frame shader. [tint] keeps a thumb's white face where the caller needs it.
 */
@Composable
internal fun Modifier.riffLightweightGlass(role: RiffGlassRole, shape: Shape = RiffGlassRoles.shape(role),
    tint: Color? = null): Modifier {
    val spec = RiffGlassRoles.of(role)
    val fill = tint ?: RiffGlassRoles.lightweightFill(spec)
    return this.clip(shape).background(fill, shape).border(spec.rimWidth, spec.rim, shape)
}

/**
 * Recovery R4.2: the one glass family every surface uses. The role decides the lens, blur, tint, rim and corner (see
 * [RiffGlassRoles]); the user's quality decides how much of it is drawn:
 *
 * - Full: bend with the colour fringe, vibrancy, blur and Kyant's highlight on every role.
 * - Frost (and Reduced): backdrop blur on Dock, Popup and Chrome (only Popup records the live page); lightweight
 *   tinted + rimmed surfaces on high-count Cards, Chips, Pills, Fields and Controls.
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
    if (usesLightweightGlass(role, style.quality)) return this.riffLightweightGlass(role, shape, tint)
    // At Full, any floating surface with readPage=true bends the live page; at Frost/Reduced only Popup records the
    // live page so scrolling/hovering the main stage does not re-record a full-window offscreen layer every frame.
    val allowPageRead = role == RiffGlassRole.Popup || (readPage && style.quality == GlassQuality.Full)
    val page = backdrop?.page
    val readsPage = allowPageRead && page != null
    // Owner, 20 November 2026 ("make sure the background updates"): glass over the page bends the live page AND the
    // window's background under it, both re-recorded every frame, so scrolling content and a new song's colour move
    // through the glass. It used to read one layer or the other, so a pop-up lost the background and the sidebar the page.
    val shell = backdrop?.kyant
    val both = readsPage && shell != null
    // Glass inside a page bends what the page draws right behind it (its cover, colour or photo) over the shell.
    val surfaces = if (readsPage) null else LocalSurfaceBackdrops.current?.parts?.filter { it.kyant != null }?.takeIf { it.isNotEmpty() }
    val surfaceLayers = remember(shell, surfaces) {
        surfaces?.let { (listOfNotNull(shell) + it.map { part -> part.kyant!! }).toTypedArray() } }
    val combined = when {
        both -> com.kyant.backdrop.backdrops.rememberCombinedBackdrop(shell, page)
        surfaceLayers != null -> com.kyant.backdrop.backdrops.rememberCombinedBackdrop(*surfaceLayers)
        else -> null
    }
    val layer: com.kyant.backdrop.Backdrop? = combined ?: if (readsPage) page else shell
    if (style.quality == GlassQuality.Solid || backdrop == null || layer == null) {
        // A caller's tint still shows at Solid (a selected chip stays white with dark text); otherwise the role's solid.
        val fill = tint ?: spec.solid
        return this.clip(shape).background(fill, shape)
    }
    DisposableEffect(backdrop, readsPage, both, surfaces) {
        if (readsPage) backdrop.pageReaders++
        if (!readsPage || both) backdrop.kyantReaders++
        surfaces?.forEach { it.kyantReaders++ }
        onDispose {
            if (readsPage) backdrop.pageReaders--; if (!readsPage || both) backdrop.kyantReaders--
            surfaces?.forEach { it.kyantReaders-- }
        }
    }
    val lensSpec = glassLensFor(role, style)
    val blurDp = glassBlurFor(role, style)
    val overlay = tint ?: spec.tint?.copy(alpha = spec.tintAlpha)
    val shapeProvider = remember(shape) { { shape } }
    val shadowProvider = when (role) {
        RiffGlassRole.Popup, RiffGlassRole.Dock -> DOCK_POPUP_SHADOW_PROVIDER
        RiffGlassRole.Control -> CONTROL_SHADOW_PROVIDER
        else -> null
    }
    val innerShadowProvider = when (role) {
        RiffGlassRole.Card, RiffGlassRole.Chip, RiffGlassRole.Control -> CARD_INNER_SHADOW_PROVIDER
        else -> null
    }
    // Track 13 perf: high-count roles (Card, Chip, Pill, Field, Control) reading only the already-smooth shell
    // gradient skip the redundant multi-pass Gaussian blur (which cost ~80% of frame time across Settings, Home,
    // Search and Library) while keeping Kyant's vibrancy, lens refraction, specular highlight, and inner depth shadow.
    // Dock, Popup, Chrome, and any surface reading the live page or artwork stripes (surfaces != null) keep full blur.
    val skipRedundantShellBlur = role in LIGHTWEIGHT_GLASS_ROLES && !readsPage && surfaces == null
    // Start a fresh drawing modifier: using the extension receiver here repeats its padding/size chain.
    val glass = Modifier.drawBackdrop(
        backdrop = layer,
        shape = shapeProvider,
        highlight = GLASS_HIGHLIGHT_PROVIDER,
        shadow = shadowProvider,
        innerShadow = innerShadowProvider,
        effects = {
            vibrancy()
            if (!skipRedundantShellBlur) blur(blurDp * density)
            lensSpec?.let { (height, amount) ->
                val fitted = kyantProofLens(height * density, amount * density, size.width, size.height)
                lens(fitted.first, fitted.second, depthEffect = true, chromaticAberration = !skipRedundantShellBlur)
            }
        },
    )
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
