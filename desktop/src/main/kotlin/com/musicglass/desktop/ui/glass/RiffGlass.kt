package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp

private val LIGHTWEIGHT_GLASS_ROLES = setOf(
    RiffGlassRole.Card,
    RiffGlassRole.Chip,
    RiffGlassRole.Pill,
    RiffGlassRole.Field,
    RiffGlassRole.Control,
)


/**
 * Lag fix #8: under Frost / Reduced, high-count cards, chips, pills, fields and controls use lightweight
 * tinted + rimmed surfaces instead of per-node backdrop blur/lens shaders. Dock, Popup and Chrome keep backdrop glass.
 */
internal fun usesLightweightGlass(role: RiffGlassRole, quality: GlassQuality): Boolean =
    (quality == GlassQuality.Frost || quality == GlassQuality.Reduced) && role in LIGHTWEIGHT_GLASS_ROLES

/**
 * UI-16: the liquid switch/slider thumb's Kyant lens. Owner, 10 December 2026: no glass on desktop, so never; Solid
 * keeps its opaque white thumb and every other quality the cheap tinted face.
 */
@Suppress("UNUSED_PARAMETER")
internal fun liquidThumbUsesKyant(quality: GlassQuality): Boolean = false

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
 * The playing cover's colour, animated, for the opaque surfaces. Read only while drawing, so a new song repaints the
 * surfaces without recomposing them. Null outside the window (tests, the tray), where surfaces stay neutral.
 */
internal val LocalSurfaceTint = staticCompositionLocalOf<State<Color>?> { null }

/** The animated cover colour every opaque surface takes a little of (see [RiffSolidSurface.COVER_TINT]). */
@Composable
internal fun rememberSurfaceTint(cover: Color): State<Color> =
    animateColorAsState(cover, GlassMotion.timed(GlassMotion.artworkMs, LocalMotionPolicy.current), label = "surface tint")

/**
 * The one surface family every former glass surface uses. Owner, 10 December 2026: no liquid glass on desktop, at any
 * quality. Nothing here reads the page or the window behind it, so no backdrop layer is ever recorded.
 *
 * - Card, Chip, Pill, Field and Control: the lightweight tinted film with its rim (see [riffLightweightGlass]).
 * - Dock, Chrome and Popup float over moving content, so they are opaque: [RiffSolidSurface.floating] (or
 *   [RiffSolidSurface.popup]) tinted by the playing cover, with a hairline rim and a soft shadow.
 *
 * A caller's [tint] still shows: on the film it replaces the fill, on an opaque surface it is laid over it. [readPage]
 * is kept for the callers' sake and no longer does anything.
 *
 * Faces are drawn ABOVE the surface by the caller: this modifier only paints the surface.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun Modifier.riffGlass(role: RiffGlassRole, shape: Shape = RiffGlassRoles.shape(role), tint: Color? = null,
    readPage: Boolean = false): Modifier {
    if (role in LIGHTWEIGHT_GLASS_ROLES) {
        // High contrast (Solid) keeps every surface opaque.
        if (LocalGlassStyle.current.quality == GlassQuality.Solid) return this.clip(shape).background(tint ?: RiffGlassRoles.of(role).solid, shape)
        return this.riffLightweightGlass(role, shape, tint)
    }
    val cover = LocalSurfaceTint.current
    val base = if (role == RiffGlassRole.Popup) RiffSolidSurface.popup else RiffSolidSurface.floating
    val lift = if (role == RiffGlassRole.Chrome) null else if (role == RiffGlassRole.Popup) RiffSolidSurface.popupLift else RiffSolidSurface.lift
    val lifted = if (lift != null) this.shadow(lift, shape, clip = false) else this
    return lifted.clip(shape).drawBehind {
        drawRect(cover?.let { lerp(base, it.value, RiffSolidSurface.COVER_TINT) } ?: base)
        if (tint != null) drawRect(tint)
    }.border(RiffDesktop.hairline, RiffSolidSurface.rim, shape)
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
