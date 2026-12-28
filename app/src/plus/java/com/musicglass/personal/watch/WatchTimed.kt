package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.R
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import androidx.compose.foundation.interaction.DragInteraction
import com.musicglass.personal.LocalMotionPolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.musicglass.personal.ownServer

/*
 * The comments that name a moment of the video, in the order of the video. YouTube has them for its phone apps, picked out by
 * itself, and sends them all at once without a way to like or answer them.
 */

/** The comments of that answer, each with its moment. It holds no list, only the comments, so one is made of them for the usual reader. */
internal fun readTimed(root: JsonElement?): List<WatchComment> {
    val moments = HashMap<String, Int>()
    val rows = root.at("frameworkUpdates", "entityBatchUpdate", "mutations").list.mapNotNull { it["payload"]["commentEntityPayload"] }.mapNotNull { one -> val facts = one["properties"]; val key = one["key"] ?: return@mapNotNull null
        moments[facts["commentId"].string ?: return@mapNotNull null] = momentIn(facts["content"]) ?: return@mapNotNull null
        JsonObject(mapOf("commentViewModel" to JsonObject(buildMap<String, JsonElement> { put("commentKey", key); facts["toolbarStateKey"]?.let { put("toolbarStateKey", it) }; facts["commentSurfaceKey"]?.let { put("commentSurfaceKey", it) } }))) }
    if (rows.isEmpty()) return emptyList()
    return readComments(JsonObject(mapOf("contents" to JsonArray(rows), "frameworkUpdates" to (root["frameworkUpdates"] ?: return emptyList())))).list.distinctBy { it.id }.map { it.copy(level = 0, answer = false, moment = moments[it.id]) }.sortedBy { it.moment }
}
/** The first time in the words of a comment: YouTube's own link to it, or else a time that is written there. */
private fun momentIn(content: JsonElement?): Int? = content["commandRuns"].list.firstNotNullOfOrNull { it.at("onTap", "innertubeCommand", "watchEndpoint", "startTimeSeconds").string?.toDoubleOrNull()?.toInt() } ?: timesIn(words(content)).firstOrNull()?.second

/** YouTube has them only for whole videos, not for what is live or still to come. */
internal fun hasMoments(about: WatchDetails): Boolean = !about.video.live && !about.video.upcoming && !about.video.short && about.waits == null && !ownServer(about.video.id)

/** Which of them, sorted by moment, belongs to the second [now]: the last one whose moment has come; -1 before the first. */
internal fun momentAt(all: List<WatchComment>, now: Int): Int = all.indexOfLast { (it.moment ?: Int.MAX_VALUE) <= now }
/** The comment that may show by itself at [now], for as long as a few lines take to read. */
internal fun momentShows(all: List<WatchComment>, now: Int): WatchComment? = all.getOrNull(momentAt(all, now))?.takeIf { now - (it.moment ?: 0) < READING_S }
private const val READING_S = 8

/** These comments by what opens the video's comments, each asked for once while Watch is open. */
@Stable internal class TimedTalk(private val ask: suspend (String) -> List<WatchComment>?) {
    private val known = mutableStateMapOf<String, List<WatchComment>>(); private val one = Mutex()
    fun of(token: String): List<WatchComment>? = known[token]
    /** @return false when no answer came. */
    suspend fun learn(token: String): Boolean = one.withLock { if (token in known) return@withLock true; val all = ask(token) ?: return@withLock false; if (known.size >= MOST) known.clear(); known[token] = all; true }
    private companion object { const val MOST = 12 }
}

/** The second the video [videoId] is at, or -1 while something else plays. */
@Composable internal fun secondOf(videoId: String, model: WatchModel): State<Int> = produceState(-1, videoId, model) { while (true) { value = if (model.playback.state.mediaId == mediaIdOf(videoId)) (model.playback.currentPositionMs() / 1000).toInt() else -1; delay(LOOK_MS) } }
private const val LOOK_MS = 500L

/** The comment about the moment the video is at, for a little while; null when there is none, or nothing is known yet. */
@Composable internal fun momentNow(token: String, videoId: String, model: WatchModel): State<WatchComment?> = produceState<WatchComment?>(null, token, videoId, model) {
    model.talk.timed.learn(token); val all = model.talk.timed.of(token).orEmpty(); if (all.isEmpty()) return@produceState
    while (true) { value = if (model.playback.state.mediaId == mediaIdOf(videoId)) momentShows(all, (model.playback.currentPositionMs() / 1000).toInt()) else null; delay(LOOK_MS) } }

/** They follow the video until the user scrolls, and again once asked to. [row] draws one of them. */
@Composable internal fun TimedPage(token: String, videoId: String, model: WatchModel, row: @Composable (WatchComment) -> Unit) { val all = model.talk.timed.of(token); var tries by remember(token) { mutableIntStateOf(0) }; var failed by remember(token) { mutableStateOf(false) }
    LaunchedEffect(token, tries) { failed = false; failed = !model.talk.timed.learn(token) }
    if (all == null) { if (failed) ContentProblem(string(R.string.watch_timed_failed), { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) else TalkWaiting(6); return }
    if (all.isEmpty()) { ContentEmpty(string(R.string.watch_timed_none), Modifier.padding(horizontal = WatchLook.edge)); return }
    val second by secondOf(videoId, model); val at = momentAt(all, second); val list = rememberLazyListState(); val motion = LocalMotionPolicy.current; var follows by remember(token) { mutableStateOf(true) }
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) follows = false } }
    LaunchedEffect(at, follows) { if (follows && at >= 0) { if (motion.reduced) list.scrollToItem(at) else list.animateScrollToItem(at) } }
    val low = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.gap
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("watch_timed_list"), list, PaddingValues(bottom = low + WatchLook.touch)) { itemsIndexed(all, { _, one -> one.id }) { i, one -> Box(Modifier.background(shade(if (i == at) WatchLook.soft else WatchLook.soft.copy(alpha = 0f)))) { row(one) } } }
        Pops(!follows && at >= 0, Modifier.align(Alignment.BottomCenter).padding(bottom = low)) { Box(Modifier.size(WatchLook.touch).clip(CircleShape).background(WatchLook.chosen).clickableRound(string(R.string.watch_timed_now), "watch_timed_now") { follows = true }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Clock, null, tint = WatchLook.onChosen) } }
    } }

/** The moment a comment is about; a tap goes there. */
@Composable internal fun MomentChip(second: Int, modifier: Modifier = Modifier, onSeek: (Int) -> Unit) = Row(modifier.heightIn(min = WatchLook.touch).clickable(onClickLabel = string(R.string.watch_timed_go), role = Role.Button) { uiHaptic(); onSeek(second) }.testTag("watch_moment:$second"), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.clip(RoundedCornerShape(WatchLook.badgeCorner)).background(WatchLook.soft).padding(horizontal = WatchLook.gap, vertical = WatchLook.line), Arrangement.spacedBy(WatchLook.dot), Alignment.CenterVertically) { Icon(WatchSigns.Clock, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.badgeEdge)); Text(clock(second), color = WatchLook.accent, style = WatchLook.button) } }
