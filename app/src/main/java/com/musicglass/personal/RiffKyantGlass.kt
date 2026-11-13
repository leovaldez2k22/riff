package com.musicglass.personal

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlin.math.max
import kotlin.math.min

/**
 * Kyant Phase 6.3: one diagnostic button drawn by Kyant's Backdrop renderer over a moving test pattern, before any
 * production control moves (roadmap 6.3). It counts clicks and does nothing else: no playback, no account.
 * Riff keeps the policy (6.2): Solid controls draw it opaque and skip the capture; reduced motion stops the pattern.
 * Owner, 13 Nov: colour fringes always on, Kyant's highlight and shadow on, bend and frost from the user's settings,
 * and Kyant's liquid switches beside it.
 * On API 31-32 the library itself leaves out the lens (no runtime shaders) and keeps the blur and colour.
 */
@Composable internal fun KyantProofSection() {
    val settings = LocalAccessibilitySettings.current
    val backdrop = rememberLayerBackdrop()
    val drift = if (settings.reduceMotion) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "kyant_proof")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(KyantProof.DRIFT_MS, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    var clicks by remember { mutableIntStateOf(0) }
    var on by remember { mutableStateOf(true) }
    val look = kyantGlassLook(settings.glassIntensity, settings.frostedGlass, settings.frostedIntensity)
    Box(Modifier.fillMaxWidth().height(KyantProof.area).testTag("kyant_proof"), contentAlignment = Alignment.Center) {
        // The source: drawn into Kyant's layer, read again by the glass. The drift is read while drawing only.
        Canvas(Modifier.matchParentSize().layerBackdrop(backdrop)) { movingPattern(drift) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            KyantProofButton(backdrop, look, solid = settings.solidControls, clicks = clicks) { uiHaptic(); clicks++ }
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
                RiffLiquidToggle(on, { on = it }, backdrop, string(R.string.kyant_proof_switch))
                // The user's own Frosted glass setting, flipped by a Kyant switch.
                RiffLiquidToggle(settings.frostedGlass, settings::updateFrostedGlass, backdrop, string(R.string.frosted_glass))
            }
        }
    }
    // Owner, 13 Nov: bend and frost are the user's to set. These are the same settings as in Look & feel.
    CapsuleSlider(settings.glassIntensity, settings::updateGlassIntensity, valueRange = 0f..1.5f, label = string(R.string.glass_intensity))
    CapsuleSlider(settings.frostedIntensity, settings::updateFrostedIntensity, valueRange = 0f..1.5f,
        enabled = settings.frostedGlass, label = string(R.string.frosted_glass_intensity))
}

/** The Kyant glass's blur, lens edge and bend, in dp, from the user's Glass intensity and Frosted glass settings. */
internal data class KyantGlassLook(val blurDp: Float, val heightDp: Float, val amountDp: Float)

internal fun kyantGlassLook(intensity: Float, frosted: Boolean, frost: Float): KyantGlassLook {
    fun clean(v: Float) = if (v.isFinite()) v.coerceIn(0f, 1.5f) else 0f
    val bend = clean(intensity); val frosting = if (frosted) clean(frost) else 0f
    return KyantGlassLook(KyantProof.BLUR_BASE + frosting * KyantProof.FROST_RANGE, bend * KyantProof.HEIGHT_PER, bend * KyantProof.AMOUNT_PER)
}

@Composable private fun KyantProofButton(backdrop: LayerBackdrop, look: KyantGlassLook, solid: Boolean, clicks: Int, onClick: () -> Unit) {
    val shape = remember { RoundedCornerShape(KyantProof.corner) }
    val label = string(R.string.kyant_proof_button, clicks)
    // Solid matches Riff's own solid glass (RiffGlass.kt): the same dark fill and light edge.
    val surface = if (solid) Modifier.background(Color(0xFF11131A), shape).border(KyantProof.edge, White.copy(alpha = .72f), shape) else Modifier.drawBackdrop(backdrop, shape = { shape },
        effects = {
            val lens = kyantProofLens(look.heightDp.dp.toPx(), look.amountDp.dp.toPx(), size.width, size.height)
            // Owner, 13 Nov: the colour fringe stays on, whatever the battery or heat (6.2.2 amended).
            vibrancy(); blur(look.blurDp.dp.toPx()); lens(lens.first, lens.second, chromaticAberration = true)
        })
        // Kyant's own highlight and shadow (owner, 13 Nov), at the library's defaults.
    Box(Modifier.size(KyantProof.button).then(surface)
        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }.testTag("kyant_proof_button"), contentAlignment = Alignment.Center) {
        Text(label, color = White, style = RiffText.subtitle)
    }
}

/**
 * The lens's height and amount in pixels, kept finite, not negative and within the button: the height is at most
 * half the shorter side, the amount at most the shorter side. Kyant draws nothing for a zero.
 */
internal fun kyantProofLens(height: Float, amount: Float, width: Float, tall: Float): Pair<Float, Float> {
    fun clean(v: Float) = if (v.isFinite()) max(v, 0f) else 0f
    val side = clean(min(width, tall))
    return min(clean(height), side / 2f) to min(clean(amount), side)
}

/** Stripes that slide sideways under fine white lines, so a stale capture or a misplaced lens shows at once. */
private fun DrawScope.movingPattern(drift: State<Float>) {
    val colours = listOf(Pink, Color(0xFF3D7BFF), Color(0xFFFFC23D), Color(0xFF2ED19A), Color(0xFF8B5CF6))
    val band = size.width / 8f
    val shift = drift.value * band * colours.size
    for (i in -colours.size until 8 + colours.size) {
        val x = i * band + shift % (band * colours.size)
        drawRect(colours[(i % colours.size + colours.size) % colours.size], Offset(x, 0f), androidx.compose.ui.geometry.Size(band, size.height))
    }
    val step = size.height / 16f
    for (i in 0..16) drawLine(White.copy(alpha = .7f), Offset(0f, i * step), Offset(size.width, i * step), strokeWidth = 1.5f)
}
