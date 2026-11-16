package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import java.time.Duration
import java.time.LocalDateTime
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.5b: the living glow. The pure rule is checked for every factor the owner asked for, and the readability
 * guard runs every palette against every cover tint the gallery uses.
 */
class LivingGlowTest {
    private val moment = LocalDateTime.of(2026, 11, 16, 16, 0)

    private fun glowAt(now: LocalDateTime = moment, tone: Color? = null, mood: String? = null,
        paused: Duration = Duration.ZERO, quality: GlassQuality = GlassQuality.Full) =
        glowFor(now, tone, mood, paused, quality)

    @Test fun everyBandReturnsOneOfItsOwnPalettes() {
        val bands = mapOf(GlowBand.Dawn to 6, GlowBand.Day to 12, GlowBand.Evening to 17,
            GlowBand.Night to 21, GlowBand.LateNight to 3)
        for ((band, hour) in bands) {
            val chosen = glowAt(moment.withHour(hour)).palette
            assertTrue(chosen in glowPalettes(band), "$hour:00 is in ${band}'s family")
            assertEquals(chosen, glowAt(moment.withHour(hour)).palette, "the same instant gives the same palette")
            assertTrue(glowPalettes(band).size >= 2, "$band has more than one choice")
        }
    }

    @Test fun theSameHourOnConsecutiveDaysCanDiffer() {
        val week = (1..6).map { day -> glowAt(LocalDateTime.of(2026, 11, day, 7, 0)).palette }
        assertTrue(week.toSet().size > 1, "the day of the year moves the choice within a band")
    }

    @Test fun theArtworkTintMovesTheAccentAndNeverBrightensIt() {
        val base = glowPaletteFor(moment).accent
        val tinted = tintedGlowAccent(base, Color(0xFFFF0000))
        assertNotEquals(base, tinted, "the accent moves toward the song")
        assertTrue(glowLuminance(tinted) <= glowLuminance(base) + 2e-3f, "never above the palette's luminance")
        assertTrue(glowAt(tone = Color(0xFFFF0000)).palette.accent != glowAt(tone = null).palette.accent,
            "glowFor uses the tint")
        assertEquals(glowAt(tone = null).palette.accent, glowAt(tone = null).palette.accent)
    }

    @Test fun theGlowIsDarkenedOnlyWhenTheReadabilityRuleNeedsIt() {
        // A deliberately bright palette fails the rule and is scaled down; a dark one is untouched.
        val bright = AmbientPalette(Color(0xFF7A5A2A), Color(0xFF6E5A2C), Color(0xFF8A6A3A))
        assertTrue(glowLuminance(readableGlow(bright, 1f).palette.top) < glowLuminance(bright.top))
        val dark = AmbientPalette(Color(0xFF100818), Color(0xFF0C0612), Color(0xFF0E0A16))
        assertEquals(dark, readableGlow(dark, 1f).palette)
    }

    @Test fun moodsMapByKeywordAndUnknownLeavesTheBandAlone() {
        assertEquals(violetStormGlow, moodGlow("Relax", moment))
        assertEquals(midnightBlueGlow, moodGlow("Deep Focus", moment))
        assertEquals(rosePlumGlow, moodGlow("Romance", moment))
        assertEquals(aubergineEmberGlow, moodGlow("Feel good", moment))
        assertEquals(deepTealGlow, moodGlow("Commute", moment))
        assertEquals(glowPaletteFor(moment), moodGlow("K-pop", moment) ?: glowPaletteFor(moment))
        assertEquals(glowPaletteFor(moment), glowAt(mood = "K-pop").palette, "an unknown mood changes nothing")
        val night = LocalDateTime.of(2026, 11, 16, 21, 0)
        assertEquals(glowPaletteFor(night), glowAt(night, mood = "All").palette,
            "\"All\" returns to the time-of-day family")
    }

    @Test fun twoMinutesPausedDimsToSixtyPercentAndOneMinuteDoesNot() {
        assertEquals(1f, glowAt(paused = Duration.ofSeconds(60)).alpha)
        assertEquals(.6f, glowAt(paused = Duration.ofMinutes(2)).alpha)
        assertEquals(.6f, glowAt(paused = Duration.ofMinutes(20)).alpha)
    }

    @Test fun solidIsPaletteOneWithNoFactors() {
        val solid = glowAt(tone = Color(0xFFFF0000), mood = "Relax", paused = Duration.ofMinutes(5),
            quality = GlassQuality.Solid)
        assertEquals(plumGlow, solid.palette)
        assertEquals(1f, solid.alpha)
    }

    @Test fun theContrastGuardHoldsForEveryPaletteAndCoverTint() {
        val tones = listOf(Color(0xFFD5A548), Color(0xFF151823), Color(0xFFFFFFFF)) +
            FixtureTracks.all.map { it.dominantColor }
        fun ratio(a: Float, b: Float) = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
        val textColours = listOf(RiffColors.muted, RiffColors.pink)
        for (palette in ownerGlowPalettes + ambientPalettes) {
            for (tone in tones) {
                val show = readableGlow(palette.copy(accent = tintedGlowAccent(palette.accent, tone)), 1f).palette
                val under = listOf(show.top.copy(alpha = .74f).compositeOver(Color.Black),
                    show.middle.copy(alpha = .42f).compositeOver(Color.Black),
                    show.accent.copy(alpha = .62f).compositeOver(Color.Black))
                for (colour in textColours) {
                    val fg = backdropLight(colour.toArgb())
                    for (bg in under) {
                        val value = ratio(fg, backdropLight(bg.toArgb()))
                        assertTrue(value >= 4.6f,
                            "palette $palette under $tone: ${colour.toArgb().toUInt().toString(16)} on " +
                                "${bg.toArgb().toUInt().toString(16)} is %.2f:1".format(value))
                    }
                }
            }
        }
    }
}
