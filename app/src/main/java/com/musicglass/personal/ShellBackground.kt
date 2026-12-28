package com.musicglass.personal

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * M2 (owner, 22 November 2026): the page background, Settings → Look & feel → Background. [Glow], the
 * time-of-day glow, is the default (owner, 25 December 2026); whoever chose another keeps it. [Black] is the phone's own: the desktop has no such key. [Wash] stretches the playing song's 6×6 artwork mesh over the page,
 * as the desktop does. The nine gradients are the desktop's fixed meshes (`ShellBackground` in
 * `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/ShellBackdrop.kt` on `desktop/foundation`), with the same keys,
 * so a setting copied over Wi-Fi sync means the same thing on both.
 */
internal enum class ShellBackground(val key: String, @StringRes val label: Int, private val meshHex: String? = null) {
    Black("black", R.string.background_black),
    Wash("wash", R.string.background_wash), Glow("glow", R.string.background_glow),
    Nightshade("nightshade", R.string.background_nightshade, "7e1146 3a0d2e 120f2c 260315 630a38 490628 3e0d34 0e0a1c 080610 0b0208 1a0510 1a010b 0e193c 141633 2a1240 3a1548 2a1946 0b1222 201f4f 2a1a4c 5e1952 491d59 2a1946 0c112d 2c0f31 2a143b 45205d 3a1a4a 2a0415 0d0510 1a0a20 20102c 2a1438 1e0c22 0d0003 080a09"),
    Aurora("aurora", R.string.background_aurora, "11564c 0a2323 06040b 0f071d 2c165a 331968 0e3446 09161d 070a0e 090511 190c31 1b0d36 0f2159 0d2432 12332f 161631 0e081c 090511 101e69 103240 1e5552 322d72 160d2f 06030a 0c1644 0e2534 152d38 201746 110a24 06030a 0a1124 102633 0d1b26 0b0917 07030b 06030a"),
    Ember("ember", R.string.background_ember, "652410 2a100c 07030a 19050f 560d21 640e25 421510 1d0b0c 10080c 0d040c 2d0815 320817 330b14 371713 4f2317 320e15 17050f 0d040c 330916 4c1f17 823721 731928 280814 06030a 230711 321112 471a17 410d1b 1e0611 06030a 17060e 290910 1e070e 12050d 07030a 06030a"),
    Lagoon("lagoon", R.string.background_lagoon, "0c4d69 081f2e 06040b 0a091d 181c5a 1b2168 0a2e49 081422 070912 080511 0f0f31 101136 091b40 0a2037 0e3049 0e1c3d 0a0b1f 070511 0a1943 0c2d49 155380 193b82 0d1637 06030a 08112e 0a1d34 0e2b49 122455 0b1029 06030a 080d1c 0a192d 091322 080a18 06040c 06030a"),
    Orchid("orchid", R.string.background_orchid, "541969 240c2e 07030b 190816 56163c 641a45 331354 180924 0c0513 0d050e 2d0c22 320e26 1f115c 230f42 39154b 361237 1b091b 0d050e 1c1369 301559 682482 822877 33102f 06030a 150d45 230f43 3b154d 501949 250c24 06030a 110827 220d3f 1a0a2f 140718 08040b 06030a"),
    Sunset("sunset", R.string.background_sunset, "653e17 2a1a0f 07040a 190712 56152b 641831 402527 1d1011 10070c 0d050d 2d0c1a 320d1c 2e1546 361725 4f211f 321225 170816 0d040d 2d1357 4a1f2f 823432 732755 280d25 06030a 1f0d3a 2e132d 451b2b 411536 1e0a1d 06030a 140821 230d33 1a0a26 110614 07030b 06030a"),
    Forest("forest", R.string.background_forest, "1c502e 0e2118 06040a 080f15 0e3537 0f3e3f 133322 0c1613 0b0a0c 07070e 0a1b20 0a1f23 10251e 1d2817 2b3b1c 122926 091217 07070e 102420 27371b 446931 216457 0c2226 06030a 0d1917 1a2516 233721 123837 0a191e 06030a 0c1010 162014 111711 090d12 06040b 06030a"),
    Wine("wine", R.string.background_wine, "590f26 260815 07030a 100511 310b26 390d2b 350c23 190613 0d050e 0a040c 1b0718 1e071a 1f0c2b 280c22 3c1128 210c25 100615 0a040c 1c0d31 37102b 641c43 471a51 190a22 06030a 140921 230a1d 330f27 281032 13081b 06030a 100613 1c0714 160611 0d0511 07030b 06030a"),
    Glacier("glacier", R.string.background_glacier, "395669 1a232e 06040b 100e1d 31305a 393868 24364f 121723 090a14 0a0711 1b1931 1e1c36 17254f 172643 233655 242540 13101f 0a0711 162457 1e345a 375582 4c5082 221f37 06030a 10183a 142140 243254 343356 1a1729 06030a 0b0e23 101939 0d132b 0e0c1a 07040c 06030a");

    /** The fixed 6×6 mesh of a gradient, row by row; null for the three that are not. */
    val mesh: IntArray? by lazy { meshHex?.split(' ')?.map { 0xFF000000.toInt() or it.toInt(16) }?.toIntArray() }
    val gradient: Boolean get() = meshHex != null

    companion object {
        /** What a phone shows where nothing was chosen, or something this version does not know. */
        val Default = Glow
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Default
        val gradients get() = entries.filter { it.gradient }
    }
}

/**
 * The wash's darkening, the desktop's rule (owner, 19 November 2026): just enough that the page's average colour sits at
 * or under [WASH_MEAN_LIGHT] relative luminance, so white titles read at about 5:1 and the colour still shows.
 */
internal fun washScrim(cells: IntArray, minimum: Float = WASH_MIN_SCRIM): Float {
    if (cells.isEmpty()) return minimum
    fun mean(alpha: Float) = cells.map { pixel ->
        fun channel(shift: Int) = ((pixel shr shift and 255) * (1f - alpha)).toInt().coerceIn(0, 255)
        backdropLight((channel(16) shl 16) or (channel(8) shl 8) or channel(0))
    }.average().toFloat()
    if (mean(minimum) <= WASH_MEAN_LIGHT) return minimum
    var low = minimum; var high = 1f
    repeat(12) { val middle = (low + high) / 2; if (mean(middle) <= WASH_MEAN_LIGHT) high = middle else low = middle }
    return high
}
internal const val WASH_MEAN_LIGHT = .08f
internal const val WASH_MIN_SCRIM = .25f

internal const val SMOOTH_MESH_PX = 160

private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
    val t2 = t * t
    val t3 = t2 * t
    return 0.5f * (
        (2f * p1) +
            (-p0 + p2) * t +
            (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
            (-p0 + 3f * p1 - 3f * p2 + p3) * t3
        )
}

/** Interleaved gradient noise in [-0.5, +0.5] LSB for banding-free 8-bit gradients. */
private fun ignDither(x: Int, y: Int): Float {
    val dot = x * 0.06711056f + y * 0.00583715f
    val f = 52.9829189f * (dot - floor(dot))
    return (f - floor(f)) - 0.5f
}

/**
 * Bicubic (Catmull-Rom) upsampling of a [grid] × [grid] colour mesh into a smooth, pre-dithered [outSize] × [outSize]
 * bitmap so stretching a dark gradient full-screen never shows 6×6 bilinear blocks or 8-bit banding.
 */
internal fun smoothMeshBitmap(cells: IntArray, grid: Int = BACKDROP_GRID, outSize: Int = SMOOTH_MESH_PX): Bitmap {
    if (cells.size < grid * grid || grid < 2 || outSize < 2) {
        return Bitmap.createBitmap(cells, grid, grid, Bitmap.Config.ARGB_8888)
    }
    val rowR = FloatArray(grid * outSize)
    val rowG = FloatArray(grid * outSize)
    val rowB = FloatArray(grid * outSize)
    val maxIdx = grid - 1
    val step = maxIdx.toFloat() / (outSize - 1).toFloat()

    // Pass 1: horizontal Catmull-Rom across each source row.
    for (r in 0 until grid) {
        val srcRow = r * grid
        val dstRow = r * outSize
        for (x in 0 until outSize) {
            val u = x * step
            val i1 = floor(u).toInt().coerceIn(0, maxIdx)
            val t = u - i1
            val c0 = cells[srcRow + (i1 - 1).coerceIn(0, maxIdx)]
            val c1 = cells[srcRow + i1]
            val c2 = cells[srcRow + (i1 + 1).coerceIn(0, maxIdx)]
            val c3 = cells[srcRow + (i1 + 2).coerceIn(0, maxIdx)]
            rowR[dstRow + x] = catmullRom((c0 shr 16 and 0xFF).toFloat(), (c1 shr 16 and 0xFF).toFloat(), (c2 shr 16 and 0xFF).toFloat(), (c3 shr 16 and 0xFF).toFloat(), t)
            rowG[dstRow + x] = catmullRom((c0 shr 8 and 0xFF).toFloat(), (c1 shr 8 and 0xFF).toFloat(), (c2 shr 8 and 0xFF).toFloat(), (c3 shr 8 and 0xFF).toFloat(), t)
            rowB[dstRow + x] = catmullRom((c0 and 0xFF).toFloat(), (c1 and 0xFF).toFloat(), (c2 and 0xFF).toFloat(), (c3 and 0xFF).toFloat(), t)
        }
    }

    // Pass 2: vertical Catmull-Rom + subtle screen-space dither.
    val pixels = IntArray(outSize * outSize)
    for (y in 0 until outSize) {
        val v = y * step
        val j1 = floor(v).toInt().coerceIn(0, maxIdx)
        val t = v - j1
        val o0 = (j1 - 1).coerceIn(0, maxIdx) * outSize
        val o1 = j1 * outSize
        val o2 = (j1 + 1).coerceIn(0, maxIdx) * outSize
        val o3 = (j1 + 2).coerceIn(0, maxIdx) * outSize
        val dstRow = y * outSize
        for (x in 0 until outSize) {
            val d = ignDither(x, y)
            val rr = (catmullRom(rowR[o0 + x], rowR[o1 + x], rowR[o2 + x], rowR[o3 + x], t) + d).roundToInt().coerceIn(0, 255)
            val gg = (catmullRom(rowG[o0 + x], rowG[o1 + x], rowG[o2 + x], rowG[o3 + x], t) + d).roundToInt().coerceIn(0, 255)
            val bb = (catmullRom(rowB[o0 + x], rowB[o1 + x], rowB[o2 + x], rowB[o3 + x], t) + d).roundToInt().coerceIn(0, 255)
            pixels[dstRow + x] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
    }
    return Bitmap.createBitmap(pixels, outSize, outSize, Bitmap.Config.ARGB_8888)
}

private const val SMOOTH_MESH_AGSL = """
    uniform shader uTex;
    uniform float uScrim;
    half4 main(float2 coord) {
        half4 c = uTex.eval(coord);
        float n = fract(52.9829189 * fract(dot(coord, float2(0.06711056, 0.00583715))));
        float d = (n - 0.5) / 255.0;
        float3 rgb = float3(c.rgb) * (1.0 - uScrim) + d;
        return half4(half3(clamp(rgb, 0.0, 1.0)), 1.0);
    }
"""

@RequiresApi(33)
private class SmoothMeshShaderRenderer {
    private val shader = RuntimeShader(SMOOTH_MESH_AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val matrix = Matrix()
    private var lastBitmap: Bitmap? = null
    private var bitmapShader: BitmapShader? = null

    fun draw(canvas: android.graphics.Canvas, bitmap: Bitmap, width: Float, height: Float, scrim: Float, alpha: Float) {
        if (width <= 0f || height <= 0f) return
        val bs = if (lastBitmap === bitmap && bitmapShader != null) {
            bitmapShader!!
        } else {
            BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
            }.also { lastBitmap = bitmap; bitmapShader = it }
        }
        matrix.reset()
        matrix.setScale(width / bitmap.width.coerceAtLeast(1).toFloat(), height / bitmap.height.coerceAtLeast(1).toFloat())
        bs.setLocalMatrix(matrix)
        shader.setInputShader("uTex", bs)
        shader.setFloatUniform("uScrim", scrim.coerceIn(0f, 1f))
        paint.shader = shader
        paint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

private val smoothFallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

private fun meshImage(cells: IntArray): ImageBitmap = smoothMeshBitmap(cells).asImageBitmap()

@Composable internal fun rememberSmoothMeshRenderer(): Any? =
    remember { if (Build.VERSION.SDK_INT >= 33) SmoothMeshShaderRenderer() else null }

internal fun DrawScope.drawSmoothMesh(image: ImageBitmap, scrim: Float, alpha: Float = 1f, shaderRenderer: Any? = null) {
    if (alpha <= 0.001f || size.width <= 0f || size.height <= 0f) return
    val canvas = drawContext.canvas.nativeCanvas
    val bitmap = image.asAndroidBitmap()
    if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && shaderRenderer is SmoothMeshShaderRenderer) {
        shaderRenderer.draw(canvas, bitmap, size.width, size.height, scrim, alpha)
    } else {
        smoothFallbackPaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        canvas.drawBitmap(bitmap, null, RectF(0f, 0f, size.width, size.height), smoothFallbackPaint)
        if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim * alpha))
    }
}

private fun DrawScope.drawMesh(image: ImageBitmap, scrim: Float, shaderRenderer: Any? = null) {
    drawRect(Color.Black)
    drawSmoothMesh(image, scrim, 1f, shaderRenderer)
}

/**
 * The page background behind every screen. The wash follows the song and cross-fades with its cover, using the mesh the
 * player already makes (cached by address); with nothing playing, or before the cover's mesh is ready, it is the glow.
 * Whatever is drawn here is what [modifier]'s backdrop source records for the page glass.
 */
@Composable
internal fun ShellBackdrop(background: ShellBackground, artworkUrl: () -> String?, ambient: State<AmbientPalette>, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        val preset = background.mesh
        when {
            background == ShellBackground.Black -> Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black) })
            preset != null -> {
                val image = remember(background) { meshImage(preset) }
                val scrim = remember(background) { washScrim(preset, minimum = 0f) }
                val renderer = remember { if (Build.VERSION.SDK_INT >= 33) SmoothMeshShaderRenderer() else null }
                Box(Modifier.fillMaxSize().keptPicture().drawBehind { drawMesh(image, scrim, renderer) })
            }
            background == ShellBackground.Wash -> {
                // Only a new cover recomposes this, not every change to what is playing.
                val url by remember { derivedStateOf(artworkUrl) }
                val images = rememberPlayerBackdrop(url)
                val renderer = remember { if (Build.VERSION.SDK_INT >= 33) SmoothMeshShaderRenderer() else null }
                Crossfade(images, Modifier.fillMaxSize(), GlassMotion.timed(GlassMotion.ambientMs, LocalMotionPolicy.current), label = "page wash") { shown ->
                    if (shown == null) AmbientBackdrop(ambient)
                    else Box(Modifier.fillMaxSize().keptPicture().drawBehind { drawMesh(shown.mesh, shown.wash, renderer) })
                }
            }
            else -> AmbientBackdrop(ambient)
        }
    }
}

/** Look & feel → Background: the four kinds, and the nine gradients' swatches while Gradient is chosen. */
@Composable
internal fun BackgroundTile(preferences: AccessibilitySettings) {
    val chosen = preferences.background
    BentoSlider(string(R.string.background), string(chosen.label), Icons.Rounded.Wallpaper) {
        Column(Modifier.fillMaxWidth()) {
            val kinds = listOf(ShellBackground.Black, ShellBackground.Wash, ShellBackground.Glow, null)
            GlassSegmented(listOf(string(R.string.background_black), string(R.string.background_wash), string(R.string.background_glow), string(R.string.background_gradient)),
                if (chosen.gradient) kinds.lastIndex else kinds.indexOf(chosen), { index ->
                    preferences.updateBackground(kinds[index] ?: preferences.lastGradient); uiHaptic(HapticCue.Confirm)
                }, "settings_background", tags = listOf("settings_background_black", "settings_background_wash", "settings_background_glow", "settings_background_gradient"),
                modifier = Modifier.fillMaxWidth())
            if (chosen.gradient) Row(Modifier.fillMaxWidth().padding(top = RiffSpace.item).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                ShellBackground.gradients.forEach { gradient -> GradientSwatch(gradient, gradient == chosen) { preferences.updateBackground(gradient); uiHaptic(HapticCue.Confirm) } }
            }
        }
    }
}

@Composable
private fun GradientSwatch(gradient: ShellBackground, selected: Boolean, onClick: () -> Unit) {
    val image = remember(gradient) { meshImage(gradient.mesh!!) }
    val name = string(gradient.label)
    Column(Modifier.width(RiffBackgroundSwatches.width).clickable(role = Role.RadioButton, onClickLabel = name, onClick = onClick)
        .semantics { this.selected = selected }.testTag("settings_background_${gradient.key}"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(RiffBackgroundSwatches.diameter).clip(CircleShape).drawBehind { drawMesh(image, 0f) }
            .border(if (selected) RiffBackgroundSwatches.selectedStroke else RiffBackgroundSwatches.stroke, if (selected) White else White.copy(alpha = .18f), CircleShape))
        Text(name, color = if (selected) White else Muted, fontSize = RiffBackgroundSwatches.caption, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = RiffSpace.tight))
    }
}
