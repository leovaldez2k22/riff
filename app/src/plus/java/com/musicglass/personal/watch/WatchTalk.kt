package com.musicglass.personal.watch

import com.musicglass.personal.GlassSheet
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.quantity
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.runtime.Stable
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

/** A reply among the others: how deep it stands, and how many hang on it. */
internal data class Hung(val comment: WatchComment, val deep: Int, val below: Int)
/**
 * [replies] as a tree, read from the top down, without what hangs on a [folded] one. YouTube says how deep a reply stands;
 * where it says 1 for all, whoever a reply names at its start is the one it answers, if they wrote before it.
 */
internal fun hung(replies: List<WatchComment>, folded: (String) -> Boolean = { false }): List<Hung> {
    val under = HashMap<String?, MutableList<WatchComment>>(); val told = replies.any { it.level > 1 }
    replies.forEachIndexed { i, one -> val before = replies.subList(0, i)
        val parent = if (told) (if (one.level <= 1) null else before.lastOrNull { it.level < one.level }) else NAMED.find(one.text)?.value?.let { name -> before.lastOrNull { it.author.equals(name, ignoreCase = true) } }
        under.getOrPut(parent?.id) { ArrayList() } += one }
    fun count(id: String): Int = under[id].orEmpty().sumOf { 1 + count(it.id) }
    return buildList { fun walk(id: String?, deep: Int) { under[id].orEmpty().forEach { one -> add(Hung(one, deep, count(one.id))); if (!folded(one.id)) walk(one.id, deep + 1) } }; walk(null, 1) }
}
private val NAMED = Regex("(?<=^[\\u200b-\\u200f\\u2066-\\u2069\\s]{0,4})@[\\w.·-]+")
/** The replies to one comment while they are shown under it. */
@Stable internal class TalkBranch(val top: WatchComment) {
    var all by mutableStateOf(emptyList<WatchComment>()); var next by mutableStateOf(top.repliesToken); var asking by mutableStateOf(false); var failed by mutableStateOf<Throwable?>(null)
    suspend fun ask(catalog: WatchCatalog) { val token = next ?: return; if (asking) return; asking = true; failed = null
        try { catalog.comments(token).onSuccess { more -> val known = all.mapTo(HashSet()) { it.id }; all = all + more.list.filter { it.id != top.id && known.add(it.id) }; next = more.next?.takeIf { it != token } }.onFailure { failed = it } } finally { asking = false } }
}

/** The comments, over the page while the video plays on. A time in one is blue and moves the video there. */
@Composable internal fun WatchTalk(token: String, model: WatchModel, nav: WatchNav, pulls: Modifier, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var from by remember(token) { mutableStateOf(token) }; var all by remember(from) { mutableStateOf(model.firstTalk[from]) }; var sorts by remember(token) { mutableStateOf(model.talkOf(token).second) }
    var failed by remember(from) { mutableStateOf<Throwable?>(null) }; var asking by remember(from) { mutableStateOf(false) }
    suspend fun ask(what: String) { asking = true; failed = null; model.catalog.comments(what).onSuccess { more -> if (more.sorts.isNotEmpty() && sorts.isEmpty()) sorts = more.sorts
        all = all?.let { old -> val known = old.list.mapTo(HashSet()) { it.id }; old.copy(list = old.list + more.list.filter { known.add(it.id) }, next = more.next.takeIf { it != what }) } ?: more }.onFailure { failed = it }; asking = false }
    LaunchedEffect(from) { all?.let { if (sorts.isEmpty()) sorts = it.sorts } ?: ask(from) }
    val list = rememberLazyListState()
    // What was written just now, by the comment it answers; null for a new one. YouTube's own pages bring it later.
    var write by remember(token) { mutableStateOf<String?>(null) }; all?.write?.let { if (write == null) SideEffect { write = it } }
    var answered by remember(token) { mutableStateOf<Pair<WatchComment, String>?>(null) }; val mine = remember(token) { mutableStateMapOf<String?, List<WatchComment>>() }; val writes = watchActs && all != null && (write != null || !model.signedIn)
    // What is open under the comments, and which replies are folded to a line.
    val branches = remember(token) { mutableStateMapOf<String, TalkBranch>() }; val folded = remember(token) { mutableStateMapOf<String, Boolean>() }
    fun unfold(top: WatchComment) { val branch = TalkBranch(top); branches[top.id] = branch; scope.launch { branch.ask(model.catalog) } }
    var edited by remember(token) { mutableStateOf<WatchComment?>(null) }
    suspend fun post(text: String): Boolean { edited?.let { one -> return model.mine.reword(one, text).also { if (it) { edited = null; model.notice(string(R.string.watch_edited)) } } }; val to = answered; val sent = if (to != null) model.acts.reply(to.first.replyParams ?: return false, text) else model.acts.comment(write ?: return false, text)
        sent.onSuccess { said -> answered = null; if (said != null) { val at = to?.second; mine[at] = if (at == null) listOf(said) + mine[at].orEmpty() else mine[at].orEmpty() + said; if (at != null && at !in branches) (all?.list.orEmpty() + mine[null].orEmpty()).firstOrNull { it.id == at }?.let(::unfold) }; model.notice(string(R.string.watch_posted)); if (to == null) list.scrollToItem(0) }.onFailure { model.notice(it.message.orEmpty()) }; return sent.isSuccess }
    // Looking for a word goes through what is there and a few pages more; further on only when asked.
    var sought by remember(token) { mutableStateOf<String?>(null) }; var pages by remember(from, sought) { mutableIntStateOf(0) }; var far by remember(from, sought) { mutableIntStateOf(LOOKS) }
    val fits = remember(all, sought) { all?.list.orEmpty().filter { it.says(sought.orEmpty()) } }; val rests = !sought.isNullOrBlank() && pages >= far
    LaunchedEffect(list, from, sought, far) { snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 4 } to all?.next }.collect { (near, next) -> if (near && next != null && !asking && failed == null && (sought.isNullOrBlank() || pages < far)) { pages++; ask(next) } } }
    // Read here and not while the list is filled, which would not notice replies that come later.
    val trees = branches.values.associate { branch -> val new = mine[branch.top.id].orEmpty(); val known = new.mapTo(HashSet()) { it.id }
        branch.top.id to hung((branch.all.filter { it.id !in known } + new).filter { it.id !in model.mine.removed }) { it in folded } }
    /** A comment and, while they are open, its replies as a tree whose branches fold. */
    fun LazyListScope.talk(one: WatchComment) {
        val branch = branches[one.id]; val new = mine[one.id].orEmpty(); val rows = trees[one.id].orEmpty()
        item(one.id) { Comment(one, model, nav, one.replies + new.count { it.id !in model.mine.removed }, { answered = one to one.id; edited = null }, { edited = it; answered = null }, open = branch != null) { uiHaptic(); if (branch == null) unfold(one) else branches.remove(one.id) } }
        if (branch == null) return
        items(rows, { "${one.id}>${it.comment.id}" }) { (reply, deep, below) -> val shut = reply.id in folded; val fold = { uiHaptic(); if (shut) folded.remove(reply.id) else folded[reply.id] = true; Unit }
            if (shut) Folded(reply, deep, below, fold) else Comment(reply, model, nav, 0, { answered = it to one.id; edited = null }, { edited = it; answered = null }, deep, onFold = fold) }
        item("${one.id}>tail") { val inset = Modifier.padding(start = WatchLook.edge + WatchLook.avatar + WatchLook.avatarGap)
            if (branch.failed != null) ContentProblem(branch.failed?.message, { scope.launch { branch.ask(model.catalog) } }, inset.padding(end = WatchLook.edge))
            else if (branch.asking) Box(inset.padding(vertical = WatchLook.badgeEdge)) { CircularProgressIndicator(Modifier.size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) }
            else Row(inset, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                if (branch.next != null) TalkWord(string(R.string.watch_more_replies), "watch_more_replies:${one.id}") { scope.launch { branch.ask(model.catalog) } }
                TalkWord(string(R.string.watch_hide_replies), "watch_hide_replies:${one.id}") { branches.remove(one.id) } } }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().then(pulls).padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
            val words = sought; if (words == null) Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Text(string(R.string.watch_comments), color = White, style = WatchLook.heading); val much = all?.count.orEmpty().ifBlank { model.talkOf(token).first }; if (much.isNotBlank()) Text(much, color = WatchLook.dim, style = WatchLook.name) }
            else { val name = string(R.string.watch_find_comments); val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(words, { sought = it }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name }.testTag("watch_talk_field"), textStyle = WatchLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> if (words.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.name, maxLines = 1); field() } }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.watch_find_comments), "watch_talk_find") { sought = if (words == null) "" else null }, contentAlignment = Alignment.Center) { Icon(if (words == null) Icons.Rounded.Search else Icons.Rounded.SearchOff, null, tint = White) }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_talk_close", onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = White) }
        }
        if (sorts.size > 1) { val chosen = sorts.firstOrNull { it.token == from } ?: sorts.firstOrNull { it.selected } ?: sorts.first(); WatchChips(sorts, chosen, "watch_talk_sort", { it.title }) { it.token?.let { t -> from = t } } }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_talk_list"), list, PaddingValues(bottom = WatchLook.under + if (writes) RiffShell.none else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
            val shown = all
            if (shown == null) item("first") { if (failed != null) ContentProblem(failed?.message, { scope.launch { ask(from) } }, Modifier.padding(horizontal = WatchLook.edge)) else WatchRowsWaiting(6) }
            else { val new = mine[null].orEmpty(); val known = new.mapTo(HashSet()) { it.id }; val gone = model.mine.removed; if (sought.isNullOrBlank()) new.forEach { if (it.id !in gone) talk(it) }
                fits.forEach { if (it.id !in known && it.id !in gone) talk(it) }
                if (!sought.isNullOrBlank() && (rests || shown.next == null)) item("found") { Column(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                    Text(string(R.string.watch_found_x, fits.size, shown.list.size), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("watch_talk_found"))
                    if (shown.next != null) PillAction(Icons.Rounded.KeyboardArrowDown, string(R.string.watch_find_further), "watch_find_further") { uiHaptic(); far += LOOKS } } }
                else if (asking && shown.list.isNotEmpty()) item("asking") { Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) } }
                if (failed != null) item("tail") { ContentProblem(failed?.message, { shown.next?.let { next -> scope.launch { ask(next) } } }, Modifier.padding(horizontal = WatchLook.edge)) } }
        }
        if (writes || edited != null) WriteBar(string(if (model.signedIn) R.string.watch_comment_as_you else R.string.watch_sign_in_comment), model.signedIn, "watch_write", answered?.first?.author, { answered = null; edited = null }, edited?.let { it.id to (model.mine.reworded[it.id] ?: it.text) }, { clock((model.playback.currentPositionMs() / 1000).toInt()) }) { post(it) }
    }
}

private const val LOOKS = 10
/** Every word of [sought] is in it, or in who wrote it. */
internal fun WatchComment.says(sought: String): Boolean = sought.split(' ').all { it.isBlank() || text.contains(it, ignoreCase = true) || author.contains(it, ignoreCase = true) }

@Composable private fun TalkWord(words: String, tag: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.gap).testTag(tag), contentAlignment = Alignment.Center) { Text(words, color = WatchLook.accent, style = WatchLook.button) }
/** Where a reply begins: under the words of what it answers, but never so far in that no room is left for its own. */
private fun inset(deep: Int): Dp = WatchLook.edge + if (deep == 0) RiffShell.none else WatchLook.avatar + WatchLook.avatarGap + WatchLook.branch * (minOf(deep, DEEPEST) - 1)
private const val DEEPEST = 4

/** A reply folded to one line, with how many went with it. */
@Composable private fun Folded(reply: WatchComment, deep: Int, below: Int, onUnfold: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(onClickLabel = string(R.string.watch_unfold_reply), role = Role.Button, onClick = onUnfold).padding(start = inset(deep), end = WatchLook.edge).testTag("watch_folded:${reply.id}"), Arrangement.spacedBy(WatchLook.avatarGap), Alignment.CenterVertically) {
    Icon(Icons.Rounded.AddCircleOutline, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon))
    Text(listOf(reply.author, reply.age).filter { it.isNotBlank() }.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    if (below > 0) Text(quantity(R.plurals.watch_n_replies, below), color = WatchLook.accent, style = WatchLook.small, maxLines = 1) }

/** One comment, or one reply [deep] in the tree under it. The line under a reply's face folds it. */
@Composable private fun Comment(comment: WatchComment, model: WatchModel, nav: WatchNav, answers: Int, onReply: (WatchComment) -> Unit, onEdit: (WatchComment) -> Unit, deep: Int = 0, open: Boolean = false, onFold: (() -> Unit)? = null, onReplies: () -> Unit = {}) {
    var whole by remember(comment.id) { mutableStateOf(false) }; var cut by remember(comment.id) { mutableStateOf(false) }; var menu by remember(comment.id) { mutableStateOf(false) }; var sure by remember(comment.id) { mutableStateOf(false) }; val context = LocalContext.current
    val reworded = model.mine.reworded[comment.id]; val text = reworded ?: comment.text; val face = if (deep > 0) WatchLook.menuIcon else WatchLook.avatar
    if (menu) WrittenMenu(comment.author, text, comment.authorId?.let { id -> { model.open = false; nav.open(WatchRoute.Channel(id, comment.author)) } }, if (watchActs && comment.own && comment.editParams != null) ({ onEdit(comment) }) else null, if (watchActs && comment.own && comment.deleteAction != null) ({ sure = true }) else null) { menu = false }
    if (sure) GlassSheet({ sure = false }) { Text(string(R.string.watch_delete_comment_sure), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap)); WatchMenuRow(Icons.Rounded.Delete, string(R.string.delete), "watch_delete_comment") { sure = false; model.mine.remove(comment) }; Box(Modifier.size(WatchLook.gap)) }
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = string(R.string.watch_options), onLongClick = { uiHaptic(HapticCue.Peek); menu = true }) {}.padding(start = inset(deep), end = WatchLook.gap, top = WatchLook.badgeRise).testTag("watch_comment:${comment.id}"), horizontalArrangement = Arrangement.spacedBy(WatchLook.avatarGap)) {
            WatchFace(comment.avatar, comment.author.removePrefix("@"), face, if (comment.authorId == null) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = comment.author, role = Role.Button) { uiHaptic(); model.open = false; nav.open(WatchRoute.Channel(comment.authorId, comment.author)) })
            Column(Modifier.weight(1f).padding(end = WatchLook.gap)) {
                if (comment.pinned) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH)) { Icon(Icons.Rounded.PushPin, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.badgeEdge)); Text(string(R.string.watch_pinned), color = WatchLook.dim, style = WatchLook.small) }
                Text(listOf(comment.author, comment.age).filter { it.isNotBlank() }.joinToString(" · "), color = if (comment.byCreator) WatchLook.accent else WatchLook.dim, style = WatchLook.small)
                Text(remember(comment, reworded) { written(text, if (reworded == null) comment.links else emptyList(), { model.playback.seekTo(it * 1000L) }) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }, color = White, style = WatchLook.body, maxLines = if (whole) Int.MAX_VALUE else COMMENT_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) cut = true }, modifier = Modifier.padding(top = WatchLook.badgePadV))
                if (cut) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); whole = !whole }.testTag("watch_comment_more"), contentAlignment = Alignment.CenterStart) { Text(string(if (whole) R.string.watch_read_less else R.string.watch_read_more), color = WatchLook.dim, style = WatchLook.button) }
                Row(Modifier.heightIn(min = WatchLook.touch), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
                    val liked = model.mine.liked[comment.id] ?: comment.liked; val likes = if (liked && comment.likesOwn.isNotBlank()) comment.likesOwn else comment.likes; val ink = if (liked) WatchLook.accent else WatchLook.dim; val cheer = rememberCheer(comment.id)
                    if (likes.isNotBlank() || watchActs) Row(Modifier.heightIn(min = WatchLook.touch).then(if (!watchActs) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.watch_like), role = Role.Button) { if (!model.signedIn || comment.likeAction == null) model.notice(string(R.string.watch_sign_in_comments)) else { uiHaptic(if (liked) HapticCue.ToggleOff else HapticCue.ToggleOn); if (!liked) cheer.go(); model.mine.like(comment) } }).padding(end = WatchLook.gap).testTag("watch_like:${comment.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
                        Box(Modifier.likeBurst(cheer)) { LikeThumb(liked, cheer, WatchLook.chipEdge, ink, string(R.string.watch_likes)) }; if (likes.isNotBlank()) Text(likes, color = ink, style = WatchLook.small) }
                    if (watchActs && comment.replyParams != null) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onReply(comment) }.padding(horizontal = WatchLook.gap).testTag("watch_reply:${comment.id}"), contentAlignment = Alignment.Center) { Text(string(R.string.watch_reply), color = WatchLook.dim, style = WatchLook.button) }
                    if (comment.hearted) Icon(Icons.Rounded.Favorite, string(R.string.watch_hearted), tint = WatchLook.live, modifier = Modifier.size(WatchLook.chipEdge))
                    if (deep == 0 && answers > 0) Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(onClickLabel = string(if (open) R.string.watch_hide_replies else R.string.watch_show_replies), role = Role.Button, onClick = onReplies)
                        .padding(horizontal = WatchLook.gap).testTag("watch_replies:${comment.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadV)) { Text(quantity(R.plurals.watch_n_replies, answers), color = WatchLook.accent, style = WatchLook.button); Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.card)) }
                }
            }
        }
        // From the face down to where the next one begins: a line, and at its end the sign that folds.
        if (onFold != null) Box(Modifier.matchParentSize().padding(start = inset(deep) - (WatchLook.touch - face) / 2, top = WatchLook.badgeRise + face + WatchLook.badgePadV)) { val said = string(R.string.watch_fold_reply)
            Box(Modifier.width(WatchLook.touch).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onFold).semantics { contentDescription = said }.testTag("watch_fold:${comment.id}").drawBehind { drawLine(Color.White.copy(alpha = .2f), Offset(center.x, 0f), Offset(center.x, size.height - WatchLook.touch.toPx() / 2 - WatchLook.badgeRise.toPx()), WatchLook.thinLine.toPx()) }, contentAlignment = Alignment.BottomCenter) {
                Icon(Icons.Rounded.RemoveCircleOutline, null, tint = WatchLook.dim, modifier = Modifier.padding(bottom = (WatchLook.touch - WatchLook.card) / 2).size(WatchLook.card)) } }
    }
}
private const val COMMENT_LINES = 5
