package com.musicglass.personal

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex

/** What a queue row offers without dragging or swiping (Q13). A move that would change nothing is not offered. */
internal enum class QueueRowAction(private val labelRes: Int) {
    MoveUp(R.string.move_up), MoveDown(R.string.move_down), Remove(R.string.remove_from_queue)
    ;val label: String get() = string(labelRes)
}
internal fun queueRowActions(index: Int, current: Int, size: Int): List<QueueRowAction> = listOfNotNull(
    QueueRowAction.MoveUp.takeIf { index > 0 }, QueueRowAction.MoveDown.takeIf { index < size - 1 }, QueueRowAction.Remove)
internal fun queuePositionLabel(index: Int, current: Int, size: Int) =
    if (index == current) string(R.string.playing_now_x_of_x, index + 1, size) else string(R.string.x_of_x, index + 1, size)

private fun PlaybackGateway.queueRowAction(action: QueueRowAction, index: Int) {
    when (action) {
        QueueRowAction.MoveUp -> moveQueueItem(index, index - 1)
        QueueRowAction.MoveDown -> moveQueueItem(index, index + 1)
        QueueRowAction.Remove -> removeQueueItemWithUndo(index)
    }
    uiHaptic(if (action == QueueRowAction.Remove) HapticCue.Remove else HapticCue.Selection)
}

private class Placed { var value: LayoutCoordinates? = null }

/**
 * Everything a row can be told: tap, the keyboard's Delete, Alt+Up and Alt+Down (5.6.5), TalkBack's actions, a swipe to
 * the left to remove it and a hold to pick it up. Taps are outermost, so a hold that ends where it began is not one.
 */
@Composable private fun Modifier.queueRow(playback: PlaybackGateway, index: Int, rowKey: String, position: String, size: Int, current: Int, cover: Dp,
    drag: QueueDrag, rows: List<IndexedValue<QueueEntry>>, history: Boolean, chosen: () -> Boolean, label: String, onClick: () -> Unit): Modifier {
    val latestIndex by rememberUpdatedState(index)
    val latestRows by rememberUpdatedState(rows)
    val latestCover by rememberUpdatedState(cover)
    val latestChosen by rememberUpdatedState(chosen)
    val placed = remember(rowKey) { Placed() }
    var pull by remember(rowKey) { mutableFloatStateOf(0f) }
    return this
        .onKeyEvent { event -> queueKeyAction(event)?.takeIf { it in queueRowActions(index, current, size) }?.let { playback.queueRowAction(it, index); true } ?: false }
        .clickable(onClickLabel = label, onClick = onClick)
        .semantics {
            stateDescription = position
            customActions = queueRowActions(index, current, size).map { action -> CustomAccessibilityAction(action.label) { playback.queueRowAction(action, index); true } }
        }
        .onGloballyPositioned { placed.value = it }
        .pointerInput(rowKey) {
            detectHorizontalDragGestures(onDragCancel = { pull = 0f }, onDragEnd = {
                if (pull < -RiffQueuePage.removePull.toPx()) { playback.removeQueueItemWithUndo(latestIndex); uiHaptic(HapticCue.Confirm) }
                pull = 0f
            }, onHorizontalDrag = { change, x ->
                val before = pull; pull = (pull + x).coerceAtMost(0f)
                if (before >= -RiffQueuePage.removePull.toPx() && pull < -RiffQueuePage.removePull.toPx()) uiHaptic(HapticCue.Threshold)
                change.consume()
            })
        }
        .pointerInput(rowKey, history) {
            detectDragGesturesAfterLongPress(onDragStart = { drag.start(rowKey, latestRows, latestCover, history, placed.value, it) },
                onDragEnd = { drag.end(latestChosen()) }, onDragCancel = { drag.end(latestChosen()) }, onDrag = { change, _ -> change.consume(); drag.move(placed.value, change.position) })
        }
        .graphicsLayer { translationX = pull }
}

/** The cover at [side], decoded once at the largest a waiting song is drawn, so growing never blurs it or loads it again. */
@Composable private fun QueueCover(entry: QueueEntry, side: () -> Dp, laidOut: Dp, modifier: Modifier = Modifier) {
    val whole = queueCoverDp(1).dp
    Box(modifier.size(laidOut).graphicsLayer { shape = RoundedCornerShape(RiffQueuePage.corner(side())); clip = true; shadowElevation = RiffQueuePage.lift.toPx() }, contentAlignment = Alignment.Center) {
        // 5.5 step 6: the catalog's cover fallback, so a row with no or a broken cover (a local file) shows one.
        CatalogArtwork(entry.artworkUrl, entry.mediaId, Modifier.requiredSize(whole).graphicsLayer { val k = side() / whole; scaleX = k; scaleY = k })
    }
}

@Composable internal fun LazyItemScope.QueueSongRow(playback: PlaybackGateway, row: IndexedValue<QueueEntry>, away: Int, time: String?, rows: List<IndexedValue<QueueEntry>>,
    current: Int, size: Int, history: Boolean, drag: QueueDrag, tone: State<Color>, chosen: () -> Boolean) {
    val index = row.index; val item = row.value
    val rowKey = queueRowKey(drag.queue.ifEmpty { rows.map { it.value } }, index, item)
    val held = drag.key == rowKey
    val motion = LocalMotionPolicy.current
    val target = if (held) drag.cover ?: queueCoverDp(away).dp else queueCoverDp(away).dp
    val cover by animateDpAsState(target, GlassMotion.timed(GlassMotion.screenMs, motion), label = "queue cover")
    val latestIndex by rememberUpdatedState(index)
    val handle = remember(rowKey) { Placed() }
    val latestRows by rememberUpdatedState(rows); val latestTarget by rememberUpdatedState(target); val latestChosen by rememberUpdatedState(chosen)
    Box(Modifier.fillMaxWidth().zIndex(if (held) 1f else 0f).then(if (motion.reduced || held) Modifier else Modifier.animateItem())
        .graphicsLayer { if (held) { translationY = drag.shift(); scaleX = 1.015f; scaleY = 1.015f } }
        .drawBehind { if (held) drawRoundRect(PageColour.held.compositeOver(tone.value), Offset(RiffSpace.item.toPx(), 0f), Size(this.size.width - RiffSpace.item.toPx() * 2, this.size.height), CornerRadius(RiffQueuePage.heldCorner.toPx())) }) {
        Row(Modifier.fillMaxWidth().queueRow(playback, index, rowKey, queuePositionLabel(index, current, size), size, current, target, drag, rows, history, chosen, string(R.string.play)) { uiHaptic(); playback.seekQueueItem(index) }
            .graphicsLayer { alpha = if (away < 0) .82f else 1f }
            .padding(start = RiffQueuePage.edge, end = RiffSpace.tight).padding(vertical = RiffQueuePage.between / 2), verticalAlignment = Alignment.CenterVertically) {
            QueueCover(item, { cover }, cover)
            Column(Modifier.weight(1f).padding(start = RiffQueuePage.afterCover, end = RiffSpace.tight)) {
                Text(item.title, color = White, style = when (away) { 1 -> RiffQueuePage.next; 2, 3 -> RiffQueuePage.soon; else -> RiffQueuePage.later },
                    maxLines = if (away in 1..3) 2 else 1, overflow = TextOverflow.Ellipsis)
                val artist = playerArtistLabel(item.artist)
                Text(if (time == null) artist else string(R.string.queue_time_artist, time, artist), color = PageColour.dim, style = RiffQueuePage.small,
                    maxLines = if (LocalDensity.current.fontScale < RiffQueuePage.largeText) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.progressLine))
            }
            IconButton(onClick = hapticClick { playback.removeQueueItemWithUndo(latestIndex) }, modifier = Modifier.size(RiffSpace.touch).testTag("queue_remove_$index")) {
                Icon(Icons.Rounded.RemoveCircleOutline, string(R.string.remove_x_from_queue, item.title), tint = PageColour.dim, modifier = Modifier.size(RiffQueuePage.removeIcon))
            }
            // Dragging is for touch only: a screen reader or a switch reorders with the row's own actions,
            // so the handle is not a second thing to land on.
            Icon(Icons.Rounded.DragHandle, null, tint = PageColour.dim, modifier = Modifier.size(RiffSpace.touch).clearAndSetSemantics { testTag = "queue_drag_$index" }
                .onGloballyPositioned { handle.value = it }.pointerInput(rowKey, history) {
                    detectVerticalDragGestures(onDragStart = { drag.start(rowKey, latestRows, latestTarget, history, handle.value, it) },
                        onDragCancel = { drag.end(latestChosen()) }, onDragEnd = { drag.end(latestChosen()) },
                        onVerticalDrag = { change, _ -> change.consume(); drag.move(handle.value, change.position) })
                }.padding(RiffSpace.rowGap))
        }
    }
}

/** The song playing: the largest cover (tap it to go back to the player), how far it is, Like and its menu. */
@Composable internal fun LazyItemScope.QueuePlayingRow(playback: PlaybackGateway, provider: YouTubeMusicProvider, entry: QueueEntry, history: Boolean, drag: QueueDrag,
    rows: List<IndexedValue<QueueEntry>>, artworkModifier: Modifier, onClose: () -> Unit, onLike: () -> Unit, onMore: () -> Unit, onMoreBounds: (IntRect) -> Unit) {
    val now by remember(playback) { derivedStateOf { playback.state.let { listOf(it.playing, it.mediaId, it.index, it.queue.size, it.durationMs) } } }
    val state = remember(now) { playback.state }
    val transition = rememberSongPresentationTransition(state)
    val cover = queueCoverDp(0).dp
    val index = state.index
    // The songs already played are shown round it, so it moves and goes as they do, for a keyboard and a screen reader.
    val keys = if (!history) Modifier else Modifier.onKeyEvent { event -> queueKeyAction(event)?.takeIf { it in queueRowActions(index, index, state.queue.size) }?.let { playback.queueRowAction(it, index); true } ?: false }
    Row(Modifier.fillMaxWidth().then(if (LocalMotionPolicy.current.reduced) Modifier else Modifier.animateItem()).then(keys)
        .clickable(onClickLabel = string(if (state.playing) R.string.pause else R.string.play)) { uiHaptic(); playback.toggle() }
        .semantics {
            stateDescription = queuePositionLabel(index, index, state.queue.size)
            if (history) customActions = queueRowActions(index, index, state.queue.size).map { action -> CustomAccessibilityAction(action.label) { playback.queueRowAction(action, index); true } }
        }
        .padding(horizontal = RiffQueuePage.edge).padding(top = RiffSpace.chipGap, bottom = RiffQueuePage.between), verticalAlignment = Alignment.CenterVertically) {
        // Keep the hit target outside the shared artwork layer: its animated overlay can
        // otherwise leave touch coordinates at the full-size hero's position.
        Box(Modifier.size(cover).shadow(RiffQueuePage.lift, RoundedCornerShape(RiffQueuePage.corner(cover))).clip(RoundedCornerShape(RiffQueuePage.corner(cover))).clickable(onClick = hapticClick(onClose)).semantics { contentDescription = string(R.string.back_to_player) }.testTag("queue_artwork_back")) {
            transition.SongContentFade(artworkModifier.fillMaxSize()) { song -> CatalogArtwork(song.artworkUrl ?: entry.artworkUrl, song.mediaId, Modifier.fillMaxSize()) }
        }
        Column(Modifier.weight(1f).padding(start = RiffQueuePage.afterCover)) {
            transition.SongContentFade(Modifier.fillMaxWidth()) { song ->
                Column {
                    Text(song.title, color = White, style = RiffQueuePage.playing, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(playerArtistLabel(song.artist), color = PageColour.dim, style = RiffText.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.tight))
                }
            }
            if (state.durationMs > 0) Box(Modifier.padding(top = RiffSpace.rowPad).fillMaxWidth().height(RiffQueuePage.progress).drawBehind {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(White.copy(alpha = .28f), cornerRadius = round)
                drawRoundRect(White, size = Size(size.width * (playback.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f), size.height), cornerRadius = round)
            })
            Row(Modifier.padding(top = RiffSpace.tight).offset(x = -RiffSpace.rowGap)) {
                val liked = provider.songLikes[state.mediaId.removePrefix("yt:")] == true
                IconButton(onLike, modifier = Modifier.testTag("queue_like").semantics { stateDescription = string(if (liked) R.string.liked else R.string.not_liked) }) {
                    Icon(if (liked) Icons.Rounded.Star else Icons.Rounded.StarBorder, string(R.string.like_on_youtube_music), tint = White) }
                IconButton(hapticClick(onMore), modifier = Modifier.testTag("queue_more").onGloballyPositioned { val r = it.boundsInWindow(); onMoreBounds(IntRect(r.topLeft.round(), r.bottomRight.round())) }) {
                    Icon(Icons.Rounded.MoreHoriz, string(R.string.song_options), tint = White) }
            }
        }
    }
}
