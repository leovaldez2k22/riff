package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged

/** Q18-096: the last of the [upNext] songs is on screen, so more are wanted. */
internal fun queueWantsMore(lastVisible: Int, upNext: Int) = upNext > 0 && lastVisible >= upNext - 1

/** Small changes in when the song ends (a late tick, a short wait for data) do not move every time on the page. */
private const val QUEUE_CLOCK_SLACK_MS = 20_000L

/** When the song playing ends, by the phone's clock; null while nothing plays or its length is not known. */
@Composable private fun rememberSongEnd(playback: PlaybackGateway): State<Long?> {
    val end = remember(playback) { mutableStateOf<Long?>(null) }
    LaunchedEffect(playback) {
        var song = ""
        snapshotFlow {
            val s = playback.state
            s.mediaId + s.index to if (!s.playing || s.live || s.durationMs <= 0) null
                else System.currentTimeMillis() + ((s.durationMs - playback.positionMs).coerceAtLeast(0) / s.speed.coerceAtLeast(.1f)).toLong()
        }.collect { (id, at) ->
            val was = end.value
            if (at == null || was == null || id != song || abs(at - was) > QUEUE_CLOCK_SLACK_MS) end.value = at
            song = id
        }
    }
    return end
}

/**
 * The queue (0.46.0): the sooner a song plays, the larger its cover, with the time each one starts, on the colour of the
 * song playing. A song is moved by its handle or by holding it anywhere, and removed by its button or a swipe to the left.
 */
@Composable internal fun InlineQueue(playback: PlaybackGateway, provider: YouTubeMusicProvider,
    onClose: () -> Unit, onLike: () -> Unit, onMore: () -> Unit, artworkModifier: Modifier = Modifier, onMoreBounds: (IntRect) -> Unit = {}) {
    // Only what the queue shows (3.4.3): timers and problems change without recomposing the list.
    val state by remember(playback) { derivedStateOf { playback.state.forQueue() } }
    var history by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val drag = remember(playback, listState) { QueueDrag(listState, scope, with(density) { RiffQueuePage.scrollEdge.toPx() }, playback) }
    LaunchedEffect(history) { listState.scrollToItem(0) }
    // 5.3.3: rebuilt when the queue, the current song or the history toggle changes; drop() calls no predicate per row.
    // A song can play for a moment before its queue is known: it is shown alone.
    val queue = remember(state.queue, state.mediaId) { state.queue.ifEmpty { if (state.mediaId.isBlank()) emptyList() else listOf(QueueEntry(state.mediaId, state.title, state.artist, state.artworkUrl)) } }
    val current = state.index
    SideEffect { drag.queue = queue }
    val rows = drag.order ?: remember(queue, current, history) { if (history) queue.withIndex().toList() else queue.withIndex().drop(current) }
    val playingAt = rows.indexOfFirst { it.index == current }
    val heading = remember(rows, playingAt, drag.key) { queueAutoplayAt(rows.map { it.value }, playingAt, if (drag.key == null) -1 else drag.at, drag.unmoved) }
    LaunchedEffect(drag.landing) { drag.settle() }
    DisposableEffect(drag) { onDispose { drag.stop() } }
    var reshuffled by remember { mutableStateOf(false) }
    LaunchedEffect(state.queue) { if (reshuffled) { reshuffled = false; listState.requestScrollToItem(0) } }
    // Q18-096: scrolling to the last song asks for more recommendations; a collection is already whole.
    val radio = state.queueMessage !in setOf("Album order", "Collection order")
    if (Edition.queueMixes && radio && state.queueMixes.isEmpty()) LaunchedEffect(playback) { playback.readQueueMixes() }
    val upNext by rememberUpdatedState(rows.size + (if (heading != null) 1 else 0))
    val hasNext by rememberUpdatedState(rows.size > playingAt + 1)
    LaunchedEffect(listState, radio) {
        if (!radio) return@LaunchedEffect
        snapshotFlow { (hasNext && queueWantsMore(listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1, upNext)) to drag.queue.lastOrNull()?.let { it.queueId.ifEmpty { it.mediaId } } }
            .distinctUntilChanged().collect { (wants, _) -> if (wants) playback.loadMoreQueue() }
    }
    // Times: only while the song plays, and with repeat one only its own.
    val songEnd = rememberSongEnd(playback)
    val speed by remember(playback) { derivedStateOf { playback.state.speed } }
    val end = songEnd.value.takeIf { state.repeat != 1 }
    val starts = remember(rows, playingAt, end, speed) { if (end == null) emptyList() else queueStartTimes(rows.drop(playingAt + 1).map { it.value }, end, speed) }
    val context = LocalContext.current
    val clock = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }

    val tone = rememberPageGround(state.artworkUrl)
    val behindBar = rememberRiffBackdrop()
    var headerPx by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().testTag("inline_queue")) {
        val header = with(density) { headerPx.toDp() }
        val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.fillMaxSize().riffBackdropSource(behindBar).drawBehind { drawRect(tone.value) }) {
            // The list's own touch scrolling stays off during a drag and until the move lands: left on, the list ran on by about
            // the distance dragged when the song was let go, and the song left the screen (seen on the phone, 5 Nov).
            LazyColumn(Modifier.fillMaxSize().testTag("queue_list").onGloballyPositioned { drag.coordinates = it }, state = listState, userScrollEnabled = drag.order == null,
                contentPadding = PaddingValues(top = header, bottom = below + RiffQueuePage.bar + RiffQueuePage.barBottom * 2)) {
                val autoplay: LazyListScope.() -> Unit = { item("queue_autoplay", contentType = "heading") {
                    Column(lively()) {
                        QueueAutoplayHeading { uiHaptic(HapticCue.Spin); playback.refreshSuggestions() }
                        if (state.queueMixes.isNotEmpty()) QueueMixChips(state.queueMixes, state.queueMix, playback::chooseQueueMix)
                    }
                } }
                fun part(from: Int, to: Int) = items(to - from, { rows[from + it].let { row -> queueRowKey(queue, row.index, row.value) } }, { if (from + it == playingAt) "playing" else "song" }) { nth ->
                    val place = from + nth; val entry = rows[place]; val away = place - playingAt
                    run {
                        if (away == 0) QueuePlayingRow(playback, provider, entry.value, history, drag, rows, artworkModifier, onClose, onLike, onMore, onMoreBounds)
                        else {
                            val at = starts.getOrNull(away - 1)?.takeIf { away > 0 }
                            val time = when {
                                away < 0 -> string(R.string.queue_played)
                                at == null -> null
                                away == 1 -> remember(at, playback) { derivedStateOf { playback.positionMs; ((at - System.currentTimeMillis()) / 60_000f).roundToInt() } }.value
                                    .let { if (it < 1) string(R.string.queue_in_a_moment) else string(R.string.queue_in_minutes, it) }
                                else -> clock.format(Date(at))
                            }
                            QueueSongRow(playback, entry, away, time, rows, state.index, state.queue.size, history, drag, tone, chosen = { drag.at >= 0 && (heading == null || drag.at < heading) })
                        }
                    }
                }
                val split = heading?.takeIf { it in rows.indices } ?: rows.size
                part(0, split)
                if (split < rows.size) { autoplay(); part(split, rows.size) }
                // Nothing of autoplay's is left to come: its mixes are still there to choose from.
                if (heading == null && state.queueMixes.isNotEmpty() && drag.key == null) autoplay()
                if (hasNext && state.queueLoading) item("queue_loading") { QueueNote(string(R.string.finding_more_music), Modifier.testTag("queue_loading_more")) }
                if (!hasNext) item("queue_end") { QueueNote(string(if (state.queueLoading) R.string.finding_more_music else R.string.you_re_at_the_end_of_this)) }
            }
        }
        QueueHeader(state, history, { uiHaptic(HapticCue.Selection); history = !history }, onClose, tone, Modifier.onSizeChanged { headerPx = it.height })
        // The position is read a minute at a time, so the bar is composed again about once a minute, not on every tick.
        val minute by remember(playback) { derivedStateOf { playback.positionMs / 60_000 } }
        val left = remember(state.queue, state.index, state.durationMs, minute) { queueTimeLeft(state.queue, state.index, state.durationMs, minute * 60_000) }
        val ends = remember(rows, playingAt, end, speed, state.repeat) { queueEndsAt(rows.drop(playingAt + 1).map { it.value }, end, speed, state.repeat != 0) }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .navigationBarsPadding().padding(start = RiffQueuePage.barEdge, end = RiffQueuePage.barEdge, bottom = RiffQueuePage.barBottom),
            contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalRiffBackdrop provides behindBar, LocalPageBackdrop provides behindBar) {
            Row(Modifier.widthIn(max = RiffQueuePage.barWidest).fillMaxWidth()
                .heightIn(min = RiffQueuePage.bar).riffGlass(GlassRole.Bar, RiffQueuePage.bar / 2, backdrop = behindBar, kyant = true).clip(RoundedCornerShape(RiffQueuePage.bar / 2)).background(PageColour.bar)
                .blockTouchesBelow().testTag("queue_bottom_bar")
                .padding(horizontal = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                QueueModeButton(state.shuffle, RoundedTransportIcons.Shuffle, string(R.string.shuffle)) { uiHaptic(HapticCue.Spin); playback.toggleShuffle() }
                QueueModeButton(state.repeat != 0, if (state.repeat == 1) RoundedTransportIcons.RepeatOne else RoundedTransportIcons.Repeat, string(R.string.repeat), hapticClick(playback::cycleRepeat))
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (left != null) Text(queueTimeLeftLabel(left.copy(autoplay = false)), color = White, style = RiffQueuePage.bold, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.testTag("queue_time_left"))
                    val under = if (ends != null) string(R.string.queue_ends_at, clock.format(Date(ends))) else if (left?.autoplay == true) string(R.string.queue_autoplay_on) else null
                    if (under != null) Text(under, color = PageColour.dim, style = RiffQueuePage.small, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.testTag("queue_ends_at"))
                }
                QueueActionButton(state.queue.size > 1, string(R.string.reshuffle_queue), Icons.Rounded.Autorenew, "queue_reshuffle") { reshuffled = true; uiHaptic(HapticCue.Spin); playback.reshuffleQueue() }
                Edition.QueueOrderAction(playback)
            }
            }
        }
    }
}

@Composable private fun QueueHeader(state: PlaybackUiState, history: Boolean, onHistory: () -> Unit, onClose: () -> Unit, tone: State<Color>, modifier: Modifier) {
    Row(modifier.fillMaxWidth().blockTouchesBelow().drawBehind { drawRect(Brush.verticalGradient(0f to tone.value, .82f to tone.value, 1f to tone.value.copy(alpha = 0f))) }
        .statusBarsPadding().padding(horizontal = RiffQueuePage.barEdge).padding(top = RiffSpace.progressLine, bottom = RiffSpace.rowPad).heightIn(min = RiffQueuePage.header), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(RiffQueuePage.round).clip(CircleShape).background(PageColour.button).clickable(onClick = hapticClick(onClose), role = Role.Button).testTag("queue_back"), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.ExpandMore, string(R.string.close_queue), tint = White) }
        Column(Modifier.weight(1f).padding(horizontal = RiffSpace.rowGap), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(string(R.string.queue), color = White, style = RiffQueuePage.title, modifier = Modifier.semantics { heading() })
            Text(if (state.queueTitle.isNotBlank()) string(R.string.from_x, state.queueTitle) else if (state.album.isNotBlank()) string(R.string.from_x, state.album) else keyLabel(state.queueMessage).ifBlank { string(R.string.from_youtube_music) },
                color = PageColour.dim, style = RiffQueuePage.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(RiffQueuePage.round).clip(CircleShape).background(if (history) White else PageColour.button).toggleable(history, role = Role.Switch) { onHistory() }.testTag("queue_history"), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.History, string(R.string.history), tint = if (history) Color.Black else White) }
    }
}

/** What autoplay added, under its own heading, with a fresh batch one tap away (owner, 13 Nov: the user's own picks stay). */
@Composable private fun QueueAutoplayHeading(onNew: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RiffQueuePage.heading).padding(horizontal = RiffQueuePage.edge), verticalAlignment = Alignment.CenterVertically) {
        Text(string(R.string.queue_autoplay), color = White, style = RiffQueuePage.autoplay, modifier = Modifier.weight(1f).semantics { heading() })
        Box(Modifier.heightIn(min = RiffQueuePage.round).clip(CircleShape).background(PageColour.button).clickable(onClick = onNew, role = Role.Button, onClickLabel = string(R.string.refresh_suggestions))
            .padding(horizontal = RiffSpace.block).testTag("queue_refresh_suggestions"), contentAlignment = Alignment.Center) { Text(string(R.string.queue_new_ones), color = White, style = RiffQueuePage.bold) }
    }
}

@Composable private fun QueueNote(text: String, modifier: Modifier = Modifier) = Text(text, color = PageColour.dim, style = RiffQueuePage.small, modifier = modifier.padding(horizontal = RiffQueuePage.edge, vertical = RiffSpace.rowGap))

/** A button in the queue's bar that does something once (shuffle again; Riff+'s DJ order). */
@Composable internal fun QueueActionButton(enabled: Boolean, label: String, icon: ImageVector, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(RiffQueuePage.round).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }.testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = White.copy(alpha = if (enabled) 1f else .5f))
    }
}

/** A queue mode (shuffle, repeat): light while on, matching the main player's rounded transport icons. */
@Composable private fun QueueModeButton(on: Boolean, icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(RiffQueuePage.round).clip(CircleShape).background(if (on) White else Color.Transparent).toggleable(on, role = Role.Switch) { onClick() }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (on) Color.Black else White, modifier = Modifier.size(RiffPlayer.toggleIcon)) }
}

/** The queue page's view of the playback state: fields it never shows are left at their defaults (3.4.3). */
private fun PlaybackUiState.forQueue() = copy(playing = false, wantsPlayback = false, positionMs = 0, sleepDeadlineMs = 0,
    error = null, notice = null, playback = PlaybackState(), speed = 1f, pitch = 1f)
