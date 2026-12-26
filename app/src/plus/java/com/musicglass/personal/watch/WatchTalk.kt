package com.musicglass.personal.watch

import com.musicglass.personal.GlassMotion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.RiffBackHandler
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.quantity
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
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private val TIMES = Regex("(?<![\\d:])(?:\\d{1,2}:)?\\d{1,2}:\\d{2}(?![\\d:])")
/** The times written in a comment, each with its seconds and its place in the text. */
internal fun timesIn(text: String): List<Pair<IntRange, Int>> = TIMES.findAll(text).map { it.range to clockSeconds(it.value) }.toList()

/** A reply among the others: how deep it stands, and how many hang on it. [more] is no reply but the way to more under [comment]. */
internal data class Hung(val comment: WatchComment, val deep: Int, val below: Int, val more: Boolean = false)
/**
 * [replies] as a tree, read from the top down, without what hangs on a [folded] one, and with a way to more under each of
 * [longer]. YouTube says how deep a reply stands, and sends them in order: each answers the last one before it that stands
 * higher. Where it says 1 for all, whoever a reply names at its start is the one it answers, if they wrote before it.
 */
internal fun hung(replies: List<WatchComment>, longer: Set<String> = emptySet(), folded: (String) -> Boolean = { false }): List<Hung> {
    val under = HashMap<String?, MutableList<WatchComment>>(); val told = replies.any { it.level > 1 }
    replies.forEachIndexed { i, one -> val before = replies.subList(0, i)
        val parent = if (told) (if (one.level <= 1) null else before.lastOrNull { it.level < one.level }) else NAMED.find(one.text)?.value?.let { name -> before.lastOrNull { it.author.equals(name, ignoreCase = true) } }
        under.getOrPut(parent?.id) { ArrayList() } += one }
    fun count(id: String): Int = under[id].orEmpty().sumOf { 1 + count(it.id) }
    return buildList { fun walk(id: String?, deep: Int) { under[id].orEmpty().forEach { one -> add(Hung(one, deep, count(one.id))); if (!folded(one.id)) { walk(one.id, deep + 1); if (one.id in longer) add(Hung(one, deep + 1, 0, more = true)) } } }; walk(null, 1) }
}
private val NAMED = Regex("(?<=^[\\u200b-\\u200f\\u2066-\\u2069\\s]{0,4})@[\\w.·-]+")
/**
 * Which lines go on past the lower edge of each row, as bits: bit 0 the line under the comment itself, bit 1 the one under
 * a reply to it, and so on. [depths] is how deep each row stands; after them comes one more at depth 1.
 */
internal fun rails(depths: List<Int>): List<Int> { val out = IntArray(depths.size); var open = 1
    for (i in depths.indices.reversed()) { val deep = depths[i]; out[i] = open; open = (open and ((1 shl deep) - 1)) or (1 shl (deep - 1)) }
    return out.asList() }
/** The replies to one comment while they are shown under it, those of the replies among them. */
@Stable internal class TalkBranch(val top: WatchComment, given: List<WatchComment> = emptyList()) {
    var all by mutableStateOf(given); var next by mutableStateOf(top.repliesToken); var asking by mutableStateOf(false); var failed by mutableStateOf<Throwable?>(null)
    /** What brings more under a reply, by that reply; and the one that is being asked for. */
    val longer = mutableStateMapOf<String, String>(); var askingUnder by mutableStateOf<String?>(null)
    init { learn(given) }
    private fun learn(more: List<WatchComment>) = more.forEach { one -> one.repliesToken?.let { longer[one.id] = it } }
    suspend fun ask(catalog: WatchCatalog) { val token = next ?: return; if (asking) return; asking = true; failed = null
        try { catalog.comments(token).onSuccess { more -> val known = all.mapTo(HashSet()) { it.id }; val new = more.list.filter { it.id != top.id && known.add(it.id) }; learn(new); all = all + new; next = more.next?.takeIf { it != token } }.onFailure { failed = it } } finally { asking = false } }
    suspend fun askUnder(catalog: WatchCatalog, parent: WatchComment): Result<Unit> { val token = longer[parent.id] ?: return Result.success(Unit); if (askingUnder != null) return Result.success(Unit); askingUnder = parent.id
        try { return catalog.comments(token).map { more -> val known = all.mapTo(HashSet()) { it.id }; val new = more.list.filter { it.id != top.id && known.add(it.id) }; learn(new); put(parent.id, new); val on = more.next?.takeIf { it != token }; if (on == null) longer.remove(parent.id) else longer[parent.id] = on } } finally { askingUnder = null } }
    /** [new] behind everything that already hangs on [parent]. */
    fun put(parent: String, new: List<WatchComment>) { val at = all.indexOfFirst { it.id == parent }; if (at < 0) { all = all + new; return }
        val end = (at + 1..all.lastIndex).firstOrNull { all[it].level <= all[at].level } ?: all.size; all = all.subList(0, end) + new + all.subList(end, all.size) }
}

/** One of the lists beside each other: comments in an order of theirs, or one of [TalkPart]'s others. */
private data class TalkPage(val part: TalkPart, val title: String, val token: String? = null)

/**
 * The comments, over the page while the video plays on. Beside them, a swipe or a tap on their names away, lie the newest
 * ones, the topics YouTube's AI found in them, and the hype of the video; which of these there are, [about] and the comments tell. [maker] is the face of whoever they are
 * written to, for where [about] does not say.
 */
@Composable internal fun WatchTalk(token: String, model: WatchModel, nav: WatchNav, pulls: Modifier, about: WatchDetails? = null, start: TalkPart = TalkPart.Comments, counts: Boolean = false, maker: WatchChannel? = null, onClose: () -> Unit) { val face = about?.channel ?: about?.video?.let { video -> video.channelId?.let { WatchChannel(it, video.channel, video.avatar) } } ?: maker
    var sorts by remember(token) { mutableStateOf(model.talkOf(token).second) }; var sought by remember(token) { mutableStateOf<String?>(null) }; var count by remember(token) { mutableStateOf(model.firstTalk[token]?.count.orEmpty().ifBlank { model.talkOf(token).first }) }
    LaunchedEffect(token, about) { if (about != null) model.learnTopics(token, about) }
    val topics = model.topicsOf(token); val hypes = about != null && (about.hype.isNotBlank() || model.hypes.of(about.video.id) != null); val names = listOf(string(R.string.watch_comments), string(R.string.watch_talk_topics), string(R.string.watch_hype), string(R.string.watch_talk_timed)); val timed = about != null && hasMoments(about) && model.shortTalk == null
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.talk.voice.stop(resumes = false) }; DisposableEffect(model) { onDispose { model.talk.voice.stop() } }
    val pages = remember(sorts, topics, hypes, timed, token) { val chosen = sorts.firstOrNull { it.selected } ?: sorts.firstOrNull(); buildList {
        add(TalkPage(TalkPart.Comments, chosen?.title ?: names[0], token)); if (topics.isNotEmpty()) add(TalkPage(TalkPart.Topics, names[1])); if (timed) add(TalkPage(TalkPart.Timed, names[3], token))
        sorts.forEach { if (it !== chosen && it.token != null) add(TalkPage(TalkPart.Comments, it.title, it.token)) }; if (hypes) add(TalkPage(TalkPart.Hype, names[2])) } }
    val pager = rememberPagerState { pages.size }; val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; var began by remember(token) { mutableStateOf(start == TalkPart.Comments) }
    LaunchedEffect(pages, began) { if (!began) { val at = pages.indexOfFirst { it.part == start }; if (at >= 0) { pager.scrollToPage(at); began = true } } }
    val here = pages.getOrElse(pager.targetPage) { pages.first() }; LaunchedEffect(here.part) { if (here.part != TalkPart.Comments) sought = null }
    var onlyMaker by remember(token) { mutableStateOf(false) }; var topic by remember(token) { mutableStateOf<CommentTopic?>(null) }; var reads by remember(token) { mutableStateOf(false) }; val goes = remember(token) { object : NestedScrollConnection { override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (consumed.y < -2f) reads = true else if (consumed.y > 2f) reads = false; return Offset.Zero } } }; LaunchedEffect(pager.currentPage) { reads = false }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().then(pulls).comesIn(sought != null).padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
            val words = sought; if (words == null) Row(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Text(string(R.string.watch_comments), color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading(); if (count.isNotBlank()) stateDescription = count }); if (counts && count.isNotBlank()) Text(count, color = WatchLook.dim, style = WatchLook.name) }
            else { val name = string(R.string.watch_find_comments); val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(words, { sought = it }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name }.testTag("watch_talk_field"), textStyle = WatchLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> if (words.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.name, maxLines = 1); field() } }
            if (here.part == TalkPart.Comments) Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.watch_find_comments), "watch_talk_find") { sought = if (words == null) "" else null }, contentAlignment = Alignment.Center) { Icon(if (words == null) WatchSigns.SeekTalk else WatchSigns.Close, null, tint = White) }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_talk_close", onClose), contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = White) }
        }
        // Reading on puts the orders away, coming back brings them.
        if (here.part == TalkPart.Comments && !reads) MakerChip(onlyMaker) { onlyMaker = it }
        AnimatedVisibility(pages.size > 1 && !reads, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) + expandVertically(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) + shrinkVertically(GlassMotion.exit(GlassMotion.selectionMs, motion))) { WatchChips(pages, here, "watch_talk_sort", { if (it.part == TalkPart.Topics) "✨ ${it.title}" else it.title }) { one -> val at = pages.indexOf(one); scope.launch { pager.animateScrollToPage(at) } } }
        WatchHairline()
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f).nestedScroll(goes).testTag("watch_talk_pages"), key = { at -> pages.getOrNull(at)?.let { "${it.part}:${it.token}" } ?: at }) { at -> val page = pages.getOrNull(at) ?: return@HorizontalPager; when (page.part) {
            TalkPart.Comments -> TalkList(page.token ?: token, model, nav, sought, token, face, maker = onlyMaker) { more -> if (more.sorts.isNotEmpty() && sorts.isEmpty()) sorts = more.sorts; if (more.count.isNotBlank()) count = more.count }
            TalkPart.Topics -> Box(Modifier.fillMaxSize().comesIn(topic, if (topic == null) 0 else 1)) { val one = topic; if (one == null) TopicsPage(topics) { topic = it } else { RiffBackHandler(true, LocalMotionPolicy.current.reduced) { topic = null }
                Column(Modifier.fillMaxSize()) { Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(onClickLabel = string(R.string.watch_topics_back), role = Role.Button) { uiHaptic(); topic = null }.padding(horizontal = WatchLook.edge).testTag("watch_topic_back"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Icon(WatchSigns.Back, null, tint = White, modifier = Modifier.size(WatchLook.roundIcon)); Text(one.title, color = White, style = WatchLook.name) }
                    TalkList(one.token, model, nav, null, token, face, writes = false) {} } } }
            TalkPart.Timed -> about?.let { TimedPage(token, it.video.id, model) { one -> Comment(one, model, nav, face, 0, {}, {}) } }
            TalkPart.Hype -> about?.let { HypePage(it, model) { one -> model.play(one) } } } }
    }
}

/** One list of comments. [from] opens it, [home] is what the comments of the video opened with, and [onFirst] hears what its first answer says of them all. A time in a comment is blue and moves the video there. */
@Composable private fun TalkList(from: String, model: WatchModel, nav: WatchNav, sought: String?, home: String, face: WatchChannel?, writes: Boolean = true, maker: Boolean = false, onFirst: (WatchComments) -> Unit) {
    val onlyMaker = maker
    val scope = rememberCoroutineScope(); val token = from; val mayWrite = writes
    var all by remember(from) { mutableStateOf(model.firstTalk[from]) }; val told by rememberUpdatedState(onFirst)
    var failed by remember(from) { mutableStateOf<Throwable?>(null) }; var asking by remember(from) { mutableStateOf(false) }
    suspend fun ask(what: String) { asking = true; failed = null; model.catalog.comments(what).onSuccess { more -> if (all == null) told(more)
        all = all?.let { old -> val known = old.list.mapTo(HashSet()) { it.id }; old.copy(list = old.list + more.list.filter { known.add(it.id) }, next = more.next.takeIf { it != what }) } ?: more }.onFailure { failed = it }; asking = false }
    LaunchedEffect(from) { all?.let { told(it) } ?: ask(from) }
    val list = rememberLazyListState()
    // Their own comment has their face too, where nobody else knew it.
    val maker = remember(all, face) { if (face?.avatar != null) face else all?.list?.firstOrNull { it.byCreator && it.authorId != null }?.let { WatchChannel(it.authorId!!, it.author, it.avatar) } ?: face }
    // What was written just now, by the comment it answers; null for a new one. YouTube's own pages bring it later.
    var write by remember(token) { mutableStateOf(model.firstTalk[home]?.write) }; all?.write?.let { if (write == null) SideEffect { write = it } }
    var answered by remember(token) { mutableStateOf<Pair<WatchComment, String>?>(null) }; val mine = remember(token) { mutableStateMapOf<String?, List<WatchComment>>() }; val writes = mayWrite && watchActs && all != null && (write != null || !model.signedIn)
    // What is open under the comments, and which replies are folded to a line.
    val branches = remember(token) { mutableStateMapOf<String, TalkBranch>() }; val folded = remember(token) { mutableStateMapOf<String, Boolean>() }
    fun unfold(top: WatchComment) { val from = all?.list.orEmpty(); val at = from.indexOfFirst { it.id == top.id }; val branch = TalkBranch(top, if (at < 0) emptyList() else from.drop(at + 1).takeWhile { it.level > 0 }); branches[top.id] = branch; scope.launch { branch.ask(model.catalog) } }
    var edited by remember(token) { mutableStateOf<WatchComment?>(null) }
    // Replies that came along with a comment stand open under it at once.
    val seen = remember(token) { HashSet<String>() }; LaunchedEffect(all) { val from = all?.list.orEmpty(); from.forEachIndexed { i, one -> if (one.level == 0 && from.getOrNull(i + 1)?.let { it.level > 0 } == true && seen.add(one.id) && one.id !in branches) branches[one.id] = TalkBranch(one, from.drop(i + 1).takeWhile { it.level > 0 }) } }
    suspend fun post(text: String): Boolean { edited?.let { one -> return model.mine.reword(one, text).also { if (it) { edited = null; model.notice(string(R.string.watch_edited)) } } }; val to = answered; val sent = if (to != null) model.acts.reply(to.first.replyParams ?: return false, text) else model.acts.comment(write ?: return false, text)
        sent.onSuccess { said -> answered = null; if (said != null && to != null && to.first.level > 0) branches[to.second]?.put(to.first.id, listOf(said.copy(level = to.first.level + 1))) else if (said != null) { val at = to?.second; mine[at] = if (at == null) listOf(said) + mine[at].orEmpty() else mine[at].orEmpty() + said; if (at != null && at !in branches) (all?.list.orEmpty() + mine[null].orEmpty()).firstOrNull { it.id == at }?.let(::unfold) }; model.notice(string(R.string.watch_posted)); if (to == null) list.scrollToItem(0) }.onFailure { model.notice(it.message.orEmpty()) }; return sent.isSuccess }
    // Looking for a word goes through what is there and a few pages more; further on only when asked.
    var pages by remember(from, sought, onlyMaker) { mutableIntStateOf(0) }; var far by remember(from, sought, onlyMaker) { mutableIntStateOf(LOOKS) }
    val without = if (model.choices.on(WatchSwitch.WordsInTalk)) model.choices.hiddenWords else emptyList(); val fits = remember(all, sought, without, onlyMaker) { all?.list.orEmpty().filter { it.level == 0 && (!onlyMaker || it.fromMaker()) && it.says(sought.orEmpty()) && !it.names(without) } }; val seeks = onlyMaker || !sought.isNullOrBlank(); val rests = seeks && pages >= far
    LaunchedEffect(list, from, sought, far, onlyMaker) { snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 4 } to all?.next }.collect { (near, next) -> if (near && next != null && !asking && failed == null && (!seeks || pages < far)) { pages++; ask(next) } } }
    // Read here and not while the list is filled, which would not notice replies that come later.
    val trees = branches.values.associate { branch -> val new = mine[branch.top.id].orEmpty(); val known = new.mapTo(HashSet()) { it.id }
        branch.top.id to hung((branch.all.filter { it.id !in known && !it.names(without) && (!onlyMaker || it.byCreator) } + new).filter { it.id !in model.mine.removed }, branch.longer.keys.toSet()) { it in folded }.let { rows -> rows.zip(rails(rows.map { minOf(it.deep, DEEPEST) })) } }
    /** A comment and, while they are open, its replies as a tree whose branches fold. */
    fun LazyListScope.talk(one: WatchComment) {
        val branch = branches[one.id]; val new = mine[one.id].orEmpty(); val rows = trees[one.id].orEmpty()
        item(one.id) { if (onlyMaker && one.makerSaid && branch == null) LaunchedEffect(one.id) { unfold(one) }; Box(arrives()) { Comment(one, model, nav, maker, one.replies + new.count { it.id !in model.mine.removed }, { answered = one to one.id; edited = null }, { edited = it; answered = null }, open = branch != null) { uiHaptic(); if (branch == null) unfold(one) else branches.remove(one.id) } } }
        if (branch == null) return
        items(rows, { (row, _) -> "${one.id}>${row.comment.id}${if (row.more) ">more" else ""}" }) { (row, on) -> val reply = row.comment; val shut = reply.id in folded; val fold = { uiHaptic(); if (shut) folded.remove(reply.id) else folded[reply.id] = true; Unit }
            Box(arrives()) { if (row.more) MoreUnder(reply, row.deep, on, branch.askingUnder == reply.id) { scope.launch { branch.askUnder(model.catalog, reply).onFailure { model.notice(it.message.orEmpty()) } } }
            else if (shut) Folded(reply, row.deep, on, row.below, fold) else Comment(reply, model, nav, maker, 0, { answered = it to one.id; edited = null }, { edited = it; answered = null }, row.deep, on, onFold = fold) } }
        item("${one.id}>tail") { if (branch.asking && rows.isEmpty()) TalkWaiting(one.replies.coerceIn(1, 3), 1) else Box(Modifier.fillMaxWidth().joined(1, 0, WatchLook.touch / 2).padding(start = inset(1), end = WatchLook.edge)) {
            if (branch.failed != null) ContentProblem(branch.failed?.message, { scope.launch { branch.ask(model.catalog) } })
            else if (branch.asking) Box(Modifier.heightIn(min = WatchLook.touch), contentAlignment = Alignment.CenterStart) { CircularProgressIndicator(Modifier.size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) }
            else Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                if (branch.next != null) TalkWord(string(R.string.watch_more_replies), "watch_more_replies:${one.id}") { scope.launch { branch.ask(model.catalog) } }
                TalkWord(string(R.string.watch_hide_replies), "watch_hide_replies:${one.id}", more = false) { branches.remove(one.id) } } } }
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_talk_list"), list, PaddingValues(bottom = WatchLook.under + if (writes) RiffShell.none else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
            val shown = all
            if (shown == null) item("first") { if (failed != null) ContentProblem(failed?.message, { scope.launch { ask(from) } }, Modifier.padding(horizontal = WatchLook.edge)) else TalkWaiting(6) }
            else { val new = mine[null].orEmpty(); val known = new.mapTo(HashSet()) { it.id }; val gone = model.mine.removed; if (!seeks) new.forEach { if (it.id !in gone) talk(it) }
                fits.forEach { if (it.id !in known && it.id !in gone) talk(it) }
                if (seeks && (rests || shown.next == null)) item("found") { Column(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                    Text(string(R.string.watch_found_x, fits.size, shown.list.size), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("watch_talk_found"))
                    if (shown.next != null) PillAction(WatchSigns.Down, string(R.string.watch_find_further), "watch_find_further") { uiHaptic(); far += LOOKS } } }
                else if (asking && shown.list.isNotEmpty()) item("asking") { Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) } }
                if (failed != null) item("tail") { ContentProblem(failed?.message, { shown.next?.let { next -> scope.launch { ask(next) } } }, Modifier.padding(horizontal = WatchLook.edge)) } }
        }
        if (writes || edited != null) WriteBar(string(if (model.signedIn) R.string.watch_comment_as_you else R.string.watch_sign_in_comment), model.signedIn, "watch_write", answered?.first?.author, { answered = null; edited = null }, edited?.let { it.id to (model.mine.reworded[it.id] ?: it.text) }, { clock((model.playback.currentPositionMs() / 1000).toInt()) }) { post(it) }
    }
}

private const val LOOKS = 10
/** Every word of [sought] is in it, or in who wrote it. */
internal fun WatchComment.says(sought: String): Boolean = sought.split(' ').all { it.isBlank() || text.contains(it, ignoreCase = true) || author.contains(it, ignoreCase = true) }

@Composable private fun TalkWord(words: String, tag: String, more: Boolean = true, onClick: () -> Unit) = Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.gap).testTag(tag), contentAlignment = Alignment.Center) { Row(verticalAlignment = Alignment.CenterVertically) { Text(words, color = White, style = WatchLook.button); if (more) Icon(WatchSigns.Down, null, tint = White, modifier = Modifier.size(WatchLook.card)) } }
/** Where a comment's face begins: a reply's under the words of what it answers, but never so far in that no room is left for its own. */
private fun inset(deep: Int): Dp = if (deep == 0) WatchLook.edge else WatchLook.edge + WatchLook.talkFace + WatchLook.talkGap + (WatchLook.replyFace + WatchLook.replyGap) * (minOf(deep, DEEPEST) - 1)
private fun face(deep: Int): Dp = if (deep == 0) WatchLook.talkFace else WatchLook.replyFace
/** As deep as YouTube goes in; what stands deeper lies under its parent's own answers. */
private const val DEEPEST = 3

/**
 * The lines that join a reply to what it answers: a bend to its face, [at] below the upper edge; the lines of those above
 * it that go on ([on], see [rails]); and its own, down from its face, when something hangs on it.
 */
private fun Modifier.joined(depth: Int, on: Int, at: Dp): Modifier = drawBehind { val deep = minOf(depth, DEEPEST); val ink = Color.White.copy(alpha = .24f); val thick = WatchLook.thinLine.toPx()
    fun x(column: Int) = (inset(column) + face(column) / 2).toPx()
    scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
        for (column in 0 until deep) if (on shr column and 1 == 1) drawLine(ink, Offset(x(column), 0f), Offset(x(column), size.height), thick)
        if (deep > 0) { val from = x(deep - 1); val bend = WatchLook.talkBend.toPx(); val y = at.toPx(); drawPath(Path().apply { moveTo(from, 0f); lineTo(from, y - bend); quadraticTo(from, y, from + bend, y); lineTo(inset(deep).toPx() - WatchLook.headingTop.toPx() / 2, y) }, ink, style = Stroke(thick)) }
        if (on shr deep and 1 == 1) drawLine(ink, Offset(x(deep), at.toPx() + face(deep).toPx() / 2 + WatchLook.badgePadH.toPx()), Offset(x(deep), size.height), thick) } }

/** The way to more answers of one reply, where they will stand. */
@Composable private fun MoreUnder(parent: WatchComment, deep: Int, on: Int, asking: Boolean, onMore: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).joined(deep, on, WatchLook.touch / 2).padding(start = inset(deep)), contentAlignment = Alignment.CenterStart) {
    if (asking) CircularProgressIndicator(Modifier.size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) else TalkWord(string(R.string.watch_more_replies), "watch_more_under:${parent.id}", onClick = onMore) }

/** A reply folded to one line, with how many went with it. */
@Composable private fun Folded(reply: WatchComment, deep: Int, on: Int, below: Int, onUnfold: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).joined(deep, on, WatchLook.touch / 2).clickable(onClickLabel = string(R.string.watch_unfold_reply), role = Role.Button, onClick = onUnfold).padding(start = inset(deep), end = WatchLook.edge).testTag("watch_folded:${reply.id}"), Arrangement.spacedBy(WatchLook.replyGap), Alignment.CenterVertically) {
    WatchFace(reply.avatar, reply.author.removePrefix("@"), WatchLook.replyFace, Modifier.toChannel(reply.authorId, reply.author))
    TalkName(reply, WatchLook.dim, Modifier.weight(1f, fill = false))
    if (below > 0) Text(quantity(R.plurals.watch_n_replies, below), color = White, style = WatchLook.small, maxLines = 1) }

/** What people wrote, before it comes: their faces, their names and a few lines each, as flat bars. [deep] is 1 for replies, which hang on their comment. */
@Composable internal fun TalkWaiting(rows: Int, deep: Int = 0) { val pulse = rememberTalkPulse(); val face = face(deep)
    Column(Modifier.fillMaxWidth().testTag("watch_waiting").clearAndSetSemantics { contentDescription = string(R.string.watch_loading_talk); liveRegion = LiveRegionMode.Polite }) {
        repeat(rows) { at -> Row(Modifier.fillMaxWidth().joined(deep, if (deep > 0 && at < rows - 1) 1 else 0, WatchLook.badgeRise + face / 2).padding(start = inset(deep), end = WatchLook.edge, top = WatchLook.badgeRise, bottom = WatchLook.badgeRise), Arrangement.spacedBy(if (deep == 0) WatchLook.talkGap else WatchLook.replyGap)) {
            Box(Modifier.size(face).graphicsLayer { alpha = pulse.value }.background(WatchLook.soft, CircleShape))
            Column(Modifier.weight(1f).padding(top = WatchLook.badgePadV), Arrangement.spacedBy(WatchLook.gap)) { TalkBar(pulse, .3f); TalkBar(pulse, .94f, WatchLook.barHigh); if (at % 2 == 0) TalkBar(pulse, .86f, WatchLook.barHigh); TalkBar(pulse, if (at % 2 == 0) .48f else .64f, WatchLook.barHigh) } } } }
}

/**
 * One comment, or one reply [deep] in the tree under it, as YouTube's app shows them. The line under its face folds what hangs
 * on it. Two taps like it, and never take a like back; three open its replies, and then nothing is liked.
 */
@Composable private fun Comment(comment: WatchComment, model: WatchModel, nav: WatchNav, maker: WatchChannel?, answers: Int, onReply: (WatchComment) -> Unit, onEdit: (WatchComment) -> Unit, deep: Int = 0, on: Int = 0, open: Boolean = false, onFold: (() -> Unit)? = null, onReplies: () -> Unit = {}) {
    var whole by remember(comment.id) { mutableStateOf(false) }; var cut by remember(comment.id) { mutableStateOf(false) }; var menu by remember(comment.id) { mutableStateOf(false) }; var sure by remember(comment.id) { mutableStateOf(false) }; val context = LocalContext.current; val door = LocalChannelDoor.current
    val reworded = model.mine.reworded[comment.id]; val text = reworded ?: comment.text; val translated = model.talk.turnedOf(comment.id, text); var turning by remember(comment.id) { mutableStateOf(false) }; val scope = rememberCoroutineScope()
    fun turn() { if (!turning) { turning = true; scope.launch { try { model.turns(comment.id, text, comment.extra.translate, context) } finally { turning = false } } } }
    val links = remember(comment, reworded, translated) { if (reworded != null) emptyList() else if (translated == null) comment.links else linksAfter(text, comment.links, translated) }; val face = face(deep); val lines = if (deep == 0) { if (open) 1 else 0 } else on; val hangs = lines shr minOf(deep, DEEPEST) and 1 == 1
    // The second tap shows the like at once. It goes out when no third one came, for it stands under the user's name.
    val was = model.mine.liked[comment.id] ?: comment.liked; var soon by remember(comment.id) { mutableStateOf(false) }; val mayLike = model.signedIn && comment.likeAction != null; val cheer = rememberCheer(comment.id)
    fun like() { soon = false; if (!watchActs || comment.moment != null) return; if (!mayLike) model.notice(string(R.string.watch_sign_in_comments)) else if (!(model.mine.liked[comment.id] ?: comment.liked)) model.mine.like(comment) }
    val taps = Modifier.countsTaps(comment.id, { if (watchActs && mayLike) { if (!was) { soon = true; uiHaptic(HapticCue.ToggleOn) }; cheer.go() } }, { like() }) { if (deep == 0 && answers > 0 && !open) { soon = false; onReplies() } else like() }
    RemembersOwn(comment, text, model)
    if (menu) WrittenMenu(comment.author, translated ?: text, comment.authorId?.let { id -> { door?.open(id, comment.author) } }, if (watchActs && comment.own && comment.editParams != null) ({ onEdit(comment) }) else null, if (watchActs && comment.own && comment.deleteAction != null) ({ sure = true }) else null, if (watchActs && !comment.own) ({ model.report(comment) }) else null, ::turn, translated != null, more = { close -> SaidRow(comment, text, model, close) }) { menu = false }
    if (sure) WatchPanel({ sure = false }) { Text(string(R.string.watch_delete_comment_sure), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap)); WatchMenuRow(WatchSigns.Bin, string(R.string.delete), "watch_delete_comment") { sure = false; model.unsaid(comment.id); model.mine.remove(comment) }; Box(Modifier.size(WatchLook.gap)) }
    Box(Modifier.fillMaxWidth().joined(deep, lines, WatchLook.badgeRise + face / 2)) {
        Row(Modifier.fillMaxWidth().combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = string(R.string.watch_options), onLongClick = { uiHaptic(HapticCue.Peek); menu = true }) {}.then(taps).padding(start = inset(deep), top = WatchLook.badgeRise).testTag("watch_comment:${comment.id}"), horizontalArrangement = Arrangement.spacedBy(if (deep == 0) WatchLook.talkGap else WatchLook.replyGap)) {
            WatchFace(comment.avatar, comment.author.removePrefix("@"), face, Modifier.toChannel(comment.authorId, comment.author))
            Column(Modifier.weight(1f)) {
                if (comment.pinned) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH)) { Icon(WatchSigns.Pin, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.badgeEdge)); Text(string(R.string.watch_pinned), color = WatchLook.dim, style = WatchLook.small) }
                TalkName(comment, if (comment.byCreator) WatchLook.accent else WatchLook.dim, Modifier.padding(end = WatchLook.touch))
                if (comment.moment != null) MomentChip(comment.moment) { model.playback.seekTo(it * 1000L) }
                if (text.isNotBlank()) Text(remember(comment, reworded, translated) { written(translated ?: text, links, { model.playback.seekTo(it * 1000L) }) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }, color = White, style = WatchLook.talk, maxLines = if (whole) Int.MAX_VALUE else COMMENT_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) cut = true }, modifier = Modifier.padding(top = WatchLook.badgePadV, end = WatchLook.edge))
                if (cut) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); whole = !whole }.testTag("watch_comment_more"), contentAlignment = Alignment.CenterStart) { Text(string(if (whole) R.string.watch_read_less else R.string.watch_read_more), color = WatchLook.dim, style = WatchLook.button) }
                if (comment.extra.translate != null && model.signedIn && watchActs) TheirTranslateLine(translated != null, turning, ::turn) else TranslateLine(text, translated != null, ::turn)
                TalkExtras(comment, model)
                if (comment.moment != null) { if (comment.likes.isNotBlank() || comment.hearted) Row(Modifier.padding(top = WatchLook.headingTop, bottom = WatchLook.badgeRise), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) { if (comment.likes.isNotBlank()) { Icon(WatchSigns.Like, string(R.string.watch_likes), tint = WatchLook.dim, modifier = Modifier.size(WatchLook.inset)); Text(comment.likes, color = WatchLook.dim, style = WatchLook.small) }; if (comment.hearted) HeartedBy(maker, comment, Modifier) } }
                else Row(Modifier.heightIn(min = WatchLook.touch), verticalAlignment = Alignment.CenterVertically) {
                    val liked = was || soon; val likes = if (liked && comment.likesOwn.isNotBlank()) comment.likesOwn else comment.likes
                    if (likes.isNotBlank() || watchActs) Row(Modifier.heightIn(min = WatchLook.touch).then(if (!watchActs) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.watch_like), role = Role.Button) { if (!mayLike) model.notice(string(R.string.watch_sign_in_comments)) else { uiHaptic(if (was) HapticCue.ToggleOff else HapticCue.ToggleOn); if (!was) cheer.go(); model.mine.like(comment) } }).padding(end = WatchLook.badgeEdge).testTag("watch_like:${comment.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
                        Box(Modifier.likeBurst(cheer)) { LikeThumb(liked, cheer, WatchLook.card, White, string(R.string.watch_likes)) }; if (likes.isNotBlank()) Text(likes, color = White.copy(alpha = .86f), style = WatchLook.small) }
                    if (watchActs) { val down = model.mine.disliked[comment.id] ?: comment.disliked
                        Mark(if (down) WatchSigns.Disliked else WatchSigns.Dislike, string(R.string.watch_dislike), "watch_dislike:${comment.id}") { if (!model.signedIn || comment.dislikeAction == null) model.notice(string(R.string.watch_sign_in_comments)) else { uiHaptic(if (down) HapticCue.ToggleOff else HapticCue.ToggleOn); model.mine.dislike(comment) } }
                        Mark(WatchSigns.Talk, string(R.string.watch_reply), "watch_reply:${comment.id}") { if (comment.replyParams == null) model.notice(string(R.string.watch_sign_in_comments)) else { uiHaptic(); onReply(comment) } } }
                    if (comment.hearted) HeartedBy(maker, comment, Modifier.padding(start = WatchLook.gap))
                }
                if (deep == 0 && answers > 0 && !open) Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(onClickLabel = string(R.string.watch_show_replies), role = Role.Button, onClick = onReplies).padding(end = WatchLook.gap).testTag("watch_replies:${comment.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadV)) { Text(quantity(R.plurals.watch_n_replies, answers), color = White, style = WatchLook.button); Icon(WatchSigns.Down, null, tint = White, modifier = Modifier.size(WatchLook.card)) }
            }
        }
        Box(Modifier.align(Alignment.TopEnd).size(WatchLook.touch).clickableRound(string(R.string.watch_options), "watch_comment_menu:${comment.id}") { menu = true }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Dots, null, tint = White, modifier = Modifier.size(WatchLook.card)) }
        // The line under its face, as wide as a finger.
        val folds = if (deep == 0) onReplies else onFold
        if (hangs && folds != null) Box(Modifier.matchParentSize().padding(top = WatchLook.badgeRise + face + WatchLook.badgePadV)) { val said = string(R.string.watch_fold_reply)
            Box(Modifier.offset(x = inset(deep) + face / 2 - WatchLook.round / 2).width(WatchLook.round).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = folds).semantics { contentDescription = said }.testTag("watch_fold:${comment.id}")) }
    }
}
@Composable private fun Mark(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, tag: String, onClick: () -> Unit) = Box(Modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, name, tint = White, modifier = Modifier.size(WatchLook.card)) }
private const val COMMENT_LINES = 4

/** Whether a comment, or who wrote it, has one of the words that the user does not want to see. */
internal fun WatchComment.names(words: List<String>): Boolean = words.any { text.contains(it, ignoreCase = true) || author.contains(it, ignoreCase = true) }
