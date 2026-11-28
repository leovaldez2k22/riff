package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.cbrt
import kotlin.math.pow

/**
 * PLAN.md Task 15.2 & 15.3: the phone's 16 accent colours, Match artwork and Custom accent modes, OKLab
 * nearest-preset distance, readable-luminance lift, and 16 icon designs (7 styles + 9 patterned tiles).
 */
internal enum class AccentMode(val key: String, val label: String) {
    Preset("preset", "Preset"),
    MatchArtwork("artwork", "Match artwork"),
    Custom("custom", "Custom");

    companion object {
        fun of(key: String?): AccentMode = entries.firstOrNull { it.key == key } ?: Preset
    }
}

/** Sealed accent choice: one of the 16 [AccentPreset]s, [MatchArtwork], or a [Custom] ARGB colour. */
internal sealed interface ColorChoice {
    data class Preset(val preset: AccentPreset) : ColorChoice
    data object MatchArtwork : ColorChoice
    data class Custom(val argb: Long) : ColorChoice

    fun iconPreset(fallback: AccentPreset = AccentPreset.Rose): AccentPreset = when (this) {
        is Preset -> preset
        MatchArtwork -> fallback
        is Custom -> nearestAccentPreset(argb)
    }

    fun resolveAppAccent(tint: Boolean, artworkColor: Color? = null, fallback: AccentPreset = AccentPreset.Rose): Color {
        if (!tint) return Color(AccentPreset.Rose.ui)
        return when (this) {
            is Preset -> Color(preset.ui)
            MatchArtwork -> artworkColor?.let(::readableAppAccent) ?: Color(fallback.ui)
            is Custom -> readableAppAccent(Color(argb))
        }
    }

    companion object {
        fun from(accentKey: String, modeKey: String, customColor: Long): ColorChoice = when (AccentMode.of(modeKey)) {
            AccentMode.Preset -> Preset(AccentPreset.of(accentKey))
            AccentMode.MatchArtwork -> MatchArtwork
            AccentMode.Custom -> Custom(customColor or 0xFF000000L)
        }
    }
}

/** The phone's 16 launcher icon designs (7 styles A..I + 9 patterned tiles Split..Ring). */
internal enum class IconDesign(val key: String, val label: String, val isTile: Boolean) {
    A("a", "Classic", false),
    C("c", "Filled", false),
    D("d", "Crossed", false),
    E("e", "Outline", false),
    F("f", "Light", false),
    H("h", "Duo", false),
    I("i", "Ink", false),
    Split("split", "Split", true),
    Horizon("horizon", "Horizon", true),
    Deep("deep", "Deep", true),
    Pastel("pastel", "Pastel", true),
    Stripes("stripes", "Stripes", true),
    Dots("dots", "Dots", true),
    Duotone("duotone", "Duotone", true),
    Corner("corner", "Corner", true),
    Ring("ring", "Ring", true);

    companion object {
        fun of(key: String?): IconDesign = entries.firstOrNull { it.key == key } ?: A
    }
}

/** Converts sRGB ARGB [argb] to OKLab `(L, a, b)` per Bjorn Ottosson's specification (matches phone Appearance.kt). */
internal fun argbToOkLab(argb: Long): Triple<Double, Double, Double> {
    fun linear(c8: Int): Double {
        val v = (c8 and 0xFF) / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    val r = linear((argb shr 16).toInt())
    val g = linear((argb shr 8).toInt())
    val b = linear(argb.toInt())
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return Triple(
        0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
    )
}

/** Finds the closest of the 16 [AccentPreset] icon colours to [argb] by perceptual OKLab distance. */
internal fun nearestAccentPreset(argb: Long): AccentPreset {
    val (l1, a1, b1) = argbToOkLab(argb)
    return AccentPreset.entries.minBy { preset ->
        val (l2, a2, b2) = argbToOkLab(preset.icon)
        val dl = l1 - l2; val da = a1 - a2; val db = b1 - b2
        dl * dl + da * da + db * db
    }
}

/** Lifts a dark artwork or custom colour toward white until it reads at >= 4.5:1 on Raised (#181A22). */
internal fun readableAppAccent(source: Color): Color {
    val minLum = 0.28f
    val c = source.copy(alpha = 1f)
    if (c.luminance() >= minLum) return c
    var lo = 0f
    var hi = 1f
    repeat(12) {
        val mid = (lo + hi) * 0.5f
        val trial = Color(c.red + (1f - c.red) * mid, c.green + (1f - c.green) * mid, c.blue + (1f - c.blue) * mid, 1f)
        if (trial.luminance() < minLum) lo = mid else hi = mid
    }
    return Color(c.red + (1f - c.red) * hi, c.green + (1f - c.green) * hi, c.blue + (1f - c.blue) * hi, 1f)
}

/** Resolves the live Compose accent colour for [snapshot] given an optional current track artwork [artworkColor]. */
internal fun resolvedDesktopAccent(
    accent: String,
    accentTint: Boolean,
    accentMode: String,
    customAccentColor: Long,
    artworkColor: Color? = null,
): Color {
    val choice = ColorChoice.from(accent, accentMode, customAccentColor)
    return choice.resolveAppAccent(accentTint, artworkColor, fallback = AccentPreset.of(accent))
}

/** Resolves the icon colour preset for the current appearance settings (Custom picks OKLab nearest). */
internal fun resolvedDesktopIconPreset(accent: String, accentMode: String, customAccentColor: Long): AccentPreset =
    ColorChoice.from(accent, accentMode, customAccentColor).iconPreset(fallback = AccentPreset.of(accent))

internal fun accentDisplayName(preset: AccentPreset): String = when (preset) {
    AccentPreset.Rose -> "Rose"; AccentPreset.Violet -> "Violet"; AccentPreset.Blue -> "Blue"; AccentPreset.Teal -> "Teal"
    AccentPreset.Green -> "Green"; AccentPreset.Amber -> "Amber"; AccentPreset.Coral -> "Coral"; AccentPreset.Silver -> "Silver"
    AccentPreset.Crimson -> "Crimson"; AccentPreset.Orange -> "Orange"; AccentPreset.Lime -> "Lime"; AccentPreset.Mint -> "Mint"
    AccentPreset.Sky -> "Sky"; AccentPreset.Indigo -> "Indigo"; AccentPreset.Magenta -> "Magenta"; AccentPreset.Gold -> "Gold"
}

/** Parses a `#RRGGBB` or `RRGGBB` hex string into an opaque ARGB Long, or null if invalid. */
internal fun parseCustomAccentHex(input: String): Long? {
    val clean = input.trim().removePrefix("#")
    if (clean.length != 6 || !clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val rgb = clean.toLongOrNull(16) ?: return null
    return 0xFF000000L or rgb
}

internal fun formatAccentHex(argb: Long): String = "#%06X".format(argb.toInt() and 0xFFFFFF)

internal fun checkedCustomAccentColor(argb: Long): Long = 0xFF000000L or (argb and 0x00FFFFFFL)

internal fun Color.toOpaqueArgbLong(): Long = (toArgb().toLong() and 0x00FFFFFFL) or 0xFF000000L
