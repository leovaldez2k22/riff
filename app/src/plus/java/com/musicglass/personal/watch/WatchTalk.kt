package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.blockTouchesBelow
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch

private val TIMES = Regex("(?<![\\d:])(?:\\d{1,2}:)?\\d{1,2}:\\d{2}(?![\\d:])")
/** The times written in a comment, each with its seconds and its place in the text. */
internal fun timesIn(text: String): List<Pair<IntRange, Int>> = TIMES.findAll(text).map { it.range to clockSeconds(it.value) }.toList()

/** The comments, over the page while the video plays on. A time in one is blue and moves the video there. */
@Composable internal fun WatchTalk(token: String, model: WatchModel, nav: WatchNav, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var from by remember(token) { mutableStateOf(token) }; var all by remember(from) { mutableStateOf<WatchComments?>(null) }; var sorts by remember(token) { mutableStateOf(emptyList<WatchTopic>()) }
    var failed by remember(from) { mutableStateOf<Throwable?>(null) }; var asking by remember(from) { mutableStateOf(false) }
    suspend fun ask(what: String) { asking = true; failed = null; model.catalog.comments(what).onSuccess { more -> if (more.sorts.isNotEmpty() && sorts.isEmpty()) sorts = more.sorts
        all = all?.let { old -> val known = old.list.mapTo(HashSet()) { it.id }; old.copy(list = old.list + more.list.filter { known.add(it.id) }, next = more.next.takeIf { it != what }) } ?: more }.onFailure { failed = it }; asking = false }
    LaunchedEffect(from) { ask(from) }
    val list = rememberLazyListState()
    LaunchedEffect(list, from) { snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 4 } to all?.next }.collect { (near, next) -> if (near && next != null && !asking && failed == null) ask(next) } }
    Column(Modifier.fillMaxSize().background(WatchLook.ground).blockTouchesBelow().testTag("watch_talk")) {
        Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
            Text(string(R.string.watch_comments), color = White, style = WatchLook.heading, modifier = Modifier.weight(1f).semantics { heading() })
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_talk_close", onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = White) }
        }
        if (sorts.size > 1) { val chosen = sorts.firstOrNull { it.token == from } ?: sorts.firstOrNull { it.selected } ?: sorts.first(); WatchChips(sorts, chosen, "watch_talk_sort", { it.title }) { it.token?.let { t -> from = t } } }
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) {
            val shown = all
            if (shown == null) item("first") { if (failed != null) ContentProblem(failed?.message, { scope.launch { ask(from) } }, Modifier.padding(horizontal = WatchLook.edge)) else WatchRowsWaiting(6) }
            else { items(shown.list, { it.id }) { Comment(it, model, nav) }
                if (failed != null) item("tail") { ContentProblem(failed?.message, { shown.next?.let { next -> scope.launch { ask(next) } } }, Modifier.padding(horizontal = WatchLook.edge)) } }
        }
    }
}

@Composable private fun Comment(comment: WatchComment, model: WatchModel, nav: WatchNav, inner: Boolean = false) {
    val scope = rememberCoroutineScope(); var replies by remember(comment.id) { mutableStateOf<WatchComments?>(null) }; var busy by remember(comment.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = if (inner) WatchLook.nav else WatchLook.edge, end = WatchLook.edge, top = WatchLook.badgeRise, bottom = WatchLook.headingTop).testTag("watch_comment:${comment.id}"), horizontalArrangement = Arrangement.spacedBy(WatchLook.avatarGap)) {
        WatchFace(comment.avatar, comment.author.removePrefix("@"), if (inner) WatchLook.menuIcon else WatchLook.avatar, if (comment.authorId == null) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = comment.author, role = Role.Button) { uiHaptic(); model.open = false; nav.open(WatchRoute.Channel(comment.authorId, comment.author)) })
        Column(Modifier.weight(1f)) {
            if (comment.pinned) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH)) { Icon(Icons.Rounded.PushPin, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.badgeEdge)); Text(string(R.string.watch_pinned), color = WatchLook.dim, style = WatchLook.small) }
            Text(listOf(comment.author, comment.age).filter { it.isNotBlank() }.joinToString(" · "), color = if (comment.byCreator) WatchLook.accent else WatchLook.dim, style = WatchLook.small)
            Text(timed(comment.text) { model.playback.seekTo(it * 1000L) }, color = White, style = WatchLook.body, modifier = Modifier.padding(top = WatchLook.badgePadV))
            Row(Modifier.heightIn(min = WatchLook.touch), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
                if (comment.likes.isNotBlank()) { Icon(Icons.Rounded.ThumbUp, string(R.string.watch_likes), tint = WatchLook.dim, modifier = Modifier.size(WatchLook.chipEdge)); Text(comment.likes, color = WatchLook.dim, style = WatchLook.small) }
                if (comment.hearted) Icon(Icons.Rounded.Favorite, string(R.string.watch_hearted), tint = WatchLook.live, modifier = Modifier.size(WatchLook.chipEdge))
                val token = comment.repliesToken
                if (!inner && token != null && replies == null) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(enabled = !busy, role = Role.Button) { uiHaptic(); busy = true; scope.launch { model.catalog.comments(token).onSuccess { replies = it }.onFailure { model.notice(it.message.orEmpty()) }; busy = false } }
                    .padding(horizontal = WatchLook.gap).testTag("watch_replies:${comment.id}"), contentAlignment = Alignment.Center) { Text(string(R.string.watch_replies_x, comment.replies), color = WatchLook.accent, style = WatchLook.button) }
            }
        }
    }
    replies?.list?.forEach { Comment(it, model, nav, inner = true) }
}
private fun timed(text: String, onSeek: (Int) -> Unit): AnnotatedString = buildAnnotatedString {
    var at = 0
    timesIn(text).forEach { (range, seconds) -> append(text.substring(at, range.first))
        withLink(LinkAnnotation.Clickable("time", TextLinkStyles(SpanStyle(color = WatchLook.accent))) { onSeek(seconds) }) { append(text.substring(range)) }; at = range.last + 1 }
    append(text.substring(at))
}
