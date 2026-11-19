package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The mini player's numbers (vision 1.5): compact 360x132, expanded 360x460, 96 dp artwork, 32 dp circles. */
internal object RiffMini {
    val artwork = 96.dp
    val artworkCorner = 8.dp
    val circle = 32.dp
    val glyph = 18.dp
    val smallGlyph = 14.dp
    val playCircle = 38.dp
    val iconButton = 28.dp
    val pad = 12.dp
    val topPad = 6.dp
    val gap = 6.dp
    val cornerGap = 2.dp
    val seekHeight = 3.dp
    val seekTouch = 20.dp
    /**
     * Audit F3 (owner, 20 November): Windows keeps the top 8 dp for resizing the floating window, so the seek strip
     * starts below it: a 24 dp input strip with the 3 dp bar on its centre line.
     */
    val resizeEdge = 8.dp
    val topSeekTouch = 24.dp
    /** Audit A10: the corner buttons' width past the text column's 12 dp edge, kept clear on the title and artist lines. */
    val cornerReserve = 76.dp
    val titleSize = 15.sp
    val artistSize = 13.sp
    const val expandedArtworkShare = .40f
    /** Audit F9: the transport and Compact rows' fixed block, and the lyrics' smallest viewport. */
    val expandedControls = 112.dp
    val lyricsMin = 200.dp
    val none = 0.dp
    const val shelf = .70f
    val ink = Color(0xFF120A16)
}
