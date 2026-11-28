package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/*
 * Riff's backdrop bookkeeping, kept after Step 24 retired the old Riff-drawn glass (its shader, lenses and recording
 * layer are gone). Kyant's own layer records the shell; the page layer records the stage for pop-ups; the style and
 * quality locals describe the settings every glass surface draws under.
 */

/** The page every glass control reads, recorded by [kyantBackdropSource] while any glass is shown. */
internal class RiffBackdrop {
    /** Recovery R3.22: Kyant's own recording of the same source, and how many Kyant pieces read it. */
    var kyant: com.kyant.backdrop.backdrops.LayerBackdrop? = null
    var kyantReaders by mutableIntStateOf(0)
    /** Recovery R4.3: the stage's own recording, which glass pop-ups read so they bend the page, not only the shell. */
    var page: com.kyant.backdrop.backdrops.LayerBackdrop? = null
    var pageReaders by mutableIntStateOf(0)
}

internal val LocalRiffBackdrop = staticCompositionLocalOf<RiffBackdrop?> { null }

/**
 * Feature 2: the screens' own background (the artwork-coloured ambient gradient), for glass inside a page. Glass in a
 * page cannot read the shell's backdrop: that is the page, glass included, and a layer can't draw itself.
 */
internal val LocalPageBackdrop = staticCompositionLocalOf<RiffBackdrop?> { null }

/**
 * Owner, 20 November 2026 ("these icons don't reflect their immediate background"): what a page draws right behind its
 * own glass (a playlist's colour and cover, an artist's photo, a tile's artwork), bottom first. Glass inside the page
 * cannot read the page's layer, which contains it, so the page records these surfaces apart from its words and buttons
 * and in-page glass bends them over the window's background.
 */
internal class SurfaceBackdrops(val parts: List<RiffBackdrop>)

internal val LocalSurfaceBackdrops = staticCompositionLocalOf<SurfaceBackdrops?> { null }

/** [count] surfaces for one page or tile; each records only while some glass reads it. */
@Composable internal fun rememberSurfaceBackdrops(count: Int): SurfaceBackdrops {
    val parts = List(count) { rememberRiffBackdrop() }
    return remember(parts) { SurfaceBackdrops(parts) }
}

/** A backdrop of its own: a screen's background, or a slider's or a switch's track under its glass thumb. */
@Composable internal fun rememberRiffBackdrop(): RiffBackdrop {
    // Recovery R3.22: Kyant reads a layer of its own, recorded from the same source node. R4.3 adds a second for the
    // stage, which pop-ups read.
    val kyant = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    val page = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    return remember(kyant, page) { RiffBackdrop().also { it.kyant = kyant; it.page = page } }
}

/** How much glass the phone can afford now (1.3 step 10). Solid is high contrast: no glass at all. */
internal enum class GlassQuality { Full, Reduced, Frost, Solid }

/**
 * Owner, 22 November 2026: the four glass qualities looked the same, so the picker went and the app always draws Full.
 * A quality saved by an older build is kept in the settings file but no longer read.
 */
internal val ShownGlassQuality = GlassQuality.Full

/**
 * Owner, 22 November 2026: no frost. Frost intensity and its Frosted glass switch went; the glass keeps only its base
 * blur. Values saved by an older build are kept in the settings file but no longer read.
 */
internal const val ShownFrost = 0f

/** The settings and the phone's state glass is drawn under. */
internal data class GlassStyle(val intensity: Float = 1f, val frosted: Boolean = false, val frostedIntensity: Float = 1f,
    val quality: GlassQuality = GlassQuality.Full)

/** R3.4: the phone's clamp for glass and frost intensity; a non-finite value is the 150 % default. */
internal fun checkedGlassIntensity(value:Float):Float=if(value.isFinite())value.coerceIn(0f,1.5f) else 1.5f

internal val LocalGlassStyle = staticCompositionLocalOf { GlassStyle() }
