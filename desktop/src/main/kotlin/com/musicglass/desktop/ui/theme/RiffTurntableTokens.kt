package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The full player's turntable (owner, 19 November): a photo-real record drawn in code. Every size is a share of the
 * record's radius R, so it stays sharp at any window size; the light comes from the top left, like the glass.
 */
internal object RiffTurntable {
    /** The record's diameter as a share of the deck's height and width (the arm needs room on the right), and its centre. */
    const val heightShare = .86f
    const val widthShare = .70f
    const val centreX = .40f
    const val centreY = .5f

    // Radii, as shares of R.
    const val matEdge = 1.035f
    const val lip = .985f
    const val grooveOuter = .965f
    const val grooveInner = .37f
    const val runOut = .345f
    const val label = .33f
    const val textBand = .062f
    const val spindle = .022f
    const val grooveCount = 120
    /** The tonearm's needle runs from the outer groove inward as the song plays. */
    const val needleStart = .94f
    const val needleEnd = .39f

    // The straight tonearm: its pivot sits up and to the right of the record; lengths are shares of R.
    const val pivotX = 1.13f
    const val pivotY = -.80f
    const val armLength = 1.30f
    const val armTube = .022f
    const val armBehind = .20f
    const val counterweightStart = .19f
    const val counterweightEnd = .33f
    const val counterweightThickness = .085f
    const val knurls = 9
    const val headshellStart = .84f
    const val headshellWidth = .07f
    const val cartridgeLength = .11f
    const val cartridgeWidth = .05f
    const val fingerLift = .07f
    const val bearing = .085f
    const val bearingBase = .135f
    const val screw = .012f
    const val armRestX = 1.13f
    const val armRestY = .24f
    const val armRest = .028f
    const val cueLeverX = 1.33f
    const val cueLeverY = -.60f
    const val cueLeverLength = .16f
    const val cueLeverWidth = .03f
    /** The arm resting off the record: its needle straight below the pivot, by the arm rest. */
    const val restAngleDegrees = 90f

    // Shadows: the record on the platter and the arm on the record, from a light at the top left.
    const val shadowDx = .025f
    const val shadowDy = .045f
    const val recordShadow = .55f
    const val armShadow = .34f

    // Vinyl, grooves and sheen.
    val vinylDeep = Color(0xFF070708)
    val vinylBody = Color(0xFF141417)
    val mat = Color(0xFF1C1B1E)
    val matRim = Color(0xFF2A292D)
    const val grooveBright = .075f
    const val grooveDim = .02f
    const val grooveGlint = .11f
    const val runOutSheen = .06f
    const val lipLight = .22f
    const val lipDark = .5f
    const val sheen = .16f
    /** The two light bands' half-width in degrees, and where they sit (fixed to the window, not the record). */
    const val sheenSpread = 16f
    const val sheenOpposite = .1f
    /** White at no strength, so the sheen fades without a grey fringe. */
    const val clear = 0f
    const val sheenAngle = 222f

    // Label.
    const val labelMatte = .10f
    const val labelGrain = .05f
    const val grainSpecks = 260
    const val labelBand = .55f
    const val labelText = .9f
    val labelTextSize = 11.sp
    /** The label text's size as a share of R, and the smallest size worth printing. */
    const val labelTextShare = .075f
    const val labelTextMinPx = 7f
    const val labelTextLetterGap = 1.06f
    /** The text runs round at most this share of the label. */
    const val labelTextArc = .92f

    // Metal.
    val metalLight = Color(0xFFE9EAEE)
    val metalMid = Color(0xFFA6A8AF)
    val metalDark = Color(0xFF4A4C52)
    val metalShadow = Color(0xFF26272B)
    val cartridge = Color(0xFF111113)
    val cartridgeEdge = Color(0xFF3A3A3F)
    val screwColour = Color(0xFF2E2F33)

    // Section rings (6): smooth glossy bands where each part of the song begins, and the tag naming the part.
    const val ringBand = .016f
    const val ringEdge = .30f
    const val ringSheen = .12f
    const val ringLit = .55f
    const val ringGloss = .5f
    /** A click this close to a ring, as a share of R, jumps to it. */
    const val ringGrab = .022f
    const val sectionTag = .72f
    const val sectionPad = .6f
    const val sectionTextMinPx = 10f
    /** Loud seconds pack the grooves tighter: a silent second still weighs this much. */
    const val grooveQuietWeight = .35f
    const val leadGrooves = 3

    // Two decks during an Automix blend (10): the second record opens beside the first, with a crossfader below.
    const val splitMs = 600
    /** The arriving or leaving deck's narrowest share of the row, so it never lays out at zero width. */
    const val splitFloor = .001f
    val faderHeight = 22.dp
    const val faderShare = .34f
    const val faderSlot = .16f
    const val faderKnob = .7f
    const val faderTicks = 10
    /** How often the player looks again for a song's shape while it is still being measured. */
    const val shapePollMs = 3_000L
    /** While two decks share the row, its width to height, so both records fill it and the crossfader sits under them. */
    const val blendAspect = 2.4f

    // Dust (only with Vinyl sound on).
    const val dustSpecks = 18
    const val dust = .35f

    // Motion: 33⅓ rpm is 200 degrees a second; the record slows to a stop on pause and spins back up on play.
    const val degreesPerSecond = 200f
    /** One rpm is six degrees a second (8: the spin follows the song's tempo). */
    const val degreesPerRpmSecond = 6f
    const val spinUpMs = 700
    const val spinDownMs = 1100
    /** A drag on the vinyl scrubs about 8 seconds per turn; a quick sideways flick skips. */
    const val scrubMsPerTurn = 8_000f
    const val flickShare = .45f
    const val flickMs = 320L
    const val slideMs = 420
    /** The tonearm can be picked up this close to its needle, as a share of R. */
    const val armGrab = .16f
    val heartSize = 64.dp
    const val heartRise = .45f
    const val heartMs = 700
    const val heartScale = .6f
    /** The opening artwork rounds from a square into the circular label. */
    const val morphRoundPercent = 50f
    /** The record fades in with the player's opening, from this share of it. */
    const val riseStart = .3f
}
