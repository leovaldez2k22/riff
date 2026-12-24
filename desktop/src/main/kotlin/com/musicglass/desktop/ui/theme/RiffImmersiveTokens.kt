package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Recovery R4.8 (vision 3.1, 3.4): the full player's own numbers. Nine parts of the width are the artwork, seven the
 * controls; the artwork fades into the colour over 30 % of its width, and the layout stacks as on the phone when the
 * window is narrower than [stackBelowAspect] (about 1000 x 800).
 */
internal object RiffImmersive {
    val handoffArcLift = 20.dp
    const val leftParts = 9f
    const val rightParts = 7f
    /** The horizontal fade's share of the artwork's width, smoothstepped. */
    const val sideFade = .30f
    /** Below this width / height the player stacks: artwork on top, controls below. */
    const val stackBelowAspect = 1.25f
    val closeSize = 40.dp
    /**
     * Overnight audit (21 November 2026): how far a panel's header row (queue, DJ order, lyrics) keeps clear of the
     * mini-player button in the top-right corner, given the controls column's side pad. The close button used to sit 12 dp under it.
     */
    /** A panel header's row: the corner button's own row (its top gap, size and the same gap below), so both centre alike. */
    val panelHeader = RiffSpace.item * 2 + closeSize
    fun cornerClearance(sidePad: androidx.compose.ui.unit.Dp) =
        (RiffSpace.screenEdge + closeSize + RiffDesktop.microInset - sidePad).coerceAtLeast(0.dp)
    val sidePad = 48.dp
    /**
     * Audit A3 (owner, 20 November): the split's controls side is never narrower than this, pads included (about 365 dp
     * of controls), and the cover beside it never narrower than [minSplitCover]; otherwise the player stacks.
     */
    val minPlayerWidth = 456.dp
    val minSplitCover = 400.dp
    val columnGap = 20.dp
    val groupGap = 18.dp
    val titleSize = 26.sp.scaled()
    val artistSize = 17.sp.scaled()
    val lyricSize = 17.sp.scaled()
    val circle = 44.dp
    /** Owner review, 19 November: bigger controls, with play the strongest, as on the phone. */
    val playGlyph = 56.dp
    /** Blur the cover and its reflected right edge as one backdrop. */
    val backgroundBlur = 56.dp
    const val backdropEdgeShare = .25f
    const val backdropDarkening = .68f
    const val backdropDarkenSpan = .42f
    /** Owner, 20 November: words were unreadable over light covers; then .86 was far too dark. A light edge darkens a
     * little more than usual and much sooner, so the words never sit on the bright part. */
    const val lightBackdropDarkening = .8f
    const val lightBackdropDarkenSpan = .32f
    const val lightEdgeFrom = .42f
    const val lightEdgeTo = .8f
    /** The âŒ„ and mini-player buttons: a dark halo and a shadow, so a white cover cannot hide them. */
    val buttonShadow = 8.dp
    const val buttonHalo = .26f
    val volumeThumb = 10.dp
    val volumeTrack = 2.dp
    val accessoryGlyph = 24.dp
    val controlReferenceWidth = 420.dp
    val transportSlot = 84.dp
    const val minControlScale = .85f
    const val maxControlScale = 1.2f
    const val sidePadShare = .1f
    /**
     * Owner, 20 November 2026: the transport row in the phone's proportions (`RiffPlayer`): shuffle and repeat 22 dp in
     * 42 dp, Previous and Next 46 in 56, Play 52 in 64, spaced evenly. One factor scales all five, so they keep those
     * proportions at every width; at the reference width Play is [playGlyph].
     */
    val toggleSlot = 42.dp
    val toggleGlyph = 22.dp
    val skipSlot = 56.dp
    val skipGlyph = 46.dp
    val playSlot = 64.dp
    val phonePlayGlyph = 52.dp
    const val outputSlotMultiplier = 1.45f
    val visualizerHeight = 40.dp
    val stackArtwork = 280.dp
    /**
     * Overnight audit (21 November 2026): stacked, the controls block needs about this much height at its smallest zoom
     * (measured 303 dp at 800 x 600); the square shrinks to leave it, down to [stackArtworkMin]. At the window's
     * 800 x 600 minimum the volume row and the Lyrics / output / Queue row used to fall below the window.
     */
    val stackControlsMin = 320.dp
    val stackArtworkMin = 120.dp
    val pillHeight = 36.dp
    const val lyricAlpha = .92f
    /** Owner, 20 November (bug 8): the phone's player lyric line: the last line sung, held dimmed between lines. */
    const val lyricPastAlpha = .55f
    /** A word-timed line's words before the sweep reaches them (the phone's .45). */
    const val lyricSweepDim = .45f
    val lyricDot = 9.dp
    /** A dot's white before its third of the stretch, and how much it gains as it fills (the phone's .3 and .62). */
    const val lyricDotDim = .3f
    const val lyricDotLit = .62f
    val lyricRowHeight = 28.dp
    /** Secondary text and glyphs (format, quality, output, volume ends), and the volume track's unfilled part. */
    const val secondaryAlpha = .8f
    /** The artist under the title: white at 82 %, not the app's blue-grey muted, which sank into a darkened light cover. */
    const val artistAlpha = .82f
    const val trackAlpha = .30f
    /** The phone's readable tone: 48 % of the artwork's colour. */
    const val toneFactor = .48f
    /**
     * Owner, 21 November 2026: the phone's seek and volume bars (ThinSlider). No thumb at rest; the seek bar is 7 dp and
     * 12 while held, the volume bar 6 and 10; the played part is white at 92 % on 26 %. All are scaled with the controls.
     */
    /** The phone's controls column (360 dp less its 16 dp sides); the desktop's controls scale from it. */
    val phoneColumn = 328.dp
    /** Owner, 21 November 2026: the controls are laid out at the phone's width and scaled as one block, no smaller than this. */
    const val minPhoneZoom = .75f
    const val maxPhoneZoom = 1.35f
    /** Beside the cover, the controls take this share of the column's height so text and controls breathe; the turntable has the rest. */
    const val controlsHeightShare = .62f
    val seekIdle = 7.dp
    val seekHeld = 12.dp
    val volumeIdle = 6.dp
    val volumeHeld = 10.dp
    const val playedAlpha = .92f
    const val restAlpha = .26f
    /** The times under the bar, 12 sp at 70 % (55 % until owner, 22 November 2026: too faint over light covers), with
     * the quality between them: 12.5 sp beside a 14 dp headphones icon. */
    val timeSize = 12.sp.scaled()
    val qualitySize = 12.5.sp.scaled()
    val qualityIcon = 14.dp
    const val timeAlpha = .7f
    /** Most replayed: a 2 by 10 dp pink mark at 90 % on the bar, and a white pill on 12 % white above its end. */
    val replayMark = androidx.compose.ui.unit.DpSize(2.dp, 10.dp)
    val replayMarkCorner = 1.dp
    const val replayMarkAlpha = .9f
    /** Feature 25: the tallest point of the replay curve above the seek line. */
    val replayCurve = 14.dp
    const val replayCurveAlpha = .34f
    /** Feature 37: the gap between two songs of a long mix on the seek line. */
    val partGap = 2.dp
    const val replayPillWash = .12f
    /** Shuffle and repeat: white at 50 % when off; on, full white with a 4 dp dot under them. */
    const val toggleOffAlpha = .5f
    val activeDot = 4.dp
    /** The volume row: 48 dp tall, the quiet and loud speakers 20 dp at 50 %, 8 dp from the bar. */
    val volumeRow = 48.dp
    val volumeIcon = 20.dp
    const val volumeIconAlpha = .5f
    val volumeInset = 8.dp
    /** Lyrics, the output and the queue: three equal cells 62 dp tall, 24 dp icons, the output's name 11 sp at 55 %. */
    val bottomRow = 62.dp
    val bottomIcon = 24.dp
    val deviceName = 11.sp.scaled()
    /** The right column rises this far, in order, while the player opens (M23). */
    val riseDistance = 12.dp
}

/** Owner, 21 November 2026 (queue markup, from the phone's queue): the glass buttons, the artwork and the drag handle. */
internal object RiffQueuePanel {
    val pillHeight = 52.dp
    val pillGlyph = 22.dp
    val art = 56.dp
    val rowGap = 14.dp
    val handleWidth = 22.dp
    val handleBar = 3.dp
    val handleGap = 5.dp
    val edgeScrollZone = 64.dp
    val dropIndicatorHeight = 2.dp
}
