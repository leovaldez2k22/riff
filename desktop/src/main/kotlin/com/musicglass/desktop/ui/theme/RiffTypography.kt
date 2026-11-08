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

internal val InterDisplayFamily by lazy { interFamily(32f) }
internal val White = RiffColors.white
internal val InterFamily by lazy { interFamily(14f) }
internal val Pink = RiffColors.pink
internal val Ink = RiffColors.ink
internal val Raised = RiffColors.raised
internal val Muted = RiffColors.muted
