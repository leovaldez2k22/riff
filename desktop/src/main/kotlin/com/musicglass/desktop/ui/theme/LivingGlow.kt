package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.delay

/**
 * Recovery R4.5b (owner, 16 November 2026): the background glow is not a fixed plum. It changes by itself with the time
 * of day, the day of the year, the playing song, a Home mood and whether playback is paused. This file holds the pure
 * choice ([glowFor]) and the slow composition helper ([rememberLivingGlow]); `ShellBackdrop` draws the result under the
 * artwork mesh.
 *
 * The first palette is sampled from the owner's Home reference (`references/home-reference-2026-11-16.webp`): plum at
 * the left, blue-violet at the right, fading to near-black. The eight palettes are the ones the owner was shown; the
 * phone's twelve keep their own hues in the same bands.
 */
internal data class LivingGlow(
    /** The colours actually drawn (darkened only where the contrast guard needs it). */
    val palette: AmbientPalette,
    val alpha: Float,
    /** The palette chosen by the rules, before the guard: tests and the morph compare this. */
    val source: AmbientPalette = palette,
)

internal enum class GlowBand { Dawn, Day, Evening, Night, LateNight }

/** The band a local hour belongs to: 05–09 dawn, 09–16 day, 16–20 evening, 20–00 night, 00–05 late night. */
internal fun glowBand(hour: Int): GlowBand = when (hour) {
    in 5..8 -> GlowBand.Dawn
    in 9..15 -> GlowBand.Day
    in 16..19 -> GlowBand.Evening
    in 20..23 -> GlowBand.Night
    else -> GlowBand.LateNight
}

// The eight the owner was shown, palette 1 sampled from the reference picture.
internal val plumGlow = AmbientPalette(Color(0xFF291339), Color(0xFF1A0D30), Color(0xFF162545))
internal val rosePlumGlow = AmbientPalette(Color(0xFF3E1232), Color(0xFF2A0F2C), Color(0xFF1C0F33))
internal val violetStormGlow = AmbientPalette(Color(0xFF2C1052), Color(0xFF1C0F3C), Color(0xFF10204C))
internal val midnightBlueGlow = AmbientPalette(Color(0xFF0F2148), Color(0xFF0C1634), Color(0xFF1B1342))
internal val aubergineEmberGlow = AmbientPalette(Color(0xFF3F1622), Color(0xFF28101F), Color(0xFF1C0E2E))
internal val deepTealGlow = AmbientPalette(Color(0xFF0B3036), Color(0xFF0A202B), Color(0xFF14213F))
internal val forestNightGlow = AmbientPalette(Color(0xFF11301F), Color(0xFF0C1F1A), Color(0xFF0F222C))
internal val graphiteGlow = AmbientPalette(Color(0xFF22222A), Color(0xFF18181E), Color(0xFF1C2029))
internal val ownerGlowPalettes = listOf(plumGlow, rosePlumGlow, violetStormGlow, midnightBlueGlow,
    aubergineEmberGlow, deepTealGlow, forestNightGlow, graphiteGlow)

/** Each band's choices: the owner's palettes first, then the phone's where their hue fits. */
internal fun glowPalettes(band: GlowBand): List<AmbientPalette> {
    val phone = ambientPalettes
    return when (band) {
        GlowBand.Dawn -> listOf(deepTealGlow, forestNightGlow, phone[1], phone[3], phone[7], phone[10])
        GlowBand.Day -> listOf(midnightBlueGlow, deepTealGlow, phone[1], phone[5], phone[10])
        GlowBand.Evening -> listOf(plumGlow, rosePlumGlow, aubergineEmberGlow, phone[2], phone[4], phone[6], phone[8], phone[11])
        GlowBand.Night -> listOf(plumGlow, violetStormGlow, phone[0], phone[2], phone[9])
        GlowBand.LateNight -> listOf(violetStormGlow, graphiteGlow, phone[0], phone[9])
    }
}

internal fun glowPaletteFor(now: LocalDateTime): AmbientPalette {
    val band = glowBand(now.hour)
    val choices = glowPalettes(band)
    return choices[Math.floorMod(now.dayOfYear * 5 + band.ordinal, choices.size)]
}

/** The mood keyword table, matched in the chip's name (case-insensitive). Null leaves the time-of-day glow alone. */
internal fun moodGlow(mood: String?, now: LocalDateTime): AmbientPalette? {
    val name = mood?.lowercase() ?: return null
    val night = glowBand(now.hour) in setOf(GlowBand.Night, GlowBand.LateNight)
    return when {
        listOf("relax", "chill", "calm", "sleep").any { it in name } ->
            if (night) (if (now.dayOfYear % 2 == 0) violetStormGlow else graphiteGlow) else violetStormGlow
        listOf("focus", "study", "work").any { it in name } -> midnightBlueGlow
        listOf("romance", "love").any { it in name } -> rosePlumGlow
        listOf("workout", "energ", "party", "feel good").any { it in name } -> aubergineEmberGlow
        listOf("commute", "travel").any { it in name } -> deepTealGlow
        else -> null
    }
}

/** A colour's luminance as the readability rules use it (Rec. 709 on the stored channels). */
internal fun glowLuminance(colour: Color): Float =
    .2126f * colour.red + .7152f * colour.green + .0722f * colour.blue

private fun AmbientPalette.scaled(factor: Float) =
    AmbientPalette(top.scaled(factor), middle.scaled(factor), accent.scaled(factor))

/**
 * The song's tone moved 35 % into the accent, never brighter than the palette's own accent: if the mix is lighter, its
 * channels are scaled down to the palette's luminance so a bright red cover cannot lift the glow above its family.
 */
internal fun tintedGlowAccent(accent: Color, tone: Color): Color {
    // Mixed in sRGB channels, not Oklab, so the luminance clamp below is the same scale the readability rule uses.
    val t = .35f
    val mixed = Color(accent.red + (tone.red - accent.red) * t, accent.green + (tone.green - accent.green) * t,
        accent.blue + (tone.blue - accent.blue) * t, 1f)
    val limit = glowLuminance(accent)
    val lit = glowLuminance(mixed)
    if (lit <= limit || lit <= 0f) return mixed
    // 8-bit channel packing rounds; a small margin keeps the rounded colour at or below the palette's luminance.
    val scale = limit / lit * .995f
    return Color(mixed.red * scale, mixed.green * scale, mixed.blue * scale, mixed.alpha)
}

private fun Color.scaled(factor: Float) = Color(red * factor, green * factor, blue * factor, alpha)

/**
 * The glow's colours, darkened only as far as the 4.6:1 rule (the same one desktopBackdropScrim uses) needs: the
 * brightest radial and the top gradient are composited over black at their drawing alphas, then checked against the muted
 * text and the pink link colour. A combination that already passes is untouched.
 */
/**
 * Redesign v2 (shell.css #ground::before): the dark glow's drawing alphas, aligned with the locked mockups
 * (0.74 / 0.42 / 0.62 / 0.58 / 0.36).
 */
internal object GlowAlpha {
    const val top = RiffRedesignShell.glowTopAlpha
    const val middle = RiffRedesignShell.glowMiddleAlpha
    const val accent = RiffRedesignShell.glowAccentAlpha
    const val right = RiffRedesignShell.glowRightAlpha
    const val veil = RiffRedesignShell.glowVeilAlpha
}

internal fun readableGlow(palette: AmbientPalette, alpha: Float): LivingGlow {
    // Allowed RiffColors.pink: fixed Rose baseline used to compute minimum ambient-glow readability contrast.
    val texts = listOf(RiffColors.muted, RiffColors.pink)
    fun ratio(a: Float, b: Float) = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
    fun passes(scale: Float): Boolean {
        val top = palette.top.scaled(scale).copy(alpha = GlowAlpha.top * alpha).compositeOver(Color.Black)
        val middle = palette.middle.scaled(scale).copy(alpha = GlowAlpha.middle * alpha).compositeOver(Color.Black)
        val accent = palette.accent.scaled(scale).copy(alpha = GlowAlpha.accent * alpha).compositeOver(Color.Black)
        return texts.all { text ->
            val fg = backdropLight(text.toArgb())
            listOf(top, middle, accent).all { bg -> ratio(fg, backdropLight(bg.toArgb())) >= 4.6f }
        }
    }
    if (passes(1f)) return LivingGlow(palette, alpha, palette)
    var low = 0f
    var high = 1f
    repeat(14) { val middle = (low + high) / 2; if (passes(middle)) low = middle else high = middle }
    return LivingGlow(palette.scaled(low), alpha, palette)
}

/** The whole rule, pure: the band and day choose the palette, the mood can replace it, the song tints its accent, and a
 * pause of two minutes dims it to 60 %. Solid is always palette 1 with no factors. */
internal fun glowFor(now: LocalDateTime, artworkTone: Color?, mood: String?, pausedFor: Duration,
    quality: GlassQuality): LivingGlow {
    if (quality == GlassQuality.Solid) return readableGlow(plumGlow, RiffOpacity.opaque)
    val palette = moodGlow(mood, now) ?: glowPaletteFor(now)
    val accent = artworkTone?.let { tintedGlowAccent(palette.accent, it) } ?: palette.accent
    val alpha = if (pausedFor >= Duration.ofMinutes(2)) .6f else 1f
    return readableGlow(palette.copy(accent = accent), alpha)
}

/**
 * UI-10: one quantized frame of a glow transition. [elapsedMs] is floored to [tickMs] before it is applied, so a
 * ten-minute palette drift updates once a second instead of on every display frame; the shell's cached brushes then
 * rebuild once a second rather than once a frame (~22 Mpx of overdraw per frame before this).
 */
internal fun glowDriftSample(from: LivingGlow, to: LivingGlow, elapsedMs: Long, durationMs: Long = 600_000L,
    tickMs: Long = 1_000L): LivingGlow {
    val safeTick = tickMs.coerceAtLeast(1L)
    val quantized = (elapsedMs.coerceAtLeast(0L) / safeTick) * safeTick
    val t = (quantized.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t)
    return LivingGlow(
        palette = AmbientPalette(
            lerp(from.palette.top, to.palette.top, eased),
            lerp(from.palette.middle, to.palette.middle, eased),
            lerp(from.palette.accent, to.palette.accent, eased),
        ),
        alpha = from.alpha + (to.alpha - from.alpha) * eased,
        source = to.source,
    )
}

/** The clock the glow reads; the gallery pins it, the app ticks every minute as the phone does. */
@Composable
internal fun rememberLivingGlow(track: SongItem, mood: String?, pausedFor: Duration, quality: GlassQuality,
    now: LocalDateTime? = null): State<LivingGlow> {
    val motion = LocalMotionPolicy.current
    var clock by remember { mutableStateOf(now ?: LocalDateTime.now()) }
    LaunchedEffect(now == null) {
        if (now != null) return@LaunchedEffect
        while (true) {
            // motion: ambient drift — the phone re-checks every minute; the colours themselves take ten minutes to drift.
            delay(60_000L) // motion: ambient drift
            clock = LocalDateTime.now()
        }
    }
    val tone = track.dominantColor.takeIf { track.id.isNotBlank() }
    val target = glowFor(now ?: clock, tone, mood, pausedFor, quality)
    // UI-10: one state carries both the calm cover change and the ten-minute band drift. A palette change ticks once a
    // second; a cover tint or the pause dimming takes the ambient time at ~30 fps; reduced motion snaps.
    val shown = remember { mutableStateOf(target) }
    LaunchedEffect(target, motion.reduced) {
        if (motion.reduced) { shown.value = target; return@LaunchedEffect }
        val from = shown.value
        if (from == target) return@LaunchedEffect
        val drifting = from.source != target.source
        val duration = if (drifting) 600_000L else GlassMotion.ambientMs.toLong()
        val step = if (drifting) 1_000L else 33L
        val start = System.nanoTime()
        while (true) {
            val elapsed = (System.nanoTime() - start) / 1_000_000L
            shown.value = glowDriftSample(from, target, elapsed, duration, step)
            if (elapsed >= duration) break
            delay(step)
        }
    }
    return shown
}

/** How long playback has been paused, for the 60 % dimming; zero while it plays. */
@Composable
internal fun rememberPausedFor(playing: Boolean): Duration {
    var since by remember { mutableStateOf<LocalDateTime?>(null) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(playing) {
        if (playing) { since = null; now = LocalDateTime.now() } else if (since == null) since = LocalDateTime.now()
    }
    LaunchedEffect(Unit) {
        while (true) {
            // motion: ambient drift — the dimming only needs a coarse clock.
            delay(30_000L) // motion: ambient drift
            now = LocalDateTime.now()
        }
    }
    val start = since ?: return Duration.ZERO
    return Duration.between(start, now).coerceAtLeast(Duration.ZERO)
}