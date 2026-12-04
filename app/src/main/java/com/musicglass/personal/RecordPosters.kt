package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp

/** The wall of an artist's records: every cover runs into a band of its own colour, and the name stands there. */
@Composable internal fun RecordPosters(wall: RecordWall, cards: List<ProviderHomeCard>, flat: Boolean, first: String, list: LazyListState, top: Dp, bottom: Dp,
    about: (ProviderHomeCard) -> String, playing: (ProviderHomeCard) -> Boolean, onTap: (ProviderHomeCard) -> Unit, onPlay: (ProviderHomeCard) -> Unit, onMore: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth < RiffPosters.wide) 3 else (maxWidth / RiffPosters.tile).toInt()
        val third = (maxWidth - RiffPosters.gap * (columns - 1)) / columns
        val words = RiffPosters.words * LocalDensity.current.fontScale.coerceAtLeast(1f)
        // Worked out from the first page, so the top of the wall stands still while more arrives.
        val firstPage = remember(wall.list?.tokens) { cards.size }
        val rows = remember(cards.size, flat, columns, firstPage) { posterRows(cards.size, flat, columns, firstPage) }
        val low = third + words
        LazyColumn(Modifier.fillMaxSize().testTag("artist_shelf_grid"), list, contentPadding = PaddingValues(top = top, bottom = bottom), verticalArrangement = Arrangement.spacedBy(RiffPosters.gap)) {
            itemsIndexed(rows, key = { _, row -> cards[row.cards.first()].key() }, contentType = { _, row -> row.shape }) { at, row ->
                @Composable fun tile(i: Int, modifier: Modifier, size: Int, lines: Int = 2) = Poster(cards[i], modifier, size, lines, list, at, listOf(if (i == 0 && size == 3) first else "", about(cards[i])).filter(String::isNotBlank).joinToString(" · ")) { onTap(cards[i]) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffPosters.gap)) {
                    when (row.shape) {
                        PosterRow.Shape.One -> Box {
                            tile(0, Modifier.fillMaxWidth(), 3)
                            val on = playing(cards[0])
                            Box(Modifier.align(Alignment.BottomEnd).padding(RiffArtist.edge)) { RoundAction(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (on) R.string.pause else R.string.play), "poster_play", light = true) { onPlay(cards[0]) } }
                        }
                        PosterRow.Shape.Half -> { row.cards.forEach { tile(it, Modifier.weight(1f), 1, 1) }; if (row.cards.size == 1) Spacer(Modifier.weight(1f)) }
                        PosterRow.Shape.Equal -> { row.cards.forEach { tile(it, Modifier.width(third).height(low), 0) } }
                        PosterRow.Shape.BigLeft, PosterRow.Shape.BigRight -> {
                            val big: @Composable () -> Unit = { tile(row.cards[0], Modifier.width(third * 2 + RiffPosters.gap).height(low * 2 + RiffPosters.gap), 2) }
                            if (row.shape == PosterRow.Shape.BigLeft) big()
                            Column(verticalArrangement = Arrangement.spacedBy(RiffPosters.gap)) { row.cards.drop(1).forEach { tile(it, Modifier.width(third).height(low), 0) } }
                            if (row.shape == PosterRow.Shape.BigRight) big()
                        }
                    }
                }
            }
            item("state") {
                if (wall.moreProblem != null) Column(Modifier.padding(RiffArtist.edge)) {
                    Text(wall.moreProblem.orEmpty(), color = White, style = RiffArtist.small)
                    TextButton(hapticClick(onMore), Modifier.testTag("artist_shelf_retry")) { Text(string(R.string.try_again), color = White) }
                } else if (wall.loading) Box(Modifier.padding(RiffArtist.edge)) { ListSkeleton(string(R.string.loading_from_youtube_music), rows = 1) }
            }
        }
    }
}

/** [size]: 0 a third of the width, 1 half, 2 two thirds, 3 all of it. */
@Composable private fun Poster(card: ProviderHomeCard, modifier: Modifier, size: Int, lines: Int, list: LazyListState, row: Int, line: String, onTap: () -> Unit) {
    val tone = rememberPageTone(card.artworkUrl)
    val still = LocalMotionPolicy.current.reduced
    Column(modifier.clipToBounds().drawBehind { drawRect(tone.value) }.cardPeek(card, RiffPosters.corner, onTap).testTag("artist_shelf_card")) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()) {
            val modifierIn = Modifier.fillMaxSize().graphicsLayer {
                // A cover settles as its row comes up from the bottom edge.
                if (still) return@graphicsLayer
                val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row } ?: return@graphicsLayer
                val seen = ((list.layoutInfo.viewportEndOffset - info.offset) / this.size.height / .9f).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(.5f, 0f); scaleX = 1.22f - .22f * seen; scaleY = scaleX
            }
            if (size == 0) FieldCover(card.artworkUrl, card.key(), modifierIn, POSTER_PX) else CatalogArtwork(card.artworkUrl, card.key(), modifierIn)
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(.74f to Color.Transparent, .99f to tone.value, 1f to tone.value)) })
        }
        val side = if (size == 3) RiffArtist.edge else if (size == 0) RiffPosters.side else RiffSpace.block
        Column(Modifier.offset(y = -(if (size == 3) RiffPosters.upMost else RiffPosters.up)).padding(start = side, end = if (size == 3) RiffPosters.beside else side)) {
            Text(card.title, color = White, style = RiffPosters.names[size], maxLines = lines, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
                if (card.facts?.explicit == true) ExplicitMark()
                Text(line, color = PageColour.dim, style = if (size == 0) RiffArtist.tiny else RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
private const val POSTER_PX = 400
