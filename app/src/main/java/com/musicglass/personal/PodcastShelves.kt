package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import kotlinx.coroutines.launch
import kotlin.math.abs

/** An episode as a row: its picture with how far it was heard, its title, and [strong] before [line]. */
@Composable internal fun EpisodeRow(episode: Episode, strong: String, line: String, place: EpisodePlace?, tag: String, under: @Composable () -> Unit = {}, onPlay: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RiffPodcast.row).cardPeek(remember(episode) { episode.card() }, RiffPodcast.smallCorner, onPlay).padding(horizontal = RiffPodcast.edge, vertical = RiffPodcast.rowPad).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffPodcast.gap)) {
        Box(Modifier.size(RiffPodcast.thumb, RiffPodcast.thumbHigh).clip(RoundedCornerShape(RiffPodcast.smallCorner))) { EpisodePicture(episode, Modifier.fillMaxSize()); PlaceBar(place) }
        Column(Modifier.weight(1f)) {
            Text(episode.title, color = White, style = RiffPodcast.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = RiffSpace.progressLine), horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                if (strong.isNotEmpty()) Text(strong, color = White, style = RiffPodcast.strong, maxLines = 1)
                Text(line, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            under()
        }
    }
}

/** Shows as covers that turn as they pass; the middle one is named below and opens, the others come to the middle. */
@Composable internal fun ShowShelf(shows: List<PodcastShow>, onOpen: (PodcastShow) -> Unit) {
    val row = rememberLazyListState(if (shows.size > 2) 1 else 0); val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current
    val middle by remember(row, shows) { derivedStateOf { row.layoutInfo.let { info -> val centre = (info.viewportStartOffset + info.viewportEndOffset) / 2; info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - centre) }?.index ?: 0 }.coerceIn(0, shows.lastIndex) } }
    fun off(i: Int): Float { val info = row.layoutInfo; val item = info.visibleItemsInfo.firstOrNull { it.index == i } ?: return 2f
        return (item.offset + item.size / 2f - (info.viewportStartOffset + info.viewportEndOffset) / 2f) / item.size }
    Column(Modifier.fillMaxWidth().testTag("podcast_shows")) {
        PodcastHead(string(R.string.shows_for_you))
        BoxWithConstraints(Modifier.fillMaxWidth()) { val side = ((maxWidth - RiffPodcast.show) / 2).coerceAtLeast(Dp.Hairline)
            LazyRow(Modifier.fillMaxWidth(), row, PaddingValues(start = side, end = side, top = RiffSpace.item, bottom = RiffSpace.item), flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Center)) {
                itemsIndexed(shows, key = { _, s -> s.id }) { i, show ->
                    Box(Modifier.layout { measurable, limits -> val it = measurable.measure(limits); layout(it.width, it.height) { it.place(0, 0, -abs(off(i))) } }
                        .size(RiffPodcast.show).graphicsLayer { val q = off(i).coerceIn(-1.5f, 1.5f); translationX = -q * size.width * CLOSER; rotationY = -q * SHOW_TURN; cameraDistance = SHOW_CAMERA; val s = 1.05f - minOf(1f, abs(q)) * .17f; scaleX = s; scaleY = s }
                        .cardPeek(show.card, RiffPodcast.showCorner) { if (i == middle) { uiHaptic(); onOpen(show) } else scope.launch { if (motion.reduced) row.scrollToItem(i) else row.animateScrollToItem(i) } }.testTag("podcast_show")) {
                        CatalogArtwork(show.cover, show.id, modifier = Modifier.fillMaxSize()) }
                }
            } }
        val show = shows[middle]
        Column(Modifier.fillMaxWidth().heightIn(min = RiffPodcast.who).padding(horizontal = RiffPodcast.edge).padding(top = RiffSpace.tight), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(show.title, color = White, style = RiffPodcast.showName, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.testTag("podcast_show_name"))
            if (show.author.isNotBlank() && show.author != show.title) Text(show.author, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
private const val CLOSER = .184f; private const val SHOW_TURN = 40f; private const val SHOW_CAMERA = 9f

/** Episodes of one topic in wide pictures. */
@Composable internal fun TopicShelf(title: String, episodes: List<Episode>, places: Map<String, EpisodePlace>, onPlay: (Episode) -> Unit) {
    val row = rememberLazyListState(); val keys = remember(episodes) { occurrenceKeys(episodes) { it.id } }
    Column(Modifier.fillMaxWidth().testTag("podcast_topic")) {
        PodcastHead(title)
        LazyRow(Modifier.fillMaxWidth(), row, PaddingValues(horizontal = RiffPodcast.edge), horizontalArrangement = Arrangement.spacedBy(RiffPodcast.tileGap), flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start)) {
            itemsIndexed(episodes, key = { i, _ -> keys[i] }) { _, e -> Column(Modifier.width(RiffPodcast.tile).cardPeek(remember(e) { e.card() }, RiffPodcast.tileCorner) { onPlay(e) }.padding(bottom = RiffSpace.rowGap).testTag("topic_episode")) {
                Box(Modifier.fillMaxWidth().aspectRatio(EPISODE_WIDE).clip(RoundedCornerShape(RiffPodcast.tileCorner))) { EpisodePicture(e, Modifier.fillMaxSize()); PlaceBar(places[e.id]) }
                Text(e.title, color = White, style = RiffPodcast.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.rowGap))
                Text(listOfNotNull(e.show.takeIf { it.isNotBlank() }, episodeSpan(e.seconds).takeIf { e.seconds > 0 }, e.age).joinToString(" · "), color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.progressLine))
            } }
        }
    }
}

/** A raised row that leads on. */
@Composable internal fun PodcastMore(icon: ImageVector?, label: String, tag: String, trailing: ImageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight, enabled: Boolean = true, onClick: () -> Unit) =
    Row(Modifier.padding(horizontal = RiffPodcast.edge).padding(top = RiffPodcast.between).fillMaxWidth().heightIn(min = RiffPodcast.find).clip(RoundedCornerShape(RiffPodcast.findCorner)).background(White.copy(alpha = .1f)).clickable(enabled = enabled, role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = RiffPodcast.findPad).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffPodcast.gap)) {
        if (icon != null) Icon(icon, null, tint = White); Text(label, color = White, style = RiffArtist.button, modifier = Modifier.weight(1f)); Icon(trailing, null, tint = White) }
@Composable internal fun FindPodcast(onFind: () -> Unit) = PodcastMore(Icons.Rounded.Search, string(R.string.find_a_podcast), "podcast_find", onClick = onFind)
