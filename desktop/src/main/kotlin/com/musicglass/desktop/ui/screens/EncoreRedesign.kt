package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import com.musicglass.data.encore.CoinKind
import com.musicglass.data.encore.EncoreItem
import com.musicglass.data.encore.EncoreKind
import com.musicglass.data.encore.EncoreRange
import com.musicglass.data.encore.EncoreSort
import com.musicglass.data.encore.EncoreSummary
import java.time.LocalDate
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class EncoreGalleryBand { Top, Middle, Facts, List, End }

internal data class EncoreGalleryHeapItem(
    val title: String,
    val artist: String,
    val durationLabel: String,
    val plays: Int,
    val artworkKey: String,
    val sizePx: Int,
)

internal data class EncoreGalleryDay(
    val fullName: String,
    val shortName: String,
    val durationLabel: String,
    val barPercent: Float,
    val artworkKey: String,
    val selected: Boolean = false,
)

internal data class EncoreGalleryFact(
    val kind: String, // "repeat" | "night" | "session"
    val prefix: String,
    val highlight: String,
    val suffix: String,
    val small: String,
    val artworkKeys: List<String>,
)

internal data class EncoreGalleryMemory(
    val title: String,
    val artist: String,
    val artworkKey: String,
    val grey: Boolean,
)

internal data class EncoreGalleryCoin(
    val value: String,
    val unit: String,
    val metal: String, // "gold" | "silver" | "copper"
    val reachedLabel: String,
)

internal data class EncoreGalleryCloseup(
    val title: String,
    val byLine: String,
    val artworkKey: String,
    val listened: String,
    val plays: String,
    val songsValue: String,
    val songsLabel: String,
    val firstDay: String,
)

/**
 * Optional gallery-only override for deterministic `12-encore-*` renders.
 * Production code never populates this; live values come from [EncoreSummary] and [EncoreDataSource].
 */
internal data class EncoreGalleryOverride(
    val focusBand: EncoreGalleryBand = EncoreGalleryBand.Top,
    val toneColor: Color = RiffRedesignEncore.defaultTone,
    val periodLabel: String? = null,
    val listenedHours: Int? = null,
    val listenedMinutes: Int? = null,
    val songsCount: Int? = null,
    val albumsCount: Int? = null,
    val artistsCount: Int? = null,
    val playsCount: Int? = null,
    val changeHighlight: String? = null,
    val changeTail: String? = null,
    val goalProgress: Float? = null,
    val goalWords: String? = null,
    val ringArtworkKey: String? = null,
    val heapItems: List<EncoreGalleryHeapItem>? = null,
    val closeup: EncoreGalleryCloseup? = null,
    val biggestDayHeading: String? = null,
    val biggestDaySub: String? = null,
    val weekDays: List<EncoreGalleryDay>? = null,
    val hourHeading: String? = null,
    val hourSub: String? = null,
    val hourValues: List<Int>? = null,
    val peakHour: Int? = null,
    val clockArtworkKey: String? = null,
    val facts: List<EncoreGalleryFact>? = null,
    val topItems: List<EncoreGalleryHeapItem>? = null,
    val topTotalCount: Int? = null,
    val newBadgeIndex: Int? = null,
    val calendarMonthName: String? = null,
    val calendarLeadEmpties: Int = 1,
    val calendarDaysCount: Int = 31,
    val calendarDayMinutes: Map<Int, Int>? = null,
    val calendarDayArt: Map<Int, String>? = null,
    val calendarSelectedDay: Int = 3,
    val memoriesSubtitle: String? = null,
    val memories: List<EncoreGalleryMemory>? = null,
    val coinsHeading: String? = null,
    val coins: List<EncoreGalleryCoin>? = null,
    val nextCoinSub: String? = null,
    val nextCoinValue: String? = null,
    val nextCoinUnit: String? = null,
    val nextCoinFill: Float = 0.62f,
    val nextCoinCopy: String? = null,
    val fanArtworkKeys: List<String>? = null,
)

internal val LocalEncoreGalleryOverride = compositionLocalOf<EncoreGalleryOverride?> { null }

/** Full-bleed warm Encore ground derived from the top cover colour (`12-encore.html #tone`). */
@Composable
internal fun EncoreRedesignGround(tone: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(tone)) {
        Canvas(Modifier.fillMaxSize()) {
            drawOval(
                brush = Brush.radialGradient(
                    0f to RiffColors.white.copy(alpha = RiffRedesignEncore.toneLightAlpha),
                    0.75f to Color.Transparent,
                    center = Offset(size.width * 0.62f, size.height * 0.22f),
                    radius = size.width * 0.45f,
                ),
                topLeft = Offset(size.width * 0.02f, -size.height * 0.28f),
                size = Size(size.width * 1.2f, size.height * 1.0f),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = RiffRedesignEncore.toneTopShadeAlpha),
                    1f to Color.Black.copy(alpha = RiffRedesignEncore.toneBottomShadeAlpha),
                ),
            )
        }
    }
}

/**
 * Locked Redesign v2 Encore screen (`12-encore.html`, `LOCKED.md` "Encore").
 * Preserves every real feature (period/range/kind/sort switching, interactive draggable heap + Up close,
 * interactive 24-hour clock, Save CSV, weekly goal sheet, Play top 25, Save as a playlist, Open album/History).
 */
internal data class EncoreCloseupRequest(
    val closeup: EncoreGalleryCloseup,
    val source: EncoreItem?,
    val onOpenItem: (EncoreItem) -> Unit,
    val onOpenHistory: () -> Unit,
)

@Composable
internal fun EncoreRedesignPage(
    summary: EncoreSummary?,
    range: EncoreRange,
    onRange: (EncoreRange) -> Unit,
    periodLabel: String,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onExportCsv: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenItem: (EncoreItem) -> Unit,
    onOpenHistory: () -> Unit,
    onPlayTopSongs: (List<EncoreItem>) -> Unit,
    onSaveTopPlaylist: (List<EncoreItem>) -> Unit,
    goalHours: Int,
    onGoalHours: (Int) -> Unit,
    genresOn: Boolean,
    genreProgress: String?,
    modifier: Modifier = Modifier,
    onOpenCloseup: ((EncoreCloseupRequest?) -> Unit)? = null,
    externalCloseupOpen: Boolean = false,
    loved: List<EncoreItem> = emptyList(),
    onOpenDay: (LocalDate) -> Unit = {},
    /** Feature 55: opens the year's pictures; null while the year holds too little. */
    onYearCards: (() -> Unit)? = null,
) {
    val gallery = LocalEncoreGalleryOverride.current
    val scroll = rememberScrollState()

    var settingsOpen by remember { mutableStateOf(false) }
    var chosenKind by remember { mutableStateOf(EncoreKind.ALBUM) }
    val keptSort = rememberChoice("encore-order", EncoreSort.Minutes.name) { word -> EncoreSort.entries.any { it.name == word } }
    val chosenSort = EncoreSort.valueOf(keptSort.value)
    var seeAllTop by remember { mutableStateOf(false) }
    var closeupItem by remember { mutableStateOf<EncoreGalleryCloseup?>(null) }
    var closeupSource by remember { mutableStateOf<EncoreItem?>(null) }

    val topCoverArtUrl = summary?.top(EncoreKind.ALBUM)?.firstOrNull()?.artwork
        ?: summary?.top(EncoreKind.SONG)?.firstOrNull()?.artwork
    val toneColor = gallery?.toneColor ?: RiffRedesignEncore.defaultTone
    val activeCloseup = if (onOpenCloseup != null) null else (gallery?.closeup ?: closeupItem)
    val hideFirstCover = externalCloseupOpen || gallery?.closeup != null || closeupItem != null

    EncoreSettingsSheet(
        goalHours = goalHours,
        onGoalHours = onGoalHours,
        genresOn = genresOn,
        genreProgress = genreProgress,
        onExportCsv = onExportCsv,
        expanded = settingsOpen,
        onDismiss = { settingsOpen = false },
    )

    val clearance = LocalSidebarClearance.current
    Box(modifier.fillMaxSize().testTag("encore_redesign_page")) {
        EncoreRedesignGround(toneColor)

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(start = clearance, end = RiffRedesignShell.edge),
        ) {
            val wide = maxWidth >= RiffRedesignEncore.wideBreakpoint
            val pageW = maxWidth

            if (gallery == null && summary == null) {
                Box(Modifier.fillMaxSize().padding(top = RiffRedesignEncore.headTop), contentAlignment = Alignment.TopStart) {
                    RiffText("Encore", style = RiffRedesignEncore.heroTitleStyle, color = RiffColors.white, tracked = false, modifier = Modifier.semantics { heading() })
                }
            } else if (gallery == null && summary != null && summary.empty) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .riffVerticalScroll(scroll)
                        .padding(top = RiffRedesignEncore.headTop, bottom = RiffRedesignShell.pageBottomClearance),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap),
                ) {
                    EncoreHeadColumn(
                        summary = summary,
                        range = range,
                        onRange = onRange,
                        periodLabel = periodLabel,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        chosenKind = chosenKind,
                        onKind = { chosenKind = it },
                        goalHours = goalHours,
                        ringArtworkUrl = topCoverArtUrl,
                        gallery = null,
                        onOpenSettings = { settingsOpen = true },
                        modifier = Modifier.width(RiffRedesignEncore.headWidth.coerceAtMost(pageW)),
                    )
                    RiffEmptyState(
                        RiffIcons.Encore,
                        "Your Encore is quiet",
                        "Play some music and this ${encoreRangeWord(range)} fills in. Episodes aren't counted.",
                        "Play something",
                        onOpenHome,
                        alignStart = true,
                    )
                }
            } else {
                val focus = gallery?.focusBand
                Column(
                    Modifier
                        .fillMaxSize()
                        .riffVerticalScroll(scroll)
                        .padding(bottom = RiffRedesignShell.pageBottomClearance),
                ) {
                    // Band 1: Top (Head + Heap)
                    if (focus == null || focus == EncoreGalleryBand.Top) {
                        EncoreTopBand(
                            summary = summary,
                            range = range,
                            onRange = onRange,
                            periodLabel = periodLabel,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            chosenKind = chosenKind,
                            onKind = { chosenKind = it },
                            goalHours = goalHours,
                            ringArtworkUrl = topCoverArtUrl,
                            gallery = gallery,
                            hideFirstHeapItem = hideFirstCover,
                            wide = wide,
                            pageW = pageW,
                            onOpenSettings = { settingsOpen = true },
                            onTapHeapItem = { item, rank ->
                                val model = EncoreGalleryCloseup(
                                    title = item.title,
                                    byLine = listOfNotNull(item.subtitle.takeIf { it.isNotBlank() }, "number $rank this ${encoreRangeWord(range)}").joinToString(" \u00b7 "),
                                    artworkKey = item.artwork.orEmpty(),
                                    listened = encoreShortTime(item.listenedMs),
                                    plays = item.plays.toString(),
                                    songsValue = item.plays.coerceAtLeast(1).toString(),
                                    songsLabel = "plays",
                                    firstDay = periodLabel.take(6),
                                )
                                if (onOpenCloseup != null) {
                                    onOpenCloseup(EncoreCloseupRequest(model, item, onOpenItem, onOpenHistory))
                                } else {
                                    closeupSource = item
                                    closeupItem = model
                                }
                            },
                        )
                    }

                    if (onYearCards != null && gallery == null) {
                        Spacer(Modifier.height(RiffRedesignEncore.bandGap))
                        RiffButton("Your year in pictures", onYearCards, modifier = Modifier.testTag("encore_year_cards"))
                    }

                    // Band 2: Middle (Biggest day + Your hour clock)
                    if (focus == null || focus == EncoreGalleryBand.Middle) {
                        Spacer(Modifier.height(if (focus != null) RiffRedesignEncore.bandTopSpacer else RiffRedesignEncore.bandGap * 2))
                        EncoreMiddleBand(
                            summary = summary,
                            range = range,
                            gallery = gallery,
                            wide = wide,
                            onOpenItem = onOpenItem,
                        )
                    }

                    // Band 3: Facts ("Only you did this")
                    if (focus == null || focus == EncoreGalleryBand.Facts) {
                        Spacer(Modifier.height(if (focus != null) RiffRedesignEncore.factsSectionTop else RiffRedesignEncore.bandGap * 2))
                        EncoreFactsBand(summary = summary, gallery = gallery, wide = wide)
                    }

                    // Band 4: List (Top albums + Every day calendar)
                    if (focus == null || focus == EncoreGalleryBand.List) {
                        Spacer(Modifier.height(if (focus != null) RiffRedesignEncore.bandTopSpacer else RiffRedesignEncore.bandGap * 2))
                        EncoreListBand(
                            summary = summary,
                            chosenKind = chosenKind,
                            chosenSort = chosenSort,
                            onToggleSort = {
                                keptSort.value = (if (chosenSort == EncoreSort.Minutes) EncoreSort.Plays else EncoreSort.Minutes).name
                            },
                            seeAll = seeAllTop,
                            onToggleSeeAll = { seeAllTop = !seeAllTop },
                            gallery = gallery,
                            wide = wide,
                            onOpenItem = onOpenItem,
                            onOpenDay = onOpenDay,
                        )
                    }

                    // Feature 4: what was loved and then left alone.
                    if (focus == null && loved.isNotEmpty()) {
                        Spacer(Modifier.height(RiffRedesignEncore.bandGap * 2))
                        EncoreLovedPanel(loved, onOpenItem, onPlayTopSongs)
                    }

                    // Band 5: End (Memories + Coins + Next coin + Now play it back)
                    if (focus == null || focus == EncoreGalleryBand.End) {
                        Spacer(Modifier.height(if (focus != null) RiffRedesignEncore.bandTopSpacer else RiffRedesignEncore.bandGap * 2))
                        EncoreEndBand(
                            summary = summary,
                            gallery = gallery,
                            wide = wide,
                            onPlayTop25 = {
                                val songs = summary?.top(EncoreKind.SONG)?.take(25).orEmpty()
                                if (songs.isNotEmpty()) onPlayTopSongs(songs)
                            },
                            onSavePlaylist = {
                                val songs = summary?.top(EncoreKind.SONG)?.take(25).orEmpty()
                                if (songs.isNotEmpty()) onSaveTopPlaylist(songs)
                            },
                            onOpenItem = onOpenItem,
                        )
                    }
                }
            }
        }

        // Up close modal overlay (`12-encore-close.png`).
        if (activeCloseup != null) {
            EncoreCloseupOverlay(
                closeup = activeCloseup,
                onPlay = {
                    val src = closeupSource
                    closeupItem = null
                    closeupSource = null
                    if (src != null) onOpenItem(src)
                },
                onOpenAlbum = {
                    val src = closeupSource
                    closeupItem = null
                    closeupSource = null
                    if (src != null) onOpenItem(src)
                },
                onHistory = {
                    closeupItem = null
                    closeupSource = null
                    onOpenHistory()
                },
                onDismiss = {
                    closeupItem = null
                    closeupSource = null
                },
            )
        }
    }
}

@Composable
private fun EncoreTopBand(
    summary: EncoreSummary?,
    range: EncoreRange,
    onRange: (EncoreRange) -> Unit,
    periodLabel: String,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    chosenKind: String,
    onKind: (String) -> Unit,
    goalHours: Int,
    ringArtworkUrl: String?,
    gallery: EncoreGalleryOverride?,
    hideFirstHeapItem: Boolean,
    wide: Boolean,
    pageW: Dp,
    onOpenSettings: () -> Unit,
    onTapHeapItem: (EncoreItem, Int) -> Unit,
) {
    if (wide) {
        Box(Modifier.fillMaxWidth().height(RiffRedesignEncore.heapHeight + RiffRedesignEncore.bandTopSpacer)) {
            // The heap fills the entire 940 dp top area, keeping low under the 600 dp left head column.
            EncoreRedesignHeap(
                summary = summary,
                kind = chosenKind,
                galleryItems = gallery?.heapItems,
                hideFirst = hideFirstHeapItem,
                onTapItem = onTapHeapItem,
                modifier = Modifier.fillMaxWidth().height(RiffRedesignEncore.heapHeight),
            )
            // Floor hint right under the floor line at bottom-right.
            RiffText(
                text = "Each cover is an album you played: the bigger, the longer. Drag one to pick it up.",
                style = RiffRedesignEncore.hintStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.hintAlpha),
                tracked = false,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = RiffRedesignEncore.heapHeight + RiffRedesignEncore.heapHintTop),
            )
            // Head column stands at top-left (0, 34), width 600 dp.
            EncoreHeadColumn(
                summary = summary,
                range = range,
                onRange = onRange,
                periodLabel = periodLabel,
                onPrevious = onPrevious,
                onNext = onNext,
                chosenKind = chosenKind,
                onKind = onKind,
                goalHours = goalHours,
                ringArtworkUrl = ringArtworkUrl,
                gallery = gallery,
                onOpenSettings = onOpenSettings,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = RiffRedesignEncore.headTop)
                    .width(RiffRedesignEncore.headWidth),
            )
        }
    } else {
        Column(
            Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.headTop),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap),
        ) {
            EncoreHeadColumn(
                summary = summary,
                range = range,
                onRange = onRange,
                periodLabel = periodLabel,
                onPrevious = onPrevious,
                onNext = onNext,
                chosenKind = chosenKind,
                onKind = onKind,
                goalHours = goalHours,
                ringArtworkUrl = ringArtworkUrl,
                gallery = gallery,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.fillMaxWidth().widthIn(max = pageW),
            )
            EncoreRedesignHeap(
                summary = summary,
                kind = chosenKind,
                galleryItems = gallery?.heapItems,
                hideFirst = hideFirstHeapItem,
                onTapItem = onTapHeapItem,
                modifier = Modifier.fillMaxWidth().height(RiffRedesignEncore.factStageHeight).clipToBounds(),
            )
        }
    }
}

@Composable
private fun EncoreHeadColumn(
    summary: EncoreSummary?,
    range: EncoreRange,
    onRange: (EncoreRange) -> Unit,
    periodLabel: String,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    chosenKind: String,
    onKind: (String) -> Unit,
    goalHours: Int,
    ringArtworkUrl: String?,
    gallery: EncoreGalleryOverride?,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.testTag("encore_head")) {
        // Row 1: Title + subtitle | gear button | pink-amber story ring
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.r1Gap),
        ) {
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(
                    text = "Encore",
                    style = RiffRedesignEncore.heroTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    isPageTitle = true,
                    modifier = Modifier.semantics { heading() },
                )
                RiffText(
                    text = "What you came back to",
                    style = RiffRedesignEncore.heroSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignEncore.subAlpha),
                    tracked = false,
                    modifier = Modifier.padding(top = RiffRedesignEncore.r1SubTop),
                )
            }
            Box(
                Modifier
                    .size(RiffRedesignEncore.gearBtnSize)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = RiffRedesignEncore.darkChipAlpha), CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Encore settings", onClick = onOpenSettings)
                    .semantics { contentDescription = "Encore settings" },
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(RiffIcons.Settings, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignEncore.gearIconSize))
            }
            Box(
                Modifier
                    .size(RiffRedesignEncore.ringSize)
                    .clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            listOf(RiffRedesignEncore.ringPink, RiffRedesignEncore.ringAmber, RiffRedesignEncore.ringPink),
                        ),
                        CircleShape,
                    )
                    .padding(RiffRedesignEncore.ringPad),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignEncore.ringInnerSize)
                        .clip(CircleShape)
                        .border(RiffRedesignEncore.ringInnerBorderWidth, RiffRedesignEncore.ringInnerBorder, CircleShape)
                        .padding(RiffRedesignEncore.ringInnerBorderWidth)
                        .clip(CircleShape),
                ) {
                    EncoreCoverBox(artworkKey = gallery?.ringArtworkKey, artworkUrl = ringArtworkUrl, modifier = Modifier.fillMaxSize())
                }
            }
        }

        // Segmented period switcher (Day / Week / Month / Year / All time).
        val segShape = RoundedCornerShape(RiffRedesignEncore.segCorner)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = RiffRedesignEncore.segTop)
                .height(RiffRedesignEncore.segHeight)
                .clip(segShape)
                .background(Color.Black.copy(alpha = RiffRedesignEncore.darkChipAlpha), segShape),
        ) {
            listOf(
                EncoreRange.Day to "Day",
                EncoreRange.Week to "Week",
                EncoreRange.Month to "Month",
                EncoreRange.Year to "Year",
                EncoreRange.All to "All time",
            ).forEach { (r, label) ->
                val active = r == range
                Box(
                    Modifier
                        .weight(RiffRedesignShell.fullFraction)
                        .fillMaxHeight()
                        .clip(segShape)
                        .background(
                            if (active) RiffColors.white.copy(alpha = RiffRedesignEncore.segOnAlpha) else Color.Transparent,
                            segShape,
                        )
                        .riffClickable(focusShape = segShape, role = Role.Tab, label = label) { onRange(r) }
                        .semantics { selected = active },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        text = label,
                        style = RiffRedesignEncore.segStyle,
                        color = if (active) RiffColors.white else RiffColors.white.copy(alpha = RiffRedesignEncore.subAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }

        // Period navigation + large time figure ("11h 42m").
        val totalMins = ((summary?.listenedMs ?: 0L) / 60_000L).toInt()
        val hrs = gallery?.listenedHours ?: (totalMins / 60)
        val mins = gallery?.listenedMinutes ?: (totalMins % 60)
        val shownPeriod = gallery?.periodLabel ?: periodLabel
        val prevEnabled = onPrevious != null || gallery != null
        val nextEnabled = onNext != null || gallery != null
        Row(
            Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.numTop),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(RiffRedesignEncore.arrowSize)
                    .clip(CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Previous period", enabled = prevEnabled) {
                        onPrevious?.invoke()
                    }
                    .semantics { contentDescription = "Previous period" },
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    RiffIcons.ChevronLeft,
                    tint = RiffColors.white.copy(alpha = if (prevEnabled) RiffRedesignEncore.arrowAlpha else RiffRedesignEncore.arrowOffAlpha),
                    modifier = Modifier.size(RiffRedesignEncore.arrowIconSize),
                )
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction), horizontalAlignment = Alignment.CenterHorizontally) {
                RiffText(shownPeriod, style = RiffRedesignEncore.periodLabelStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                val timeString = buildAnnotatedString {
                    if (hrs > 0) {
                        append(hrs.toString())
                        withStyle(SpanStyle(fontSize = RiffRedesignEncore.bigUnitSize, fontWeight = FontWeight.Bold)) {
                            append("h ")
                        }
                    }
                    append(mins.toString())
                    withStyle(SpanStyle(fontSize = RiffRedesignEncore.bigUnitSize, fontWeight = FontWeight.Bold)) {
                        append("m")
                    }
                }
                RiffText(
                    text = timeString,
                    style = RiffRedesignEncore.bigNumStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
            }
            Box(
                Modifier
                    .size(RiffRedesignEncore.arrowSize)
                    .clip(CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Next period", enabled = nextEnabled) {
                        onNext?.invoke()
                    }
                    .semantics { contentDescription = "Next period" },
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    RiffIcons.ChevronRight,
                    tint = RiffColors.white.copy(alpha = if (nextEnabled) RiffRedesignEncore.arrowAlpha else RiffRedesignEncore.arrowOffAlpha),
                    modifier = Modifier.size(RiffRedesignEncore.arrowIconSize),
                )
            }
        }

        // Kind chips (38 songs | 13 albums | 21 artists).
        val sCount = gallery?.songsCount ?: summary?.songs ?: 0
        val alCount = gallery?.albumsCount ?: summary?.albums ?: 0
        val arCount = gallery?.artistsCount ?: summary?.artists ?: 0
        Row(
            Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.kindsTop),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.kindsGap, Alignment.CenterHorizontally),
        ) {
            listOf(
                Triple(EncoreKind.SONG, "$sCount songs", "Songs"),
                Triple(EncoreKind.ALBUM, "$alCount albums", "Albums"),
                Triple(EncoreKind.ARTIST, "$arCount artists", "Artists"),
            ).forEach { (kind, text, _) ->
                val active = chosenKind == kind
                val chipShape = RoundedCornerShape(RiffRedesignEncore.kindCorner)
                Box(
                    Modifier
                        .height(RiffRedesignEncore.kindHeight)
                        .clip(chipShape)
                        .background(
                            if (active) RiffColors.white else Color.Black.copy(alpha = RiffRedesignEncore.darkChipAlpha),
                            chipShape,
                        )
                        .riffClickable(focusShape = chipShape, role = Role.Tab, label = text) { onKind(kind) }
                        .semantics { selected = active }
                        .padding(horizontal = RiffRedesignEncore.kindPadX),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        text = text,
                        style = RiffRedesignEncore.kindChipStyle,
                        color = if (active) RiffRedesignEncore.darkButtonText else RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }

        // Plays & delta line.
        val plays = gallery?.playsCount ?: summary?.plays ?: 0
        val liveChange = summary?.let { encoreChange(it) }
        val deltaText = buildAnnotatedString {
            append(counted(plays, "play"))
            if (gallery?.changeHighlight != null) {
                append(", ")
                withStyle(SpanStyle(color = RiffRedesignEncore.positiveGreen, fontWeight = FontWeight.SemiBold)) {
                    append(gallery.changeHighlight)
                }
                if (!gallery.changeTail.isNullOrBlank()) {
                    append(" ${gallery.changeTail}")
                }
            } else if (liveChange != null) {
                append(", ")
                withStyle(
                    SpanStyle(
                        color = if (liveChange.second) RiffRedesignEncore.positiveGreen else RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                        fontWeight = FontWeight.SemiBold,
                    ),
                ) {
                    append(liveChange.first)
                }
            }
        }
        RiffText(
            text = deltaText,
            style = RiffRedesignEncore.changeStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
            tracked = false,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.changeTop).testTag("encore_change"),
        )

        // Weekly goal bar.
        val progress = gallery?.goalProgress ?: if (goalHours > 0 && summary != null) encoreGoalProgress(summary.listenedMs, goalHours) else null
        val goalCaption = gallery?.goalWords ?: if (goalHours > 0 && summary != null) "${encoreShortTime(summary.listenedMs)} of your $goalHours-hour goal" else null
        if (progress != null && goalCaption != null) {
            val barShape = RoundedCornerShape(RiffRedesignEncore.goalCorner)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = RiffRedesignEncore.goalMarginX, end = RiffRedesignEncore.goalMarginX, top = RiffRedesignEncore.goalTop)
                    .height(RiffRedesignEncore.goalHeight)
                    .clip(barShape)
                    .background(Color.Black.copy(alpha = RiffRedesignEncore.goalTrackAlpha), barShape)
                    .testTag("encore_goal"),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .clip(barShape)
                        .background(
                            Brush.horizontalGradient(listOf(RiffRedesignEncore.ringPink, RiffRedesignEncore.ringAmber)),
                            barShape,
                        ),
                )
            }
            RiffText(
                text = goalCaption,
                style = RiffRedesignEncore.goalWordsStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.goalSubAlpha),
                tracked = false,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.goalWordsTop),
            )
        }
    }
}

private data class PlacedHeapCover(
    val index: Int,
    val x: Float,
    val bottom: Float,
    val size: Float,
    val rotationDeg: Float,
    val artworkKey: String?,
    val artworkUrl: String?,
    val item: EncoreItem?,
)

/** Seeded floor-stacked heap matching `12-encore.html` lines 230–252, with live drag & tap-to-closeup. */
@Composable
private fun EncoreRedesignHeap(
    summary: EncoreSummary?,
    kind: String,
    galleryItems: List<EncoreGalleryHeapItem>?,
    hideFirst: Boolean,
    onTapItem: (EncoreItem, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dragOffsets = remember(galleryItems, summary?.period, kind) { mutableStateMapOf<Int, Offset>() }
    BoxWithConstraints(modifier.testTag("encore_heap")) {
        val density = LocalDensity.current
        val wDp = maxWidth.value
        val hDp = maxHeight.value

        val placed = remember(wDp, hDp, galleryItems, summary?.period, kind) {
            var seed = 7L
            fun rnd(): Double {
                seed = (seed * 16807L) % 2147483647L
                return seed.toDouble() / 2147483647.0
            }
            if (galleryItems != null && galleryItems.size > 9) {
                repeat(galleryItems.size - 9) { rnd() }
            }
            val cols = ceil(wDp / 4f).toInt().coerceAtLeast(1)
            val hm = FloatArray(cols)
            fun cap(cx: Float): Float = if (wDp > 1000f && cx < 680f) 330f else (hDp * 0.745f).coerceAtMost(700f)
            fun restAt(x: Float, s: Float): Float {
                var r = 0f
                val k0 = floor(x / 4f).toInt().coerceAtLeast(0)
                val k1 = ceil((x + s) / 4f).toInt().coerceAtMost(hm.size)
                for (k in k0 until k1) r = maxOf(r, hm[k])
                return maxOf(0f, r - s * 0.2f)
            }

            val rawItems: List<Triple<Int, String?, Pair<String?, EncoreItem?>>> = if (galleryItems != null) {
                val limit = if (hDp < 600f) 14 else galleryItems.size
                galleryItems.take(limit).map { Triple(it.sizePx, it.artworkKey, null to null) }
            } else {
                val live = summary?.top(kind)?.take(35).orEmpty()
                val maxPlays = live.firstOrNull()?.plays?.coerceAtLeast(1) ?: 1
                live.map { item ->
                    val s = (110.0 + sqrt(item.plays.toDouble() / maxPlays.toDouble()) * 170.0).roundToInt()
                    Triple(s, null, item.artwork to item)
                }
            }

            val out = ArrayList<PlacedHeapCover>(rawItems.size)
            rawItems.forEachIndexed { idx, (sInt, artKey, urlItem) ->
                val s = sInt.toFloat().coerceAtMost(wDp * 0.45f)
                var x = 0f
                var rest = 1e9f
                for (t in 0 until 7) {
                    val centre = (wDp * 0.62 + (rnd() + rnd() - 1.0) * wDp * 0.62).toFloat()
                    val cx = (centre - s / 2f).coerceIn(0f, (wDp - s).coerceAtLeast(0f))
                    val cr = restAt(cx, s)
                    if (cr + s * 0.86f > cap(cx + s / 2f)) continue
                    if (cr + (rnd() * 60.0).toFloat() < rest) {
                        rest = cr
                        x = cx
                    }
                }
                if (rest >= 1e8f) {
                    x = (wDp - s - (rnd() * 300.0).toFloat()).coerceIn(0f, (wDp - s).coerceAtLeast(0f))
                    rest = restAt(x, s)
                }
                val top = rest + s * 0.86f
                val k0 = floor((x + s * 0.1f) / 4f).toInt().coerceAtLeast(0)
                val k1 = ceil((x + s * 0.9f) / 4f).toInt().coerceAtMost(hm.size)
                for (k in k0 until k1) hm[k] = maxOf(hm[k], top)
                val rot = ((rnd() - 0.5) * 26.0).toFloat()
                out += PlacedHeapCover(
                    index = idx,
                    x = x,
                    bottom = rest,
                    size = s,
                    rotationDeg = rot,
                    artworkKey = artKey,
                    artworkUrl = urlItem.first,
                    item = urlItem.second,
                )
            }
            out
        }

        // Floor rule at bottom of heap.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(RiffRedesignShell.hairline)
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.5f to RiffColors.white.copy(alpha = RiffRedesignEncore.floorAlpha),
                        1f to Color.Transparent,
                    ),
                ),
        )

        val shape = RoundedCornerShape(RiffRedesignEncore.heapCoverCorner)
        placed.forEach { cv ->
            if (hideFirst && cv.index == 0) return@forEach
            val drag = dragOffsets[cv.index] ?: Offset.Zero
            val topDp = (hDp - cv.bottom - cv.size)
            val leftPx = with(density) { (cv.x * density.density) + drag.x }
            val topPx = with(density) { (topDp * density.density) + drag.y }
            val sizeDp = with(density) { (cv.size * density.density).toDp() }
            Box(
                Modifier
                    .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                    .size(sizeDp)
                    .zIndex((cv.index + 1).toFloat())
                    .graphicsLayer { rotationZ = cv.rotationDeg }
                    .shadow(RiffRedesignEncore.heapCoverShadow, shape)
                    .clip(shape)
                    .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignEncore.coverRimAlpha), shape)
                    .pointerInput(cv.index) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val prev = dragOffsets[cv.index] ?: Offset.Zero
                            dragOffsets[cv.index] = prev + dragAmount
                        }
                    }
                    .pointerInput(cv.item) {
                        detectTapGestures {
                            cv.item?.let { onTapItem(it, cv.index + 1) }
                        }
                    }
                    // Problem 48: Tab reaches a cover, Enter or Space opens it, and a screen reader says whose it is.
                    .then(cv.item?.let { item -> Modifier
                        .onKeyEvent { event ->
                            val opens = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
                            if (opens && event.type == KeyEventType.KeyDown) onTapItem(item, cv.index + 1)
                            opens
                        }
                        .riffFocusRing(shape).focusable()
                        .semantics { role = Role.Button; contentDescription = listOf(item.title, item.subtitle).filter(String::isNotBlank).joinToString(", "); onClick { onTapItem(item, cv.index + 1); true } }
                    } ?: Modifier),
            ) {
                EncoreCoverBox(artworkKey = cv.artworkKey, artworkUrl = cv.artworkUrl, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun EncoreMiddleBand(
    summary: EncoreSummary?,
    range: EncoreRange,
    gallery: EncoreGalleryOverride?,
    wide: Boolean,
    onOpenItem: (EncoreItem) -> Unit,
) {
    val accent = LocalAccent.current
    val days = gallery?.weekDays ?: remember(summary) {
        val bars = summary?.bars.orEmpty().take(7)
        val maxMs = bars.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L
        val peakIdx = bars.indices.maxByOrNull { bars[it].listenedMs } ?: 0
        bars.mapIndexed { idx, bar ->
            val dow = bar.start.dayOfWeek
            EncoreGalleryDay(
                fullName = dow.getDisplayName(DayTextStyle.FULL, Locale.US),
                shortName = dow.getDisplayName(DayTextStyle.SHORT, Locale.US),
                durationLabel = encoreShortTime(bar.listenedMs),
                barPercent = (bar.listenedMs.toFloat() / maxMs.toFloat()).coerceIn(0.08f, 1f),
                artworkKey = summary?.calendarCovers?.get(bar.start)?.artwork.orEmpty(),
                selected = idx == peakIdx,
            )
        }
    }
    // The biggest day until the listener picks another; the pick stays when new listening updates the numbers.
    val peakDayIdx = days.indexOfFirst { it.selected }.coerceAtLeast(0)
    val dayStands = gallery != null || summary?.bars.orEmpty().take(7).any { it.listenedMs > 0L }
    var pickedDay by remember(summary?.period, gallery) { mutableStateOf<Int?>(null) }
    val selectedDayIdx = pickedDay?.takeIf { it in days.indices } ?: peakDayIdx

    @Composable
    fun BiggestDayPanel(panelMod: Modifier) {
        EncoreDarkPanel(panelMod.testTag("encore_biggest")) {
            val activeDay = days.getOrNull(selectedDayIdx)
            val heading = gallery?.biggestDayHeading
                ?: activeDay?.takeIf { dayStands }?.let { if (selectedDayIdx == peakDayIdx) "${it.fullName} was your biggest day" else it.fullName }
                ?: "Biggest day"
            val sub = gallery?.biggestDaySub
                ?: activeDay?.takeIf { dayStands }?.let { "${it.durationLabel} listened" }
                ?: "No day stands out yet."
            RiffText(heading, style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
            RiffText(
                sub,
                style = RiffRedesignEncore.sectionSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
            )
            // 3 day covers centered: prev (270, 0.5), chosen (390, 1.0), next (270, 0.5).
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignEncore.daysTop)
                    .height(RiffRedesignEncore.daysHeight)
                    .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.daysGap, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val prevIdx = if (days.isNotEmpty()) (selectedDayIdx - 1 + days.size) % days.size else -1
                val nextIdx = if (days.isNotEmpty()) (selectedDayIdx + 1) % days.size else -1
                listOf(
                    Triple(days.getOrNull(prevIdx), RiffRedesignEncore.daySideCover, RiffRedesignEncore.dayDimAlpha),
                    Triple(days.getOrNull(selectedDayIdx), RiffRedesignEncore.dayPeakCover, RiffOpacity.opaque),
                    Triple(days.getOrNull(nextIdx), RiffRedesignEncore.daySideCover, RiffRedesignEncore.dayDimAlpha),
                ).forEach { (day, size, alpha) ->
                    if (day != null) {
                        Column(
                            Modifier.alpha(alpha),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val shape = RoundedCornerShape(RiffRedesignEncore.dayCoverCorner)
                            Box(
                                Modifier
                                    .size(size)
                                    .shadow(RiffRedesignEncore.dayCoverShadow, shape)
                                    .clip(shape),
                            ) {
                                EncoreCoverBox(
                                    artworkKey = day.artworkKey.takeIf { gallery != null },
                                    artworkUrl = day.artworkKey.takeIf { gallery == null && it.isNotBlank() },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            RiffText(
                                day.fullName,
                                style = RiffRedesignEncore.dayTitleStyle,
                                color = RiffColors.white,
                                tracked = false,
                                modifier = Modifier.padding(top = RiffRedesignEncore.dayNameTop),
                            )
                            RiffText(
                                day.durationLabel,
                                style = RiffRedesignEncore.daySubStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignEncore.goalSubAlpha),
                                tracked = false,
                            )
                        }
                    }
                }
            }
            // 7-day bar strip (.scr).
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignEncore.weekBarsTop)
                    .height(RiffRedesignEncore.weekBarsHeight),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.weekBarsGap),
                verticalAlignment = Alignment.Bottom,
            ) {
                val barShape = RoundedCornerShape(RiffRedesignEncore.weekBarCorner)
                days.forEachIndexed { idx, day ->
                    val on = idx == selectedDayIdx
                    Column(
                        Modifier
                            .weight(RiffRedesignShell.fullFraction)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClickLabel = day.fullName,
                            ) { pickedDay = idx },
                        verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.weekBarsGap, Alignment.Bottom),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .weight(RiffRedesignShell.fullFraction),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight((day.barPercent * 0.78f).coerceIn(0.08f, 0.90f))
                                    .clip(barShape)
                                    .background(
                                        if (on) accent else RiffColors.white.copy(alpha = RiffRedesignEncore.barOffAlpha),
                                        barShape,
                                    ),
                            )
                        }
                        RiffText(
                            day.shortName,
                            style = if (on) RiffRedesignEncore.barDayStyle.copy(fontWeight = FontWeight.SemiBold) else RiffRedesignEncore.barDayStyle,
                            color = if (on) RiffColors.white else RiffColors.white.copy(alpha = RiffRedesignEncore.goalSubAlpha),
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun HourClockPanel(panelMod: Modifier) {
        val hourValues = gallery?.hourValues ?: summary?.hours?.map { (it / 60_000L).toInt() } ?: List(24) { 0 }
        val peak = gallery?.peakHour ?: (hourValues.indices.maxByOrNull { hourValues[it] } ?: 23)
        val pickedHour = remember(summary?.period, gallery) { mutableStateOf<Int?>(null) }
        val chosenHour = pickedHour.value ?: peak
        val maxVal = (hourValues.maxOrNull() ?: 1).coerceAtLeast(1)
        val topCover = summary?.top(EncoreKind.ALBUM)?.firstOrNull() ?: summary?.top(EncoreKind.SONG)?.firstOrNull()
        val measurer = rememberTextMeasurer()
        val tickStyle = remember { RiffRedesignEncore.clockTickStyle.copy(color = RiffColors.white.copy(alpha = RiffRedesignEncore.clockTickAlpha)) }

        val shape = RoundedCornerShape(RiffRedesignEncore.panelCorner)
        Column(
            panelMod
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        0f to RiffRedesignEncore.skyTop,
                        0.70f to RiffRedesignEncore.skyMid,
                        1f to RiffRedesignEncore.skyBottom,
                    ),
                    shape,
                )
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignEncore.panelRimAlpha), shape)
                .padding(RiffRedesignEncore.panelPad)
                .testTag("encore_dial"),
        ) {
            val minutes = hourValues.getOrElse(chosenHour) { 0 }
            val heading = gallery?.hourHeading ?: when {
                hourValues.all { it == 0 } -> "Your hour"
                chosenHour == peak -> "Your hour is ${encore12HourLabel(chosenHour)}"
                else -> encore12HourLabel(chosenHour)
            }
            val sub = gallery?.hourSub ?: when {
                hourValues.all { it == 0 } -> "No hour stands out yet."
                chosenHour == peak -> "Most of what you played around ${encore12HourLabel(chosenHour)}"
                minutes == 0 -> "Almost nothing played around then"
                else -> "${encoreShortTime(minutes * 60_000L)} listened around then"
            }
            RiffText(heading, style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
            RiffText(
                sub,
                style = RiffRedesignEncore.sectionSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignEncore.clockTop),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignEncore.clockSize)
                        // Problem 48: the arrow keys turn the clock an hour at a time.
                        .onKeyEvent { event ->
                            val step = when (event.key) { Key.DirectionRight, Key.DirectionUp -> 1; Key.DirectionLeft, Key.DirectionDown -> -1; else -> 0 }
                            if (step != 0 && event.type == KeyEventType.KeyDown) pickedHour.value = Math.floorMod((pickedHour.value ?: peak) + step, 24)
                            step != 0
                        }
                        .riffFocusRing(CircleShape).focusable()
                        .semantics { contentDescription = "Your hour"; stateDescription = "$heading. $sub" }
                        .pointerInput(pickedHour) {
                            fun pick(at: Offset) {
                                val r = size.width / 2f
                                val dx = at.x - r
                                val dy = at.y - r
                                if (hypot(dx, dy) < r * 0.25f) return
                                pickedHour.value = Math.floorMod((atan2(dx.toDouble(), -dy.toDouble()) / PI * 12.0).roundToInt(), 24)
                            }
                            detectTapGestures { pick(it) }
                        }
                        .pointerInput(pickedHour) {
                            fun pick(at: Offset) {
                                val r = size.width / 2f
                                val dx = at.x - r
                                val dy = at.y - r
                                if (hypot(dx, dy) < r * 0.25f) return
                                pickedHour.value = Math.floorMod((atan2(dx.toDouble(), -dy.toDouble()) / PI * 12.0).roundToInt(), 24)
                            }
                            detectDragGestures { change, _ -> change.consume(); pick(change.position) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val scale = size.width / 470f
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r0 = 110f * scale
                        hourValues.forEachIndexed { h, v ->
                            val a0Rad = (h.toDouble() / 24.0) * 2.0 * PI - PI / 2.0 + 0.02
                            val a1Rad = ((h + 1).toDouble() / 24.0) * 2.0 * PI - PI / 2.0 - 0.02
                            val r1 = (118f + (v.toFloat() / maxVal.toFloat()) * 100f) * scale
                            val startDeg = Math.toDegrees(a0Rad).toFloat()
                            val sweepDeg = Math.toDegrees(a1Rad - a0Rad).toFloat()
                            val path = Path().apply {
                                moveTo(cx + (r0 * cos(a0Rad)).toFloat(), cy + (r0 * sin(a0Rad)).toFloat())
                                lineTo(cx + (r1 * cos(a0Rad)).toFloat(), cy + (r1 * sin(a0Rad)).toFloat())
                                arcTo(Rect(cx - r1, cy - r1, cx + r1, cy + r1), startDeg, sweepDeg, false)
                                lineTo(cx + (r0 * cos(a1Rad)).toFloat(), cy + (r0 * sin(a1Rad)).toFloat())
                                arcTo(Rect(cx - r0, cy - r0, cx + r0, cy + r0), startDeg + sweepDeg, -sweepDeg, false)
                                close()
                            }
                            drawPath(
                                path = path,
                                color = if (h == chosenHour) RiffRedesignEncore.ringPink else RiffColors.white.copy(alpha = RiffRedesignEncore.clockOffAlpha),
                            )
                        }
                        listOf("12 am" to 0, "6 am" to 6, "12 pm" to 12, "6 pm" to 18).forEach { (label, h) ->
                            val a = (h.toDouble() / 24.0) * 2.0 * PI - PI / 2.0
                            val layout = measurer.measure(label, tickStyle)
                            val tx = cx + (96f * scale * cos(a)).toFloat() - layout.size.width / 2f
                            val ty = cy + (96f * scale * sin(a)).toFloat() - layout.size.height / 2f
                            drawText(layout, topLeft = Offset(tx, ty))
                        }
                    }
                    // Center circular artwork (140 dp in 470 viewBox -> scaled to 640: ~190.6 dp!).
                    val centerArtDp = RiffRedesignEncore.clockSize * (140f / 470f)
                    Box(
                        Modifier
                            .size(centerArtDp)
                            .clip(CircleShape)
                            .riffClickable(focusShape = CircleShape, enabled = topCover != null, role = Role.Button, label = topCover?.title ?: "Top album") {
                                topCover?.let(onOpenItem)
                            },
                    ) {
                        EncoreCoverBox(
                            artworkKey = gallery?.clockArtworkKey,
                            artworkUrl = topCover?.artwork,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    if (wide) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap),
        ) {
            BiggestDayPanel(Modifier.weight(1.25f).fillMaxHeight())
            HourClockPanel(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap)) {
            BiggestDayPanel(Modifier.fillMaxWidth())
            HourClockPanel(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun EncoreFactsBand(
    summary: EncoreSummary?,
    gallery: EncoreGalleryOverride?,
    wide: Boolean,
) {
    val accent = LocalAccent.current
    val cards = gallery?.facts ?: remember(summary) {
        val habits = summary?.habits
        val topSong = summary?.top(EncoreKind.SONG)?.firstOrNull()
        val songArts = summary?.top(EncoreKind.SONG)?.mapNotNull { it.artwork }.orEmpty()
        listOf(
            EncoreGalleryFact(
                kind = "repeat",
                prefix = "You played ",
                highlight = habits?.mostRepeatedTitle ?: topSong?.title ?: "your top song",
                suffix = " ${habits?.mostRepeatedPlays ?: topSong?.plays ?: 1} times.",
                small = "Your most repeated song of the period",
                // Its own cover: the song heard longest is often another one than the song repeated most.
                artworkKeys = listOfNotNull(summary?.top(EncoreKind.SONG)?.firstOrNull { it.title == habits?.mostRepeatedTitle }?.artwork ?: topSong?.artwork),
            ),
            EncoreGalleryFact(
                kind = "night",
                prefix = "Peak listening around ",
                highlight = encore12HourLabel(summary?.goldenHour ?: 23),
                suffix = ".",
                small = "Your golden hour",
                artworkKeys = listOfNotNull(summary?.top(EncoreKind.ALBUM)?.firstOrNull()?.artwork ?: topSong?.artwork),
            ),
            EncoreGalleryFact(
                kind = "session",
                prefix = "${habits?.longestSessionPlays ?: 0} songs without a break.",
                highlight = "",
                suffix = "",
                small = encoreShortTime(habits?.longestSessionMs ?: 0L),
                artworkKeys = songArts.take(11),
            ),
        )
    }

    Column(Modifier.fillMaxWidth().testTag("encore_facts")) {
        RiffText("Only you did this", style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
        RiffText(
            "Three things nobody else\u2019s week had",
            style = RiffRedesignEncore.sectionSubStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
            tracked = false,
            modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
        )
        val gap = RiffRedesignEncore.bandGap
        if (wide) {
            Row(
                Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.factsTop).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                cards.forEach { card ->
                    EncoreFactStageCard(card, isFixture = gallery != null, accent = accent, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.factsTop),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                cards.forEach { card ->
                    EncoreFactStageCard(card, isFixture = gallery != null, accent = accent, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun EncoreFactStageCard(
    fact: EncoreGalleryFact,
    isFixture: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignEncore.factCorner)
    val stageTop = when (fact.kind) {
        "repeat" -> RiffRedesignEncore.factRepeatTop
        "night" -> RiffRedesignEncore.factNightTop
        else -> RiffRedesignEncore.factSessionTop
    }
    Column(
        modifier
            .shadow(RiffRedesignEncore.factShadow, shape)
            .clip(shape)
            .background(RiffRedesignEncore.factSurface, shape),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignEncore.factStageHeight)
                .clipToBounds()
                .background(Brush.verticalGradient(listOf(stageTop, RiffRedesignEncore.factSurface))),
        ) {
            val density = LocalDensity.current
            val stageItemShape = RoundedCornerShape(RiffRedesignEncore.stageItemCorner)
            when (fact.kind) {
                "repeat" -> {
                    val art = fact.artworkKeys.firstOrNull()
                    for (i in 0 until 9) {
                        val k = 8 - i
                        val sDp = with(density) { ((200f - k * 14f) * density.density).toDp() }
                        val leftPx = with(density) { ((50f + k * 34f) * density.density).roundToInt() }
                        val topPx = with(density) { ((190f - k * 12f) * density.density).roundToInt() }
                        val alpha = (1f - k * 0.08f).coerceIn(0.1f, 1f)
                        Box(
                            Modifier
                                .offset { IntOffset(leftPx, topPx) }
                                .size(sDp)
                                .zIndex(i.toFloat())
                                .alpha(alpha)
                                .shadow(RiffRedesignEncore.stageItemShadow, stageItemShape)
                                .clip(stageItemShape),
                        ) {
                            EncoreCoverBox(
                                artworkKey = art.takeIf { isFixture },
                                artworkUrl = art.takeIf { !isFixture },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                "night" -> {
                    // Stars + crescent moon.
                    Canvas(Modifier.fillMaxSize()) {
                        for (i in 0 until 14) {
                            val sx = ((i * 67) % 380 + 20) * density.density
                            val sy = ((i * 41) % 140 + 20) * density.density
                            drawCircle(
                                color = RiffColors.white.copy(alpha = RiffRedesignEncore.starAlpha),
                                radius = RiffRedesignEncore.starSize.toPx() / 2f,
                                center = Offset(sx, sy),
                            )
                        }
                        val moonR = RiffRedesignEncore.moonSize.toPx() / 2f
                        val moonCx = size.width - RiffRedesignEncore.moonRight.toPx() - moonR
                        val moonCy = RiffRedesignEncore.moonTop.toPx() + moonR
                        drawCircle(
                            color = RiffRedesignEncore.moonCream,
                            radius = moonR,
                            center = Offset(moonCx - 14f * density.density, moonCy + 10f * density.density),
                        )
                        drawCircle(
                            color = RiffRedesignEncore.factNightTop,
                            radius = moonR,
                            center = Offset(moonCx, moonCy),
                        )
                    }
                    val art = fact.artworkKeys.firstOrNull()
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = RiffRedesignEncore.nightCoverTop)
                            .size(RiffRedesignEncore.nightCoverSize)
                            .rotate(-4f)
                            .shadow(RiffRedesignEncore.stageItemShadow, stageItemShape)
                            .clip(stageItemShape),
                    ) {
                        EncoreCoverBox(
                            artworkKey = art.takeIf { isFixture },
                            artworkUrl = art.takeIf { !isFixture },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                else -> {
                    val count = 11
                    for (i in 0 until count) {
                        val art = fact.artworkKeys.getOrNull(i) ?: fact.artworkKeys.firstOrNull()
                        val leftPx = with(density) { ((26f + i * 38f) * density.density).roundToInt() }
                        val topPx = with(density) { ((270.0 - sin(i.toDouble() / 10.0 * PI) * 170.0) * density.density).roundToInt() }
                        val rot = (i - 5) * 4f
                        Box(
                            Modifier
                                .offset { IntOffset(leftPx, topPx) }
                                .size(RiffRedesignEncore.sessionCoverSize)
                                .zIndex(i.toFloat())
                                .rotate(rot)
                                .shadow(RiffRedesignEncore.stageItemShadow, stageItemShape)
                                .clip(stageItemShape),
                        ) {
                            EncoreCoverBox(
                                artworkKey = art.takeIf { isFixture },
                                artworkUrl = art.takeIf { !isFixture },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
        Column(
            Modifier.padding(
                start = RiffRedesignEncore.factWordsPadX,
                end = RiffRedesignEncore.factWordsPadX,
                top = RiffRedesignEncore.factWordsPadTop,
                bottom = RiffRedesignEncore.factWordsPadBottom,
            ),
        ) {
            val words = buildAnnotatedString {
                append(fact.prefix)
                if (fact.highlight.isNotEmpty()) {
                    withStyle(SpanStyle(color = accent)) { append(fact.highlight) }
                }
                append(fact.suffix)
            }
            RiffText(words, style = RiffRedesignEncore.factWordsStyle, color = RiffColors.white, tracked = false, maxLines = 3)
            if (fact.small.isNotBlank()) {
                RiffText(
                    fact.small,
                    style = RiffRedesignEncore.factSmallStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignEncore.factSmallAlpha),
                    tracked = false,
                    modifier = Modifier.padding(top = RiffRedesignEncore.factSmallTop),
                )
            }
        }
    }
}

@Composable
private fun EncoreListBand(
    summary: EncoreSummary?,
    chosenKind: String,
    chosenSort: EncoreSort,
    onToggleSort: () -> Unit,
    seeAll: Boolean,
    onToggleSeeAll: () -> Unit,
    gallery: EncoreGalleryOverride?,
    wide: Boolean,
    onOpenItem: (EncoreItem) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
) {
    val accent = LocalAccent.current
    val liveItems = remember(summary, chosenKind, chosenSort) {
        summary?.top(chosenKind, chosenSort).orEmpty()
    }
    val items = gallery?.topItems ?: liveItems.map { item ->
        EncoreGalleryHeapItem(
            title = item.title,
            artist = item.subtitle,
            durationLabel = encoreShortTime(item.listenedMs),
            plays = item.plays,
            artworkKey = item.artwork.orEmpty(),
            sizePx = 120,
        )
    }
    val totalCount = gallery?.topTotalCount ?: liveItems.size

    @Composable
    fun TopListPanel(panelMod: Modifier) {
        EncoreDarkPanel(panelMod.testTag("encore_top:$chosenKind")) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val heading = when (chosenKind) {
                    EncoreKind.SONG -> "Top songs"
                    EncoreKind.ARTIST -> "Top artists"
                    else -> "Top albums"
                }
                RiffText(heading, style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
                val sortLabel = if (chosenSort == EncoreSort.Minutes) "By minutes" else "By plays"
                val sortShape = RoundedCornerShape(RiffRedesignEncore.sortChipCorner)
                Box(
                    Modifier
                        .height(RiffRedesignEncore.sortChipHeight)
                        .clip(sortShape)
                        .background(Color.Black.copy(alpha = RiffRedesignEncore.darkChipAlpha), sortShape)
                        .riffClickable(focusShape = sortShape, role = Role.Button, label = sortLabel, onClick = onToggleSort)
                        .padding(horizontal = RiffRedesignEncore.sortChipPadX),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(sortLabel, style = RiffRedesignEncore.sortChipStyle, color = RiffColors.white, tracked = false)
                }
            }

            // Top 1–3 poster with large faint numerals behind covers.
            if (items.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = RiffRedesignEncore.posterTop)
                        .height(RiffRedesignEncore.posterHeight),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.posterGap),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    items.take(3).forEachIndexed { idx, item ->
                        val coverSize = RiffRedesignEncore.posterSizes[idx]
                        val coverShape = RoundedCornerShape(RiffRedesignEncore.posterCoverCorner)
                        Box(
                            Modifier
                                .weight(1f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClickLabel = item.title,
                                ) { liveItems.getOrNull(idx)?.let(onOpenItem) },
                        ) {
                            RiffText(
                                text = (idx + 1).toString(),
                                style = RiffRedesignEncore.posterNumStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignEncore.posterNumAlpha),
                                tracked = false,
                                maxLines = 1,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = RiffRedesignEncore.posterNumLeft, y = -RiffRedesignEncore.posterNumBottom),
                            )
                            Column(Modifier.align(Alignment.BottomStart).padding(start = RiffRedesignEncore.posterCoverLeft)) {
                                Box(
                                    Modifier
                                        .size(coverSize)
                                        .shadow(RiffRedesignEncore.dayCoverShadow, coverShape)
                                        .clip(coverShape),
                                ) {
                                    EncoreCoverBox(
                                        artworkKey = item.artworkKey.takeIf { gallery != null },
                                        artworkUrl = item.artworkKey.takeIf { gallery == null && it.isNotBlank() },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                RiffText(
                                    item.title,
                                    style = RiffRedesignEncore.posterTitleStyle,
                                    color = RiffColors.white,
                                    tracked = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = RiffRedesignEncore.posterTitleTop),
                                )
                                RiffText(
                                    "${item.artist} \u00b7 ${item.durationLabel}",
                                    style = RiffRedesignEncore.daySubStyle,
                                    color = RiffColors.white.copy(alpha = RiffRedesignEncore.goalSubAlpha),
                                    tracked = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Rows 4..8 (or all when expanded).
            val rest = items.drop(3).let { if (seeAll) it else it.take(5) }
            Column(Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.topRowsTop)) {
                val rowShape = RoundedCornerShape(RiffRedesignEncore.topRowCoverCorner)
                rest.forEachIndexed { idx, item ->
                    val rank = idx + 4
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(RiffRedesignEncore.topRowHeight)
                            .riffClickable(role = Role.Button, label = item.title) {
                                liveItems.getOrNull(rank - 1)?.let(onOpenItem)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.topRowGap),
                    ) {
                        RiffText(
                            rank.toString(),
                            style = RiffRedesignEncore.topRankStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignEncore.goalSubAlpha),
                            tracked = false,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(RiffRedesignEncore.topRankWidth),
                        )
                        Box(Modifier.size(RiffRedesignEncore.topRowCover).clip(rowShape)) {
                            EncoreCoverBox(
                                artworkKey = item.artworkKey.takeIf { gallery != null },
                                artworkUrl = item.artworkKey.takeIf { gallery == null && it.isNotBlank() },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            RiffText(item.title, style = RiffRedesignEncore.topRowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            RiffText(
                                "${item.artist} \u00b7 ${counted(item.plays, "play")}",
                                style = RiffRedesignEncore.daySubStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignEncore.goalSubAlpha),
                                tracked = false,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            RiffText(item.durationLabel, style = RiffRedesignEncore.topRowTimeStyle, color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha), tracked = false)
                            if (gallery?.newBadgeIndex == idx) {
                                RiffText("new this week", style = RiffRedesignEncore.newBadgeStyle, color = RiffRedesignEncore.positiveGreen, tracked = false)
                            }
                        }
                    }
                }
            }

            if (totalCount > 8) {
                val seeShape = RoundedCornerShape(RiffRedesignEncore.seeAllCorner)
                Box(
                    Modifier
                        .padding(top = RiffRedesignEncore.seeAllTop)
                        .height(RiffRedesignEncore.seeAllHeight)
                        .clip(seeShape)
                        .background(Color.Black.copy(alpha = RiffRedesignEncore.darkChipAlpha), seeShape)
                        .riffClickable(focusShape = seeShape, role = Role.Button, label = if (seeAll) "Show less" else "See all $totalCount", onClick = onToggleSeeAll)
                        .padding(horizontal = RiffRedesignEncore.seeAllPadX),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        if (seeAll) "Show less" else "See all $totalCount",
                        style = RiffRedesignEncore.sortChipStyle,
                        color = RiffColors.white,
                        tracked = false,
                    )
                }
            }
        }
    }

    @Composable
    fun EveryDayPanel(panelMod: Modifier) {
        val monthDate = summary?.period?.start ?: LocalDate.now()
        val monthName = gallery?.calendarMonthName
            ?: monthDate.month.getDisplayName(DayTextStyle.FULL, Locale.US)
        val leadEmpties = gallery?.calendarLeadEmpties
            ?: (monthDate.withDayOfMonth(1).dayOfWeek.value - 1).coerceIn(0, 6)
        val daysInMonth = gallery?.calendarDaysCount ?: monthDate.lengthOfMonth()
        val minsByDay = gallery?.calendarDayMinutes ?: remember(summary, monthDate) {
            (1..monthDate.lengthOfMonth()).associateWith { day ->
                val d = monthDate.withDayOfMonth(day)
                ((summary?.calendar?.get(d) ?: 0L) / 60_000L).toInt()
            }
        }
        val artByDay = gallery?.calendarDayArt ?: remember(summary, monthDate) {
            (1..monthDate.lengthOfMonth()).mapNotNull { day ->
                val d = monthDate.withDayOfMonth(day)
                summary?.calendarCovers?.get(d)?.artwork?.let { day to it }
            }.toMap()
        }
        val maxDayMin = (minsByDay.values.maxOrNull() ?: 1).coerceAtLeast(1)
        var selectedDay by remember(gallery?.calendarSelectedDay, monthDate) {
            mutableIntStateOf(gallery?.calendarSelectedDay ?: minsByDay.maxByOrNull { it.value }?.key ?: 1)
        }

        EncoreDarkPanel(panelMod.testTag("encore_every_day")) {
            RiffText("Every day", style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
            RiffText(
                "Each day\u2019s most played cover, as large as that day",
                style = RiffRedesignEncore.sectionSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
            )
            RiffText(
                monthName,
                style = RiffRedesignEncore.monthNameStyle,
                color = RiffColors.white,
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.monthNameTop),
            )
            // Weekday headings
            Row(
                Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.weekHeadTop),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.calGap),
            ) {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { d ->
                    RiffText(
                        d,
                        style = RiffRedesignEncore.hintStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignEncore.hintAlpha),
                        tracked = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            // Calendar grid (7 columns)
            val totalCells = leadEmpties + daysInMonth
            val rows = ceil(totalCells / 7.0).toInt()
            val cellShape = RoundedCornerShape(RiffRedesignEncore.calCellCorner)
            val coverShape = RoundedCornerShape(RiffRedesignEncore.calCoverCorner)
            Column(
                Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.calTop),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.calGap),
            ) {
                for (r in 0 until rows) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.calGap),
                    ) {
                        for (c in 0 until 7) {
                            val idx = r * 7 + c
                            val day = idx - leadEmpties + 1
                            if (day < 1 || day > daysInMonth) {
                                Spacer(Modifier.weight(1f).aspectRatio(1f))
                            } else {
                                val m = minsByDay[day] ?: 0
                                val active = m > 0
                                val sel = day == selectedDay && active
                                val art = artByDay[day]
                                val scaleFrac = if (active) (0.30f + (m.toFloat() / maxDayMin.toFloat()) * 0.58f).coerceIn(0.30f, 0.88f) else 0f
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(cellShape)
                                        .background(if (active) Color.Black.copy(alpha = RiffRedesignEncore.calCellBgAlpha) else Color.Transparent, cellShape)
                                        .then(
                                            if (sel) Modifier.border(RiffRedesignEncore.calSelectedRim, accent, cellShape)
                                            else Modifier,
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            enabled = active,
                                            role = Role.Button,
                                            onClickLabel = "Open $monthName $day",
                                            onClick = { selectedDay = day; if (gallery == null) onOpenDay(monthDate.withDayOfMonth(day)) },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (active && art != null) {
                                        Box(
                                            Modifier
                                                .fillMaxSize(scaleFrac)
                                                .clip(coverShape),
                                        ) {
                                            EncoreCoverBox(
                                                artworkKey = art.takeIf { gallery != null },
                                                artworkUrl = art.takeIf { gallery == null },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    RiffText(
                                        day.toString(),
                                        style = RiffRedesignEncore.calDayStyle,
                                        color = if (active) RiffColors.white else RiffColors.white.copy(alpha = RiffRedesignEncore.calEmptyTextAlpha),
                                        tracked = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (wide) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap),
        ) {
            TopListPanel(Modifier.weight(1.25f).fillMaxHeight())
            EveryDayPanel(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap)) {
            TopListPanel(Modifier.fillMaxWidth())
            EveryDayPanel(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun EncoreEndBand(
    summary: EncoreSummary?,
    gallery: EncoreGalleryOverride?,
    wide: Boolean,
    onPlayTop25: () -> Unit,
    onSavePlaylist: () -> Unit,
    onOpenItem: (EncoreItem) -> Unit,
) {
    val memories = gallery?.memories ?: remember(summary) {
        // Only what was really played a year ago. It used to fall back to this period's top albums, which are the opposite.
        val list = summary?.onThisDay?.take(5).orEmpty()
        list.mapIndexed { idx, item ->
            EncoreGalleryMemory(item.title, item.subtitle, item.artwork.orEmpty(), grey = idx != 2)
        }
    }
    val reachedCoins = gallery?.coins ?: remember(summary) {
        summary?.coins?.filter { it.reached }?.take(3).orEmpty().mapIndexed { idx, c ->
            val metal = listOf("gold", "silver", "copper").getOrElse(idx) { "copper" }
            val unit = when (c.kind) {
                CoinKind.Hours -> "hours"
                CoinKind.Plays -> "plays"
                CoinKind.Artists -> "artists"
                CoinKind.Days -> "days"
            }
            EncoreGalleryCoin("%,d".format(c.mark), unit, metal, "reached")
        }
    }
    var flippedCoinIdx by remember { mutableStateOf<Int?>(null) }

    val nextCoin = remember(summary) { summary?.coins?.firstOrNull { !it.reached } }
    val fanArts = gallery?.fanArtworkKeys ?: remember(summary) {
        summary?.top(EncoreKind.SONG)?.take(9)?.mapNotNull { it.artwork }.orEmpty()
    }

    @Composable
    fun MemoriesPanel(panelMod: Modifier) {
        EncoreDarkPanel(panelMod.clipToBounds().testTag("encore_memories")) {
            RiffText("You used to love these", style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
            RiffText(
                gallery?.memoriesSubtitle ?: "What you played a year ago today",
                style = RiffRedesignEncore.sectionSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
            )
            val greyFilter = remember {
                val sat = ColorMatrix().apply { setToSaturation(0f) }
                val dim = ColorMatrix(
                    floatArrayOf(
                        0.6f, 0f, 0f, 0f, 0f,
                        0f, 0.6f, 0f, 0f, 0f,
                        0f, 0f, 0.6f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                )
                sat.timesAssign(dim)
                ColorFilter.colorMatrix(sat)
            }
            Row(
                Modifier.padding(top = RiffRedesignEncore.oldTop).wrapContentWidth(Alignment.Start, unbounded = true),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.oldGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val corner = RoundedCornerShape(RiffRedesignEncore.oldCorner)
                memories.take(5).forEachIndexed { idx, mem ->
                    val sz = RiffRedesignEncore.oldSizes.getOrElse(idx) { RiffRedesignEncore.oldSizes.first() }
                    val item = if (gallery == null) summary?.onThisDay?.getOrNull(idx) else null
                    Column(if (item == null) Modifier else Modifier.riffClickable(focusShape = corner, role = Role.Button, label = "Play ${item.title}") { onOpenItem(item) },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .size(sz)
                                .shadow(RiffRedesignEncore.heapCoverShadow, corner)
                                .clip(corner),
                        ) {
                            EncoreCoverBox(
                                artworkKey = mem.artworkKey.takeIf { gallery != null },
                                artworkUrl = mem.artworkKey.takeIf { gallery == null && it.isNotBlank() },
                                colorFilter = if (mem.grey) greyFilter else null,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        RiffText(
                            mem.title,
                            style = RiffRedesignEncore.oldTitleStyle,
                            color = RiffColors.white,
                            tracked = false,
                            modifier = Modifier.padding(top = RiffRedesignEncore.oldTitleTop),
                        )
                        RiffText(
                            mem.artist,
                            style = RiffRedesignEncore.oldSubStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignEncore.factSmallAlpha),
                            tracked = false,
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun CoinsPanel(panelMod: Modifier) {
        EncoreDarkPanel(panelMod.testTag("encore_coins")) {
            RiffText(
                gallery?.coinsHeading ?: "${reachedCoins.size} coins so far",
                style = RiffRedesignEncore.sectionTitleStyle,
                color = RiffColors.white,
                tracked = false,
            )
            RiffText(
                "Turn one over for the day it was struck",
                style = RiffRedesignEncore.sectionSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
            )
            Row(
                Modifier.padding(top = RiffRedesignEncore.coinsTop),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.coinsGap),
            ) {
                reachedCoins.forEachIndexed { idx, coin ->
                    val (colors, ink) = when (coin.metal) {
                        "gold" -> listOf(RiffRedesignEncore.coinGoldLight, RiffRedesignEncore.coinGoldMid, RiffRedesignEncore.coinGoldDark) to RiffRedesignEncore.coinGoldInk
                        "silver" -> listOf(RiffRedesignEncore.coinSilverLight, RiffRedesignEncore.coinSilverMid, RiffRedesignEncore.coinSilverDark) to RiffRedesignEncore.coinSilverInk
                        else -> listOf(RiffRedesignEncore.coinCopperLight, RiffRedesignEncore.coinCopperMid, RiffRedesignEncore.coinCopperDark) to RiffRedesignEncore.coinCopperInk
                    }
                    val flipped = flippedCoinIdx == idx
                    Box(
                        Modifier
                            .size(RiffRedesignEncore.coinSize)
                            .shadow(RiffRedesignEncore.heapCoverShadow, CircleShape)
                            .clip(CircleShape)
                            .background(Brush.radialGradient(colors), CircleShape)
                            .border(RiffRedesignEncore.coinRimWidth, RiffColors.white.copy(alpha = RiffRedesignEncore.coinRimAlpha), CircleShape)
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "${coin.value} ${coin.unit}") {
                                flippedCoinIdx = if (flipped) null else idx
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (flipped) {
                                RiffText(coin.reachedLabel, style = RiffRedesignEncore.coinUnitStyle, color = ink, tracked = false, textAlign = TextAlign.Center)
                            } else {
                                RiffText(coin.value, style = RiffRedesignEncore.coinNumStyle, color = ink, tracked = false)
                                RiffText(coin.unit, style = RiffRedesignEncore.coinUnitStyle, color = ink, tracked = false, modifier = Modifier.padding(top = RiffRedesignEncore.coinLabelTop))
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.padding(top = RiffRedesignEncore.coinWordsTop),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.coinsGap),
            ) {
                reachedCoins.forEach { coin ->
                    RiffText(
                        coin.reachedLabel,
                        style = RiffRedesignEncore.oldSubStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignEncore.goalSubAlpha),
                        tracked = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(RiffRedesignEncore.coinSize),
                    )
                }
            }
        }
    }

    @Composable
    fun NextCoinPanel(panelMod: Modifier) {
        EncoreDarkPanel(panelMod.testTag("encore_next_coin")) {
            RiffText("Next coin", style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
            RiffText(
                gallery?.nextCoinSub ?: "14 days in a row with at least ten minutes of music",
                style = RiffRedesignEncore.sectionSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
            )
            Row(
                Modifier.padding(top = RiffRedesignEncore.coinsTop),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.coinsGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fillFrac = gallery?.nextCoinFill ?: nextCoin?.progress ?: 0.5f
                Box(
                    Modifier
                        .size(RiffRedesignEncore.coinSize)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = RiffRedesignEncore.darkChipAlpha), CircleShape)
                        .border(RiffRedesignEncore.coinNextRimWidth, RiffColors.white.copy(alpha = RiffRedesignEncore.coinNextRimAlpha), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(fillFrac)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        RiffRedesignEncore.ringPink.copy(alpha = RiffRedesignEncore.coinFillTopAlpha),
                                        RiffRedesignEncore.ringPink.copy(alpha = RiffRedesignEncore.coinFillBottomAlpha),
                                    ),
                                ),
                            ),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        RiffText(
                            gallery?.nextCoinValue ?: (nextCoin?.mark?.toString() ?: "14"),
                            style = RiffRedesignEncore.coinNumStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                            tracked = false,
                        )
                        RiffText(
                            gallery?.nextCoinUnit ?: "days in a row",
                            style = RiffRedesignEncore.coinUnitStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                            tracked = false,
                            modifier = Modifier.padding(top = RiffRedesignEncore.coinLabelTop),
                        )
                    }
                }
                RiffText(
                    text = gallery?.nextCoinCopy ?: "Keep listening to strike your next coin.",
                    style = RiffRedesignEncore.heroSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                    tracked = false,
                    maxLines = 3,
                )
            }
        }
    }

    @Composable
    fun PlayItBackPanel(panelMod: Modifier) {
        EncoreDarkPanel(panelMod.testTag("encore_play_back")) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                RiffText("Now play it back", style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false, textAlign = TextAlign.Center)
                RiffText(
                    "Your top 25 songs of the week, in order",
                    style = RiffRedesignEncore.sectionSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha),
                    tracked = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop),
                )
            }
            // 9-cover fan (.fan).
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignEncore.fanTop)
                    .height(RiffRedesignEncore.fanHeight)
                    .clipToBounds(),
                contentAlignment = Alignment.TopCenter,
            ) {
                val fanShape = RoundedCornerShape(RiffRedesignEncore.fanCoverCorner)
                for (i in 0 until 9) {
                    val art = fanArts.getOrNull(i) ?: fanArts.firstOrNull()
                    val rot = (i - 4) * 9f
                    val z = if (i == 4) 20f else (10 - kotlin.math.abs(i - 4)).toFloat()
                    Box(
                        Modifier
                            .padding(top = RiffRedesignEncore.fanCoverTop)
                            .size(RiffRedesignEncore.fanCoverSize)
                            .zIndex(z)
                            .graphicsLayer {
                                rotationZ = rot
                                transformOrigin = TransformOrigin(0.5f, 1.90f)
                            }
                            .shadow(RiffRedesignEncore.heapCoverShadow, fanShape)
                            .clip(fanShape),
                    ) {
                        EncoreCoverBox(
                            artworkKey = art.takeIf { gallery != null },
                            artworkUrl = art.takeIf { gallery == null },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.endBtnGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val wShape = RoundedCornerShape(RiffRedesignEncore.whiteBtnCorner)
                Row(
                    Modifier
                        .weight(1.4f)
                        .height(RiffRedesignEncore.whiteBtnHeight)
                        .clip(wShape)
                        .background(RiffColors.white, wShape)
                        .riffClickable(focusShape = wShape, role = Role.Button, label = "Play your top 25", onClick = onPlayTop25),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.whiteBtnGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffRedesignEncore.darkButtonText, modifier = Modifier.size(RiffRedesignEncore.whiteBtnIcon))
                    RiffText("Play your top 25", style = RiffRedesignEncore.whiteBtnStyle, color = RiffRedesignEncore.darkButtonText, tracked = false)
                }
                val gShape = RoundedCornerShape(RiffRedesignEncore.glassBtnCorner)
                Box(
                    Modifier
                        .weight(1f)
                        .height(RiffRedesignEncore.glassBtnHeight)
                        .clip(gShape)
                        .background(Color.Black.copy(alpha = RiffRedesignEncore.darkChipAlpha), gShape)
                        .riffClickable(focusShape = gShape, role = Role.Button, label = "Save as a playlist", onClick = onSavePlaylist),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Save as a playlist", style = RiffRedesignEncore.glassBtnStyle, color = RiffColors.white, tracked = false)
                }
            }
        }
    }

    if (wide) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap)) {
                if (memories.isNotEmpty()) MemoriesPanel(Modifier.weight(1.25f).fillMaxHeight())
                CoinsPanel(Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap)) {
                NextCoinPanel(Modifier.weight(1f).fillMaxHeight())
                PlayItBackPanel(Modifier.weight(1.25f).fillMaxHeight())
            }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignEncore.bandGap)) {
            if (memories.isNotEmpty()) MemoriesPanel(Modifier.fillMaxWidth())
            CoinsPanel(Modifier.fillMaxWidth())
            NextCoinPanel(Modifier.fillMaxWidth())
            PlayItBackPanel(Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun EncoreCloseupOverlay(
    closeup: EncoreGalleryCloseup,
    onPlay: () -> Unit,
    onOpenAlbum: () -> Unit,
    onHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    EscapeLayer(onEscape = onDismiss)
    val gallery = LocalEncoreGalleryOverride.current
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(RiffRedesignEncore.closeDimmerZIndex)
            .comesAndGoes(sheet = true, grows = false, veil = true)
            .background(Color.Black.copy(alpha = RiffRedesignEncore.shadeAlpha))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .testTag("encore_closeup_dimmer"),
    )
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(RiffRedesignEncore.closeOverlayZIndex)
            .comesAndGoes(TransformOrigin(.5f, .3f), sheet = true),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .padding(top = RiffRedesignEncore.closeupTop)
                .width(RiffRedesignEncore.closeupWidth)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .testTag("encore_closeup"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val cShape = RoundedCornerShape(RiffRedesignEncore.closeupCoverCorner)
            Box(
                Modifier
                    .size(RiffRedesignEncore.closeupCover)
                    .shadow(RiffRedesignEncore.closeupCoverShadow, cShape)
                    .clip(cShape),
            ) {
                EncoreCoverBox(
                    artworkKey = closeup.artworkKey.takeIf { gallery != null },
                    artworkUrl = closeup.artworkKey.takeIf { gallery == null && it.isNotBlank() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            RiffText(
                closeup.title,
                style = RiffRedesignEncore.closeupTitleStyle,
                color = RiffColors.white,
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.closeupTitleTop),
            )
            RiffText(
                closeup.byLine,
                style = RiffRedesignEncore.closeupByStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignEncore.closeupByAlpha),
                tracked = false,
                modifier = Modifier.padding(top = RiffRedesignEncore.closeupByTop),
            )
            Row(
                Modifier.padding(top = RiffRedesignEncore.closeupNumsTop),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.closeupNumsGap),
            ) {
                listOf(
                    closeup.listened to "listened",
                    closeup.plays to "plays",
                    closeup.songsValue to closeup.songsLabel,
                    closeup.firstDay to "first played",
                ).forEach { (v, l) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        RiffText(v, style = RiffRedesignEncore.closeupStatStyle, color = RiffColors.white, tracked = false)
                        RiffText(l, style = RiffRedesignEncore.oldSubStyle, color = RiffColors.white.copy(alpha = RiffRedesignEncore.factSmallAlpha), tracked = false)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.closeupActsTop),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.closeupActsGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val wShape = RoundedCornerShape(RiffRedesignEncore.whiteBtnCorner)
                Row(
                    Modifier
                        .weight(1f)
                        .height(RiffRedesignEncore.whiteBtnHeight)
                        .clip(wShape)
                        .background(RiffColors.white, wShape)
                        .riffClickable(focusShape = wShape, role = Role.Button, label = "Play", onClick = onPlay),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignEncore.whiteBtnGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffRedesignEncore.darkButtonText, modifier = Modifier.size(RiffRedesignEncore.whiteBtnIcon))
                    RiffText("Play", style = RiffRedesignEncore.whiteBtnStyle, color = RiffRedesignEncore.darkButtonText, tracked = false)
                }
                val gShape = RoundedCornerShape(RiffRedesignEncore.glassBtnCorner)
                Box(
                    Modifier
                        .weight(1f)
                        .height(RiffRedesignEncore.glassBtnHeight)
                        .clip(gShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignEncore.closeupGlassBtnAlpha), gShape)
                        .riffClickable(focusShape = gShape, role = Role.Button, label = "Open album", onClick = onOpenAlbum),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Open album", style = RiffRedesignEncore.glassBtnStyle, color = RiffColors.white, tracked = false)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(RiffRedesignEncore.glassBtnHeight)
                        .clip(gShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignEncore.closeupGlassBtnAlpha), gShape)
                        .riffClickable(focusShape = gShape, role = Role.Button, label = "History", onClick = onHistory),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("History", style = RiffRedesignEncore.glassBtnStyle, color = RiffColors.white, tracked = false)
                }
            }
        }
    }
}

@Composable
internal fun EncoreDarkPanel(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignEncore.panelCorner)
    Column(
        modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = RiffRedesignEncore.panelBgAlpha), shape)
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignEncore.panelRimAlpha), shape)
            .padding(RiffRedesignEncore.panelPad),
        content = content,
    )
}

@Composable
private fun EncoreCoverBox(
    artworkKey: String?,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    colorFilter: ColorFilter? = null,
) {
    val track = remember(artworkKey, artworkUrl) { encorePicture(artworkKey ?: artworkUrl) }
    if (artworkKey != null || !artworkUrl.isNullOrBlank()) {
        if (colorFilter != null) {
            val bmp = rememberTrackArtworkBitmap(track, 256)
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = colorFilter,
                    modifier = modifier.background(RiffColors.raised),
                )
            } else {
                Box(modifier.background(RiffColors.raised))
            }
        } else {
            Box(modifier.background(RiffColors.raised).trackArtwork(track))
        }
    } else {
        Box(modifier.background(RiffColors.raised))
    }
}

/**
 * What Encore keeps as a cover is the name of the saved picture, or its address when none was saved yet. The page took
 * the name for an address (28 December 2026), so every cover of a song with a saved picture stayed blank.
 */
internal fun encorePicture(artwork: String?, id: String = "encore-art:${artwork ?: "none"}"): SongItem {
    val address = artwork?.takeIf { "://" in it }
    return EmptyDesktopTrack.copy(id = id, artworkKey = artwork?.takeIf { address == null && it.isNotBlank() }, artworkUrl = address)
}

private fun encoreRangeWord(range: EncoreRange): String = when (range) {
    EncoreRange.Day -> "day"
    EncoreRange.Week -> "week"
    EncoreRange.Month -> "month"
    EncoreRange.Year -> "year"
    EncoreRange.All -> "history"
}

internal fun encoreShortTime(ms: Long): String {
    val totalMin = (ms / 60_000L).toInt().coerceAtLeast(0)
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "$h h %02d m".format(Locale.US, m) else "$m m"
}

private fun encore12HourLabel(hour: Int): String = when (val h = Math.floorMod(hour, 24)) {
    0 -> "12 am"
    in 1..11 -> "$h am"
    12 -> "12 pm"
    else -> "${h - 12} pm"
}
