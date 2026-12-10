package com.musicglass.desktop

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Recovery R4.2: the phone's Kyant control tokens, ported with the same names and values from
 * `kyant-phase6:app/src/main/java/com/musicglass/personal/DesignTokens.kt` (lines 98–190, phone commit 840fe5d).
 * `RiffGlassPopup` and `RiffMenu` already exist in the generated `CanonicalTokens.kt` with the same values, so they are
 * not repeated here; the one phone value the generated file lacks, the pop-up blur, lives in [RiffGlassRoles.menuBlur].
 */

/** Kyant's liquid switch, at the demo's sizes; the touch area is at least 48 dp tall. */
internal object RiffLiquidSwitch {
    val touch = DpSize(64.dp, 48.dp)
    val track = DpSize(64.dp, 28.dp)
    val thumb = DpSize(40.dp, 24.dp)
    val travel = 20.dp
    val inset = 2.dp
    val blur = 8.dp
    val lensHeight = 5.dp
    val lensAmount = 10.dp
    val shadow = 4.dp
    /** Held, the thumb swells to this scale (the phone's `LIQUID_PRESSED_SCALE`). */
    const val PRESSED_SCALE = 1.5f
    /** The off track: the phone's `LIQUID_TRACK`, grey at 36 %. */
    val trackColour = Color(0xFF787880).copy(alpha = .36f)
}

/** Kyant's pop-out tab selection, at the demo's sizes. A segmented control's fixed height is the phone's tab. */
internal object RiffLiquidTabs {
    val height = RiffEncore.tab
    val lensHeight = 10.dp
    val lensAmount = 14.dp
    val innerShadow = 8.dp
    const val MAGNIFY = 1.2f
    val pillInset = 4.dp
    val barGrow = 16.dp
    val panelShift = 4.dp
    val copyLens = 24.dp
    val barGap = 8.dp
}

/** Kyant's liquid slider; held, the thumb grows [PRESSED_SCALE] times. */
internal object RiffLiquidSlider {
    val track = 6.dp
    /** Owner, 20 November 2026: the phone's thumb (`RiffGlassControl.thumb`), 1.3 times as big while held. */
    val thumb = DpSize(30.dp, 20.dp)
    val blur = 8.dp
    val lensHeight = 10.dp
    val lensAmount = 14.dp
    val shadow = 4.dp
    const val PRESSED_SCALE = 1.3f
    /** The track under the accent: the phone's `LIQUID_SLIDER_TRACK`, grey at 36 %. */
    val trackColour = Color(0xFF787880).copy(alpha = .36f)
}

/** Owner, 20 November 2026: the kit's buttons as Kyant glass pills. */
internal object RiffGlassButton {
    val shape = RoundedCornerShape(50)
    /** The accent over a Primary button's glass: enough that its dark label reads at 4.5:1 on every preset. */
    const val PRIMARY_TINT_ALPHA = .86f
}

/** The one family of Kyant glass every surface uses (Phase 4 rule 12). The old [GlassRole] stays until Step 24. */
internal enum class RiffGlassRole { Chrome, Card, Pill, Chip, Field, Popup, Control, Dock }

/** What a role looks like: its lens, blur, tint, rim, corner and the colour it uses at Solid. */
internal data class RiffGlassRoleSpec(
    val lensScale: Float,
    val extraBlurDp: Float,
    /** Set for roles whose blur is a fixed size rather than the user's frost. */
    val absoluteBlurDp: Float? = null,
    val tint: Color? = null,
    val tintAlpha: Float = 0f,
    val rim: Color,
    val rimWidth: Dp,
    val corner: Dp?,
    val solid: Color,
    /** A fixed lens for the roles the phone draws at its control sizes, in dp. */
    val fixedLens: Pair<Dp, Dp>? = null,
)

internal object RiffGlassRoles {
    /** The pop-outs' frosted blur at 100 % Frost intensity (the phone's `RiffMenu.blur`, missing from the generated file). */
    val menuBlur = 22.dp
    /** R4.3: a pop-up's distance from the window's edges (the phone's 12 dp), and the rest of its motion and padding. */
    val popupMargin = 12.dp
    /** The rounded footprint the unfold starts from (the phone's `UnfoldShape` radius). */
    val unfoldFootprint = 20.dp
    /** The pop-up's shadow at the end of the unfold (16 dp x progress). */
    val popupShadow = 16.dp
    /** The panel's own top and bottom padding (the phone's 8 dp). */
    val menuPadding = 8.dp
    private val hairlineRim = Color.White.copy(alpha = .10f)
    /** A card's dark film (see [RiffGlassRole.Card]). */
    const val CARD_FILM = .45f
    /** Translucent fill alpha for lightweight tinted+rimmed surfaces when a role has no explicit tint. */
    const val LIGHTWEIGHT_FILL_ALPHA = .72f
    private val fieldRim = Color.White.copy(alpha = .08f)

    fun lightweightFill(spec: RiffGlassRoleSpec): Color =
        spec.tint?.copy(alpha = spec.tintAlpha) ?: spec.solid.copy(alpha = LIGHTWEIGHT_FILL_ALPHA)

    fun of(role: RiffGlassRole): RiffGlassRoleSpec = when (role) {
        RiffGlassRole.Chrome -> RiffGlassRoleSpec(1f, 0f, rim = hairlineRim, rimWidth = RiffDesktop.hairline,
            corner = RiffRadius.card, solid = RiffColors.raised)
        // Overnight audit (21 November 2026): a card had no film, so over a golden glow its muted lines measured 1.4:1;
        // a dark film like the sidebar's keeps them readable on any background.
        RiffGlassRole.Card -> RiffGlassRoleSpec(.6f, 2f, tint = Color.Black, tintAlpha = CARD_FILM, rim = hairlineRim, rimWidth = RiffDesktop.hairline,
            corner = RiffRadius.card, solid = RiffColors.raised)
        RiffGlassRole.Pill -> RiffGlassRoleSpec(1f, 0f, absoluteBlurDp = 8f, rim = hairlineRim,
            rimWidth = RiffDesktop.hairline, corner = null, solid = RiffColors.raised,
            fixedLens = RiffLiquidTabs.lensHeight to RiffLiquidTabs.lensAmount)
        RiffGlassRole.Chip -> RiffGlassRoleSpec(1f, 0f, absoluteBlurDp = 8f, rim = hairlineRim,
            rimWidth = RiffDesktop.hairline, corner = null, solid = RiffColors.raised,
            fixedLens = RiffLiquidTabs.lensHeight to RiffLiquidTabs.lensAmount)
        RiffGlassRole.Field -> RiffGlassRoleSpec(0f, 4f, tint = Color.Black, tintAlpha = .18f, rim = fieldRim,
            rimWidth = RiffDesktop.hairline, corner = null, solid = RiffColors.raised)
        RiffGlassRole.Popup -> RiffGlassRoleSpec(1f, 0f, absoluteBlurDp = menuBlur.value, tint = RiffMenu.tint,
            tintAlpha = RiffMenu.tintAlpha, rim = RiffMenu.rim, rimWidth = RiffMenu.rimWidth, corner = RiffMenu.corner,
            solid = RiffColors.raised)
        RiffGlassRole.Control -> RiffGlassRoleSpec(1f, 0f, absoluteBlurDp = RiffLiquidSwitch.blur.value, rim = hairlineRim,
            rimWidth = RiffDesktop.hairline, corner = null, solid = RiffColors.raised,
            fixedLens = RiffLiquidSwitch.lensHeight to RiffLiquidSwitch.lensAmount)
        // Owner, 20 November 2026: the floating sidebar. The user's own bend at the rim, a heavier blur and a dark film.
        RiffGlassRole.Dock -> RiffGlassRoleSpec(1f, RiffSidebar.DOCK_EXTRA_BLUR, tint = RiffSidebar.dockTint,
            tintAlpha = RiffSidebar.DOCK_TINT_ALPHA, rim = hairlineRim, rimWidth = RiffDesktop.hairline,
            corner = RiffSidebar.dockCorner, solid = RiffColors.raised)
    }

    /** The role's default shape: its corner, or a full pill. */
    fun shape(role: RiffGlassRole): Shape =
        of(role).corner?.let { RoundedCornerShape(it) } ?: RoundedCornerShape(50)
}

/**
 * The lens a role draws at, in dp, or null for none (Field, Frost and Solid). Chrome follows the user's Glass
 * intensity; Card takes six tenths of it; Pill, Chip and Control use the phone's control sizes; Popup uses the look's
 * full bend. [RiffGlassKitTest] pins these numbers against the phone's tokens.
 */
internal fun glassLensFor(role: RiffGlassRole, style: GlassStyle): Pair<Float, Float>? {
    if (style.quality != GlassQuality.Full) return null
    val spec = RiffGlassRoles.of(role)
    if (spec.lensScale <= 0f) return null
    spec.fixedLens?.let { return it.first.value to it.second.value }
    val look = kyantGlassLook(style.intensity, style.frosted, style.frostedIntensity)
    return look.heightDp * spec.lensScale to look.amountDp * spec.lensScale
}

/** A role's blur in dp: its fixed size (the phone scales it from the base with the user's frost), or the look plus the role's extra. */
internal fun glassBlurFor(role: RiffGlassRole, style: GlassStyle): Float {
    val spec = RiffGlassRoles.of(role)
    val look = kyantGlassLook(style.intensity, style.frosted, style.frostedIntensity)
    spec.absoluteBlurDp?.let { absolute ->
        val reach = if (style.frosted) (style.frostedIntensity / .10f).coerceIn(0f, 3f) else 0f
        return KyantLook.BLUR_BASE + (absolute - KyantLook.BLUR_BASE) * reach
    }
    return look.blurDp + spec.extraBlurDp
}

/** Owner, 24 November 2026: compact player-menu sizing so all rows fit without scrolling. */
internal object RiffCompactMenu {
    val row = 36.dp
    val edge = 16.dp
    val icon = 18.dp
    val iconGap = 12.dp
    val fontSize = 13.5.sp
    val lineHeight = 18.sp
    val groupTop = 6.dp
    val groupBottom = 2.dp
}

/** Owner, 24 November 2026: comfortable widths for player tool dialogs (Sleep timer, Playback speed, Equalizer, Sing, About/Stats). */
internal object RiffToolDialog {
    val compactWidth = 440.dp
    val equalizerWidth = 520.dp
    val wideWidth = 560.dp
    val singWidth = 400.dp
    val tonePadMax = 260.dp
}

/** Owner, 24 November 2026: Option A Device Bridge transfer slider tokens. */
internal object RiffBridgeTokens {
    val trackHeight = 46.dp
    val thumbWidth = 46.dp
    val thumbHeight = 38.dp
    val thumbInset = 4.dp
    val thumbIcon = 18.dp
    const val TRIGGER_FRACTION = 0.72f
    const val FILL_ALPHA = 0.28f
    const val READY_ALPHA = 0.85f
}

/** Shared strengths for the Kyant switch and slider thumb. */
internal object RiffLiquidThumb {
    val shadowColor = Color.Black.copy(alpha = 0.14f)

    fun highlightAlpha(press: Float) = (0.45f + 0.55f * press).coerceIn(0f, 1f)
    fun surfaceColor(press: Float) = Color.White.copy(alpha = (0.94f - 0.88f * press).coerceIn(0f, 1f))
}

/**
 * Owner, 10 December 2026: no liquid glass on desktop (it lagged on integrated graphics). Floating surfaces are opaque,
 * tinted a little by the playing cover, edged by a hairline and lifted by a soft shadow; nothing reads the page behind.
 */
internal object RiffSolidSurface {
    /** How much of the playing cover's colour an opaque surface takes. */
    const val COVER_TINT = .07f
    /** The rail, the Search button, the player bar and the window's chrome. */
    val floating = Color(0xFF15161B)
    /** Menus, dialogs and other pop-ups: one step lighter than [floating]. */
    val popup = Color(0xFF202128)
    val rim = Color.White.copy(alpha = .07f)
    val lift = 10.dp
    val popupLift = 16.dp
}

internal object RiffGlassShadows {
    val dockRadius = 8.dp
    val dockColor = Color.Black.copy(alpha = 0.22f)
    val controlRadius = 4.dp
    val controlColor = Color.Black.copy(alpha = 0.10f)
    val cardInnerRadius = 3.dp
    const val cardInnerAlpha = 0.18f
}
