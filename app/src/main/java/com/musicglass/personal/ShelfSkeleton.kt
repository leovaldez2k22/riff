package com.musicglass.personal

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.min

/**
 * What a page still loading is drawn with. A line of text is an empty text in the page's own style with a bar behind it, so it is as
 * high as the words that will stand there at every size of text, and nothing moves when they come. All of a page beats as one.
 */
internal class Bones(val pulse: State<Float>) {
    /** A picture, a button or a row's ground. */
    @Composable fun Slab(modifier: Modifier, corner: Dp = RiffBones.corner) =
        Box(modifier.drawBehind { drawRoundRect(Color.White, cornerRadius = CornerRadius(corner.toPx().coerceAtMost(size.minDimension / 2)), alpha = pulse.value) })

    /** [lines] lines of [style], [share] of the width there is; the last of several is shorter. */
    @Composable fun Line(style: TextStyle, share: Float, modifier: Modifier = Modifier, lines: Int = 1, middle: Boolean = false) = BasicText("", modifier.fillMaxWidth().drawBehind {
        val each = size.height / lines; val high = (style.fontSize.toPx() * RiffBones.LETTER).coerceAtMost(each)
        repeat(lines) { i -> val wide = size.width * if (lines > 1 && i == lines - 1) share * RiffBones.LAST else share
            val from = if (middle) (size.width - wide) / 2 else if (layoutDirection == LayoutDirection.Rtl) size.width - wide else 0f
            drawRoundRect(Color.White, Offset(from, each * i + (each - high) / 2), Size(wide, high), CornerRadius(high * RiffBones.ROUND), alpha = pulse.value) }
    }, style, minLines = lines, maxLines = lines)

    /** The name over a part of a page ([PageHeading]). */
    @Composable fun Heading(share: Float = .4f, modifier: Modifier = Modifier) =
        Row(modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge).heightIn(min = RiffArtist.heading).padding(bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) { Line(RiffArtist.heads, share) }

    /** Rows with a picture ([cover] high, [wide] times as wide) and two lines beside it. */
    @Composable fun Rows(count: Int, least: Dp, cover: Dp, corner: Dp, gap: Dp, name: TextStyle, line: TextStyle, edge: Dp = Dp.Hairline, above: Dp = RiffSpace.tight, under: Dp = above, wide: Float = 1f, end: Dp = Dp.Hairline) = repeat(count) { i ->
        Row(Modifier.fillMaxWidth().padding(horizontal = edge).heightIn(min = least).padding(top = above, bottom = under), verticalAlignment = Alignment.CenterVertically) {
            Slab(Modifier.size(cover * wide, cover), corner)
            Column(Modifier.weight(1f).padding(start = gap, end = end)) { Line(name, NAMES[i % NAMES.size]); Line(line, LINES[i % LINES.size]) }
        }
    }

    /** Songs as Search and Home show them ([SearchSongRow]). */
    @Composable fun Songs(count: Int, artists: Boolean = true) = Rows(count, RiffSearch.row, RiffSearch.cover, RiffSearch.coverCorner, RiffLibrary.coverGap, RiffSearch.name, RiffSearch.line,
        RiffArtist.edge, if (artists) RiffSpace.progressLine else RiffSpace.tight, if (artists) RiffSpace.rowGap else RiffSpace.tight, end = RiffSpace.touch - RiffSpace.item)

    /** A picture with its two lines under it ([SearchTile]). */
    @Composable fun Tile(modifier: Modifier, round: Boolean = false, wide: Boolean = false, line: Boolean = !round) = Column(modifier.padding(bottom = RiffSpace.rowGap)) {
        Slab(Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9 else 1f), if (round) ROUND_CORNER else RiffSearch.tileCorner)
        Line(RiffSearch.name, if (round) .6f else .8f, Modifier.padding(top = RiffSpace.item), middle = round)
        if (line) Line(RiffSearch.line, .5f)
    }

    /** Things in a row that goes on past the edge of the screen. */
    @Composable fun Sideways(gap: Dp = RiffLibrary.coverGap, content: @Composable () -> Unit) =
        Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge).wrapContentWidth(Alignment.Start, unbounded = true), horizontalArrangement = Arrangement.spacedBy(gap)) { content() }
}
/** So large that the picture is as round as an artist's. */
internal val ROUND_CORNER = Dp.Infinity
/** How long names and the lines under them are, one row after another, so a list does not look ruled. */
private val NAMES = floatArrayOf(.72f, .54f, .82f, .62f, .48f, .76f); private val LINES = floatArrayOf(.44f, .36f, .5f, .32f, .56f, .4f)

/** The style of a line that is given only a size, as the older pages write theirs. */
@Composable internal fun plainText(size: TextUnit): TextStyle = LocalTextStyle.current.merge(TextStyle(fontSize = size))

/** A part of a page that is still loading: said once, as [label], and hidden otherwise. */
@Composable internal fun PageBones(label: String, modifier: Modifier = Modifier, tag: String = "list_skeleton", gap: Dp = Dp.Hairline, content: @Composable Bones.() -> Unit) {
    val pulse = rememberSkeletonPulse(); val bones = remember(pulse) { Bones(pulse) }
    Column(modifier.fillMaxWidth().testTag(tag).clearAndSetSemantics { contentDescription = label; liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(gap)) { bones.content() }
}

/**
 * Placeholder for Home while the first feed loads (W3), where its parts will stand: speed dial ([dial]), a shelf of songs and one of
 * covers, so nothing jumps when content arrives. One shared pulse for the whole screen; static under reduced motion. Announced once as
 * "Loading Home"; the blocks themselves are hidden from accessibility services.
 */
@Composable
internal fun HomeFeedSkeleton(modifier: Modifier = Modifier, dial: Boolean = true) = PageBones(string(R.string.loading_home), modifier, "home_skeleton") {
    val screen = Dp(LocalConfiguration.current.screenWidthDp.toFloat())
    if (dial) {
        val columns = speedDialColumns(screen.value, LocalDensity.current.fontScale)
        Column(Modifier.padding(horizontal = RiffArtist.edge), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            repeat(DIAL_ROWS) { Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) { repeat(columns) { Slab(Modifier.weight(1f).aspectRatio(1f), RiffBones.dialCorner) } } }
        }
        Row(Modifier.fillMaxWidth().padding(top = RiffSpace.rowGap), horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap, Alignment.CenterHorizontally)) { repeat(DIAL_PAGES) { Slab(Modifier.size(RiffBones.dot)) } }
    }
    ShelfHead(); Column(Modifier.width(min(RiffHome.songs, screen - RiffHome.nextSongs))) { Songs(HOME_ROWS, artists = false) }
    ShelfHead(); Sideways { repeat(TILES) { Tile(Modifier.width(RiffSearch.tile)) } }
}
private const val DIAL_ROWS = 3; private const val DIAL_PAGES = 3; private const val TILES = 3

/** The name of a shelf of Home ([HomeHead]). */
@Composable private fun Bones.ShelfHead() =
    Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffArtist.edge, top = RiffHome.between).heightIn(min = RiffSpace.touch).padding(bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) { Line(RiffHome.head, .5f) }

/** The next shelf of Home on its way, with its name. */
@Composable internal fun HomeShelfSkeleton(modifier: Modifier = Modifier) = PageBones(string(R.string.loading_from_youtube_music), modifier, "card_shelf_skeleton") {
    ShelfHead(); Sideways { repeat(TILES) { Tile(Modifier.width(RiffSearch.tile)) } }
}

/** Feature 28: the cards of one shelf still loading ([HomeCardShelf]), in place of the "Loading from YouTube Music" line. */
@Composable
internal fun CardShelfSkeleton(width: Dp, modifier: Modifier = Modifier) = PageBones(string(R.string.loading_from_youtube_music), modifier, "card_shelf_skeleton") {
    val name = plainText(RiffBones.cardName); val line = plainText(RiffBones.cardLine)
    Sideways(RiffSpace.rowGap) { repeat(TILES) { Column(Modifier.width(width)) {
        Slab(Modifier.fillMaxWidth().aspectRatio(1f), RiffBones.cardCorner); Spacer(Modifier.height(RiffBones.cardGap)); Line(name, .8f); Line(line, .5f) } } }
}

/** One shared pulse for a whole placeholder; a fixed value under reduced motion. Read in the draw phase only, so it never recomposes the screen. */
@Composable
private fun rememberSkeletonPulse(): State<Float> = if (LocalMotionPolicy.current.reduced) remember { mutableFloatStateOf(0.09f) } else
    rememberInfiniteTransition(label = "skeleton").animateFloat(0.06f, 0.12f,
        infiniteRepeatable(tween(GlassMotion.breatheMs, easing = GlassMotion.breathEasing), RepeatMode.Reverse), label = "skeleton-alpha")

/**
 * Placeholder rows of a plain list (Q12), as [CatalogCardRow] draws them: the first rows of content arrive where the placeholders
 * were. Pages with rows of their own have placeholders of their own (PageSkeletons.kt).
 */
@Composable
internal fun ListSkeleton(label: String, modifier: Modifier = Modifier, rows: Int = 6) = PageBones(label, modifier, gap = RiffSpace.item) {
    Rows(rows, RiffSpace.listRow, RiffSpace.listArtwork, RiffSpace.rowGap, RiffSpace.rowGap, plainText(RiffBones.rowName), plainText(RiffType.detail), above = Dp.Hairline, end = RiffSpace.touch)
}

/** Lines of a song still being looked for. The words that say so stand beneath, so this says nothing itself. */
@Composable
internal fun LinesSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulse(); val bones = remember(pulse) { Bones(pulse) }
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
        listOf(.82f, .56f, .7f).forEach { bones.Line(RiffText.largeTitle, it) }
    }
}
