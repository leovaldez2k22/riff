package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.BarMark
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/*
 * Where the chat of a stream that is over was busiest. YouTube hands the chat out in pieces of about a hundred messages around a
 * place, so a few dozen looks along the video tell how fast people wrote there; the whole chat is never loaded.
 */

/** So many messages a minute around [atMs]; the look covers what follows it for [lengthMs]. */
internal data class BusySpot(val atMs: Long, val lengthMs: Long, val perMinute: Int)

internal fun busyLooks(lengthMs: Long): List<Long> { val many = (lengthMs / LOOK_EVERY_MS).toInt().coerceIn(LOOKS_LEAST, LOOKS_MOST); val step = lengthMs / many; return List(many) { it * step } }
/** How fast people wrote from [from] on, by the messages of one piece; null when it says nothing of that place. */
internal fun paceOf(lines: List<ReplayLine>, from: Long, step: Long): Int? { val after = lines.map { it.at }.filter { it >= from }.sorted(); if (after.isEmpty()) return null
    // A quiet chat's piece reaches far beyond the step; a busy one's ends long before it.
    val near = after.filter { it < from + step }; if (near.isEmpty()) return 0; val whole = after.last() > from + step; val span = if (whole) step else (after.last() - from).coerceAtLeast(1_000L); return (near.size * 60_000L / span).toInt() }
/** The places where it was at least half as busy again as usual, the busiest [most] of them. */
internal fun busiest(all: List<BusySpot>, most: Int = 8): List<BusySpot> { if (all.isEmpty()) return emptyList(); val usual = all.map { it.perMinute }.sorted()[all.size / 2]; return all.filter { it.perMinute > 0 && it.perMinute * 2 >= usual * 3 }.sortedByDescending { it.perMinute }.take(most) }
/** Looks along the video with [ask], which brings the piece around a place, and gives up when it is told nothing three times on end. */
internal suspend fun findBusy(lengthMs: Long, restMs: Long = 200L, onPart: (Float) -> Unit = {}, ask: suspend (Long) -> ReplayPart?): List<BusySpot>? { val looks = busyLooks(lengthMs); val step = lengthMs / looks.size; val found = ArrayList<BusySpot>(); var silent = 0
    looks.forEachIndexed { i, at -> val part = ask(at); if (part == null) { if (++silent == 3) return null } else { silent = 0; paceOf(part.lines, at, step)?.let { found += BusySpot(at, step, it) } }; onPart((i + 1f) / looks.size); delay(restMs) }
    return found }
private const val LOOK_EVERY_MS = 180_000L; private const val LOOKS_LEAST = 10; private const val LOOKS_MOST = 48

/** What was found, by video, for as long as Watch is open. */
@Stable internal class BusyHeld { private val known = mutableStateMapOf<String, List<BusySpot>>(); fun of(id: String) = known[id]
    fun keep(id: String, all: List<BusySpot>) { if (known.size > 20) known.clear(); known[id] = all }
    fun marks(id: String): List<BarMark> = busiest(known[id].orEmpty()).map { BarMark(it.atMs, it.atMs + it.lengthMs, WatchLook.busyLine) } }

@Composable internal fun BusySheet(video: WatchVideo, token: String, model: WatchModel, onGone: () -> Unit) { val all = model.tools.busy.of(video.id); var part by remember { mutableFloatStateOf(0f) }; var failed by remember { mutableStateOf(false) }; var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(video.id, tries) { if (model.tools.busy.of(video.id) != null) return@LaunchedEffect; failed = false; val length = model.playback.state.durationMs.takeIf { it > 0 } ?: (video.seconds * 1000L); if (length <= 0) { failed = true; return@LaunchedEffect }
        val found = try { findBusy(length, onPart = { part = it }) { at -> model.extras.replay(token, at).getOrNull() } } catch (e: CancellationException) { throw e }; if (found == null) failed = true else model.tools.busy.keep(video.id, found) }
    WatchPanel(onGone, full = true) { SheetHeading(string(R.string.watch_busy), "watch_busy", Modifier, onGone)
        if (failed) ContentProblem(string(R.string.watch_chat_replay_failed), { tries++ }, Modifier.padding(horizontal = WatchLook.edge))
        else if (all == null) Row(Modifier.fillMaxWidth().padding(WatchLook.edge), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) { CircularProgressIndicator({ part }, Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV); Text(string(R.string.watch_busy_looks), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.weight(1f)) }
        else { val top = remember(all) { busiest(all) }; if (top.isEmpty()) ContentEmpty(string(R.string.watch_busy_none), Modifier.padding(horizontal = WatchLook.edge)); val most = top.maxOfOrNull { it.perMinute } ?: 1
            top.sortedBy { it.atMs }.forEach { one -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); model.playback.seekTo(one.atMs); onGone() }.heightIn(min = WatchLook.menuRow).padding(horizontal = WatchLook.edge).testTag("watch_busy:${one.atMs}"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
                Text(clock((one.atMs / 1000).toInt()), color = WatchLook.accent, style = WatchLook.button, modifier = Modifier.width(WatchLook.face * 2)); Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth((one.perMinute.toFloat() / most).coerceIn(.05f, 1f)).height(WatchLook.gap).clip(CircleShape).background(WatchLook.busyLine)) }
                Text(quantity(R.plurals.watch_busy_minute, one.perMinute), color = WatchLook.dim, style = WatchLook.small) } } } } }
