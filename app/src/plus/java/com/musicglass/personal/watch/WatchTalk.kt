package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.RiffShell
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
    // What was written just now, by the comment it answers; null for a new one. YouTube's own pages bring it later.
    var write by remember(token) { mutableStateOf<String?>(null) }; all?.write?.let { if (write == null) SideEffect { write = it } }
    var answered by remember(token) { mutableStateOf<Pair<WatchComment, String>?>(null) }; val mine = remember(token) { mutableStateMapOf<String?, List<WatchComment>>() }; val writes = watchActs && all != null && (write != null || !model.signedIn)
    suspend fun post(text: String): Boolean { val to = answered; val sent = if (to != null) model.acts.reply(to.first.replyParams ?: return false, text) else model.acts.comment(write ?: return false, text)
        sent.onSuccess { said -> answered = null; if (said != null) { val at = to?.second; mine[at] = if (at == null) listOf(said) + mine[at].orEmpty() else mine[at].orEmpty() + said }; model.notice(string(R.string.watch_posted)); if (to == null) list.scrollToItem(0) }.onFailure { model.notice(it.message.orEmpty()) }; return sent.isSuccess }
    // Looking for a word goes through what is there and a few pages more; further on only when asked.
    var sought by remember(token) { mutableStateOf<String?>(null) }; var pages by remember(from, sought) { mutableIntStateOf(0) }; var far by remember(from, sought) { mutableIntStateOf(LOOKS) }
    val fits = remember(all, sought) { all?.list.orEmpty().filter { it.says(sought.orEmpty()) } }; val rests = !sought.isNullOrBlank() && pages >= far
    LaunchedEffect(list, from, sought, far) { snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 4 } to all?.next }.collect { (near, next) -> if (near && next != null && !asking && failed == null && (sought.isNullOrBlank() || pages < far)) { pages++; ask(next) } } }
    Column(Modifier.fillMaxSize().background(WatchLook.ground).blockTouchesBelow().testTag("watch_talk")) {
        Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
            val words = sought; if (words == null) Text(string(R.string.watch_comments), color = White, style = WatchLook.heading, modifier = Modifier.weight(1f).semantics { heading() })
            else { val name = string(R.string.watch_find_comments); val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(words, { sought = it }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name }.testTag("watch_talk_field"), textStyle = WatchLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> if (words.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.name, maxLines = 1); field() } }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.watch_find_comments), "watch_talk_find") { sought = if (words == null) "" else null }, contentAlignment = Alignment.Center) { Icon(if (words == null) Icons.Rounded.Search else Icons.Rounded.SearchOff, null, tint = White) }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_talk_close", onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = White) }
        }
        if (sorts.size > 1) { val chosen = sorts.firstOrNull { it.token == from } ?: sorts.firstOrNull { it.selected } ?: sorts.first(); WatchChips(sorts, chosen, "watch_talk_sort", { it.title }) { it.token?.let { t -> from = t } } }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), list, PaddingValues(bottom = WatchLook.under + if (writes) RiffShell.none else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
            val shown = all
            if (shown == null) item("first") { if (failed != null) ContentProblem(failed?.message, { scope.launch { ask(from) } }, Modifier.padding(horizontal = WatchLook.edge)) else WatchRowsWaiting(6) }
            else { val new = mine[null].orEmpty(); val known = new.mapTo(HashSet()) { it.id }; if (sought.isNullOrBlank()) items(new, { it.id }) { Comment(it, model, nav, mine[it.id].orEmpty(), { c -> answered = c to it.id }) }
                items(fits.filter { it.id !in known }, { it.id }) { Comment(it, model, nav, mine[it.id].orEmpty(), { c -> answered = c to it.id }) }
                if (!sought.isNullOrBlank() && (rests || shown.next == null)) item("found") { Column(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                    Text(string(R.string.watch_found_x, fits.size, shown.list.size), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("watch_talk_found"))
                    if (shown.next != null) PillAction(Icons.Rounded.KeyboardArrowDown, string(R.string.watch_find_further), "watch_find_further") { uiHaptic(); far += LOOKS } } }
                else if (asking && shown.list.isNotEmpty()) item("asking") { Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) } }
                if (failed != null) item("tail") { ContentProblem(failed?.message, { shown.next?.let { next -> scope.launch { ask(next) } } }, Modifier.padding(horizontal = WatchLook.edge)) } }
        }
        if (writes) WriteBar(string(if (model.signedIn) R.string.watch_comment_as_you else R.string.watch_sign_in_comment), model.signedIn, "watch_write", answered?.first?.author, { answered = null }, { clock((model.playback.currentPositionMs() / 1000).toInt()) }) { post(it) }
    }
}

private const val LOOKS = 10
/** Every word of [sought] is in it, or in who wrote it. */
internal fun WatchComment.says(sought: String): Boolean = sought.split(' ').all { it.isBlank() || text.contains(it, ignoreCase = true) || author.contains(it, ignoreCase = true) }

@Composable private fun Comment(comment: WatchComment, model: WatchModel, nav: WatchNav, mine: List<WatchComment> = emptyList(), onReply: (WatchComment) -> Unit = {}, inner: Boolean = false) {
    val scope = rememberCoroutineScope(); var replies by remember(comment.id) { mutableStateOf<WatchComments?>(null) }; var busy by remember(comment.id) { mutableStateOf(false) }; var menu by remember(comment.id) { mutableStateOf(false) }; val context = LocalContext.current
    if (menu) WrittenMenu(comment.author, comment.text, comment.authorId?.let { id -> { model.open = false; nav.open(WatchRoute.Channel(id, comment.author)) } }) { menu = false }
    Row(Modifier.fillMaxWidth().combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = string(R.string.watch_options), onLongClick = { uiHaptic(HapticCue.Peek); menu = true }) {}.padding(start = if (inner) WatchLook.nav else WatchLook.edge, end = WatchLook.edge, top = WatchLook.badgeRise, bottom = WatchLook.headingTop).testTag("watch_comment:${comment.id}"), horizontalArrangement = Arrangement.spacedBy(WatchLook.avatarGap)) {
        WatchFace(comment.avatar, comment.author.removePrefix("@"), if (inner) WatchLook.menuIcon else WatchLook.avatar, if (comment.authorId == null) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = comment.author, role = Role.Button) { uiHaptic(); model.open = false; nav.open(WatchRoute.Channel(comment.authorId, comment.author)) })
        Column(Modifier.weight(1f)) {
            if (comment.pinned) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH)) { Icon(Icons.Rounded.PushPin, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.badgeEdge)); Text(string(R.string.watch_pinned), color = WatchLook.dim, style = WatchLook.small) }
            Text(listOf(comment.author, comment.age).filter { it.isNotBlank() }.joinToString(" · "), color = if (comment.byCreator) WatchLook.accent else WatchLook.dim, style = WatchLook.small)
            Text(remember(comment) { written(comment.text, comment.links, { model.playback.seekTo(it * 1000L) }) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }, color = White, style = WatchLook.body, modifier = Modifier.padding(top = WatchLook.badgePadV))
            Row(Modifier.heightIn(min = WatchLook.touch), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
                val liked = model.mine.liked[comment.id] ?: comment.liked; val likes = if (liked && comment.likesOwn.isNotBlank()) comment.likesOwn else comment.likes; val ink = if (liked) WatchLook.accent else WatchLook.dim
                if (likes.isNotBlank() || watchActs) Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).then(if (!watchActs) Modifier else Modifier.clickable(onClickLabel = string(R.string.watch_like), role = Role.Button) { if (!model.signedIn || comment.likeAction == null) model.notice(string(R.string.watch_sign_in_comments)) else { uiHaptic(if (liked) HapticCue.ToggleOff else HapticCue.ToggleOn); model.mine.like(comment) } }).padding(end = WatchLook.gap).testTag("watch_like:${comment.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
                    Icon(Icons.Rounded.ThumbUp, string(R.string.watch_likes), tint = ink, modifier = Modifier.size(WatchLook.chipEdge)); if (likes.isNotBlank()) Text(likes, color = ink, style = WatchLook.small) }
                if (watchActs && comment.replyParams != null) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onReply(comment) }.padding(horizontal = WatchLook.gap).testTag("watch_reply:${comment.id}"), contentAlignment = Alignment.Center) { Text(string(R.string.watch_reply), color = WatchLook.dim, style = WatchLook.button) }
                if (comment.hearted) Icon(Icons.Rounded.Favorite, string(R.string.watch_hearted), tint = WatchLook.live, modifier = Modifier.size(WatchLook.chipEdge))
                val token = comment.repliesToken
                if (!inner && token != null && replies == null) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(enabled = !busy, role = Role.Button) { uiHaptic(); busy = true; scope.launch { model.catalog.comments(token).onSuccess { replies = it }.onFailure { model.notice(it.message.orEmpty()) }; busy = false } }
                    .padding(horizontal = WatchLook.gap).testTag("watch_replies:${comment.id}"), contentAlignment = Alignment.Center) { Text(string(R.string.watch_replies_x, comment.replies), color = WatchLook.accent, style = WatchLook.button) }
            }
        }
    }
    val known = mine.mapTo(HashSet()) { it.id }; (replies?.list.orEmpty().filter { it.id !in known } + mine).forEach { Comment(it, model, nav, onReply = onReply, inner = true) }
}
