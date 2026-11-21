@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
package com.musicglass.desktop
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.platform.Font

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

/** Satoshi's bold reads lighter than Inter's, so bold and heavier are drawn one step heavier; 300 to 600 are as named. */
private fun satoshiFamily() = FontFamily(listOf(300, 400, 500, 600, 700, 800).map { weight ->
    Font("fonts/satoshi_variable.ttf", FontWeight(weight), variationSettings = FontVariation.Settings(
        FontVariation.weight(if (weight >= 700) weight + 100 else weight)))
})

internal val InterDisplayFamily by lazy { if (RiffUsesSatoshi) satoshiFamily() else interFamily(32f) }
internal val White = RiffColors.white
internal val InterFamily by lazy { if (RiffUsesSatoshi) satoshiFamily() else interFamily(14f) }
internal val Pink = RiffColors.pink
internal val Ink = RiffColors.ink
internal val Raised = RiffColors.raised
internal val Muted = RiffColors.muted
