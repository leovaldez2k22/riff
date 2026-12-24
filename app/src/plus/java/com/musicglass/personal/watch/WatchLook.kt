package com.musicglass.personal.watch

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicglass.personal.InterDisplayFamily
import com.musicglass.personal.InterFamily

/** Watch's measures and colours, from the pages the owner approved on 22 December 2026 (drawn 360 dp wide). */
internal object WatchLook {
    val accent = Color(0xFF7CC7FF)
    /** The dot that records a programme. */
    val record = Color(0xFFFF5D6C)
    val ground = Color.Black
    val chosen = Color(0xFFFBFBFF)
    val onChosen = Color.Black
    val soft = Color.White.copy(alpha = .1f)
    /** Buttons and cards on a page: one flat, clear tone, without an edge of light (owner, 24 December). */
    val pill = Color.White.copy(alpha = .12f)
    /** Over the glass of a sheet: long text is read on it, so less shines through than in a menu. */
    val sheet = Color.Black
    /** A pane over something that moves. */
    val raised = Color(0xFF242424)
    /** The card behind a list's picture when YouTube names no colour for it. */
    val stack = Color(0xFF6A6A6A)
    /** Behind a button that stands on a picture. */
    val shade = Color.Black.copy(alpha = .42f)
    /** Second lines. */
    val dim = Color.White.copy(alpha = .68f)
    val badge = Color.Black.copy(alpha = .78f)
    val chatOwner = Color(0xFFFFD54A)
    val chatMember = Color(0xFF5FE08F)
    val chooseListen = Color(0xFF7A0B45)
    val chooseWatch = Color(0xFF06225F)
    val slot = Color.White.copy(alpha = .08f)
    val live = Color(0xFFE5383B)
    /** The two slides of full screen: daylight for brightness, blue for sound, fire past 100 %. */
    val sun = Color(0xFFFFE27A)
    val sunLow = Color(0xFFFF9F43)
    val sound = Color(0xFF8FD6FF)
    val soundLow = Color(0xFF6E7BFF)
    val loud = Color(0xFFFFB03A)
    val loudLow = Color(0xFFFF4D6D)

    val edge = 16.dp
    val barTop = 10.dp
    val round = 42.dp
    val roundIcon = 21.dp
    val chip = 36.dp
    val chipEdge = 14.dp
    val gap = 8.dp
    val line = 3.dp
    val avatar = 36.dp
    val avatarGap = 11.dp
    val textTop = 12.dp
    val under = 22.dp
    val headingTop = 6.dp
    val badgeEdge = 12.dp
    val badgeRise = 10.dp
    val badgeCorner = 7.dp
    val badgePadH = 6.dp
    val badgePadV = 2.dp
    val rowPicture = 146.dp
    val rowCorner = 14.dp
    val rowGap = 12.dp
    val continueCard = 204.dp
    /** An upright film picture, and about how wide one of a wall is. */
    val poster = 118.dp
    const val POSTER_EVERY = 128
    val shortWide = 128.dp
    val shortHigh = 216.dp
    val shortCorner = 20.dp
    val sheetPicture = 104.dp
    val menuRow = 52.dp
    val menuIcon = 24.dp
    /** Placeholders for words are flat bars, never ovals (owner, 22 December). */
    val barCorner = 3.dp
    val barHigh = 13.dp
    val barLow = 10.dp
    val touch = 48.dp
    val nav = 58.dp
    val navEdge = 16.dp
    val navRise = 10.dp
    val navIcon = 23.dp
    val mini = 60.dp
    val miniCorner = 30.dp
    val miniPicture = 80.dp
    /** In one row with the folded tabs. */
    val miniPictureFolded = 66.dp
    val miniPictureCorner = 12.dp
    val bigPlay = 64.dp
    val bigPlayIcon = 40.dp
    /** On a wide screen the bar and the search field stop here, and cards stand beside each other once each has this much. */
    val barMost = 600.dp
    val cardLeast = 340.dp
    val seekTouch = 28.dp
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
    val ownFace = 92.dp
    val listPicture = 168.dp
    val heart = 112.dp
    val face = 56.dp
    val faceSlot = 72.dp
    /** The comments beside a video that fills the screen. */
    val talkWide = 340.dp
    val sidePlay = 46.dp
    /** Round panes over the picture, and the arrow that carries a number. */
    val pane = 42.dp
    val jumpIcon = 28.dp
    /** From this many dp across, the row over a video that fills the screen has room to spread. */
    const val wideFrom = 480
    val switchWide = 34.dp
    val switchHigh = 14.dp
    val switchDot = 20.dp
    /** The listening controls, large enough to hit without looking. */
    val goPlay = 104.dp
    val goJump = 76.dp
    val goSmall = 52.dp
    /** The line beside a reply that folds what hangs on it. */
    /** Comments stand as in YouTube's app: a face, its answers' smaller faces where its words begin, and a line that joins them. */
    val talkFace = 28.dp
    val talkGap = 12.dp
    val replyFace = 20.dp
    val replyGap = 8.dp
    val talkBend = 14.dp
    val thinLine = 1.dp

    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.9).sp)
    /** The two names on the chooser. */
    val choose = TextStyle(fontFamily = InterDisplayFamily, fontSize = 43.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-2.1).sp)
    /** What the intro says. */
    val intro = TextStyle(fontFamily = InterDisplayFamily, fontSize = 45.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.8).sp)
    val introMore = TextStyle(fontFamily = InterFamily, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp)
    val introEdge = 27.dp
    val introRise = 16.dp
    val heading = TextStyle(fontFamily = InterDisplayFamily, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp)
    val name = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    val listName = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
    val page = TextStyle(fontFamily = InterDisplayFamily, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp)
    val small = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 16.sp)
    val body = TextStyle(fontFamily = InterFamily, fontSize = 13.5.sp, lineHeight = 20.sp)
    val button = TextStyle(fontFamily = InterFamily, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
    val tab = TextStyle(fontFamily = InterFamily, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
    /** Small words straight on a moving picture, bright or dark. */
    val onPicture = tab.copy(shadow = Shadow(Color.Black.copy(alpha = .7f), blurRadius = 8f))
    val jump = TextStyle(fontFamily = InterFamily, fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold)
    val length = TextStyle(fontFamily = InterFamily, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
}
