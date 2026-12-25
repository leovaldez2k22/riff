package com.musicglass.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The placeholders of whole pages: each has the parts of its page, where the page has them. What is known already (a name, the way
// back) stands there in earnest. The shared pieces are in ShelfSkeleton.kt.

/** Search for [filter] on its way: the best match and what is under it, or the one kind that was asked for. */
@Composable internal fun SearchSkeleton(filter: String, large: Boolean, beside: Boolean, status: Dp, gridWidth: Dp) = PageBones(string(R.string.searching)) {
    val shelf = SearchShelf.entries.firstOrNull { it.filter == filter }
    if (shelf == null) {
        Best(large, beside, status)
        Heading(.3f, Modifier.padding(top = RiffSpace.item)); Songs(SEARCH_SONGS)
        Heading(.34f, Modifier.padding(top = RiffSpace.item)); Sideways { repeat(TILES) { Tile(Modifier.width(RiffSearch.tile)) } }
        return@PageBones
    }
    // The kind's own name is known, so only the things of that kind are still to come.
    Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffSpace.rowGap, bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        Line(RiffArtist.heads, .5f, Modifier.weight(1f)); Slab(Modifier.size(RiffBones.pill, RiffSpace.touch), ROUND_CORNER) }
    if (shelf == SearchShelf.Songs) { Songs(ONE_KIND); return@PageBones }
    val wide = shelf == SearchShelf.Videos; val across = if (wide) (gridWidth / RiffSearch.tileWide).toInt().coerceAtLeast(1) else (gridWidth / RiffSearch.gridTile).toInt().coerceAtLeast(2)
    repeat(GRID) { at -> Row(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge).padding(top = if (at > 0) RiffSpace.screenEdge else Dp.Hairline), horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap)) {
        repeat(across) { Tile(Modifier.weight(1f), round = shelf == SearchShelf.Artists, wide = wide) } } }
}
private const val SEARCH_SONGS = 4; private const val ONE_KIND = 9; private const val GRID = 3; private const val TILES = 3

/** The best match's place ([SearchBest]), in the shape it has while typing or after. */
@Composable private fun Bones.Best(large: Boolean, beside: Boolean, status: Dp) {
    if (large && !beside) {
        Slab(Modifier.fillMaxWidth().aspectRatio(1f), RiffSearch.bestUnder)
        Column(Modifier.padding(horizontal = RiffArtist.edge).padding(top = RiffSpace.block)) {
            Line(RiffSearch.bestLarge, .7f); Line(RiffArtist.body, .5f, Modifier.padding(top = RiffSpace.tight)); BestButtons() }
    } else Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffArtist.edge, top = status + RiffSearch.bestTop, bottom = RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
        Slab(Modifier.size(if (large) RiffSearch.bestWide else RiffSearch.best), RiffSearch.foundCorner)
        Column(Modifier.weight(1f).padding(start = if (beside) RiffArtist.edge else RiffSpace.block)) {
            Line(RiffSearch.bestSmall, .8f); Line(RiffArtist.body, .5f, Modifier.padding(top = RiffSpace.tight)); if (large) BestButtons() }
    }
}
@Composable private fun Bones.BestButtons() = Row(Modifier.fillMaxWidth().padding(top = RiffSpace.block), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
    repeat(2) { Slab(Modifier.weight(1f).height(RiffSearch.button), ROUND_CORNER) } }

/** Lines of songs still being looked through ([LyricsHitRow]). */
@Composable internal fun LyricsHitsSkeleton() = PageBones(string(R.string.searching)) {
    repeat(HITS) { Column(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge, vertical = RiffSpace.rowGap)) {
        Line(RiffSearch.words, .94f, lines = 2)
        Rows(1, RiffSpace.listArtwork, RiffSpace.listArtwork, RiffSearch.coverCorner, RiffSpace.rowGap, RiffArtist.title, RiffArtist.small, above = RiffSpace.rowGap, under = Dp.Hairline)
    } }
}
private const val HITS = 4

/** The page of what [id] names, while nothing of it is known but its [title]. */
@Composable internal fun CatalogSkeleton(id: String, title: String, bottom: Dp, onBack: () -> Unit) = Box(Modifier.fillMaxSize().clipToBounds()) {
    if (id.startsWith("UC")) ArtistSkeleton(title, onBack) else CollectionSkeleton(title, id.startsWith("VL"), bottom, onBack)
}

/** An album ([playlist] false) or a playlist: its picture with the name on it, the buttons, the tools and the songs. */
@Composable private fun CollectionSkeleton(title: String, playlist: Boolean, bottom: Dp, onBack: () -> Unit) {
    val high = (LocalConfiguration.current.screenHeightDp * RiffCollection.HERO).dp
    PageBones(string(R.string.loading), Modifier.wrapContentHeight(Alignment.Top, unbounded = true).padding(bottom = bottom)) {
        Box(Modifier.fillMaxWidth().height(high)) {
            Slab(Modifier.fillMaxSize().sinks(), Dp.Hairline)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(RiffCollection.inner)) {
                Line(LocalTextStyle.current.merge(RiffCollection.artist), .4f, middle = true)
                Line(plainText(RiffOverPicture.headerLine), .5f, Modifier.padding(top = RiffOverPicture.headerLineGap), middle = true)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = RiffCollection.edge, vertical = RiffSpace.rowGap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffCollection.between)) {
            Slab(Modifier.size(RiffCollection.round), ROUND_CORNER); Slab(Modifier.weight(1f).height(RiffCollection.play), ROUND_CORNER); Slab(Modifier.size(RiffCollection.round), ROUND_CORNER) }
        Box(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).padding(horizontal = RiffCollection.edge), Alignment.Center) { Slab(Modifier.fillMaxWidth().height(RiffBones.button), ROUND_CORNER) }
        ToolBones()
        val name = plainText(if (playlist) RiffCollection.name else RiffCollection.trackName); val line = if (playlist) plainText(RiffCollection.line) else RiffArtist.small
        if (playlist) Rows(ROWS, RiffCollection.row, RiffCollection.cover, RiffCollection.coverCorner, RiffCollection.coverGap, name, line, RiffArtist.edge, RiffSpace.chipGap, end = RiffSpace.touch)
        else repeat(ROWS) { Row(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge).heightIn(min = RiffCollection.track), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(start = RiffCollection.mark).width(RiffCollection.number)) { Line(name, .4f) }
            Column(Modifier.weight(1f).padding(top = RiffSpace.chipGap, bottom = RiffSpace.chipGap, end = RiffSpace.touch)) { Line(name, if (it % 2 == 0) .7f else .5f); Line(line, .3f) }
        } }
    }
    // Drawn over the placeholder, which is one thing to a screen reader: the way back and the name can be reached.
    Box(Modifier.statusBarsPadding().padding(horizontal = RiffSpace.block)) { BackHeading(string(R.string.back), onBack, overPicture = true) }
    Box(Modifier.fillMaxWidth().height(high).padding(RiffCollection.inner), Alignment.BottomCenter) { KnownTitle(title) }
}
private const val ROWS = 8

/** The name over a picture still to come; the two lines that follow it are kept free under it. */
@Composable private fun KnownTitle(title: String) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(title, color = White, style = LocalTextStyle.current.merge(RiffCollection.title), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().semantics { heading() })
    Text("", style = LocalTextStyle.current.merge(RiffCollection.artist), modifier = Modifier.padding(top = RiffSpace.chipGap))
    Text("", fontSize = RiffOverPicture.headerLine, modifier = Modifier.padding(top = RiffOverPicture.headerLineGap))
}

/** The field and the order over a collection's songs ([CollectionTools]). */
@Composable private fun Bones.ToolBones() = Column(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge, vertical = RiffSpace.rowPad), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
    Slab(Modifier.fillMaxWidth().padding(top = RiffSpace.item).height(RiffBones.field), RiffCollection.inner)
    Box(Modifier.height(RiffSpace.touch), Alignment.CenterStart) { Slab(Modifier.size(RiffBones.pill, RiffBones.chip)) }
}

/** A picture goes over into the page at its lower edge, as it will. */
private fun Modifier.sinks() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent(); drawRect(Brush.verticalGradient(.46f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }

/** An artist: the picture with the name, the buttons, the songs as rows on their covers' colours, and the records. */
@Composable private fun ArtistSkeleton(title: String, onBack: () -> Unit) {
    val density = LocalDensity.current; val window = LocalWindowInfo.current.containerSize.height
    val high = with(density) { (window * .5f).toDp() }.coerceIn(RiffArtist.heroLeast, RiffArtist.heroMost)
    PageBones(string(R.string.loading), Modifier.wrapContentHeight(Alignment.Top, unbounded = true)) {
        Box(Modifier.fillMaxWidth().height(high)) {
            Slab(Modifier.fillMaxSize().sinks(), Dp.Hairline)
            Row(Modifier.align(Alignment.BottomStart).padding(start = RiffArtist.edge, bottom = RiffSpace.chipGap), horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowPad)) {
                Slab(Modifier.size(RiffArtist.other - RiffArtist.edge, RiffArtist.action), ROUND_CORNER); Slab(Modifier.size(RiffArtist.action), ROUND_CORNER); Slab(Modifier.size(RiffArtist.other - RiffArtist.edge, RiffArtist.action), ROUND_CORNER) }
        }
        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { Column(Modifier.widthIn(max = RiffArtist.widest).padding(top = RiffSpace.section)) {
            Heading(.4f)
            Column(Modifier.padding(horizontal = RiffArtist.edge)) { repeat(ARTIST_SONGS) { i -> Box(Modifier.padding(bottom = RiffArtist.between)) {
                Slab(Modifier.matchParentSize(), RiffArtist.songCorner)
                Rows(1, RiffArtist.song, RiffArtist.song, RiffArtist.songCorner, RiffSpace.rowGap, RiffArtist.title, RiffArtist.small, above = Dp.Hairline, end = RiffSpace.touch + RiffSpace.touch * (i % 2))
            } } }
            Heading(.36f, Modifier.padding(top = RiffSpace.section))
            Box(Modifier.fillMaxWidth().height(RiffArtist.stage), Alignment.Center) { Slab(Modifier.size(RiffArtist.album), RiffRecord.corner) }
        } }
    }
    Box(Modifier.statusBarsPadding().heightIn(min = RiffArtist.bar).padding(horizontal = RiffSpace.rowGap), Alignment.CenterStart) { BackHeading(string(R.string.back), onBack, overPicture = true) }
    Box(Modifier.fillMaxWidth().height(high).padding(horizontal = RiffArtist.edge).padding(bottom = RiffSpace.chipGap + RiffArtist.action + RiffSpace.block), Alignment.BottomStart) {
        Column { Text(title, color = White, style = RiffArtist.name.copy(shadow = RiffOverPicture.textShadow), modifier = Modifier.semantics { heading() }); Text("", style = RiffArtist.title) } }
}
private const val ARTIST_SONGS = 5

/** Covers standing free ([DriftField]) between [top] and [bottom], round for artists, and the name of the one in the middle. */
@Composable internal fun BoxScope.FieldSkeleton(label: String, top: Dp, bottom: Dp, round: Boolean = false) {
    PageBones(label, Modifier.matchParentSize()) { Box(Modifier.fillMaxSize()) {
        Covers(top, bottom + RiffPosters.caption, round)
        Row(Modifier.align(Alignment.BottomCenter).padding(start = RiffArtist.edge, end = RiffArtist.edge, bottom = bottom + RiffSpace.rowPad).widthIn(max = RiffArtist.widest), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = RiffSpace.rowGap)) { Line(RiffArtist.heads.here(), .6f); Line(RiffArtist.small.here(), .4f) }
            Slab(Modifier.size(RiffArtist.action), ROUND_CORNER) }
    } }
}
/** The covers' places are [DriftLayout]'s own. A nearer one is cut out of those behind it, as covers cover one another. */
@Composable private fun Bones.Covers(top: Dp, bottom: Dp, round: Boolean) = Spacer(Modifier.fillMaxSize()
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = pulse.value }.drawWithContent {
        val middle = (top.toPx() + size.height - bottom.toPx()) / 2; val rim = RiffPosters.gap.toPx()
        DriftLayout.places(FIELD_COVERS).asReversed().forEach { place -> val spot = DriftLayout.spot(place.x, place.y) ?: return@forEach
            val side = DriftLayout.SIDE.dp.toPx() * spot.scale; val at = Offset(size.width / 2 + spot.x.dp.toPx() - side / 2, middle + spot.y.dp.toPx() - side / 2)
            val corner = CornerRadius(if (round) side else RiffPosters.fieldCorner.toPx() * spot.scale)
            drawRoundRect(Color.Black, at - Offset(rim, rim), Size(side + rim * 2, side + rim * 2), corner, blendMode = BlendMode.Clear)
            drawRoundRect(Color.White, at, Size(side, side), corner, alpha = spot.alpha) }
        val a = top.toPx() / size.height; val b = 1f - bottom.toPx() / size.height; val soft = RiffPosters.sink.toPx() / size.height
        if (a + soft < b - soft) drawRect(Brush.verticalGradient(a to Color.Transparent, a + soft to Color.Black, b - soft to Color.Black, b to Color.Transparent), blendMode = BlendMode.DstIn)
    })
private const val FIELD_COVERS = 37

/** The wall of an artist's records ([RecordPosters]): one across, then two and two; [flat] has equal ones only. */
@Composable internal fun WallSkeleton(top: Dp, flat: Boolean, screen: Dp) = PageBones(string(R.string.loading_from_youtube_music), Modifier.wrapContentHeight(Alignment.Top, unbounded = true).padding(top = top), gap = RiffPosters.gap) {
    val columns = if (screen < RiffPosters.wide) 3 else (screen / RiffPosters.tile).toInt()
    if (flat || columns != 3) { repeat(WALL_ROWS) { WallRow(columns) }; return@PageBones }
    PosterBones(Modifier.fillMaxWidth(), 3, 1)
    repeat(2) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffPosters.gap)) { repeat(2) { PosterBones(Modifier.weight(1f), 1, 1) } } }
}
private const val WALL_ROWS = 5
/** One row of equal tiles, as high as they are. */
@Composable private fun Bones.WallRow(columns: Int) { val words = RiffPosters.words * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffPosters.gap)) { repeat(columns) { Column(Modifier.weight(1f)) {
        Slab(Modifier.fillMaxWidth().aspectRatio(1f), RiffPosters.corner)
        Column(Modifier.height(words).padding(horizontal = RiffPosters.side)) { Line(RiffPosters.names[0], .8f); Line(RiffArtist.tiny, .5f) } } } }
}
@Composable private fun Bones.PosterBones(modifier: Modifier, size: Int, lines: Int) = Column(modifier) {
    Slab(Modifier.fillMaxWidth().aspectRatio(1f), RiffPosters.corner)
    Column(Modifier.padding(horizontal = if (size == 3) RiffArtist.edge else RiffSpace.block)) { Line(RiffPosters.names[size], .7f, lines = lines); Line(RiffArtist.small, .4f) }
}
/** The next rows of the wall on their way. */
@Composable internal fun WallMoreSkeleton(columns: Int) = PageBones(string(R.string.loading_from_youtube_music)) { WallRow(columns) }

/** The Library as a list: its tools and rows, [round] for artists. Without [tools] only [rows] more of it. */
@Composable internal fun LibrarySkeleton(round: Boolean, rows: Int = 7, tools: Boolean = true) = PageBones(string(R.string.loading_your_library)) {
    if (tools) FindBones()
    Rows(rows, RiffLibrary.row, RiffLibrary.cover, if (round) ROUND_CORNER else RiffLibrary.coverCorner, RiffLibrary.coverGap, RiffLibrary.name, RiffArtist.small, RiffArtist.edge, RiffSpace.item, end = RiffSpace.touch)
}
@Composable private fun Bones.FindBones() = Row(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
    Slab(Modifier.weight(1f).height(RiffSpace.touch), ROUND_CORNER); Slab(Modifier.size(RiffBones.pill, RiffSpace.touch), ROUND_CORNER) }

/** An artist's videos as a list. */
@Composable internal fun VideoRowsSkeleton() = PageBones(string(R.string.loading_from_youtube_music)) {
    FindBones()
    Rows(7, RiffLibrary.row + RiffSpace.item, RiffLibrary.videoThumb / WIDE, RiffLibrary.coverCorner, RiffLibrary.coverGap, RiffLibrary.name, RiffArtist.small, RiffArtist.edge, wide = WIDE, end = RiffSpace.touch)
}
private const val WIDE = 16f / 9

/** The songs of a record ([RecordSong]): a number, a name and a length, no covers. */
@Composable internal fun RecordSongsSkeleton(rows: Int) = PageBones(string(R.string.loading)) {
    repeat(rows) { i -> Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(RiffArtist.trackNumber)) { Line(RiffArtist.small, .5f) }
        Line(RiffArtist.title, if (i % 2 == 0) .7f else .5f, Modifier.weight(1f).padding(horizontal = RiffSpace.item))
        Box(Modifier.width(RiffArtist.trackLength)) { Line(RiffArtist.small, .9f) } } }
}

/** Listening history: the field, a day's name and its songs. */
@Composable internal fun HistorySkeleton() = PageBones(string(R.string.loading_your_history), gap = RiffSpace.item) {
    Slab(Modifier.fillMaxWidth().height(RiffBones.field), ROUND_CORNER)
    Line(plainText(RiffBones.day), .25f, Modifier.padding(top = RiffBones.dayTop))
    Rows(7, RiffSpace.listRow, RiffSpace.listArtwork, RiffBones.historyCorner, RiffSpace.rowGap, plainText(RiffBones.rowName), plainText(RiffBones.cardLine), above = Dp.Hairline, end = RiffSpace.touch)
}

/** The phone's own songs, behind their play buttons. */
@Composable internal fun OwnFilesSkeleton() = PageBones(string(R.string.reading_audio_files), gap = RiffSpace.item) {
    Rows(8, RiffOwnFiles.row, RiffSpace.icon, RiffSpace.tight, RiffSpace.rowGap * 2, LocalTextStyle.current, plainText(RiffBones.cardLine), edge = RiffSpace.rowGap, above = Dp.Hairline) }

/** Downloaded songs, looked up on the phone. */
@Composable internal fun DownloadsSkeleton() = PageBones(string(R.string.loading_2)) {
    Rows(7, RiffSpace.listRow, RiffCollection.cover, RiffCollection.coverCorner, RiffCollection.coverGap, plainText(RiffCollection.trackName), plainText(RiffCollection.line), RiffArtist.edge, RiffSpace.item, end = RiffSpace.touch) }

/** One's history with a song, an album or an artist: the card with its numbers. */
@Composable internal fun EncoreDetailSkeleton() = PageBones(string(R.string.encore_loading)) { val words = plainText(RiffType.body)
    EncoreCard {
        Rows(1, RiffEncore.rankArt, RiffEncore.rankArt, RiffRadius.artwork, RiffSpace.rowGap, words, words, above = Dp.Hairline)
        repeat(3) { Row(Modifier.fillMaxWidth()) { Line(words, .7f, Modifier.weight(1f)); Line(words, .5f, Modifier.weight(1.4f)) } }
    }
}

/** Podcasts: the episodes on the stage, the film under them, the front one's words and the ways to start it. */
@Composable internal fun StageSkeleton() = PageBones(string(R.string.loading_x, string(R.string.podcasts)), tag = "podcast_loading") {
    PodcastStageBones()
    Column(Modifier.padding(horizontal = RiffPodcast.edge)) {
        Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch), verticalAlignment = Alignment.CenterVertically) { Line(RiffPodcast.moment, .3f) }
        Line(RiffPodcast.episode, .94f, lines = 2)
        Rows(1, RiffPodcast.who, RiffPodcast.showSmall, RiffPodcast.smallCorner, RiffPodcast.gap, RiffArtist.title, RiffArtist.small, above = Dp.Hairline, end = RiffPodcast.edge)
        Row(Modifier.fillMaxWidth().padding(top = RiffSpace.tight), horizontalArrangement = Arrangement.spacedBy(RiffPodcast.gap)) { repeat(2) { Slab(Modifier.weight(1f).height(RiffArtist.action), ROUND_CORNER) } }
    }
}

/** A show under its head: what it is about, the newest episode large, and the others. */
@Composable internal fun ShowSkeleton() = PageBones(string(R.string.loading)) {
    Column(Modifier.padding(horizontal = RiffPodcast.edge).fillMaxWidth().padding(bottom = RiffSpace.block)) {
        Line(RiffPodcast.about, .94f, Modifier.padding(bottom = RiffSpace.block + RiffSpace.touch), lines = 2)
        Column(Modifier.widthIn(max = RiffPodcast.cardWide)) {
            Slab(Modifier.fillMaxWidth().aspectRatio(EPISODE_WIDE), RiffPodcast.newestCorner)
            Line(RiffPodcast.newest, .8f, Modifier.padding(top = RiffPodcast.gap)); Line(RiffArtist.small, .5f, Modifier.padding(top = RiffSpace.progressLine)) }
    }
    repeat(5) { Row(Modifier.fillMaxWidth().heightIn(min = RiffPodcast.row).padding(horizontal = RiffPodcast.edge, vertical = RiffPodcast.rowPad), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffPodcast.gap)) {
        Slab(Modifier.size(RiffPodcast.thumb, RiffPodcast.thumbHigh), RiffPodcast.smallCorner)
        Column(Modifier.weight(1f)) { Line(RiffPodcast.title, .94f, lines = 2); Line(RiffArtist.small, .5f, Modifier.padding(top = RiffSpace.progressLine)) } } }
}
