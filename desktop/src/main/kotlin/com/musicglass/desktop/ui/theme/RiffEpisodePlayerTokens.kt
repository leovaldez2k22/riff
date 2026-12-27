package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Owner, 9 December 2026 ("podcasts should function exactly like the phone"): the episode player's sizes and type,
 * ported from the phone's `RiffPodcast` player values (PageTokens.kt) and the phone's `EpisodePlayer.kt` alphas.
 */
internal object RiffEpisodePlayer {
    val ground = Color(0xFF0C0C0F)
    val celluloid = Color(0xFF08080A)
    val pageWidest = 640.dp
    val edge = 20.dp
    val gap = 12.dp
    val between = 34.dp
    /** Clears the Listen and Watch switch with room to spare. */
    val playerTop = 104.dp
    val cover = 262.dp
    val coverLeast = 120.dp
    val coverCorner = 20.dp
    val pictureCorner = 12.dp
    val findPad = 18.dp
    val control = 52.dp
    val play = 76.dp
    val playIcon = 38.dp
    val skipIcon = 36.dp
    val skipNumberTop = 2.dp
    val chapterTime = 60.dp
    val chapterEdge = 2.dp
    val chapterRowMin = 48.dp
    val chapterRowPadY = 6.dp
    val touch = 48.dp
    val barPadX = 16.dp
    val barPadY = 12.dp
    val iconSize = 24.dp
    val pillHeight = 36.dp
    val pillPadX = 16.dp
    val pillGap = 4.dp
    val pillIcon = 18.dp
    val fullButtonInset = 10.dp
    /** The film strip (`RiffPodcast.film`, `holes`, `frameGap`, `holeStep`, `hole`, `holeHigh`, `holeEdge`, `mark`, `needle`). */
    val film = 66.dp
    val holes = 11.dp
    val frameGap = 1.5.dp
    val holeStep = 15.dp
    val hole = 7.dp
    val holeHigh = 5.dp
    val holeEdge = 3.dp
    val mark = 2.dp
    val needle = 3.dp
    val filmTop = 22.dp
    val frame = 78.dp
    val queueWidth = 460.dp
    /** Owner's bug round, 10 December 2026 (PC1): the queue floats as a rounded card inside the window's edge. */
    val queueInset = 16.dp
    val queueCorner = 24.dp
    /** The output row and the sleep countdown under the controls (the phone's AudioOutputControls, SleepTimerCountdown). */
    val outputTop = 8.dp
    val sleepIcon = 13.dp
    val sleepGap = 5.dp
    /**
     * Owner, 10 December 2026 (chapters hidden below the fold): from [besideFrom] wide the chapters and notes stand
     * beside the player, [beside] wide, [besideGap] from it, each column scrolling on its own.
     */
    val besideFrom = 1080.dp
    val beside = 420.dp
    val besideGap = 40.dp
    /** Full screen in place (owner, 10 December 2026): the bar along the picture's foot. */
    val fullBarPad = 24.dp
    val fullBarGap = 16.dp

    /** 28 December 2026: what stands under the picture (title, film, buttons, output), kept in the window: on a laptop its last row was cut off. */
    val watchBelow = 392.dp
    val watchLeast = 200.dp

    const val coverShare = .38f
    const val watchShare = .62f
    const val wide = 16f / 9f
    const val toneMid = .55f
    const val toneMix = .6f
    const val darkButton = .28f
    const val soundOnlyGround = .34f
    const val fullButtonGround = .5f
    const val fullShade = .6f
    const val chapterBar = .1f
    const val chapterHeard = .17f
    const val leastBar = .03f
    const val aboutAlpha = .86f
    const val chapterTimeAlpha = .85f
    const val dim = .62f
    const val holeAlpha = .34f
    const val stillLight = .55f
    const val chapterShade = .4f
    const val chapterLine = .8f
    const val needleGlow = .28f
    const val barShade = .8f
    const val backSeconds = 15
    const val forwardSeconds = 30

    val episode = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.Bold, fontSize = mockSp(21f), lineHeight = mockSp(25f), letterSpacing = (-0.024f).em)
    val show = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = mockSp(16f), lineHeight = mockSp(21f))
    val moment = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.Bold, fontSize = mockSp(13.5f), lineHeight = mockSp(18f), fontFeatureSettings = "tnum")
    val line = TextStyle(fontFamily = SfProDisplayFamily, fontSize = mockSp(13.5f), lineHeight = mockSp(18f), fontFeatureSettings = "tnum")
    val head = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.Bold, fontSize = mockSp(22f), lineHeight = mockSp(26f), letterSpacing = (-0.023f).em)
    val title = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = mockSp(15f), lineHeight = mockSp(19f))
    val chapter = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.Medium, fontSize = mockSp(15f), lineHeight = mockSp(19f))
    val about = TextStyle(fontFamily = SfProDisplayFamily, fontSize = mockSp(15f), lineHeight = mockSp(21f))
    val skip = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.Bold, fontSize = mockSp(10f), lineHeight = mockSp(12f))
    val sleep = TextStyle(fontFamily = SfProDisplayFamily, fontSize = mockSp(11f), lineHeight = mockSp(14f), fontFeatureSettings = "tnum")
    val button = TextStyle(fontFamily = SfProDisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = mockSp(15f), lineHeight = mockSp(19f))
}
