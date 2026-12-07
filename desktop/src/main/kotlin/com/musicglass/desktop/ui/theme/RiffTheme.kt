package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** A mockup font size (CSS px at 1920 × 1080) as the sp that draws it at that size under [RiffDesktop.textScale]. */
internal fun mockSp(px: Float) = (px / RiffDesktop.textScale).sp

/** Integer overload for [mockSp]. */
internal fun mockSp(px: Int) = (px / RiffDesktop.textScale).sp

/** CSS letter-spacing in px on [fontSizePx] text, converted to em. */
internal fun mockEm(trackingPx: Float, fontSizePx: Float) = (trackingPx / fontSizePx).em

/** Redesign v2 named colours (IMPLEMENTATION-PLAN §5.3, RULES.md §1, and locked mockups). */
internal object RiffRedesignColors {
    /** 13-downloads.html / 09-settings.html --mint: positive movement, offline/local badges, privacy lock. */
    val mint = Color(0xFF5DCAA5)
    /** 13-downloads.html / 09-settings.html --coral: downward movement, failed download, unreachable drive. */
    val coral = Color(0xFFF0997B)
    /** 12-encore.html: warmer green for "more than the week before". */
    val warmGreen = Color(0xFF8FF0B4)
    /** 09-settings.html --lav: Moods tile and lavender accent. */
    val lavender = Color(0xFFAFA9EC)
    /** 09-settings.html --sky: Settings section tile accent. */
    val sky = Color(0xFF85B7EB)
    /** 09-settings.html --stone: Settings section tile accent. */
    val stone = Color(0xFFD3D1C7)
    /** 07-playlist.html / 13-downloads.html / 14-this-pc.html .danger: destructive menu action. */
    val danger = Color(0xFFFF7A8A)
    /** 13-downloads.html --tone: Downloads offline teal ground. */
    val offlineTeal = Color(0xFF0F2A2A)
    /** 03-podcasts.html: Podcasts dark ground. */
    val podcastGround = Color(0xFF0C0C0F)
    /** 17-mood.html: Chill mood ground. */
    val chillMoodGround = Color(0xFF1F5A63)
    /** 17-mood.html: Hip-hop genre ground. */
    val hipHopGenreGround = Color(0xFF6B4F1C)
    /** 01-home.html body.mood #ground: three-stop mood home gradient. */
    val moodHomeTop = Color(0xFF17505A)
    val moodHomeMid = Color(0xFF123F47)
    val moodHomeBottom = Color(0xFF0D2D33)
    /** 06-album.html / 07-playlist.html .menu: grey pop-out glass base (#30323A at 72 %). */
    val popupGlass = Color(0xFF30323A)
    /** shell.css .glass: floating rail / search / pill glass base (#262830 at 42 %). */
    val railGlass = Color(0xFF262830)
    /** shell.css .avatar: default avatar gradient stops. */
    val avatarStart = Color(0xFFFF9A6B)
    val avatarEnd = Color(0xFFC44F8A)
    /** 13-downloads.html .ok svg: dark check mark on mint badge. */
    val onMint = Color(0xFF062A1F)
    /** shell.css :root --button / PageColour.button: black at 20 %. */
    val pageButton = Color.Black.copy(alpha = 0.20f)
    /** shell.css :root --slot: white at 8 %. */
    val emptySlot = Color.White.copy(alpha = 0.08f)
    /** 06-album.html / 07-playlist.html / 13-downloads.html: default dark tone fallback. */
    val defaultCollectionTone = Color(0xFF232530)
}

/** Android RiffApp.kt semantic colors; source parity is checked by ThemeContractTest. */
internal object RiffColors {
    val ink=Color.Black
    val raised=Color(0xFF181A22)
    val muted=Color(0xFFADB0BF)
    val pink=Color(0xFFFF5EAC)
    /** Original launcher ribbon colour; branding does not follow the selected control accent. */
    val brandRose=Color(0xFFF45B9A)
    val white=Color(0xFFF9F8FC)
    val captionClose=Color(0xffc42b1c)
}

/** Desktop interaction geometry only. Android spacing/type/shape values remain in CanonicalTokens. */
internal object RiffDesktop {
    /** Owner's desktop readability adjustment, applied on top of the host's accessibility font scale. */
    const val textScale=1.12f
    val brandIcon=40.dp
    val brandName=26.sp
    val zero=0.dp
    val lyricStrokeThin=1.2.dp
    val miniIconStroke=1.4.dp
    val focusStroke=1.5.dp
    val transportStroke=1.6.dp
    val progressThickness=3.dp
    val microInset=4.dp
    val lyricsDotRadius=6.5.dp
    val equalizerThumbRadius=7.dp
    val rowInset=12.dp
    val compactArtwork=36.dp
    /** Recovery R3.7: the Songs table's row cover, inside its 40 dp row. */
    val tableArtwork=28.dp
    val equalizerControlHeight=42.dp
    val touchTarget=48.dp
    val mediumArtwork=72.dp
    val encoreArtwork=80.dp
    val storyInset=90.dp
    val storyArtwork=100.dp
    val chartHeight=260.dp
    val equalizerPanelWidth=340.dp
    val inspectorOverlayWidth=360.dp
    /** Live audit (21 November 2026): the sound-output menu, wide enough for Windows device names at the desktop's text scale. */
    val outputMenuWidth=360.dp
    val dialogWidth=420.dp
    val miniExpandedHeight=460.dp
    val dialogMaximumHeight=480.dp
    val storyWidth=506.25.dp
    val historyWidth=560.dp
    val historyHeight=640.dp
    val encorePanelWidth=760.dp
    val storyHeight=900.dp
    val tableArtistThreshold=680.dp
    val tableAlbumThreshold=900.dp
    val tableDateThreshold=1140.dp
    val tableDurationWidth=76.dp
    val tableDateWidth=110.dp

    const val hoverRow=.06f
    const val hoverIcon=.10f
    // Exact desktop geometry retained during screen extraction; roles stay separate from Android touch spacing.
    val screenHorizontalInset=32.dp
    val screenVerticalInset=24.dp
    val sectionGap=28.dp
    val compactInset=14.dp
    val compactGap=6.dp
    val cardInset=10.dp
    val detailGap=2.dp
    val hairline=1.dp
    val shelfRowHeight=64.dp
    val transportCompact=44.dp
    val buttonInset=18.dp
    val collectionArtworkCompact=120.dp
    val searchResultArtwork=52.dp
    val collectionArtwork=140.dp
    val transportPrimary=56.dp
    val smallRadius=8.dp
    val controlRadius=10.dp
    val panelRadius=16.dp
    val largeArtworkRadius=20.dp
    // Fixed shelf cards reveal more columns on wider desktops instead of stretching artwork.
    val providerTileWidth=160.dp
    val homeShelfHeight=236.dp
    val moodHeroHeight=200.dp
    // Player composition follows the stage breakpoint and available height, without a fixed artwork cap.
    val playerWideThreshold=1024.dp
    val playerControlArea=220.dp
    val playerLyricsHeight=360.dp
    val desktopRowHeight=40.dp
    // Compact selection marker fits beside the text inside a full click target.
    val selectionIcon=16.dp
    val selectionBarWidth=760.dp
    val iconTarget=32.dp
    /**
     * Owner, 20 November 2026: the top bar is two rows. The caption row holds Back, Forward, Refresh and the window's
     * buttons; the brand row below it holds the Riff mark, the search field and the account picture.
     */
    val captionRowHeight=40.dp
    val captionResizeInset=8.dp
    val brandRowHeight=52.dp
    val titleBarHeight=captionRowHeight+brandRowHeight
    val dockHeight=88.dp
    // Windows caption targets deliberately follow desktop chrome rather than phone touch targets.
    val captionWidth=46.dp
    val searchMinimum=180.dp
    /** R3.2: a settings slider's width, so labels and controls line up down the page. */
    val sliderWidth=240.dp
    val searchMaximum=280.dp
    // R3.11: the kit's own geometry, moved out of the components so every literal has a name.
    /** Owner, 22 November 2026: every tile in the app is 160 dp (album art 148, artist 110 before). */
    val tileArtwork=160.dp
    val artistTileArtwork=160.dp
    val listArtworkGap=14.dp
    val menuMinimumWidth=220.dp
    val menuMaximumWidth=360.dp
    val shortcutHelpWidth=760.dp
    val shortcutHelpMaxHeight=620.dp
    val dropTargetMaximumWidth=280.dp
    val chipRadius=4.dp
    val tooltipDelayMs=500
}

@Composable internal fun RiffTheme(reducedMotion:Boolean,motionPace:MotionPace=MotionPace.Calm,content:@Composable ()->Unit) {
    val density=LocalDensity.current
    val desktopDensity=androidx.compose.runtime.remember(density.density,density.fontScale) {
        Density(density.density,density.fontScale*RiffDesktop.textScale)
    }
    CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reducedMotion,motionPace.factor),
        LocalDensity provides desktopDensity,content=content)
}

internal fun desktopGlassStyle(quality:GlassQuality,intensity:Float=1.5f,frosted:Boolean=true,frost:Float=.10f)=
    GlassStyle(intensity=checkedGlassIntensity(intensity),frosted=frosted,frostedIntensity=checkedGlassIntensity(frost),quality=quality)

/** R3.4: the accent the kit's actions, switches and selection read; Rose is Riff's pink. */
internal val LocalAccent=staticCompositionLocalOf{androidx.compose.ui.graphics.Color(0xFFFF5EAC)}

/** Shared surface strengths retained from the original desktop screens. */
internal object RiffOpacity {
    const val selectionWash=0.12f
    const val rim=0.16f
    const val activeRim=0.18f
    const val frost=0.25f
    const val highlight=0.3f
    const val glassRim=0.34f
    const val artScrim=0.35f
    const val artVeil=0.36f
    const val quiet=0.4f
    const val lyricDim=0.42f
    const val loaded=0.45f
    const val searchUpdating=0.6f
    const val half=0.5f
    const val lyricPrevious=0.58f
    const val secondary=0.6f
    const val lyricNext=0.62f
    const val strong=0.7f
    const val lyricFuture=0.72f
    const val lyricPast=0.74f
    const val caption=0.85f
    const val nearOpaque=0.9f
    const val scrim=0.95f
    const val deckPeek=.55f
    const val photoScrim=.75f
    const val border=.08f
    const val card=.06f
    const val faint=.04f
    const val surface=.05f
    const val selected=.15f
    const val hover=.10f
    // R3.11: values the kit and the equalizer already drew, now named.
    const val panelScrim=.38f
    const val equalizerGridOn=.55f
    const val equalizerGridOff=.25f
    const val glassFrostTint=.10f
    const val glassTintFloor=.12f
    const val storyRingFade=.12f
    const val storyRingFloor=.20f
    /** R4.3: the veil behind a dialog. */
    const val popupVeil=.50f
    /** R4.4: fully drawn, for a face that clears as a control is pressed. */
    const val opaque=1f
    /** R4.5: Back and Forward when there is nowhere to go (M15). */
    const val disabledIcon=.38f
}
