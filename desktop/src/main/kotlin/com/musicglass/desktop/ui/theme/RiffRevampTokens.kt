package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Geometry for the owner's 30-mockup desktop review. Existing type and motion tokens remain shared. */
internal object RiffRevamp {
    val bentoBreak=720.dp
    /** Owner, 22 November 2026: settings cards sit in columns at least this wide, beside and under each other. */
    val settingsColumn=340.dp
    /** The Gradient background swatches in Look & feel (owner, 22 November 2026). */
    val gradientSwatchWidth=96.dp
    val gradientSwatchHeight=54.dp
    val readingWidth=1120.dp
    val dropHeight=168.dp
    val blendCode=320.dp
    val blendMax=960.dp
    val blendHeight=620.dp
    val trayWidth=360.dp
    val trayHeight=400.dp
    val miniMenuWidth=340.dp
    val miniMenuHeight=520.dp
    val dropStroke=1.dp
    /** Overnight wireframes, 22 November 2026. */
    val glassPreviewHeight=88.dp
    val importDropHeight=240.dp
    val accountPortrait=96.dp
    val factKeyWidth=168.dp
    val aboutLogo=56.dp
    val destructiveText=Color(0xFFFFA4B0)
    val help=Color(0xFFBCB1CC)
    const val cardTint=.08f
    const val dragTint=.12f
}

internal object CommandBoxTokens {
    val width = 640.dp
    val fieldHeight = 56.dp
    val rowHeight = 48.dp
    val listHeight = 432.dp
    val cover = 36.dp
}

internal object WorldRadioTokens {
    val listHeight = 440.dp
    val rowHeight = 56.dp
}

internal object BookletTokens {
    val width = 980.dp
    val stage = 560.dp
    val thumb = 72.dp
}

/** The year's pictures are drawn at one pixel to the dp, 1080 by 1350. */
internal object YearCardTokens {
    val pad = 72.dp
    val gap = 24.dp
    val rowGap = 32.dp
    val corner = 24.dp
    val cover = 640.dp
    val coverSmall = 420.dp
    val rowCover = 128.dp
    val heading = 44.sp
    val big = 104.sp
    val bigLine = 112.sp
    val row = 44.sp
    val detail = 32.sp
    val line = 52.sp
    val dialog = 620.dp
    val preview = 600.dp
    const val coverPixels = 1024
    const val topShade = .55f
}

internal object EncoreCardTokens {
    val width = 560.dp
    val cover = 88.dp
    val chartHeight = 96.dp
    val barGap = 4.dp
    val barFloor = 3.dp
    val dayListHeight = 360.dp
    val lovedCover = 148.dp
}
