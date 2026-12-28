package com.musicglass.personal.watch

import com.musicglass.personal.tintFromBlue
import com.musicglass.personal.tinted
import com.musicglass.personal.inkOn
import com.musicglass.personal.Looks
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicglass.personal.InterDisplayFamily
import com.musicglass.personal.InterFamily

/** Watch's measures and colours, from the pages the owner approved on 22 December 2026 (drawn 360 dp wide). */
internal object WatchLook {
    /** In the place of YouTube's red and of its blue words: the owner's pick of 24 December is a blue, and since 25 December it can be another colour ([Looks]). */
    val accent: Color get() = Looks.watch
    /** Words and signs that lie on [accent]: a light one needs dark ink. */
    val onAccent: Color get() = inkOn(accent)
    /** The dot that records a programme. */
    val record = Color(0xFFFF5D6C)
    val ground = Color.Black
    val chosen = Color(0xFFF1F1F1)
    val onChosen = Color.Black
    val soft = Color.White.copy(alpha = .1f)
    /** Buttons and cards on a page: one flat, clear tone, without an edge of light (owner, 24 December). */
    val pill = Color.White.copy(alpha = .1f)
    /** Over the glass of a sheet: long text is read on it, so less shines through than in a menu. */
    val sheet = Color.Black
    /** A pane over something that moves. */
    val raised = Color(0xFF242424)
    /** The card behind a list's picture when YouTube names no colour for it. */
    val stack = Color(0xFF6A6A6A)
    /** Behind a button that stands on a picture. */
    val shade = Color.Black.copy(alpha = .42f)
    /** Second lines. */
    val dim = Color(0xFFAAAAAA)
    val badge = Color.Black.copy(alpha = .78f)
    /** Behind how fast a held video plays. */
    val fast = Color(0xF0232D35)
    val chatOwner = Color(0xFFFFD54A)
    val chatMember = Color(0xFF5FE08F)
    /** Behind who became a member of a channel, or gave memberships away, in its chat. */
    val chatJoins = Color(0xFF0B6B3A)
    val chooseListen = Color(0xFF7A0B45)
    val chooseWatch: Color get() = tinted(Color(0xFF06225F), tintFromBlue(accent))
    val slot = Color.White.copy(alpha = .08f)
    val live: Color get() = accent
    /** On the line of a video: the part that goes round, and a moment that was kept. */
    val loopLine = Color(0xFFFFD54A)
    val markLine = Color.White
    /** Moments that comments name, and where the chat was busy. */
    val talkLine = Color(0xFF7FD4FF)
    val busyLine = Color(0xFFFF9F43)
    /** A child's faces and pictures. */
    val kidFace = 84.dp
    val kidCard = 240.dp
    /** The ring around what the keys chose, and how far it stands off. */
    val ring = 3.dp
    val ringOut = 3.dp
    val ringCorner = 16.dp
    /** From here on a screen has room for what comes next beside the picture. */
    val twoWide = 840.dp
    val twoHigh = 480.dp
    /** The ground of a window over other apps. */
    val over = Color(0xF0101010)
    /** The short bar a sheet is pulled by. */
    val handle = Color(0xFF5C5C5C)
    /** The same on the page of a Short, and the card there until the Short's picture gave it a colour. */
    val shortHandle = Color(0xFF333333)
    val shortHandleSize = DpSize(40.dp, 4.dp)
    val shortCard = Color(0xFF1C1C1C)
    val shortFade = 24.dp
    /** The two slides of full screen: daylight for brightness, blue for sound, fire past 100 %. */
    val sun = Color(0xFFFFE27A)
    val sunLow = Color(0xFFFF9F43)
    val sound = Color(0xFF8FD6FF)
    val soundLow = Color(0xFF6E7BFF)
    val loud = Color(0xFFFFB03A)
    val loudLow = Color(0xFFFF4D6D)

    val edge = 12.dp
    /** On You, in lists and on a channel the words stand a little further in. */
    val inset = 16.dp
    val barTop = 10.dp
    val round = 42.dp
    val roundIcon = 24.dp
    val chip = 32.dp
    val chipCorner = 8.dp
    val chipEdge = 12.dp
    val gap = 8.dp
    val line = 3.dp
    val avatar = 36.dp
    val avatarGap = 8.dp
    val textTop = 12.dp
    val under = 22.dp
    /** Black under a card, before the next picture. */
    val cardUnder = 28.dp
    /** The bar over a page. */
    val bar = 52.dp
    val markWide = 27.dp
    val headingTop = 6.dp
    val badgeEdge = 12.dp
    val badgeRise = 10.dp
    /** Between the big buttons in the middle of full screen, held upright and lying. */
    val playGapNarrow = 16.dp; val playGapWide = 38.dp
    val badgeCorner = 12.dp
    val badgePadH = 6.dp
    val badgePadV = 2.dp
    /** One of the marks that count pages. */
    val dot = 4.dp
    val dotsWide = 44.dp
    val menuWide = 267.dp
    val panelCorner = 12.dp
    val rowPicture = 160.dp
    val ownPicture = 176.dp
    /** How far captions rise over what stands along the lower edge, on the page and in full screen. */
    val wordsOver = 36.dp
    val wordsOverFull = 88.dp
    /** The maker's face before the button that follows it. */
    val makerWide = 34.dp
    /** How far the dots of a card stand in from the edge. */
    val dotsIn = 12.dp
    val rowCorner = 8.dp
    val rowGap = 12.dp
    val continueCard = 144.dp
    /** An upright film picture, and about how wide one of a wall is. */
    val poster = 118.dp
    const val POSTER_EVERY = 128
    val shortWide = 166.dp
    /** The line that names a Short's sound: how high it is, how far it sits below the words, its picture and the note in place of one. */
    val soundHigh = 30.dp; val soundUnder = 4.dp; val soundPicture = 22.dp; val soundNote = 14.dp; val soundGap = 6.dp
    val shortHigh = 276.dp
    val shortCorner = 8.dp
    val chapterCard = 136.dp
    val seenShortWide = 107.dp
    val seenShortHigh = 160.dp
    val sheetPicture = 104.dp
    val menuRow = 52.dp
    val menuIcon = 24.dp
    /** Placeholders for words are flat bars, never ovals (owner, 22 December). */
    val barCorner = 3.dp
    val barHigh = 13.dp
    val barLow = 10.dp
    val touch = 48.dp
    /** The field of the search, and the pictures beside earlier ones. */
    val seekField = 36.dp
    val wordsPicture = 64.dp
    val pairHigh = 40.dp
    val nav = 58.dp
    val navEdge = 16.dp
    val navRise = 10.dp
    val navIcon = 24.dp
    /** The thumbs in the row under a video. */
    val pillThumb = 16.dp
    /** The shrunk video: a card that floats over the tabs, at the side where the thumb is. */
    val miniWide = 192.dp
    val mini = 108.dp
    val miniPictureCorner = 12.dp
    val signGrid = 24.dp
    val bigPlay = 56.dp
    val bigPlayIcon = 40.dp
    /** On a wide screen the bar and the search field stop here, and cards stand beside each other once each has this much. */
    val barMost = 600.dp
    val cardLeast = 340.dp
    val seekTouch = 28.dp
    /** With the controls away a finger may begin this far above the line. */
    val seekReach = 48.dp
    val seekDot = 7.dp
    val field = 52.dp
    val card = 18.dp
    val flick = 56.dp
    val levelIn = 64.dp
    val setRow = 60.dp
    val cardCorner = 26.dp
    val levelWide = 46.dp
    val levelHigh = 168.dp
    val channelFace = 72.dp
    /** The user's own picture and the lists below it, as large as YouTube's. */
    val ownFace = 72.dp
    val listPicture = 147.dp
    val heart = 112.dp
    /** One of the buttons beside a Short, and the disc in its middle while it stands. */
    val sideHigh = 60.dp
    val sideIcon = 24.dp
    val standsDisc = 72.dp
    /** What a video throws up of its own where it was tapped twice. */
    val ownShow = 130.dp
    val face = 56.dp
    val faceSlot = 72.dp
    /** The comments beside a video that fills the screen. */
    val talkWide = 340.dp
    val sidePlay = 40.dp
    /** The options over a video that fills a screen on its side. */
    val panelMost = 400.dp
    /** The line of full screen begins this much further in than what stands around it. */
    val lineIn = 32.dp
    val besidePicture = 44.dp
    /** The arrow that carries a number. */
    val jumpIcon = 27.dp
    /** From this many dp across, the row over a video that fills the screen has room to spread. */
    const val wideFrom = 480
    /** A screen whose shorter side has this many dp is a tablet's: it does not turn for full screen. */
    const val tabletFrom = 600
    val switchWide = 34.dp
    val switchHigh = 14.dp
    val switchDot = 20.dp
    /** The listening controls, large enough to hit without looking. */
    val goPlay = 104.dp
    val goJump = 76.dp
    val goSmall = 52.dp
    /** The line beside a reply that folds what hangs on it. */
    /** Comments stand as in YouTube's app: a face, its answers' smaller faces where its words begin, and a line that joins them. */
    val talkFace = 24.dp
    val talkGap = 12.dp
    val replyFace = 16.dp
    val replyGap = 8.dp
    val talkBend = 14.dp
    /** A picture in a comment, on its longer side, and the player of a voice reply. */
    val talkPicture = 240.dp
    val thinLine = 1.dp
    val comingWide = 560.dp
    val comingPill = 40.dp
    /** All the emoji to write with, and the strip at the side in which reactions rise. */
    val facesHigh = 260.dp; val waveWide = 96.dp
    /** The lights that cross the page of the sign-in, and the finer ones between them. */
    val trail = 6.dp
    val trailThin = 2.5.dp
    /** The maker's face at a comment they liked, and the heart at its corner. */
    val heartFace = 18.dp
    val heartMark = 10.dp

    /** Watch is set in the phone's own font; the chooser and the intro stay in Riff's (owner, 24 December). */
    val font: FontFamily = FontFamily.Default
    /** Material's own measures in that font, for what brings no style of its own. */
    val type = Typography().run { fun TextStyle.own() = copy(fontFamily = font)
        copy(displayLarge.own(), displayMedium.own(), displaySmall.own(), headlineLarge.own(), headlineMedium.own(), headlineSmall.own(), titleLarge.own(), titleMedium.own(), titleSmall.own(),
            bodyLarge.own(), bodyMedium.own(), bodySmall.own(), labelLarge.own(), labelMedium.own(), labelSmall.own()) }
    /** The numbers of a year. */
    val huge = TextStyle(fontFamily = font, fontSize = 54.sp, lineHeight = 60.sp, fontWeight = FontWeight.Black)
    val title = TextStyle(fontFamily = font, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
    /** The two names on the chooser. */
    val choose = TextStyle(fontFamily = InterDisplayFamily, fontSize = 43.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-2.1).sp)
    /** The small words of the chooser, and what passes over the intro. */
    val chooseMore = TextStyle(fontFamily = InterFamily, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
    val introSkip = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    /** The words of the intro belong to its picture: this is their size on a screen 360 dp wide, and they grow with it alone. */
    val introWord = TextStyle(fontFamily = InterDisplayFamily, fontSize = 66.sp, lineHeight = 66.sp, fontWeight = FontWeight.Black, letterSpacing = (-3).sp)
    val introName = introWord.copy(fontSize = 50.sp, lineHeight = 56.sp, letterSpacing = (-2.25).sp)
    val introMore = TextStyle(fontFamily = InterFamily, fontSize = 17.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp)
    val introRise = 30.dp; val introWide = 360.dp; val introWait = 76.dp
    val introLive = Color(0xFFFF2D46)
    /** The light that runs over the name. */
    val introShine = listOf(Color.White, Color(0xFFFFD27A), Color.White, Color(0xFF86CCFF), Color.White)
    /** The blade that cuts the film, from its glow to its core, and what it strikes off. */
    val introBlade = listOf(Color(0x662F8FE0), Color(0xB3FFC46B), Color.White); val introSparks = listOf(Color(0xFFFFE2A8), Color(0xFFFFC46B), Color.White, Color(0xFF9FD4FF))
    val chatWide = 300.dp
    val chatHigh = 260.dp
    /** Riff's name over Home. */
    val mark = TextStyle(fontFamily = font, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
    val heading = TextStyle(fontFamily = font, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
    val name = TextStyle(fontFamily = font, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val barName = TextStyle(fontFamily = font, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
    val listName = TextStyle(fontFamily = font, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
    val page = TextStyle(fontFamily = font, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    /** A row of a menu, and what a line of a post or a comment says. */
    val menu = TextStyle(fontFamily = font, fontSize = 16.sp, lineHeight = 22.sp)
    val rowName = TextStyle(fontFamily = font, fontSize = 14.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
    val small = TextStyle(fontFamily = font, fontSize = 12.sp, lineHeight = 16.sp)
    val body = TextStyle(fontFamily = font, fontSize = 14.sp, lineHeight = 20.sp)
    /** The title and the words on the page of a Short. */
    val shortTitle = heading.copy(lineHeight = 28.sp)
    val shortWords = body.copy(lineHeight = 17.5.sp)
    /** What somebody wrote under a video. */
    val talk = TextStyle(fontFamily = font, fontSize = 15.sp, lineHeight = 20.sp)
    val button = TextStyle(fontFamily = font, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val tab = TextStyle(fontFamily = font, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
    /** Small words straight on a moving picture, bright or dark. */
    val onPicture = tab.copy(shadow = Shadow(Color.Black.copy(alpha = .7f), blurRadius = 8f))
    val beside = small.copy(shadow = Shadow(Color.Black.copy(alpha = .7f), blurRadius = 8f))
    val jump = TextStyle(fontFamily = font, fontSize = 10.5.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp)
    val length = TextStyle(fontFamily = font, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
}

/** The settings keep the measures they were approved in; only their font and their blue go with the rest of Watch (owner, 24 December). */
internal object SetLook {
    val edge = 16.dp; val chipEdge = 14.dp
    val title = TextStyle(fontFamily = WatchLook.font, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val heading = TextStyle(fontFamily = WatchLook.font, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    val name = TextStyle(fontFamily = WatchLook.font, fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    val page = TextStyle(fontFamily = WatchLook.font, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
    val body = TextStyle(fontFamily = WatchLook.font, fontSize = 13.5.sp, lineHeight = 20.sp)
    val button = TextStyle(fontFamily = WatchLook.font, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
    val small = TextStyle(fontFamily = WatchLook.font, fontSize = 12.sp, lineHeight = 16.sp)
}
