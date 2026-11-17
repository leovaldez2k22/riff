package com.musicglass.desktop
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import java.time.LocalDateTime
import kotlinx.coroutines.delay
internal data class AmbientPalette(val top: Color, val middle: Color, val accent: Color = top)

// Twelve coordinated, low-luminance combinations. Glows blend before fading to AMOLED black.
private fun paletteIndex(now: LocalDateTime): Int =
    (now.dayOfYear * 5 + now.hour / 2) % ambientPalettes.size

@Composable
internal fun rememberAmbientPalette(motion: MotionPolicy): State<AmbientPalette> {
    var index by remember { mutableIntStateOf(paletteIndex(LocalDateTime.now())) }
    LaunchedEffect(Unit) {
        while (true) {
            // Recompute across time-zone changes and every two-hour color boundary.
            delay(RiffMotionTokens.ambientTickMs)
            index = paletteIndex(LocalDateTime.now())
        }
    }
    val selected = ambientPalettes[index]
    val animation = GlassMotion.timed<Color>(GlassMotion.ambientMs, motion)
    val top = animateColorAsState(selected.top, animation, label = "ambient top")
    val middle = animateColorAsState(selected.middle, animation, label = "ambient middle")
    val accent = animateColorAsState(selected.accent, animation, label = "ambient accent")
    return remember(top,middle,accent) {derivedStateOf {AmbientPalette(top.value,middle.value,accent.value)}}
}

@Composable
internal fun AmbientBackdrop(palette: State<AmbientPalette>, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().drawBehind {
        val colors=palette.value
        drawRect(Color.Black)
        drawRect(Brush.verticalGradient(
            0f to colors.top.copy(alpha = RiffOpacity.lyricPast),
            .18f to colors.middle.copy(alpha = RiffOpacity.lyricDim),
            .53f to Color.Transparent,
        ))
        drawRect(Brush.radialGradient(listOf(colors.accent.copy(alpha = RiffOpacity.lyricNext),
            Color.Transparent), center = Offset(size.width * .08f, size.height * .10f),
            radius = size.height * .36f))
        drawRect(Brush.radialGradient(listOf(colors.middle.copy(alpha = RiffOpacity.lyricPrevious),
            Color.Transparent), center = Offset(size.width * .92f, size.height * .03f),
            radius = size.height * .36f))
        drawRect(Brush.radialGradient(listOf(colors.top.copy(alpha = RiffOpacity.artVeil),
            Color.Transparent), center = Offset(size.width * .55f, size.height * .22f),
            radius = size.height * .31f))
    })
}

