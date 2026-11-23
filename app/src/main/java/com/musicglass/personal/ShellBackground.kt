package com.musicglass.personal

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize

/**
 * M2 (owner, 22 November 2026): the page background, Settings → Look & feel → Background. [Glow] is the time-of-day
 * glow the phone always had, and stays the default. [Wash] stretches the playing song's 6×6 artwork mesh over the page,
 * as the desktop does. The nine gradients are the desktop's fixed meshes (`ShellBackground` in
 * `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/ShellBackdrop.kt` on `desktop/foundation`), with the same keys,
 * so a setting copied over Wi-Fi sync means the same thing on both.
 */
internal enum class ShellBackground(val key: String, @StringRes val label: Int, private val meshHex: String? = null) {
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

    /** The fixed 6×6 mesh of a gradient, row by row; null for the two that are not fixed. */
    val mesh: IntArray? by lazy { meshHex?.split(' ')?.map { 0xFF000000.toInt() or it.toInt(16) }?.toIntArray() }
    val gradient: Boolean get() = meshHex != null

    companion object {
        /** An unknown or missing key is the glow, the phone's background before M2. */
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Glow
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

private fun meshImage(cells: IntArray): ImageBitmap =
    Bitmap.createBitmap(cells, BACKDROP_GRID, BACKDROP_GRID, Bitmap.Config.ARGB_8888).asImageBitmap()

private fun DrawScope.drawMesh(image: ImageBitmap, scrim: Float) {
    drawRect(Color.Black)
    // A 6×6 mesh stretched over the page reads as a heavy blur of the cover.
    drawImage(image, dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)), filterQuality = FilterQuality.Low)
    if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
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
            preset != null -> {
                val image = remember(background) { meshImage(preset) }
                val scrim = remember(background) { washScrim(preset, minimum = 0f) }
                Box(Modifier.fillMaxSize().drawBehind { drawMesh(image, scrim) })
            }
            background == ShellBackground.Wash -> {
                // Only a new cover recomposes this, not every change to what is playing.
                val url by remember { derivedStateOf(artworkUrl) }
                val images = rememberPlayerBackdrop(url)
                Crossfade(images, Modifier.fillMaxSize(), GlassMotion.timed(GlassMotion.ambientMs, LocalMotionPolicy.current), label = "page wash") { shown ->
                    if (shown == null) AmbientBackdrop(ambient)
                    else Box(Modifier.fillMaxSize().drawBehind { drawMesh(shown.mesh, shown.wash) })
                }
            }
            else -> AmbientBackdrop(ambient)
        }
    }
}

/** Look & feel → Background: the three kinds, and the nine gradients' swatches while Gradient is chosen. */
@Composable
internal fun BackgroundTile(preferences: AccessibilitySettings) {
    val chosen = preferences.background
    BentoSlider(string(R.string.background), string(chosen.label), Icons.Rounded.Wallpaper) {
        Column(Modifier.fillMaxWidth()) {
            val kinds = listOf(ShellBackground.Wash, ShellBackground.Glow, null)
            GlassSegmented(listOf(string(R.string.background_wash), string(R.string.background_glow), string(R.string.background_gradient)),
                if (chosen.gradient) 2 else kinds.indexOf(chosen), { index ->
                    preferences.updateBackground(kinds[index] ?: preferences.lastGradient); uiHaptic(HapticCue.Confirm)
                }, "settings_background", tags = listOf("settings_background_wash", "settings_background_glow", "settings_background_gradient"),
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
