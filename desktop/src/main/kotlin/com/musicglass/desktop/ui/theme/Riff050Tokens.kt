package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 0.50.0 Phase 9.2: the styling the Theater, Podcasts, Radio, Encore, Home, Search, the mini player and the tray wrote
 * inline. `DesignLintTest` keeps `ui/theme` as the one home for a colour, a size, a corner or an alpha, so each object
 * below names what its surface measured, with the value unchanged.
 */
internal object Riff050 {
    /** The Theater's picture, controls, timeline, hover preview and settings bench. */
    internal object Theater {
        /** The fallback picture's top and the settings bench's own darkness. */
        val pictureTop = Color(0xFF12151F)
        val bench = Color(0xFF0B0D14)
        /** The double-tap total's veil, the controls scrim's two stops and the bench's near-opaque film. */
        const val doubleTapVeil = .55f
        const val scrimTop = .62f
        const val scrimBottom = .78f
        const val benchVeil = .96f
        /** The skip chips, the settings chips and the hover preview. */
        const val skipFill = .16f
        const val chipOn = .9f
        const val chipOff = .14f
        const val previewVeil = .82f
        /** The timeline's unplayed track and its thumb, held or at rest. */
        const val track = .28f
        val barHeld = 8.dp
        val barRest = 5.dp
        val chapterGap = 2.dp
        val thumbHeld = 8.dp
        val thumbRest = 6.dp
        /** Filling the window squares the picture's corners. */
        val cornerNone = 0.dp
        val doubleTapInset = 48.dp
        val controlsSide = 32.dp
        val controlsEdge = 20.dp
        val play = 72.dp
        val playGlyph = 34.dp
        val volumeWidth = 160.dp
        val skip = 56.dp
        val skipGlyph = 18.dp
        val chipHeight = 32.dp
        val chipPadX = 12.dp
        val chipPadY = 6.dp
        val timeline = 44.dp
        val preview = 176.dp
        val previewPad = 6.dp
        val previewGap = 2.dp
        val previewArt = 88.dp
        val benchWidth = 300.dp
        val settingRow = 34.dp
        val check = 16.dp
        /**
         * Owner, 12 December 2026 ("copy the exact layout and behaviour of the player on the phone app"): the phone's
         * `RiffFullPlayer` measures, for the Theater's round buttons, drawers, lock line and loading ring.
         */
        const val pillVeil = .48f
        const val phoneScrim = .72f
        val panel = Color(0xEC111218)
        const val soundOnlyFill = .12f
        val liveBadge = Color(0xFFD81B60)
        val phoneEdge = 20.dp
        val touch = 48.dp
        val touchGlyph = 24.dp
        val phonePlay = 64.dp
        val phonePlayGlyph = 34.dp
        val phoneSkip = 52.dp
        val phoneSkipGlyph = 30.dp
        val panelWidth = 310.dp
        val panelCorner = 10.dp
        val lockedLine = 3.dp
        val phoneVolumeWidth = 120.dp
        /** The loading ring drawn while a picture is on its way (YouTube Music's spinning line). */
        val spinner = 52.dp
        val spinnerStroke = 4.dp
        /** The seconds inside a skip arrow: the phone's `RiffPodcast.skip`, set low to sit in the arrow's circle. */
        val skipNumber = 10.sp
        val skipNumberLine = 12.sp
        val skipNumberDrop = 2.dp
    }

    /** Encore's heap hero, goal track, dial, heat map and settings sheet. */
    internal object EncorePage {
        val heapHeight = 220.dp
        val goalTrack = 2.dp
        val biggestArt = 96.dp
        val dialTick = 11.sp
        val dial = 260.dp
        val heatHeight = 150.dp
        val heatGap = 1.dp
        val heatCorner = 3.dp
        val settingsWidth = 420.dp
        /** The dial's rings: an hour with plays, and one without. */
        const val dialOn = .62f
        const val dialOff = .2f
        /** The heat map: the least a played day shows, the share the busiest adds, and a day with nothing. */
        const val heatFloor = .10f
        const val heatShare = .70f
        const val heatNone = .06f
    }

    /** The heap hero's floor line and the scrim under a genre cover's name. */
    internal object Heap {
        val floorLine = 2.dp
        const val floorLineVeil = .42f
        const val genreVeil = .72f
    }

    /** Home's mood sheet: the tones a mood falls back to, its tile, cover, ring and glyph. */
    internal object HomeMoods {
        val palette = listOf(Color(0xFF5B4A7A), Color(0xFF33597A), Color(0xFF2F6658), Color(0xFF7A4A33),
            Color(0xFF7A3B55), Color(0xFF5F5B2E), Color(0xFF3D4C86), Color(0xFF6A3F3F))
        val tileHeight = 96.dp
        val cover = 56.dp
        val coverInset = 10.dp
        val ring = 2.dp
        val glyph = 16.dp
    }

    /** Home's "Albums for you" covers, one step above the shared shelf tile. */
    internal object HomeStage {
        val albumTile = 192.dp
        val albumName = 17.sp
    }

    /** The Podcasts Film Stage, its player, the ruler and the seek strips. */
    internal object Podcasts {
        /** The Theater's cover is requested at this size. */
        val coverPixels = 1600.dp
        /** The stage's own 16:9 picture and the strip of heard air under it. */
        val frontWidth = 320.dp
        val frontHeight = 180.dp
        val frontScrim = .45f
        /** The heard share on the stage's picture and on a show page's row. */
        val progressHeight = 4.dp
        /** The film strip: its base, a frame, the needle's halo and its look marker. */
        val filmHeight = 54.dp
        val filmBase = Color(0xFF0B0D12)
        val frameBase = Color(0xFF1A1D26)
        val framePixels = 120.dp
        val frameGap = 1.dp
        val framePad = 4.dp
        const val frameDim = .45f
        const val frameDimHeld = .25f
        const val chapterTick = .55f
        const val needleHalo = .25f
        const val lookMarkerVeil = .9f
        val lookMarker = 3.dp
        val lookMarkerLift = 5.dp
        /** The two progress bars' height and rounded ends. */
        val barCorner = 2.dp
        val progressTrack = 3.dp
        const val progressTrackVeil = .22f
        /** Carry on's card and cover. */
        val carryWidth = 300.dp
        val carryHeight = 60.dp
        val carryCover = 44.dp
        val carryArt = 48.dp
        /** The ruler: its height, its baseline, its long and short marks, and an episode's mark. */
        val rulerHeight = 58.dp
        val rulerPerMinute = 4.dp
        val rulerBase = 16.dp
        val rulerLong = 14.dp
        val rulerShort = 7.dp
        val episodeMark = 10.dp
        val needleTop = 4.dp
        val needleBottom = 8.dp
        const val rulerOn = .7f
        const val rulerOff = .3f
        /** The ruler's read-off. */
        const val rulerOffVeil = .45f
        /** The show page's rows and the pick pills' limit. */
        val showRow = 48.dp
        val showRowPad = 6.dp
        val showBarTop = 3.dp
        val pickMax = 260.dp
        /** The episode player: its cover, play button and glyph, and the volume slider. */
        val playerArt = 88.dp
        val playerPlay = 40.dp
        val playerPlayGlyph = 20.dp
        val volumeWidth = 140.dp
        /** The player's seek strip: its height, the track and the thumb. */
        val seekStrip = 26.dp
        val seekBar = 7.dp
        val seekThumb = 5.dp
        const val seekTrack = .18f
    }

    /** Radio's building, sky, windows and rooms. */
    internal object Radio {
        /** The building's wall for each sky. */
        val wallNight = Color(0xFF171B2D)
        val wallDusk = Color(0xFF2A2136)
        val wallDay = Color(0xFF38435C)
        /** The sky's three stops for each sky. */
        val skyTopNight = Color(0xFF060A1C)
        val skyTopDusk = Color(0xFF241F52)
        val skyTopDay = Color(0xFF23507F)
        val skyMidNight = Color(0xFF1C2551)
        val skyMidDusk = Color(0xFF8D3F68)
        val skyMidDay = Color(0xFF4D82B3)
        val skyLowNight = Color(0xFF4B4A82)
        val skyLowDusk = Color(0xFFE88A5C)
        val skyLowDay = Color(0xFFA9C8DC)
        /** The moon, the roofs and the one breathing lamp. */
        val moonDusk = Color(0xFFFFD9A0)
        val moon = Color(0xFFF4F1E8)
        val roof = Color(0xFF0A0D17)
        val lamp = Color(0xFFFFD27A)
        /** A lit window's dim and its rule; a dark window's cell and curtains. */
        val windowVeil = Color(0xFF0B0F1C)
        val windowLine = Color(0xFF1B2030)
        val darkCell = Color(0xFF12151F)
        val curtain = Color(0xFF0A0C12)
        /** The LIVE badge's deep pink. */
        val liveBadge = Color(0xFFB01645)
        /** The moon's size and where it hangs. */
        val moonSize = 24.dp
        val moonRight = 57.dp
        val moonTop = 35.dp
        /** Each roof step's drop from the skyline, and the lamp's dot and lift. */
        val roofStep = 34.dp
        val roofLow = 12.dp
        val roofMid = 54.dp
        val roofHigh = 80.dp
        val roofTall = 96.dp
        val roofSmall = 22.dp
        val roofWide = 62.dp
        val roofEdge = 30.dp
        val lampDot = 3.6.dp
        val lampLift = 24.dp
        /** The 2 dp rule across a window. */
        val windowRule = 2.dp
        /** The keep button and its glyph. */
        val keepButton = 26.dp
        val keepGlyph = 14.dp
        /** The room's picture source, its chrome above the picture and its least height. */
        val roomPixels = 1600.dp
        val roomChrome = 116.dp
        val roomLeast = 120.dp
        val playGlyph = 26.dp
        val volumeMax = 280.dp
        /** The LIVE badge's padding, gap and dot. */
        val badgePadX = 10.dp
        val badgePadY = 4.dp
        val badgeGap = 6.dp
        val badgeDot = 6.dp
        /** The Listen / Watch pill and its lens inset. */
        val pillWidth = 196.dp
        val pillHeight = 44.dp
        val pillInset = 4.dp
        /** The room's round glass button. */
        val roomButton = 40.dp
        val roomButtonGlyph = 20.dp
        /** The building, its sky and one window. */
        val buildingHeight = 340.dp
        val skyHeight = 168.dp
        val windowWidth = 148.dp
        val windowHeight = 83.dp
        /** The stars at night and at dusk. */
        const val starNight = .75f
        const val starDusk = .3f
        /** The moon's halo, the roofs, the lamp and a window's rule. */
        const val moonHalo = .35f
        const val roofVeil = .82f
        const val lampGlow = .9f
        const val ruleVeil = .8f
        /** The wash over a playing window, a listeners' chip and the keep button. */
        const val playingWash = .14f
        const val listenersVeil = .55f
        const val keepVeil = .45f
        /** The room's own veil and the picture's top and bottom scrim. */
        const val roomVeil = .9f
        const val pictureTop = .18f
        const val pictureBottom = .62f
        const val buttonVeil = .45f
    }

    /** Search's Best Match and rich recents. */
    internal object Search {
        val compactRow = 48.dp
        val compactArtwork = 36.dp
        val compactGlyph = 16.dp
        val bestSmallArt = 128.dp
        val recentArt = 72.dp
        val recentArtistArt = 56.dp
        val recentWidth = 104.dp
        val recentArtistWidth = 92.dp
        val recentRow = 150.dp
    }

    /** The mini player's output badge, its peek lines and rows. */
    internal object Mini {
        val outputBadge = 22.dp
        val outputGlyph = 14.dp
        const val outputVeil = .55f
        val peekLine = 34.dp
        val peekRow = 40.dp
    }

    /** The tray's Speed Dial chip. */
    internal object Tray {
        val chip = 40.dp
    }
}
