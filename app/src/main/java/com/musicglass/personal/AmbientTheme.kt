package com.musicglass.personal

import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.Typography
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import java.time.LocalDateTime
import kotlinx.coroutines.delay

/** Global app typography: Apple San Francisco (SF Pro Display) bundled in res/font. */
internal val SfProDisplayFamily = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.Light, FontStyle.Normal),
    Font(R.font.sf_pro_display_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.sf_pro_display_medium, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.sf_pro_display_medium, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.sf_pro_display_bold, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.sf_pro_display_bold, FontWeight.ExtraBold, FontStyle.Normal),
    Font(R.font.sf_pro_display_semibold_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.sf_pro_display_semibold_italic, FontWeight.Medium, FontStyle.Italic),
    Font(R.font.sf_pro_display_semibold_italic, FontWeight.SemiBold, FontStyle.Italic),
    Font(R.font.sf_pro_display_semibold_italic, FontWeight.Bold, FontStyle.Italic),
)
internal val InterFamily = SfProDisplayFamily
internal val InterDisplayFamily = SfProDisplayFamily

private val baseTypography = Typography()

/**
 * Inter's own spacing for a size, in em so it scales with whatever size a text is given (Inter's published dynamic
 * metrics: -0.0223 + 0.185 e^(-0.1745 size)). Material's defaults keep Roboto's spacing (+0.5 sp on body text), which
 * set Inter wide and made small text look like another font (phone checks 29 Oct, bug 17).
 */
internal fun interTracking(sizeSp: Float) = (-.0223f + .185f * kotlin.math.exp(-.1745f * sizeSp)).em

private fun TextStyle.inter(family: FontFamily): TextStyle {
    val size = fontSize.scaled()
    return copy(fontFamily = family, fontSize = size, lineHeight = lineHeight.scaled(), letterSpacing = interTracking(size.value))
}

internal val GlassTypography = Typography(
    displayLarge = baseTypography.displayLarge.inter(InterDisplayFamily),
    displayMedium = baseTypography.displayMedium.inter(InterDisplayFamily),
    displaySmall = baseTypography.displaySmall.inter(InterDisplayFamily),
    headlineLarge = baseTypography.headlineLarge.inter(InterDisplayFamily),
    headlineMedium = baseTypography.headlineMedium.inter(InterDisplayFamily),
    headlineSmall = baseTypography.headlineSmall.inter(InterDisplayFamily),
    titleLarge = baseTypography.titleLarge.inter(InterFamily),
    titleMedium = baseTypography.titleMedium.inter(InterFamily),
    titleSmall = baseTypography.titleSmall.inter(InterFamily),
    bodyLarge = baseTypography.bodyLarge.inter(InterFamily),
    bodyMedium = baseTypography.bodyMedium.inter(InterFamily),
    bodySmall = baseTypography.bodySmall.inter(InterFamily),
    labelLarge = baseTypography.labelLarge.inter(InterFamily),
    labelMedium = baseTypography.labelMedium.inter(InterFamily),
    labelSmall = baseTypography.labelSmall.inter(InterFamily),
)

internal data class AmbientPalette(val top: Color, val middle: Color, val accent: Color = top)

// Twelve coordinated, low-luminance combinations. Glows blend before fading to AMOLED black.
internal val ambientPalettes = listOf(
    AmbientPalette(Color(0xFF271044), Color(0xFF123653), Color(0xFF742A69)),
    AmbientPalette(Color(0xFF092F43), Color(0xFF30305B), Color(0xFF185B59)),
    AmbientPalette(Color(0xFF402047), Color(0xFF4C2D3E), Color(0xFF173A6A)),
    AmbientPalette(Color(0xFF173C3B), Color(0xFF243957), Color(0xFF556331)),
    AmbientPalette(Color(0xFF44251A), Color(0xFF552B48), Color(0xFF304968)),
    AmbientPalette(Color(0xFF1B2D54), Color(0xFF3C245A), Color(0xFF1B5557)),
    AmbientPalette(Color(0xFF44233D), Color(0xFF223C60), Color(0xFF674120)),
    AmbientPalette(Color(0xFF293D23), Color(0xFF2D4660), Color(0xFF61462A)),
    AmbientPalette(Color(0xFF432F19), Color(0xFF473456), Color(0xFF18525A)),
    AmbientPalette(Color(0xFF31304B), Color(0xFF174B57), Color(0xFF5B314C)),
    AmbientPalette(Color(0xFF13414A), Color(0xFF4C2A5A), Color(0xFF575126)),
    AmbientPalette(Color(0xFF46222A), Color(0xFF363A62), Color(0xFF305039)),
)

private fun paletteIndex(now: LocalDateTime): Int =
    (now.dayOfYear * 5 + now.hour / 2) % ambientPalettes.size

@Composable
internal fun rememberAmbientPalette(motion: MotionPolicy): State<AmbientPalette> {
    var index by remember { mutableIntStateOf(paletteIndex(LocalDateTime.now())) }
    LaunchedEffect(Unit) {
        while (true) {
            // Recompute across time-zone changes and every two-hour color boundary.
            delay(60_000L)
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

private const val AMBIENT_GLOW_AGSL = """
    uniform float2 uSize;
    uniform float3 uTop;
    uniform float3 uMid;
    uniform float3 uAccent;

    float3 over(float3 dst, float3 src, float a) {
        return mix(dst, src, clamp(a, 0.0, 1.0));
    }

    half4 main(float2 coord) {
        float2 size = max(uSize, float2(1.0));
        float y = coord.y / size.y;
        // Vertical gradient: top @ 0.74 -> middle @ 0.42 (y=0.18) -> transparent (y=0.53)
        float3 col = float3(0.0);
        if (y < 0.18) {
            float t = y / 0.18;
            float3 gCol = mix(uTop * 0.74, uMid * 0.42, t);
            col = gCol;
        } else if (y < 0.53) {
            float t = (y - 0.18) / 0.35;
            col = uMid * (0.42 * (1.0 - t));
        }
        // Three soft radial glows over the top of the screen.
        float r1 = size.y * 0.36;
        float a1 = 0.62 * clamp(1.0 - length(coord - float2(size.x * 0.08, size.y * 0.10)) / max(r1, 1.0), 0.0, 1.0);
        col = over(col, uAccent, a1);

        float a2 = 0.58 * clamp(1.0 - length(coord - float2(size.x * 0.92, size.y * 0.03)) / max(r1, 1.0), 0.0, 1.0);
        col = over(col, uMid, a2);

        float r3 = size.y * 0.31;
        float a3 = 0.36 * clamp(1.0 - length(coord - float2(size.x * 0.55, size.y * 0.22)) / max(r3, 1.0), 0.0, 1.0);
        col = over(col, uTop, a3);

        // Interleaved gradient noise dither to eliminate 8-bit dark-gradient banding.
        float n = fract(52.9829189 * fract(dot(coord, float2(0.06711056, 0.00583715))));
        col = clamp(col + (n - 0.5) / 255.0, 0.0, 1.0);
        return half4(half3(col), 1.0);
    }
"""

@RequiresApi(33)
private class AmbientGlowShaderRenderer {
    private val shader = RuntimeShader(AMBIENT_GLOW_AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, palette: AmbientPalette) {
        if (width <= 0f || height <= 0f) return
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uTop", palette.top.red, palette.top.green, palette.top.blue)
        shader.setFloatUniform("uMid", palette.middle.red, palette.middle.green, palette.middle.blue)
        shader.setFloatUniform("uAccent", palette.accent.red, palette.accent.green, palette.accent.blue)
        paint.shader = shader
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

/** Drawn once and kept as a picture, and drawn again only when what it reads changes: a page that scrolls over it does not. */
internal fun Modifier.keptPicture(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

@Composable
internal fun AmbientBackdrop(palette: State<AmbientPalette>, modifier: Modifier = Modifier) {
    val shaderRenderer = remember { if (Build.VERSION.SDK_INT >= 33) AmbientGlowShaderRenderer() else null }
    val ditherPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG) }
    Box(modifier.fillMaxSize().keptPicture().drawBehind {
        val colors = palette.value
        val canvas = drawContext.canvas.nativeCanvas
        if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && shaderRenderer != null) {
            shaderRenderer.draw(canvas, size.width, size.height, colors)
        } else {
            drawRect(Color.Black)
            if (size.width > 0f && size.height > 0f) {
                ditherPaint.shader = LinearGradient(
                    0f, 0f, 0f, size.height,
                    intArrayOf(colors.top.copy(alpha = .74f).toArgb(), colors.middle.copy(alpha = .42f).toArgb(), 0),
                    floatArrayOf(0f, .18f, .53f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, size.width, size.height, ditherPaint)
                val r1 = (size.height * .36f).coerceAtLeast(1f)
                ditherPaint.shader = RadialGradient(size.width * .08f, size.height * .10f, r1, colors.accent.copy(alpha = .62f).toArgb(), 0, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, size.width, size.height, ditherPaint)
                ditherPaint.shader = RadialGradient(size.width * .92f, size.height * .03f, r1, colors.middle.copy(alpha = .58f).toArgb(), 0, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, size.width, size.height, ditherPaint)
                val r3 = (size.height * .31f).coerceAtLeast(1f)
                ditherPaint.shader = RadialGradient(size.width * .55f, size.height * .22f, r3, colors.top.copy(alpha = .36f).toArgb(), 0, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, size.width, size.height, ditherPaint)
            }
        }
    })
}
