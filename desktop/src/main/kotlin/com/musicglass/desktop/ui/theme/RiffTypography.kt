@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
package com.musicglass.desktop
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified

private fun interFamily(opticalSize: Float) = FontFamily(listOf(300, 400, 500, 600, 700, 800).map { weight ->
    Font("fonts/inter_variable.ttf", FontWeight(weight), variationSettings = FontVariation.Settings(
        FontVariation.weight(weight), FontVariation.Setting("opsz", opticalSize)))
})

/**
 * Owner, 21 November 2026: the app's type is Satoshi when the build found it (it stays out of git under its licence, see
 * desktop/build.gradle.kts), Inter otherwise. The Inter names stay so every style keeps working either way.
 */
private object RiffFontProbe
internal val RiffUsesSatoshi: Boolean by lazy { RiffFontProbe::class.java.classLoader?.getResource("fonts/satoshi_variable.ttf") != null }

/**
 * Satoshi's bold reads lighter than Inter's, so bold and heavier are drawn one step heavier; 300 to 600 are as named.
 *
 * BOOT-10 (0.50.0 Phase 2.1): one family, registered once. The display and body accessors used to call this twice, which
 * registered twelve `Font(...)` descriptors instead of six.
 */
private val satoshiFamily: FontFamily? by lazy {
    if (!RiffUsesSatoshi) null
    else FontFamily(listOf(300, 400, 500, 600, 700, 800).map { weight ->
        Font("fonts/satoshi_variable.ttf", FontWeight(weight), variationSettings = FontVariation.Settings(
            FontVariation.weight(if (weight >= 700) weight + 100 else weight)))
    })
}

/** Inter's two optical sizes stay two families; Satoshi is one family for both, so the accessors share an instance. */
internal val InterDisplayFamily by lazy { satoshiFamily ?: interFamily(32f) }
internal val White = RiffColors.white
internal val InterFamily by lazy { satoshiFamily ?: interFamily(14f) }
// Allowed RiffColors.pink: Rose preset constant alias retained for theme/test compatibility.
internal val Pink = RiffColors.pink
internal val Ink = RiffColors.ink
internal val Raised = RiffColors.raised
internal val Muted = RiffColors.muted

/**
 * Owner, 22 November 2026 (overnight): the phone's letter spacing. The phone sets every Material style with Inter's
 * published dynamic metrics, -0.0223 + 0.185 e^(-0.1745 size) em, so small text opens up and large text closes in; the
 * desktop had fixed values that ran tighter at every size (17 sp: -0.4 sp against the phone's -0.22). The amount is in em,
 * so it follows whatever size a style is given.
 */
internal fun riffTracking(sizeSp: Float) = (-.0223f + .185f * kotlin.math.exp(-.1745f * sizeSp)).em

/** A style with the phone's spacing for its size. Open, positive spacing (small capitals such as "ALEX") is kept as set. */
internal fun androidx.compose.ui.text.TextStyle.phoneTracked(): androidx.compose.ui.text.TextStyle {
    if (!fontSize.isSp) return this
    if (letterSpacing.isSpecified && letterSpacing.value > 0f) return this
    return copy(letterSpacing = riffTracking(fontSize.value))
}
