package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.times

/**
 * Feature 2: a slider's thumb. [rest] draws it as a white pill while no finger is on it (the settings sliders); without
 * it the thumb only appears while held (the player's hairlines, Feature 34). Held, it grows 1.3× into clear glass that
 * magnifies the [track] under it. High contrast keeps the white pill.
 */
@Composable internal fun GlassThumb(held: Boolean, track: RiffBackdrop, size: DpSize = RiffGlassControl.thumb, rest: Boolean = true) {
    val motion = LocalMotionPolicy.current
    val solid = LocalGlassStyle.current.quality == GlassQuality.Solid
    val lift by animateFloatAsState(if (held && !solid) 1f else 0f, GlassMotion.settle(motion), label = "glass thumb")
    // 7.2.3: Kyant's glass while held, over the track's Kyant layer (the player's seek bar); Riff's otherwise.
    val layer = track.kyant
    if (!solid && layer != null) return KyantHeldThumb(lift, track, layer, size, rest)
    // The slider lays out a thumb of a fixed size; the held thumb overflows it from the centre, so the track never moves.
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (rest || lift > .01f) Box(Modifier.wrapContentSize(unbounded = true).requiredSize((1f + RiffGlassControl.held * lift) * size)
            .then(if (lift > .01f) Modifier.riffGlass(GlassRole.Slider, zoom = { 1f + .5f * lift }, backdrop = track) else Modifier)
            .drawBehind {
                val pill = (if (rest) 1f - lift else 0f).coerceIn(0f, 1f)
                if (pill > 0f) drawRoundRect(White.copy(alpha = pill), cornerRadius = CornerRadius(this.size.height / 2))
            })
    }
}
