package com.musicglass.desktop

import androidx.compose.ui.unit.dp

/**
 * Recovery R4.7: the vision's floating player bar and its volume pill. The bar is slimmer than the old 88 dp dock (76 dp,
 * checked against the reference's proportions), floats 12 dp above the window, keeps 12 dp from the sidebar and the right
 * edge, and its seek bar stops at 560 dp.
 */
internal object RiffPlayerBar {
    val height = 72.dp
    /** Owner, 20 November 2026: the held seek thumb, the phone's 24 by 12 dp (`seekThumbSpace` twice by once). */
    val seekThumb = androidx.compose.ui.unit.DpSize(24.dp, 12.dp)
    /** Between the window's bottom edge (and its sides) and the bar: the sidebar card's gap (owner, 20 November 2026). */
    val float = 12.dp
    /** What the floating bar takes from the bottom of the window: the bar and its gap under it. */
    val footprint = height + float
    /** Audit A6/S2 (owner, 20 November): scroll space after a page's last item, so it scrolls clear of the bar. */
    val clearance = footprint + 12.dp
    /** From the sidebar's right edge (and the window's right edge) to the bar. */
    val sideGap = 12.dp
    /** The left block: previous, play, next and the time. */
    val leftWidth = 270.dp
    /** The middle block (artwork, two lines, like, menu) and its text column. */
    val middleMax = 560.dp
    val textMax = 360.dp
    /** The seek bar's touch strip is centred on the bar's top edge, kept slim so it never steals clicks from bar buttons. */
    val seekHitHeight = 14.dp
    val seekOverhang = 7.dp
    /** Generous vertical hit target for bar icons inside the 72 dp bar, clear of the top seek strip. */
    val iconHitHeight = 48.dp
    /**
     * Owner, 20 November 2026 ("the mini player bar should have liquid glass as well"): a floating card of Kyant's liquid
     * glass with the sidebar card's corner, so the lens bends the page at its rounded edge. It was a square strip under a
     * 58 % black veil, which hid the glass.
     */
    val corner = 22.dp
    /**
     * Owner, 21 November 2026 (Home markup, change 5): the bar's own film over the Dock glass. With the Dock's 30 % this
     * makes about 55 %, short of the 58 % veil that hid the glass on 20 November, enough to stop words reading through.
     */
    const val FILM = .35f
    val artwork = 52.dp
    val artworkCorner = 8.dp
    /** The seek bar's own limit. */
    val seekMax = 560.dp
    /** Owner, 21 November 2026: bigger icons, the phone's plain play and fast-forward glyphs, no circle. */
    val icon = 40.dp
    val iconSize = 24.dp
    val skipGlyph = 32.dp
    val playGlyph = 38.dp
    val play = 48.dp
    /** The volume pill, entirely above the bar with this gap between the bar's top and the pill's bottom. */
    val volumeGap = 10.dp
    val volumeWidth = 52.dp
    /** The volume pill hides this long after the last wheel notch. */
    const val volumePillHoldMs = 1200
    val volumeHeight = 196.dp
    /** The vertical slider's own track: 24 dp wide, the rest of the pill's height after its label and padding. */
    val volumeSliderWidth = 24.dp
    /** The percentage line's height plus the pill's top and bottom padding, taken off the slider's track. */
    val volumeChromeHeight = 60.dp
    val volumeSliderMin = 40.dp
    /** The right-hand group's least width, so the five icons keep their order when the window is thin. */
    val rightMin = 216.dp
    val volumeCloseDelayMs = 250
    /** Owner fix 5: the drag lyric floats above the whole bar to clear the play circle. */
    val lyricBubbleHeight = 30.dp
    val lyricBubbleLift = 8.dp
    val lyricBubbleMaxWidth = 360.dp
    /** Audit A2: the replay pill floats above the seek line on its own, so the line never moves. */
    val replayLift = 44.dp
    /** One mouse-wheel notch over the icon or the pill. */
    const val WHEEL_STEP = .05f
}
