package com.musicglass.personal

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * Feature 1, step 10: the glass the phone draws, from the settings, the Android version and (1.0) how modest the phone is. The phone's heat and
 * battery saver used to turn it down, with a notice on Look and feel; the owner removed both on 13 November.
 */
@Composable internal fun rememberGlassStyle(settings: AccessibilitySettings): GlassStyle {
    val quality = glassQuality(Build.VERSION.SDK_INT, settings.solidControls, settings.lightEffects)
    return remember(settings.glassIntensity, settings.frostedGlass, settings.frostedIntensity, quality) {
        GlassStyle(settings.glassIntensity, settings.frostedGlass, settings.frostedIntensity, quality)
    }
}
