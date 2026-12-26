package com.musicglass.personal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The sizes of 0.46.0's own pages, one object a page. What several screens share is in DesignTokens.kt.

internal object PlayerBottom {
    val icon = 30.dp
    /** One line for the three icons and one under it for the device's name, so a name never moves an icon. */
    val iconLine = 44.dp
    val nameLine = 28.dp
    val row = 72.dp
    val name = TextStyle(fontFamily = InterFamily, fontSize = 14.sp.scaled(), lineHeight = 17.sp.scaled())
    /** The middle column's share beside 1 for each side: room for a longer name. */
    const val MIDDLE = 1.45f
}

/** The card that opens the year's story. */
internal object RiffToyCard {
    val height = 112.dp
    val year = 40.sp.scaled()
}

/** The queue page (0.46.0): its sizes. The covers' own are in [queueCoverDp]. */
internal object RiffQueuePage {
    val edge = 20.dp
    val between = 14.dp
    val afterCover = 15.dp
    val header = 64.dp
    val round = 48.dp
    val bar = 68.dp
    val barEdge = 14.dp
    val barBottom = 18.dp
    val heading = 66.dp
    /** From this text size on, the second line may take two. */
    const val largeText = 1.3f
    val lift = 8.dp
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 17.sp.scaled(), fontWeight = FontWeight.Bold)
    val playing = TextStyle(fontFamily = InterDisplayFamily, fontSize = 24.sp.scaled(), lineHeight = 28.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp.scaled())
    val next = TextStyle(fontFamily = InterDisplayFamily, fontSize = 20.sp.scaled(), lineHeight = 23.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.4).sp.scaled())
    val soon = TextStyle(fontFamily = InterFamily, fontSize = 18.sp.scaled(), lineHeight = 21.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp.scaled())
    val later = TextStyle(fontFamily = InterFamily, fontSize = 16.5.sp.scaled(), lineHeight = 20.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.25).sp.scaled())
    val small = TextStyle(fontFamily = InterFamily, fontSize = 14.sp.scaled(), lineHeight = 18.sp.scaled(), fontFeatureSettings = RiffText.TABULAR)
    val bold = TextStyle(fontFamily = InterFamily, fontSize = 15.5.sp.scaled(), lineHeight = 19.sp.scaled(), fontWeight = FontWeight.SemiBold, fontFeatureSettings = RiffText.TABULAR)
    val autoplay = TextStyle(fontFamily = InterDisplayFamily, fontSize = 20.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    /** A cover's corner grows a little with it. */
    fun corner(side: Dp) = 8.dp + side * .08f
    val heldCorner = 22.dp
    val progress = 5.dp
    val removeIcon = 22.dp
    /** How far a row is pulled to the left before letting go removes it. */
    val removePull = 70.dp
    /** Within this of the list's ends a held song scrolls it. */
    val scrollEdge = 90.dp
    val barWidest = 520.dp
}

/** Records: the sleeve, the disc and the marks around them (artist page, "See all", Library). */
internal object RiffRecord {
    val equalizer = 22.dp
    val vinyl = androidx.compose.ui.graphics.Color(0xFF17171A)
    val groove = androidx.compose.ui.graphics.Color(0xFF2B2B30)
    val hole = androidx.compose.ui.graphics.Color(0xFF0C0C0E)
    val corner = 8.dp
    val lift = 16.dp
    val grooves = 3.dp
    val line = 1.dp
}

/** "See all" of an artist: the field and the wall of posters. */
internal object RiffPosters {
    val head = 128.dp
    val caption = 76.dp
    val captionTop = 64.dp
    /** Over this far covers sink into the page under the heading and above the caption. */
    val sink = 66.dp
    val fieldCorner = 14.dp
    /** Round the cover that is playing, before the field makes it smaller. */
    val ring = 5.dp
    val gap = 2.dp
    val corner = 0.dp
    /** The band of colour under a small tile's picture. */
    val words = 46.dp
    val side = 9.dp
    val up = 5.dp
    val upMost = 30.dp
    val beside = 92.dp
    /** From this width on the wall has equal tiles only, about this wide. */
    val wide = 640.dp
    val tile = 160.dp
    /** Lower than this (a phone on its side) the field has no room between the head and the player. */
    val low = 460.dp
    val busy = 18.dp
    val card = 420.dp
    val cardCorner = 28.dp
    val cardTop = 74.dp
    val rise = 40.dp
    val sleeve = 204.dp
    val disc = 38.dp
    val discPlaying = 62.dp
    /** Names on a tile of a third, a half, two thirds and all of the width. */
    val names = listOf(
        TextStyle(fontFamily = InterFamily, fontSize = 12.5.sp.scaled(), lineHeight = 15.sp.scaled(), fontWeight = FontWeight.SemiBold),
        TextStyle(fontFamily = InterFamily, fontSize = 16.sp.scaled(), lineHeight = 19.sp.scaled(), fontWeight = FontWeight.SemiBold),
        TextStyle(fontFamily = InterDisplayFamily, fontSize = 21.sp.scaled(), lineHeight = 24.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp.scaled()),
        TextStyle(fontFamily = InterDisplayFamily, fontSize = 32.sp.scaled(), lineHeight = 34.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1).sp.scaled()))
}

/** The Library: its head, its field and its list. */
internal object RiffLibrary {
    val head = 184.dp
    /** Lower than this the field has no room. */
    val low = 520.dp
    val shortcut = 54.dp
    val shortcutCorner = 17.dp
    val shortcutSide = 10.dp
    val line = 1.dp
    val row = 74.dp
    val cover = 58.dp
    val coverCorner = 9.dp
    val coverGap = 14.dp
    /** Widescreen thumbnail width for video list rows (Artist → Videos → See all). */
    val videoThumb = 96.dp
    /** The list sinks into the page under the head over this far. */
    val soft = 18.dp
    val ground get() = if (BlackPages.on) Color.White.copy(alpha = .1f) else Color.Black.copy(alpha = .27f)
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 29.sp.scaled(), lineHeight = 36.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1).sp.scaled())
    val shortcutName = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp.scaled(), lineHeight = 18.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp.scaled())
    val shortcutLine = TextStyle(fontFamily = InterFamily, fontSize = 12.5.sp.scaled(), lineHeight = 16.sp.scaled(), fontFeatureSettings = RiffText.TABULAR)
    val name = TextStyle(fontFamily = InterFamily, fontSize = 16.5.sp.scaled(), lineHeight = 21.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp.scaled())
}

/** Search: the best match as a large cover, the list under it, and the field at the bottom. */
internal object RiffSearch {
    val field = 48.dp
    val fieldEdge = 16.dp
    /** Visual height and horizontal padding of compact search tags (wrapped in a 48 dp touch target). */
    val tagVisual = 34.dp
    val tagPadH = 12.dp
    /** Between the field and the keyboard. */
    val overKeys = 10.dp
    /** The shell's own gap over the mini player is wider than the field needs. */
    val overChrome = 6.dp
    val best = 104.dp
    val bestCorner = 14.dp
    val bestTop = 12.dp
    val bestUnder = 22.dp
    val slide = 120.dp
    val button = 54.dp
    /** On a wide or a low window the cover stays beside its name. */
    val widest = 600.dp
    val low = 480.dp
    val bestWide = 180.dp
    val row = 60.dp
    val cover = 44.dp
    val coverCorner = 8.dp
    val tile = 156.dp
    val tileRound = 150.dp
    val tileWide = 260.dp
    val tileCorner = 14.dp
    val found = 180.dp
    val foundTyping = 156.dp
    val foundArtist = 180.dp
    val foundCorner = 16.dp
    /** A cover's share of the window's height at most. */
    const val FOUND_SHARE = .36f
    const val FOUND_SHARE_TYPING = .27f
    val gridTile = 172.dp
    val ink = Color(0xFF111111)
    val hint = Color(0xFF55555F)
    val paper = Color(0xFFF9F8FC)
    val ground = Color(0xFF242424)
    val chip = Color(0xA8000000)
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 34.sp.scaled(), lineHeight = 41.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1.4).sp.scaled())
    val input = TextStyle(fontFamily = InterFamily, fontSize = 16.sp.scaled(), lineHeight = 21.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp.scaled(), color = ink)
    val tagText = TextStyle(fontFamily = InterFamily, fontSize = 13.5.sp.scaled(), lineHeight = 17.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val bestSmall = TextStyle(fontFamily = InterDisplayFamily, fontSize = 27.sp.scaled(), lineHeight = 29.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.9).sp.scaled())
    val bestLarge = TextStyle(fontFamily = InterDisplayFamily, fontSize = 36.sp.scaled(), lineHeight = 38.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp.scaled())
    val name = TextStyle(fontFamily = InterFamily, fontSize = 15.5.sp.scaled(), lineHeight = 19.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.25).sp.scaled())
    val line = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 17.sp.scaled(), fontFeatureSettings = RiffText.TABULAR)
    val words = TextStyle(fontFamily = InterDisplayFamily, fontSize = 29.sp.scaled(), lineHeight = 35.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1).sp.scaled())
}

/** Home: its head, its shelves and the moods. */
internal object RiffHome {
    val between = 34.dp
    /** A page of songs, and how much of the next one shows. */
    val songs = 356.dp
    val nextSongs = 37.dp
    val large = 262.dp
    /** A mix, a forgotten favourite. */
    val mix = 300.dp
    val mixHigh = 318.dp
    val mixCorner = 26.dp
    val fanEdge = 14.dp
    val fanTop = 46.dp
    val fanSmall = 132.dp
    val fanFront = 184.dp
    val frontTop = 26.dp
    val frontLift = 14.dp
    val moodName = 190.dp
    val mood = 150.dp
    val moodAll = 60.dp
    val moodHigh = 92.dp
    val moodCorner = 20.dp
    val moodCover = 74.dp
    val moodOut = 6.dp
    val ring = 3.dp
    val head = TextStyle(fontFamily = InterDisplayFamily, fontSize = 25.sp.scaled(), lineHeight = 28.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1).sp.scaled())
    val line = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp.scaled(), lineHeight = 19.sp.scaled())
    val name = TextStyle(fontFamily = InterFamily, fontSize = 20.sp.scaled(), lineHeight = 24.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    /** On a speed dial tile's cover, over its shade ([SPEED_DIAL_SCRIM_DP]). */
    val dialName = TextStyle(fontFamily = InterFamily, fontSize = 11.sp.larger(), lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
    val moodTitle = TextStyle(fontFamily = InterFamily, fontSize = 18.sp.scaled(), lineHeight = 21.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp.scaled())
}

/** The artist page. */
internal object RiffArtist {
    val edge = 20.dp
    val heroMost = 430.dp
    val heroLeast = 300.dp
    val bar = 56.dp
    val action = 52.dp
    val barButton = 44.dp
    val section = 32.dp
    val heading = 56.dp
    val song = 68.dp
    val songCorner = 16.dp
    val between = 8.dp
    /** The bar of a song starts under its cover, this far in. */
    val playsFrom = 56.dp
    val playsFade = 12.dp
    val stage = 356.dp
    val album = 222.dp
    val albumTop = 112.dp
    val single = 190.dp
    val singleTop = 128.dp
    /** How far the records beside the front one stand, and each one after that. */
    val albumStep = 112.dp
    val singleStep = 100.dp
    val farStep = 50.dp
    /** A finger's way for one record. */
    val drag = 130.dp
    val discAlbum = 54.dp
    val discSingle = 50.dp
    val discPlaying = 104.dp
    val panelTop = 10.dp
    val panelUnder = 28.dp
    val track = 44.dp
    val trackNumber = 22.dp
    val trackLength = 38.dp
    val info = 60.dp
    val video = 214.dp
    /** Shelves of other things, square covers. */
    val other = 154.dp
    val videoCorner = 20.dp
    val smallCorner = 14.dp
    val fan = 108.dp
    val widest = 620.dp
    val name = TextStyle(fontFamily = InterDisplayFamily, fontSize = 44.sp.scaled(), lineHeight = 46.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp.scaled())
    val heads = TextStyle(fontFamily = InterDisplayFamily, fontSize = 23.sp.scaled(), lineHeight = 28.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp.scaled())
    val record = TextStyle(fontFamily = InterDisplayFamily, fontSize = 22.sp.scaled(), lineHeight = 25.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    val title = TextStyle(fontFamily = InterFamily, fontSize = 15.5.sp.scaled(), lineHeight = 20.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontFamily = InterFamily, fontSize = 15.sp.scaled(), lineHeight = 23.sp.scaled())
    val small = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 17.sp.scaled(), fontFeatureSettings = RiffText.TABULAR)
    val tiny = TextStyle(fontFamily = InterFamily, fontSize = 12.sp.scaled(), lineHeight = 15.sp.scaled(), fontWeight = FontWeight.Medium)
    val number = TextStyle(fontFamily = InterDisplayFamily, fontSize = 20.sp.scaled(), lineHeight = 22.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    val button = TextStyle(fontFamily = InterFamily, fontSize = 16.sp.scaled(), lineHeight = 20.sp.scaled(), fontWeight = FontWeight.SemiBold)
}

/** Radio: the building and the rooms in it. */
internal object RiffRadio {
    val blur = 26.dp
    val edge = 20.dp
    /** How much of the page the sky takes; it goes on behind the chips and the roof. */
    val sky = 116.dp
    val skyAll = 220.dp
    val roof = 132.dp
    val moon = 46.dp
    val bar = 76.dp
    val floorTop = 20.dp
    val floorEdge = 7.dp
    val between = 13.dp
    val rows = 16.dp
    val glass = 69.dp
    val window = 122.dp
    val frame = 3.dp
    val bars = 3.dp
    val sill = 5.dp
    val corner = 5.dp
    val sillUnder = 1.dp
    val glow = 26.dp
    val dust = 14.dp
    val shop = 132.dp
    val awning = 24.dp
    val slab = 52.dp
    val round = 54.dp
    val play = 78.dp
    val playIcon = 38.dp
    val icon = 26.dp
    val top = 44.dp
    val choice = 100.dp
    val choiceIcon = 19.dp
    val live = 8.dp
    val shadeTop = 190.dp
    val shadeBottom = 430.dp
    val roomWidest = 480.dp
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 34.sp.scaled(), lineHeight = 38.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp.scaled())
    val line = TextStyle(fontFamily = InterFamily, fontSize = 14.sp.scaled(), lineHeight = 18.sp.scaled())
    val floor = TextStyle(fontFamily = InterDisplayFamily, fontSize = 21.sp.scaled(), lineHeight = 25.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    val name = TextStyle(fontFamily = InterFamily, fontSize = 12.sp.scaled(), lineHeight = 15.sp.scaled(), fontWeight = FontWeight.Medium)
    val largeName = TextStyle(fontFamily = InterFamily, fontSize = 15.sp.scaled(), lineHeight = 19.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val count = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 17.sp.scaled())
    val room = TextStyle(fontFamily = InterDisplayFamily, fontSize = 27.sp.scaled(), lineHeight = 31.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp.scaled())
    val channel = TextStyle(fontFamily = InterFamily, fontSize = 15.5.sp.scaled(), lineHeight = 20.sp.scaled())
    val lamp = Color(0xFFFF4D5E)
    val sun = Color(0xFFFFD9A0)
    val shopGold = Color(0xFFF2B765)
    val moonLight = Color(0xFFF4EFDC)
    val frameInk = Color(0xFF0D0D0D)
    val unlit = Color(0xFF141414)
    val curtain = Color(0xFF1E1E1E)
    val chip = Color(0x9E1A1A1A)
    val night = Color.Black
    val playing = Color(0xFFFFB3D1)
    val street = Color(0xFF121212)
    val awningRed = Color(0xFFE0487F)
    val awningWhite = Color(0xFFF6EEF2)
    val shopLight = Color(0xFFFFE3B0)
    val shopInk = Color(0xFF2A1D10)
}

/** Podcasts: the film under an episode, the ruler of minutes, a show and the player for episodes. */
object RiffPodcast {
    val ground = Color.Black
    val celluloid = Color(0xFF08080A)
    val frame = 78.dp
    val film = 66.dp
    val holes = 11.dp
    val frameGap = 1.5.dp
    val holeStep = 15.dp
    val hole = 7.dp
    val holeHigh = 5.dp
    val holeEdge = 3.dp
    val mark = 2.dp
    val needle = 3.dp
    val card = 313.dp
    val cardWide = 420.dp
    val roomy = 600.dp
    val cardCorner = 16.dp
    val edge = 20.dp
    val gap = 12.dp
    val who = 52.dp
    val smallCorner = 10.dp
    val showSmall = 34.dp
    val bar = 4.dp
    val headTop = 14.dp
    val stageTop = 18.dp
    val between = 34.dp
    val minute = 7.dp
    val ruler = 104.dp
    val tickUnder = 28.dp
    val tickLong = 20.dp
    val tickShort = 12.dp
    val markUnder = 52.dp
    val markWide = 5.dp
    val markLow = 20.dp
    val markTall = 44.dp
    val row = 84.dp
    val rowPad = 7.dp
    val thumb = 124.dp
    val thumbHigh = 70.dp
    val show = 141.dp
    val showCorner = 12.dp
    val tile = 262.dp
    val tileCorner = 14.dp
    val tileGap = 14.dp
    val find = 56.dp
    val findCorner = 18.dp
    val findPad = 18.dp
    val showTop = 64.dp
    val showCover = 148.dp
    val newestCorner = 18.dp
    val control = 52.dp
    val play = 76.dp
    val playIcon = 38.dp
    val skipIcon = 36.dp
    val chapterTime = 60.dp
    val chapterEdge = 2.dp
    val playerTop = 76.dp
    val cover = 262.dp
    val coverLeast = 120.dp
    val coverCorner = 20.dp
    val pageWidest = 560.dp
    val episode = TextStyle(fontFamily = InterDisplayFamily, fontSize = 21.sp.scaled(), lineHeight = 25.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    val moment = TextStyle(fontFamily = InterFamily, fontSize = 13.5.sp.scaled(), lineHeight = 18.sp.scaled(), fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    val line = TextStyle(fontFamily = InterFamily, fontSize = 13.5.sp.scaled(), lineHeight = 18.sp.scaled(), fontFeatureSettings = "tnum")
    val minutes = TextStyle(fontFamily = InterDisplayFamily, fontSize = 46.sp.scaled(), lineHeight = 51.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-2).sp.scaled(), fontFeatureSettings = "tnum")
    val unit = 22.sp.scaled()
    val tick = TextStyle(fontFamily = InterFamily, fontSize = 12.5.sp.scaled(), lineHeight = 16.sp.scaled(), color = Color(0xC7F9F8FC))
    val head = TextStyle(fontFamily = InterDisplayFamily, fontSize = 22.sp.scaled(), lineHeight = 26.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    val title = TextStyle(fontFamily = InterFamily, fontSize = 15.sp.scaled(), lineHeight = 19.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val strong = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 17.sp.scaled(), fontWeight = FontWeight.Bold)
    val showName = TextStyle(fontFamily = InterFamily, fontSize = 17.sp.scaled(), lineHeight = 22.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp.scaled())
    val showTitle = TextStyle(fontFamily = InterDisplayFamily, fontSize = 25.sp.scaled(), lineHeight = 28.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp.scaled())
    val newest = TextStyle(fontFamily = InterDisplayFamily, fontSize = 19.sp.scaled(), lineHeight = 23.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp.scaled())
    val about = TextStyle(fontFamily = InterFamily, fontSize = 15.sp.scaled(), lineHeight = 21.sp.scaled())
    val chapter = TextStyle(fontFamily = InterFamily, fontSize = 15.sp.scaled(), lineHeight = 19.sp.scaled(), fontWeight = FontWeight.Medium)
    val skip = TextStyle(fontFamily = InterFamily, fontSize = 10.sp.scaled(), lineHeight = 12.sp.scaled(), fontWeight = FontWeight.Bold)
}

/** Encore: the heap, and what lies under it. */
internal object RiffEncorePage {
    val edge = 20.dp
    val between = 64.dp
    /** What of the page's height is not the heap. */
    val notHeap = 498.dp
    val heapLeast = 300.dp
    val heapMost = 520.dp
    val ring = 52.dp
    val ringCover = 43.dp
    val ringLine = 3.dp
    val segment = 46.dp
    val floor = 1.dp
    val cover = 9.dp
    val goal = 8.dp
    val goalSide = 64.dp
    val quiet = 14.dp
    val quietWide = 190.dp; val chipWide = 98.dp
    /** One cover up close. */
    val close = 282.dp
    val closeLeast = 120.dp
    val closeCorner = 18.dp
    val sheetEdge = 12.dp
    val sheetCorner = 30.dp
    val sheetWidest = 440.dp
    val tile = 16.dp
    val button = 52.dp
    /** A cover's edge until its own colour is known. */
    val plain = Color(0xFF2E2E2E)
    val sheet = Color.Black
    val shade = Color.Black.copy(alpha = .62f)
    val chip get() = if (BlackPages.on) Color.White.copy(alpha = .1f) else Color.Black.copy(alpha = .25f)
    val soft = Color(0xE0F9F8FC)
    val more = Color(0xFF8FF0B4)
    val fresh = Color(0xFFFFC3DC)
    /** The biggest day. */
    val day = 276.dp
    val dayGap = 10.dp
    val dayCorner = 20.dp
    val bars = 80.dp
    val bar = 34.dp
    val barCorner = 4.dp
    val barGap = 2.dp
    val barWords = 24.dp
    val barLeast = 4.dp
    /** The clock. */
    val clock = 353.dp
    val clockWords = 62.dp
    val sky = 520.dp
    /** A fact. */
    val fact = 362.dp
    val factWords = 90.dp
    val factGap = 20.dp
    val factCorner = 30.dp
    val factPeek = 9.dp
    val factTop = 12.dp
    val factEdge = 24.dp
    val factStage = 326.dp
    val picture = 14.dp
    val moon = 64.dp
    /** The top list. */
    val first = 264.dp
    val firstHigh = 268.dp
    /** How far the tall 1 stands above its cover. */
    val lift = 58.dp
    val second = 118.dp
    val secondHigh = 124.dp
    val secondCorner = 13.dp
    val row = 76.dp
    val rowCover = 60.dp
    val rowNumber = 26.dp
    val listWidest = 560.dp
    /** Every day. */
    val cell = 66.dp
    val cellCover = 46.dp
    val cellLeast = 16.dp
    val cellCorner = 8.dp
    val dot = 5.dp
    /** What used to be loved. */
    val loved = 236.dp
    val lovedOver = (-44).dp
    val lovedWords = 60.dp
    /** Milestones. */
    val coin = 158.dp
    val coinGap = 20.dp
    val coinEdge = 5.dp
    /** The end. */
    val fan = 296.dp
    val fanCover = 128.dp
    val fanTop = 44.dp
    val fanPivot = 430.dp
    val fanCorner = 12.dp
    val play = 60.dp
    const val UNIT = .58f
    val UNIT_SPACE = (-1).sp.scaled()
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 26.sp.scaled(), lineHeight = 31.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.9).sp.scaled())
    val time = TextStyle(fontFamily = InterDisplayFamily, fontSize = 66.sp.scaled(), lineHeight = 69.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-3).sp.scaled(), fontFeatureSettings = RiffText.TABULAR)
    val segmentText = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp.scaled(), lineHeight = 18.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val label = TextStyle(fontFamily = InterFamily, fontSize = 15.sp.scaled(), lineHeight = 20.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val line = TextStyle(fontFamily = InterFamily, fontSize = 14.sp.scaled(), lineHeight = 20.sp.scaled())
    val head = TextStyle(fontFamily = InterDisplayFamily, fontSize = 32.sp.scaled(), lineHeight = 35.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1.3).sp.scaled())
    val name = TextStyle(fontFamily = InterDisplayFamily, fontSize = 24.sp.scaled(), lineHeight = 28.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp.scaled())
    val detail = TextStyle(fontFamily = InterFamily, fontSize = 15.sp.scaled(), lineHeight = 20.sp.scaled())
    val mark = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 17.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val hour = TextStyle(fontFamily = InterDisplayFamily, fontSize = 30.sp.scaled(), lineHeight = 35.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp.scaled())
    val says = TextStyle(fontFamily = InterFamily, fontSize = 21.sp.scaled(), lineHeight = 26.sp.scaled(), fontWeight = FontWeight.Medium, letterSpacing = (-.5).sp.scaled())
    val huge = TextStyle(fontFamily = InterDisplayFamily, fontSize = 72.sp.scaled(), lineHeight = 74.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-4).sp.scaled())
    val late = TextStyle(fontFamily = InterDisplayFamily, fontSize = 56.sp.scaled(), lineHeight = 57.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-3).sp.scaled())
    val one = TextStyle(fontFamily = InterDisplayFamily, fontSize = 330.sp.scaled(), lineHeight = 330.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-20).sp.scaled())
    val two = TextStyle(fontFamily = InterDisplayFamily, fontSize = 142.sp.scaled(), lineHeight = 142.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-8).sp.scaled())
    val place = TextStyle(fontFamily = InterDisplayFamily, fontSize = 23.sp.scaled(), lineHeight = 27.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1).sp.scaled())
    val song = TextStyle(fontFamily = InterFamily, fontSize = 16.5.sp.scaled(), lineHeight = 21.sp.scaled(), fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp.scaled())
    val month = TextStyle(fontFamily = InterDisplayFamily, fontSize = 19.sp.scaled(), lineHeight = 24.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp.scaled())
    val number = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 18.sp.scaled(), fontFeatureSettings = RiffText.TABULAR)
    val struck = TextStyle(fontFamily = InterDisplayFamily, fontSize = 43.sp.scaled(), lineHeight = 45.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-2.5).sp.scaled())
    val struckLong = struck.copy(fontSize = 33.sp.scaled(), letterSpacing = (-2).sp.scaled())
    val struckOn = TextStyle(fontFamily = InterDisplayFamily, fontSize = 25.sp.scaled(), lineHeight = 28.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-1).sp.scaled())
    val struckWord = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp.scaled(), lineHeight = 17.sp.scaled(), fontWeight = FontWeight.Bold)
    val stat = TextStyle(fontFamily = InterDisplayFamily, fontSize = 20.sp.scaled(), lineHeight = 24.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp.scaled())
    val button1 = TextStyle(fontFamily = InterFamily, fontSize = 17.sp.scaled(), lineHeight = 21.sp.scaled(), fontWeight = FontWeight.SemiBold)
}

/** The words under a moving picture. */
internal object RiffWords {
    val box = Color.Black.copy(alpha = .72f)
    val corner = 6.dp; val side = 8.dp; val above = 3.dp; val rise = 14.dp
    val wideFrom = 560.dp; const val PART = .86f; const val SECOND = .78f; const val HIGHEST = .74f
    /** In a small floating window the words shrink with it, down to a readable least. */
    val tinyUnder = 320.dp; const val LEAST = .6f
    /** White, yellow, green and blue. */
    val colours = listOf(Color.White, Color(0xFFFFE066), Color(0xFF8CF09A), Color(0xFF8FD0FF))
    val shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 2f), 8f)
    val small = TextStyle(fontFamily = InterFamily, fontSize = 14.sp.larger(), lineHeight = 19.sp.larger(), fontWeight = FontWeight.Medium)
    val wide = TextStyle(fontFamily = InterFamily, fontSize = 20.sp.larger(), lineHeight = 27.sp.larger(), fontWeight = FontWeight.Medium)
    /** The same over a video of Watch's. */
    val smallKept = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
    val wideKept = TextStyle(fontFamily = InterFamily, fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium)
}

/** Full-screen landscape video player shared by Podcasts and Radio (review 3.1, 4.2, 4.3). */
internal object RiffFullPlayer {
    /** The timeline's played layer and the Go live dot: Riff's pink (never red), or the colour chosen for Listen. */
    val pink: Color get() = RiffAccent.ui.takeUnless { it == RiffPink } ?: Color(0xFFFF4F8B)
    /** Deep pink for badges with white text (LIVE badge, >= 4.5:1 contrast). */
    val liveBadge = Color(0xFFD81B60)
    val loaded: Color get() = pink.copy(alpha = .55f)
    val track: Color get() = pink.copy(alpha = .28f)
    val panel = Color(0xEC000000)
    val pill = Color.Black.copy(alpha = .48f)
    val scrim = Color.Black.copy(alpha = .72f)
    val edge = 20.dp
    val barIdle = 4.dp
    val barScrub = 8.dp
    val barTouch = 36.dp
    val chapterGap = 3.dp
    val thumb = 14.dp
    val thumbScrub = 18.dp
    val previewWidth = 144.dp
    val previewHeight = 81.dp
    val previewCorner = 8.dp
    val panelWidth = 310.dp
    val play = 64.dp
    val playIcon = 34.dp
    val skip = 52.dp
    val skipIcon = 30.dp
    val volumeWidth = 108.dp
    val liveDot = 8.dp
    val dragClose = 96.dp
    val badgePadH = 10.dp
    val badgePadV = 4.dp
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 17.sp.scaled(), lineHeight = 21.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp.scaled())
    val subtitle = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 17.sp.scaled())
    val badge = TextStyle(fontFamily = InterFamily, fontSize = 12.sp.scaled(), lineHeight = 15.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = .5.sp.scaled())
    val clock = TextStyle(fontFamily = InterFamily, fontSize = 13.sp.scaled(), lineHeight = 17.sp.scaled(), fontWeight = FontWeight.Medium, fontFeatureSettings = RiffText.TABULAR)
    val skipTotal = TextStyle(fontFamily = InterDisplayFamily, fontSize = 22.sp.scaled(), lineHeight = 26.sp.scaled(), fontWeight = FontWeight.Bold, fontFeatureSettings = RiffText.TABULAR)
    val panelTitle = TextStyle(fontFamily = InterDisplayFamily, fontSize = 18.sp.scaled(), lineHeight = 22.sp.scaled(), fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp.scaled())
    /** "Go live" and what a lock says; the second is Watch's. */
    val action = TextStyle(fontFamily = InterFamily, fontSize = 15.5.sp.scaled(), lineHeight = 20.sp.scaled(), fontWeight = FontWeight.SemiBold)
    val actionKept = action.copy(fontSize = 15.5.sp * RIFF_TYPE_SCALE, lineHeight = 20.sp * RIFF_TYPE_SCALE)
    val panelRow = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp.scaled(), lineHeight = 19.sp.scaled(), fontWeight = FontWeight.Medium)
}

/** Wi-Fi sync's device stage, link arc, check cells and sheet rows (10 December, after Gemini's concept). */
internal object WifiSyncStage {
    val device = 52.dp
    val deviceIcon = 26.dp
    val arcHeight = 30.dp
    val arcStroke = 2.dp
    val arcDash = 4.dp
    val arcDot = 3.5.dp
    val badgePadH = 8.dp
    val badgePadV = 2.dp
    val linkPadH = 6.dp
    val cellPad = 6.dp
    val pillIcon = 18.dp
    val sheetRowGap = 3.dp
    val hint = 10.sp.larger()
}

/** The player turned sideways: the room around its controls, beside the cover. */
internal object WidePlayer {
    val controlsGap = 8.dp
    val controlsEnd = 24.dp
}

/** Frosted alert dialog layout geometry (Material 3 AlertDialog metrics, FrostedPopup.kt). */
internal object RiffDialog {
    val minWidth = 280.dp
    val maxWidth = 560.dp
    val padding = 24.dp
    val titleBottom = 16.dp
    val textBottom = 24.dp
    val buttonGap = 8.dp
    val buttonRowGap = 12.dp
    val bodyText = RiffMenu.text.copy(fontSize = 16.sp.larger(), lineHeight = 22.sp.larger())
    /** The same on a page of Watch's. */
    val bodyKept = RiffMenu.text.copy(fontSize = 16.sp, lineHeight = 22.sp)
}

/** Scroll-driven morph between stacked mini-player + bottom navigation bar and single docked compact row. */
internal object RiffChromeCollapse {
    val collapseThreshold = 44.dp
    val expandThreshold = 28.dp
    val miniExpandedHeight = 62.dp
    val miniCorner = 32.dp
    val miniExpandedPadH = 12.dp
    val miniCompactPadStart = 8.dp
    val miniCompactPadEnd = 4.dp
    val miniExpandedArt = 40.dp
    val miniCompactArt = 36.dp
    val miniArtCorner = 10.dp
    val miniExpandedTextStart = 12.dp
    val miniCompactTextStart = 8.dp
    val miniActionTouch = 48.dp
    val activeIconSize = 23.dp
    /** The mini player's two lines, and smaller ones where the phone's text is large: close enough for both to stand in [miniExpandedHeight]. */
    val miniTitle = TextStyle(fontSize = 14.sp.larger(), lineHeight = 22.sp)
    val miniArtist = TextStyle(fontSize = 11.sp.larger(), lineHeight = 19.sp)
    val miniTitleSmall = TextStyle(fontSize = 12.sp.larger(), lineHeight = 17.sp)
    val miniArtistSmall = TextStyle(fontSize = 11.sp.larger(), lineHeight = 16.sp)
}

/** The songs kept on the phone itself. */
internal object RiffOwnFiles { val row = 64.dp; val play = 48.dp }

/** An album's or a playlist's own page: its name and its artist over the picture. */
internal object RiffCollection {
    val title = TextStyle(fontSize = 28.sp.larger(), lineHeight = 34.sp.larger(), fontWeight = FontWeight.SemiBold)
    val artist = TextStyle(fontSize = 22.sp.larger(), lineHeight = 27.sp.larger())
    /** The picture's share of the screen's height, and what lies in from its edges. */
    const val HERO = .57f
    val inner = 24.dp
    /** The buttons under it. */
    val edge = 28.dp; val between = 14.dp; val round = 52.dp; val play = 56.dp
    /** A playlist's rows with their covers, and an album's with their numbers. */
    val row = 58.dp; val cover = 42.dp; val coverCorner = 6.dp; val coverGap = 10.dp
    val track = 48.dp; val mark = 18.dp; val number = 34.dp
    val name = 15.sp.larger(); val line = 12.sp.larger(); val trackName = 16.sp.larger()
}

/** The placeholders of pages that are loading (ShelfSkeleton.kt, PageSkeletons.kt); what a page has a size for is taken from there. */
internal object RiffBones {
    val corner = 10.dp; val dialCorner = 13.dp; val dot = 7.dp; val field = 56.dp; val chip = 32.dp; val pill = 88.dp; val button = 40.dp
    /** The cards of [HomeCardShelf] and the rows of [CatalogCardRow]. */
    val cardCorner = 15.dp; val cardGap = 7.dp; val cardName = 13.sp.larger(); val cardLine = 12.sp.larger(); val rowName = 14.sp.larger()
    val historyCorner = 10.dp; val dayTop = 10.dp; val day = 16.sp.larger()
    /** How high a line's bar is beside its letters, how round, and how long the last line of several is beside the others. */
    const val LETTER = .7f; const val ROUND = .4f; const val LAST = .62f
}
