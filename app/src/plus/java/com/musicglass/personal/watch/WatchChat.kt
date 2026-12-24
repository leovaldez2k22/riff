package com.musicglass.personal.watch

import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.navigationBarsPadding
import com.musicglass.personal.GlassRole
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.RiffShell
import com.musicglass.personal.blockTouchesBelow
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** A piece of a message: words, or a picture of the channel's own with its name. */
@Immutable internal data class ChatPiece(val text: String, val picture: String? = null)
@Immutable internal data class ChatLine(val id: String, val author: String, val authorId: String?, val avatar: String?, val pieces: List<ChatPiece>, val owner: Boolean = false, val moderator: Boolean = false, val member: Boolean = false,
    /** "€5.00": paid to stand out. */
    val paid: String = "") { val words get() = pieces.joinToString("") { it.text } }
/** What one answer brings: new lines, the ids that were taken back, and when to ask for more. */
internal data class ChatPart(val lines: List<ChatLine>, val gone: Set<String>, val next: String?, val waitMs: Long, val sorts: List<WatchTopic> = emptyList(), val pinned: ChatLine? = null, val write: String? = null,
    /** Why this account may not write: members only, for one. */
    val shut: String = "")

internal fun readChat(root: JsonElement?): ChatPart? {
    val chat = root.at("continuationContents", "liveChatContinuation") ?: return null
    val gone = HashSet<String>(); val lines = ArrayList<ChatLine>(); var pinned: ChatLine? = null
    chat["actions"].list.forEach { action ->
        action["addChatItemAction"]["item"]?.let(::readLine)?.let(lines::add); action["addBannerToLiveChatCommand"]?.let { pinned = readLine(it) }
        listOf("markChatItemAsDeletedAction", "removeChatItemAction").forEach { name -> action[name]["targetItemId"].string?.let(gone::add) }
        action["markChatItemsByAuthorAsDeletedAction"]["externalChannelId"].string?.let(gone::add)
    }
    val more = chat["continuations"].list.firstNotNullOfOrNull { it["invalidationContinuationData"] ?: it["timedContinuationData"] ?: it["reloadContinuationData"] }
    val sorts = chat["header"].first("sortFilterSubMenuRenderer")["subMenuItems"].list.mapNotNull { item -> item.first("continuation")?.let { it["reloadContinuationData"]["continuation"].string ?: it.string }?.let { WatchTopic(words(item["title"]), it, item["selected"].string == "true") } }
    return ChatPart(lines.filter { it.id !in gone && it.authorId !in gone }, gone, more["continuation"].string, (more["timeoutMs"].string?.toLongOrNull() ?: CHAT_WAIT_MS).coerceIn(CHAT_SOONEST_MS, CHAT_WAIT_MS), sorts, pinned, chat["actionPanel"].first("sendLiveChatMessageEndpoint")["params"].string,
        words(chat["actionPanel"].first("liveChatRestrictedParticipationRenderer")["message"]))
}
internal fun readLine(node: JsonElement): ChatLine? {
    val paid = node.first("liveChatPaidMessageRenderer"); val line = node.first("liveChatTextMessageRenderer") ?: paid ?: return null
    val pieces = line["message"]["runs"].list.mapNotNull { run -> run["text"].string?.let { ChatPiece(it) } ?: run["emoji"]?.let { emoji ->
        // An ordinary emoji is its own character; only a channel's own needs its picture.
        if (emoji["isCustomEmoji"].string == "true") ChatPiece(emoji["shortcuts"].list.firstOrNull().string ?: "", picture(emoji["image"])) else emoji["emojiId"].string?.let { ChatPiece(it) } } }
    val badges = line["authorBadges"].list.map { it["liveChatAuthorBadgeRenderer"] }; val icons = badges.mapNotNull { it.at("icon", "iconType").string }; val amount = words(line["purchaseAmountText"])
    if (pieces.isEmpty() && amount.isBlank()) return null
    return ChatLine(line["id"].string ?: return null, words(line["authorName"]), line["authorExternalChannelId"].string, picture(line["authorPhoto"]), pieces, "OWNER" in icons, "MODERATOR" in icons, badges.any { it["customThumbnail"] != null }, amount)
}
private const val CHAT_WAIT_MS = 6_000L
private const val CHAT_SOONEST_MS = 1_000L
/** More than anyone scrolls back through, and little to hold. */
private const val CHAT_KEPT = 300

/** The chat of one live video, asked for only while it is on the screen. */
@Stable internal class ChatFeed(private val token: String, private val all: Boolean = false, own: String? = null, private val ask: suspend (String) -> Result<ChatPart>) {
    var tries by mutableStateOf(0); private set
    fun again() { failure = null; tries++ }
    var lines by mutableStateOf(emptyList<ChatLine>()); private set
    var pinned by mutableStateOf<ChatLine?>(null); private set
    var sorts by mutableStateOf(emptyList<WatchTopic>()); private set
    /** What YouTube wants back with a message. Its answer does not always bring it, so it begins as what Riff puts together itself. */
    var write by mutableStateOf(own); private set
    var shut by mutableStateOf(""); private set
    fun add(line: ChatLine) { if (lines.none { it.id == line.id }) lines = (lines + line).takeLast(CHAT_KEPT) }
    var failure by mutableStateOf<Throwable?>(null); private set
    var over by mutableStateOf(false); private set
    var from by mutableStateOf<String?>(null); private set
    private var next: String? = token
    fun choose(sort: WatchTopic) { val to = sort.token ?: return; if (to == from) return; from = to; next = to; lines = emptyList(); over = false; failure = null }
    fun take(part: ChatPart) {
        val known = lines.mapTo(HashSet()) { it.id }
        lines = (lines.filter { it.id !in part.gone && it.authorId !in part.gone } + part.lines.filter { known.add(it.id) }).takeLast(CHAT_KEPT)
        if (part.sorts.isNotEmpty() && sorts.isEmpty()) { sorts = part.sorts; if (all) part.sorts.getOrNull(1)?.let(::choose) }; part.pinned?.let { pinned = it }; part.write?.let { write = it; shut = "" }; part.shut.takeIf { it.isNotBlank() }?.let { shut = it }; failure = null
    }
    /** Runs until its caller is stopped, or the chat is over. */
    suspend fun follow() { while (!over) { val what = next ?: return; val answer = ask(what); if (what != next) continue
        answer.onSuccess { part -> take(part); if (next != what) return@onSuccess; next = part.next; if (part.next == null) over = true else delay(part.waitMs) }.onFailure { failure = it; if (lines.isEmpty()) return; delay(CHAT_WAIT_MS) } } }
}

/** One feed for the page's card and for the panel over it. */
@Composable internal fun rememberChat(token: String, model: WatchModel, channelId: String?, videoId: String): ChatFeed {
    val feed = remember(model, token) { ChatFeed(token, model.choices.on(WatchSwitch.ChatAll), if (model.signedIn && channelId != null) chatParams(channelId, videoId) else null) { from -> if (!model.signedIn || !watchActs) model.extras.chat(from) else model.acts.chat(from).let { if (it.isFailure) model.extras.chat(from) else it } } }; val owner = LocalLifecycleOwner.current
    LaunchedEffect(feed, feed.from, feed.tries) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { feed.follow() } }
    return feed
}

/** Keeps [list], which stands on its head, at its newest line until the user scrolls away, however many lines come at once. True while it does. */
@Composable internal fun followsNewest(list: LazyListState, newest: String?, from: Any?): Boolean {
    var follows by remember(list, from) { mutableStateOf(true) }
    LaunchedEffect(list, from) { snapshotFlow { list.isScrollInProgress }.drop(1).collect { moves -> if (!moves) follows = list.firstVisibleItemIndex <= 1 } }
    LaunchedEffect(newest, follows) { if (follows && !list.isScrollInProgress) list.scrollToItem(0) }
    return follows
}

/** Live chat over the page while the video plays on. It follows the newest message, and waits while the user reads further up. */
@Composable internal fun WatchChat(feed: ChatFeed, model: WatchModel, nav: WatchNav, pulls: Modifier, watching: String = "", onClose: () -> Unit) {
    val scope = rememberCoroutineScope(); val writes = watchActs && !feed.over && (feed.write != null || !model.signedIn)
    val list = rememberLazyListState(); val atEnd = followsNewest(list, feed.lines.lastOrNull()?.id, feed.from)
    // The list stands on its head: the newest is its first, so new lines never push away what is being read.
    Column(Modifier.fillMaxSize()) {
        val chosen = feed.sorts.firstOrNull { it.token == feed.from } ?: feed.sorts.firstOrNull { it.selected } ?: feed.sorts.firstOrNull(); var sifts by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().then(pulls).padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(string(R.string.watch_live_chat), color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() })
                Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), verticalAlignment = Alignment.CenterVertically) { if (chosen != null) Text(chosen.title, color = WatchLook.dim, style = WatchLook.small, maxLines = 1)
                    if (watching.any(Char::isDigit)) { Icon(WatchSigns.Person, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.chipEdge)); Text(watching.substringBefore(' '), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, modifier = Modifier.semantics { contentDescription = watching }) } } }
            if (feed.sorts.size > 1) Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.watch_chat_filter), "watch_chat_sort") { sifts = true }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Sliders, null, tint = White) }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_chat_close", onClose), contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = White) }
        }
        if (sifts) WatchPanel({ sifts = false }) { Text(string(R.string.watch_chat_filter), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap))
            feed.sorts.forEachIndexed { i, one -> WatchChoiceRow(one.title, one == chosen, "watch_chat_sort:$i", string(if (i == 0) R.string.watch_chat_top_help else R.string.watch_chat_all_help)) { feed.choose(one); sifts = false } }; Box(Modifier.size(WatchLook.gap)) }
        Box(Modifier.weight(1f)) {
            val under = WatchLook.gap + if (writes) RiffShell.none else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            if (feed.lines.isEmpty() && feed.failure != null) ContentProblem(feed.failure?.message, feed::again, Modifier.padding(horizontal = WatchLook.edge))
            else if (feed.lines.isEmpty()) { if (feed.over) Text(string(R.string.watch_chat_over), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(WatchLook.edge)) else WatchRowsWaiting(6) }
            else LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = under), reverseLayout = true) { items(feed.lines.asReversed(), { it.id }) { Line(it, model, nav) } }
            if (!atEnd) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = under)) { Box(Modifier.size(WatchLook.touch).clip(CircleShape).background(WatchLook.chosen).clickableRound(string(R.string.watch_chat_newest), "watch_chat_newest") { scope.launch { list.scrollToItem(0) } }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Arrow, null, tint = WatchLook.onChosen) } }
        }
        feed.pinned?.let { Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.soft).testTag("watch_chat_pinned")) { Line(it, model, nav, brief = true) } }
        if (writes && feed.shut.isNotBlank() && model.signedIn) Text(feed.shut, color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).testTag("watch_chat_shut"))
        else if (writes) WriteBar(string(if (model.signedIn) R.string.watch_chat_as_you else R.string.watch_sign_in_chat), model.signedIn, "watch_chat_write") { text -> val params = feed.write ?: return@WriteBar false
            model.acts.say(params, text).onSuccess { it?.let(feed::add); list.scrollToItem(0) }.onFailure { model.notice(it.message.orEmpty()) }.isSuccess }
    }
}
@Composable private fun Line(line: ChatLine, model: WatchModel, nav: WatchNav, brief: Boolean = false) { var menu by remember(line.id) { mutableStateOf(false) }
    if (menu) WrittenMenu(line.author, line.words, line.authorId?.let { id -> { model.open = false; nav.open(WatchRoute.Channel(id, line.author)) } }) { menu = false }
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = string(R.string.watch_options), onLongClick = { uiHaptic(HapticCue.Peek); menu = true }) {}.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgePadV * 2).testTag("watch_chat_line"), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    WatchFace(line.avatar, line.author.removePrefix("@"), WatchLook.menuIcon, if (line.authorId == null) Modifier else Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = line.author, role = Role.Button) { uiHaptic(); model.open = false; nav.open(WatchRoute.Channel(line.authorId, line.author)) })
    val color = when { line.owner -> WatchLook.onChosen; line.moderator -> WatchLook.accent; line.member -> WatchLook.chatMember; else -> WatchLook.dim }
    Column(Modifier.weight(1f)) {
        if (line.paid.isNotBlank()) Text(line.paid, color = WatchLook.ground, style = WatchLook.button, modifier = Modifier.clip(RoundedCornerShape(WatchLook.badgeCorner)).background(WatchLook.chatOwner).padding(horizontal = WatchLook.badgePadH))
        Text(buildAnnotatedString { withStyle(SpanStyle(color = color, background = if (line.owner) WatchLook.chosen else Color.Unspecified)) { append(if (line.owner) "\u00A0${line.author}\u00A0" else line.author) }; append("  "); line.pieces.forEach { if (it.picture == null) append(it.text) else appendInlineContent(it.picture, it.text) } }, color = White, style = WatchLook.body, maxLines = if (brief) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
            inlineContent = line.pieces.mapNotNull { it.picture }.distinct().associateWith { url -> InlineTextContent(Placeholder(WatchLook.body.lineHeight, WatchLook.body.lineHeight, PlaceholderVerticalAlign.Center)) { name -> AsyncImage(url, name, Modifier.fillMaxSize()) } })
    }
} }

/** The newest message as it comes, and the way to the rest. */
@Composable internal fun ChatPreview(feed: ChatFeed, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(vertical = WatchLook.chipEdge).testTag("watch_chat_preview")) {
        Text(string(R.string.watch_live_chat), color = White, style = WatchLook.button, modifier = Modifier.padding(horizontal = WatchLook.chipEdge))
        val last = feed.lines.lastOrNull(); if (last != null) Text(last.author + "  " + last.words, color = Color.White.copy(alpha = .8f), style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.chipEdge).padding(top = WatchLook.gap))
    }
}
