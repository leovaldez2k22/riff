package com.musicglass.desktop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color

/** Glass panels always sample the shell layer, with a dark readability veil over the sampled art. */
@Composable internal fun Modifier.riffGlassPanel(quality:GlassQuality=LocalGlassStyle.current.quality,
    shape:androidx.compose.ui.graphics.Shape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)):Modifier =
    this.clip(shape).riffGlass(GlassRole.Card,RiffRadius.card,styleOverride=LocalGlassStyle.current.copy(quality=quality))
        .drawWithContent {drawRect(Color.Black.copy(alpha=RiffOpacity.panelScrim));drawContent()}
