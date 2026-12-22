package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Recovery R4.15 (vision 2.6): the collection pages' split, cover overlay and list. */
internal object RiffCollection {
    /** The cover takes 9 of the 16 parts, the list 7. */
    const val coverShare = 9f / 16f
    val titlePad = 32.dp
    val artistSize = 17.sp.scaled()
    val detailSize = 14.sp.scaled()
    val detailGap = 10.dp
    val button = 20.dp
    val buttonGap = 12.dp
    val overPad = 32.dp
    const val overGradientStart = .60f
    val row = 56.dp
    val artwork = 40.dp
    val mark = 16.dp
    val lengthWidth = 52.dp
    /** Downloads: a file size ("10.4 MB") needs more room than a length. */
    val sizeWidth = 72.dp
    val more = 30.dp
    val coverCorner = 0.dp
    /** The artist photo fades into the colour from this point down. */
    const val fadeStart = .55f
    val photoMin = 320.dp
    val one = 1.dp
    /** The cover fades into the colour over its right edge. */
    const val sideFade = .30f
    val searchWidth = 280.dp
    /** The phone's exact stacked threshold. */
    val stackAspect = RiffImmersive.stackBelowAspect
    // Owner review, 19 November: the phone's header controls, sized for the desktop.
    /** Round Shuffle, Save and â‹®, and the big Play between them (the phone's 52 and 56). */
    val roundButton = 52.dp
    val playHeight = 56.dp
    val playGlyph = 26.dp
    val playText = 20.sp.scaled()
    /** The controls row never runs wider than this (owner, 21 November: Play and four round buttons). */
    val controlsWidth = 500.dp
    val downloadHeight = 44.dp
    val outline = 1.dp
    const val outlineAlpha = .45f
    /** Owner, 21 November 2026 (collection markup): the list's column header and the More by shelf's tiles. */
    val headerRow = 36.dp
    const val albumWeight = .8f
    val moreTile = 160.dp
    /** Owner, 21 November 2026 (artist markup): the big Play's width, the round portrait shown when the artist has no
     *  photo, and the name length past which the name drops to the smaller title and may wrap. */
    val artistPlayWidth = 160.dp
    val portrait = 200.dp
    const val longName = 24
    /** The song list starts below the top bar. */
    val listTop = 56.dp
    /** Stacked (a narrow window), the cover band takes this share of the page's height. */
    const val stackedCover = .5f
}

/** Recovery R4.18: Encore's two sentence sizes. */
internal object RiffEncoreText {
    val sentence = 17.sp.scaled()
    val facts = 14.sp.scaled()
    val calendarCell = 14.dp
    val calendarGap = 3.dp
    /** Owner, 21 November 2026 (Encore markup): the calendar grows with the page up to this cell, beside a weekday column;
     *  the headline's number tiles; the top lists' artwork. */
    val calendarMaxCell = 32.dp
    val weekdayWidth = 36.dp
    val tileNumber = 32.sp.scaled()
    val tilePad = 20.dp
    val topArt = 44.dp
    const val headlineWeight = 2.2f
    const val calendarWeight = 2f
}

/** Recovery R4.19: Settings' home rows and tiles. */
internal object RiffSettingsHome {
    /** Owner, 21 November 2026 (Settings markup): a slimmer account row with a bigger portrait; the tiles' badges. */
    val accountRow = 72.dp
    val portrait = 48.dp
    val badge = 44.dp
    val moodsRow = 52.dp
    val tileMin = 112.dp
    val tileGap = 14.dp
    val tileTint = .08f
    val icon = 28.dp
    val searchWidth = 420.dp
    val keycapText = 12.sp.scaled()
    val keycapCorner = 4.dp
    val look = androidx.compose.ui.graphics.Color(0xFFFF5EAC)
    val sound = androidx.compose.ui.graphics.Color(0xFF4F7CFF)
    val playback = androidx.compose.ui.graphics.Color(0xFF8B7CFF)
    val devices = androidx.compose.ui.graphics.Color(0xFF45B6FE)
    val lyrics = androidx.compose.ui.graphics.Color(0xFFB06CFF)
    val downloads = androidx.compose.ui.graphics.Color(0xFF2FBFB0)
    val library = androidx.compose.ui.graphics.Color(0xFF58B368)
    val about = androidx.compose.ui.graphics.Color(0xFFD9A441)
}

/** Recovery R4.22: shared state placeholders. */
internal object RiffStates {
    val emptyMax = 420.dp
    val chipHint = 90.dp
    /** Audit F16: enough placeholder tiles to fill the widest window; the rest are clipped. */
    const val skeletonTiles = 8
    val headingHint = 72.dp
}

/** Recovery R4.21: the shared dialog's numbers. */
internal object RiffDialog {
    val width = 440.dp
    val pad = 28.dp
    val titleSize = 20.sp.scaled()
    val bodySize = 15.sp.scaled()
    val destructive = androidx.compose.ui.graphics.Color(0xFFB3261E)
}

/** Recovery R4.19: the Account page's reading width. */
internal object RiffAccount { val maxWidth = 720.dp }

/** Recovery R4.21: the notice pill's own numbers. */
internal object RiffNoticeTokens {
    val height = 48.dp
    val messageWidth = 520.dp
    /** While a player fills the window the pill stands this far from its top, clear of its round top buttons. */
    val overPlayerTop = 76.dp
}

/** Recovery R4.21: the Sing pop-up's geometry. */
internal object SingPanelTokens {
    val width = 360.dp
    val barHeight = 3.dp
    val barCorner = 2.dp
}

/**
 * 0.50.0 Phase 2.4 (T4.4): the reusable Drift field's sink, scrim, zoom and fallback list. The spiral's own measures
 * live in `ui/kit/DriftLayout.kt`, which is pure geometry; these are the surfaces around it.
 */
internal object RiffDrift {
    /** Covers sink into the page under the heading and above the caption. */
    val sinkTop = 24.dp
    val sinkBottom = 88.dp
    val sink = 48.dp
    /** How far past the window a cover may still be composed while it slides in. */
    val spare = 110.dp
    /** The keyboard/screen-reader fallback list's row and its cover. */
    val fallbackRow = 56.dp
    val fallbackArt = 40.dp
    /** 10 % black at the field's edges, none inside. */
    const val faintAlpha = .1f
    /** A cover the lens has pushed out of sight keeps its layer but draws nothing. */
    const val hiddenAlpha = 0f
    /** The caption/sink scrim's middle and bottom stops. */
    const val scrimMidAlpha = .5f
    const val scrimBottomAlpha = .62f
    /** Zoom keeps a cover big enough to read and small enough to see several. */
    const val minZoom = .55f
    const val maxZoom = 2.6f
    /** A pointer moves the field this much less than itself, so the middle cover stays under it. */
    const val drag = 1.5f
    /** A flick goes on for this many seconds before it snaps. */
    const val flick = .22f
    /** One wheel notch: pan this many dp, or zoom by this share while Ctrl is held. */
    const val wheelPan = 18f
    /** G7: how long one notch glides, and how long after the last one the field settles on a cover. */
    const val wheelGlideMs = 140
    const val wheelRestMs = 160L
    const val wheelZoom = .0016f
}
