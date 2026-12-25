package com.musicglass.personal.watch

import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.musicglass.personal.R
import com.musicglass.personal.RiffShell
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** A piece of a message: words, or a picture of the channel's own with its name. */
@Immutable internal data class ChatPiece(val text: String, val picture: String? = null)
@Immutable internal data class ChatLine(val id: String, val author: String, val authorId: String?, val avatar: String?, val pieces: List<ChatPiece>, val owner: Boolean = false, val moderator: Boolean = false, val member: Boolean = false,
    /** "€5.00": paid to stand out. */
    val paid: String = "", val kind: ChatKind = ChatKind.Said,
    /** What YouTube says of it itself: "Welcome to the club", "Sent 5 gift memberships", or over a pinned one who pinned it. */
    val said: String = "", val sticker: String? = null,
    /** The colour YouTube gives to so much money. */
    val tint: Int? = null) { val words get() = pieces.joinToString("") { it.text }; val whole get() = listOf(paid, said, words).filter { it.isNotBlank() }.joinToString(" ") }
/** Something written, paid for, a new or a long-standing member, memberships given to others, or one of those that was received. */
internal enum class ChatKind { Said, Paid, Member, Gives, Given }
/** What one answer brings: new lines, the ids that were taken back, and when to ask for more. */
internal data class ChatPart(val lines: List<ChatLine>, val gone: Set<String>, val next: String?, val waitMs: Long, val sorts: List<WatchTopic> = emptyList(), val pinned: ChatLine? = null, val write: String? = null,
    /** Why this account may not write: members only, for one. */
    val shut: String = "",
    /** What was pinned is no longer. */
    val unpins: Boolean = false)
/** How many watch now, "4,857 watching now", and when and with what to ask again. */
internal data class Viewers(val words: String, val next: String?, val waitMs: Long)
internal fun readViewers(root: JsonElement?): Viewers { val more = root["continuation"]["timedContinuationData"]
    return Viewers(words(root["actions"].list.firstNotNullOfOrNull { it["updateViewershipAction"] }["viewCount"]["videoViewCountRenderer"]["viewCount"]), more["continuation"].string, (more["timeoutMs"].string?.toLongOrNull() ?: VIEWERS_MS).coerceIn(VIEWERS_MS, VIEWERS_LONGEST_MS)) }

internal fun readChat(root: JsonElement?): ChatPart? {
    val chat = root.at("continuationContents", "liveChatContinuation") ?: return null
    val gone = HashSet<String>(); val lines = ArrayList<ChatLine>(); var pinned: ChatLine? = null; var unpins = false
    chat["actions"].list.forEach { action ->
        action["addChatItemAction"]["item"]?.let(::readLine)?.let(lines::add); action["addBannerToLiveChatCommand"]?.let { banner -> readLine(banner)?.let { pinned = it.copy(said = words(banner.first("liveChatBannerHeaderRenderer")["text"])); unpins = false } }; if (action["removeBannerForLiveChatCommand"] != null) { pinned = null; unpins = true }
        listOf("markChatItemAsDeletedAction", "removeChatItemAction").forEach { name -> action[name]["targetItemId"].string?.let(gone::add) }
        listOf("markChatItemsByAuthorAsDeletedAction", "removeChatItemByAuthorAction").forEach { name -> action[name]["externalChannelId"].string?.let(gone::add) }
    }
    val more = chat["continuations"].list.firstNotNullOfOrNull { it["invalidationContinuationData"] ?: it["timedContinuationData"] ?: it["reloadContinuationData"] }
    val sorts = chat["header"].first("sortFilterSubMenuRenderer")["subMenuItems"].list.mapNotNull { item -> item.first("continuation")?.let { it["reloadContinuationData"]["continuation"].string ?: it.string }?.let { WatchTopic(words(item["title"]), it, item["selected"].string == "true") } }
    return ChatPart(lines.filter { it.id !in gone && it.authorId !in gone }, gone, more["continuation"].string, (more["timeoutMs"].string?.toLongOrNull() ?: CHAT_WAIT_MS).coerceIn(CHAT_SOONEST_MS, CHAT_WAIT_MS), sorts, pinned, chat["actionPanel"].first("sendLiveChatMessageEndpoint")["params"].string,
        words(chat["actionPanel"].first("liveChatRestrictedParticipationRenderer")["message"]), unpins)
}
internal fun readLine(node: JsonElement): ChatLine? {
    node.first("giftMessageViewModel")?.let { gift -> return ChatLine(gift["id"].string ?: return null, words(gift["authorName"]).trim(), null, picture(gift["authorAvatar"]), emptyList(), kind = ChatKind.Paid, said = words(gift["text"]), sticker = picture(gift["giftImage"])) }
    val paid = node.first("liveChatPaidMessageRenderer") ?: node.first("liveChatPaidStickerRenderer"); val joins = node.first("liveChatMembershipItemRenderer"); val gives = node.first("liveChatSponsorshipsGiftPurchaseAnnouncementRenderer"); val given = node.first("liveChatSponsorshipsGiftRedemptionAnnouncementRenderer")
    val line = node.first("liveChatTextMessageRenderer") ?: paid ?: joins ?: gives ?: given ?: return null; val who = gives["header"]["liveChatSponsorshipsHeaderRenderer"] ?: line
    val pieces = line["message"]["runs"].list.mapNotNull { run -> run["text"].string?.let { ChatPiece(it) } ?: run["emoji"]?.let { emoji ->
        // An ordinary emoji is its own character; only a channel's own needs its picture.
        if (emoji["isCustomEmoji"].string == "true") ChatPiece(emoji["shortcuts"].list.firstOrNull().string ?: "", picture(emoji["image"])) else emoji["emojiId"].string?.let { ChatPiece(it) } } }
    val said = if (joins != null) listOf(words(joins["headerPrimaryText"]), words(joins["headerSubtext"])).filter { it.isNotBlank() }.joinToString(" · ") else if (gives != null) words(who["primaryText"]) else ""; val sticker = picture(paid["sticker"]) ?: picture(who["image"]).takeIf { gives != null }
    val badges = who["authorBadges"].list.map { it["liveChatAuthorBadgeRenderer"] }; val icons = badges.mapNotNull { it.at("icon", "iconType").string }; val amount = words(line["purchaseAmountText"])
    if (pieces.isEmpty() && amount.isBlank() && said.isBlank()) return null
    return ChatLine(line["id"].string ?: return null, words(who["authorName"]), line["authorExternalChannelId"].string, picture(who["authorPhoto"]), pieces, "OWNER" in icons, "MODERATOR" in icons, badges.any { it["customThumbnail"] != null }, amount,
        if (paid != null) ChatKind.Paid else if (joins != null) ChatKind.Member else if (gives != null) ChatKind.Gives else if (given != null) ChatKind.Given else ChatKind.Said, said, sticker, (paid["headerBackgroundColor"] ?: paid["moneyChipBackgroundColor"]).string?.toLongOrNull()?.toInt())
}
private const val CHAT_WAIT_MS = 6_000L
private const val CHAT_SOONEST_MS = 1_000L
private const val VIEWERS_MS = 5_000L; private const val VIEWERS_LONGEST_MS = 60_000L; private const val VIEWERS_AGAIN_MS = 30_000L
private suspend fun countViewers(ask: suspend (String?) -> Result<Viewers>, over: () -> Boolean, tell: (String) -> Unit) { var token: String? = null
    while (!over()) { val now = ask(token).getOrNull(); if (now != null && now.words.isNotBlank()) tell(now.words); token = now?.next; delay(if (now == null) VIEWERS_AGAIN_MS else now.waitMs) } }
/** The views of [video]; of a live one how many watch now, counted again as long as this is on the screen. */
@Composable internal fun viewsNow(video: WatchVideo, model: WatchModel): String { var now by remember(video.id) { mutableStateOf("") }; val owner = LocalLifecycleOwner.current
    if (video.live) LaunchedEffect(video.id) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { countViewers({ from -> model.catalog.viewers(video.id, from) }, { false }) { now = it } } }
    return if (video.live) now.ifBlank { video.views } else video.views }
/** More than anyone scrolls back through, and little to hold. */
private const val CHAT_KEPT = 300

/** The chat of one live video, asked for only while it is on the screen. As a [replay] it only holds what [ReplayFeed] puts in it, and nobody writes in it. */
@Stable internal class ChatFeed(private val token: String, private val all: Boolean = false, own: String? = null, val replay: Boolean = false, private val ask: suspend (String) -> Result<ChatPart>) {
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
        if (part.sorts.isNotEmpty() && sorts.isEmpty()) { sorts = part.sorts; if (all) part.sorts.getOrNull(1)?.let(::choose) }; if (part.unpins) pinned = null; part.pinned?.let { pinned = it }; part.write?.let { write = it; shut = "" }; part.shut.takeIf { it.isNotBlank() }?.let { shut = it }; failure = null
    }
    /** Nothing had been said yet at this place of a replay. */
    var quiet by mutableStateOf(false); private set
    /** What a replay shows now, in place of what it showed. */
    fun show(now: List<ChatLine>, pin: ChatLine?, quiet: Boolean) { if (now.size != lines.size || now.lastOrNull()?.id != lines.lastOrNull()?.id || now.firstOrNull()?.id != lines.firstOrNull()?.id) lines = now; pinned = pin; this.quiet = quiet; failure = null }
    fun fails(why: Throwable) { failure = why }
    /** How many watch, as YouTube last said it: "4,857 watching now". Empty until then. */
    var watching by mutableStateOf(""); private set
    /** Asks for that again and again until its caller is stopped, or the chat is over. */
    suspend fun counts(ask: suspend (String?) -> Result<Viewers>) = countViewers(ask, { over }) { watching = it }
    /** Runs until its caller is stopped, or the chat is over. */
    suspend fun follow() { while (!over) { val what = next ?: return; val answer = ask(what); if (what != next) continue
        answer.onSuccess { part -> take(part); if (next != what) return@onSuccess; next = part.next; if (part.next == null) over = true else delay(part.waitMs) }.onFailure { failure = it; if (lines.isEmpty()) return; delay(CHAT_WAIT_MS) } } }
}

/** One feed for the page's card and for the panel over it. */
@Composable internal fun rememberChat(token: String, model: WatchModel, channelId: String?, videoId: String): ChatFeed {
    val feed = remember(model, token) { ChatFeed(token, model.choices.on(WatchSwitch.ChatAll), if (model.signedIn && channelId != null) chatParams(channelId, videoId) else null) { from -> if (!model.signedIn || !watchActs) model.extras.chat(from) else model.acts.chat(from).let { if (it.isFailure) model.extras.chat(from) else it } } }; val owner = LocalLifecycleOwner.current
    LaunchedEffect(feed, feed.from, feed.tries) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { feed.follow() } }
    LaunchedEffect(feed, videoId) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { feed.counts { from -> model.catalog.viewers(videoId, from) } } }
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
    // What came with the page grows old while the chat runs on.
    val watched = feed.watching.ifBlank { watching }; val scope = rememberCoroutineScope(); val writes = watchActs && !feed.replay && !feed.over && (feed.write != null || !model.signedIn)
    val list = rememberLazyListState(); val atEnd = followsNewest(list, feed.lines.lastOrNull()?.id, feed.from)
    // The list stands on its head: the newest is its first, so new lines never push away what is being read.
    Column(Modifier.fillMaxSize()) {
        val chosen = feed.sorts.firstOrNull { it.token == feed.from } ?: feed.sorts.firstOrNull { it.selected } ?: feed.sorts.firstOrNull(); var sifts by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().then(pulls).padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(string(if (feed.replay) R.string.watch_chat_replay else R.string.watch_live_chat), color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() })
                Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), verticalAlignment = Alignment.CenterVertically) { if (chosen != null) Text(chosen.title, color = WatchLook.dim, style = WatchLook.small, maxLines = 1)
                    if (watched.any(Char::isDigit)) { Icon(WatchSigns.Person, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.chipEdge)); Text(watched.substringBefore(' '), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, modifier = Modifier.semantics { contentDescription = watched }.testTag("watch_chat_watching")) } } }
            if (feed.sorts.size > 1) Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.watch_chat_filter), "watch_chat_sort") { sifts = true }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Sliders, null, tint = White) }
            Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_chat_close", onClose), contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = White) }
        }
        if (sifts) WatchPanel({ sifts = false }) { Text(string(R.string.watch_chat_filter), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap))
            feed.sorts.forEachIndexed { i, one -> WatchChoiceRow(one.title, one == chosen, "watch_chat_sort:$i", string(if (i == 0) R.string.watch_chat_top_help else R.string.watch_chat_all_help)) { feed.choose(one); sifts = false } }; Box(Modifier.size(WatchLook.gap)) }
        Box(Modifier.weight(1f)) {
            val under = WatchLook.gap + if (writes) RiffShell.none else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            if (feed.lines.isEmpty() && feed.failure != null) ContentProblem(feed.failure?.message, feed::again, Modifier.padding(horizontal = WatchLook.edge))
            else if (feed.lines.isEmpty()) { if (feed.over || feed.quiet) Text(string(if (feed.quiet) R.string.watch_chat_replay_quiet else R.string.watch_chat_over), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(WatchLook.edge)) else TalkWaiting(6) }
            else LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = under), reverseLayout = true) { items(feed.lines.asReversed(), { it.id }) { Box(arrives()) { Line(it, model, nav) } } }
            Pops(!atEnd, Modifier.align(Alignment.BottomCenter).padding(bottom = under)) { Box(Modifier.size(WatchLook.touch).clip(CircleShape).background(WatchLook.chosen).clickableRound(string(R.string.watch_chat_newest), "watch_chat_newest") { scope.launch { list.scrollToItem(0) } }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Arrow, null, tint = WatchLook.onChosen) } }
        }
        feed.pinned?.let { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.soft).testTag("watch_chat_pinned")) {
            if (it.said.isNotBlank()) Text(it.said, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(top = WatchLook.headingTop)); Line(it, model, nav, brief = true) } }
        if (writes && feed.shut.isNotBlank() && model.signedIn) Text(feed.shut, color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).testTag("watch_chat_shut"))
        else if (writes) WriteBar(string(if (model.signedIn) R.string.watch_chat_as_you else R.string.watch_sign_in_chat), model.signedIn, "watch_chat_write") { text -> val params = feed.write ?: return@WriteBar false
            model.acts.say(params, text).onSuccess { it?.let(feed::add); list.scrollToItem(0) }.onFailure { model.notice(it.message.orEmpty()) }.isSuccess }
    }
}
@Composable private fun Line(line: ChatLine, model: WatchModel, nav: WatchNav, brief: Boolean = false) { var menu by remember(line.id) { mutableStateOf(false) }
    val door = LocalChannelDoor.current; if (menu) WrittenMenu(line.author, line.whole, line.authorId?.let { id -> { door?.open(id, line.author) } }) { menu = false }
    // What was paid for and who became a member stand on a card of their own, as at YouTube.
    val card = if (brief || line.kind == ChatKind.Said || line.kind == ChatKind.Given) null else if (line.kind != ChatKind.Paid) WatchLook.chatJoins else line.tint?.let { Color(it).copy(alpha = 1f) } ?: WatchLook.chatOwner; val ink = if (card != null && card.luminance() > .4f) WatchLook.ground else White
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = string(R.string.watch_options), onLongClick = { uiHaptic(HapticCue.Peek); menu = true }) {}.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgePadV * 2).then(if (card == null) Modifier else Modifier.clip(RoundedCornerShape(WatchLook.rowCorner)).background(card).padding(WatchLook.gap)).testTag(if (card == null) "watch_chat_line" else "watch_chat_card:${line.kind.name}"), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    WatchFace(line.avatar, line.author.removePrefix("@"), WatchLook.menuIcon, Modifier.toChannel(line.authorId, line.author))
    val color = when { line.owner -> WatchLook.onChosen; line.moderator -> WatchLook.accent; line.member -> WatchLook.chatMember; else -> WatchLook.dim }
    if (card != null) { Column(Modifier.weight(1f)) { JustThere { Text(line.author, color = ink.copy(alpha = .8f), style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.nameToChannel(line.authorId, line.author)) }
            listOf(line.paid, line.said).filter { it.isNotBlank() }.forEach { Text(it, color = ink, style = WatchLook.button) }; if (line.pieces.isNotEmpty()) ChatWords(line, buildAnnotatedString { pieces(line) }, ink) }
        if (line.sticker != null) AsyncImage(line.sticker, null, Modifier.size(WatchLook.face)); return@Row }
    Column(Modifier.weight(1f)) {
        if (line.paid.isNotBlank()) Text(line.paid, color = WatchLook.ground, style = WatchLook.button, modifier = Modifier.clip(RoundedCornerShape(WatchLook.badgeCorner)).background(WatchLook.chatOwner).padding(horizontal = WatchLook.badgePadH))
        ChatWords(line, buildAnnotatedString { named(line, door, SpanStyle(color = color, background = if (line.owner) WatchLook.chosen else Color.Unspecified)); append("  "); if (brief && line.pieces.isEmpty()) append(line.paid) else pieces(line) }, if (line.kind == ChatKind.Given) WatchLook.dim else White, brief)
    }
} }
/** The name at the start of a line leads to who wrote it. */
private fun AnnotatedString.Builder.named(line: ChatLine, door: ChannelDoor?, look: SpanStyle) { val name = if (line.owner) "\u00A0${line.author}\u00A0" else line.author
    if (door == null || line.authorId == null) withStyle(look) { append(name) } else withLink(LinkAnnotation.Clickable("channel", TextLinkStyles(look)) { uiHaptic(); door.open(line.authorId, line.author) }) { append(name) } }
private fun AnnotatedString.Builder.pieces(line: ChatLine) = line.pieces.forEach { if (it.picture == null) append(it.text) else appendInlineContent(it.picture, it.text) }
/** [text] with the channel's own emoji of [line] as pictures in it. */
@Composable private fun ChatWords(line: ChatLine, text: AnnotatedString, ink: Color, brief: Boolean = false) = Text(text, color = ink, style = WatchLook.body, maxLines = if (brief) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
    inlineContent = line.pieces.mapNotNull { it.picture }.distinct().associateWith { url -> InlineTextContent(Placeholder(WatchLook.body.lineHeight, WatchLook.body.lineHeight, PlaceholderVerticalAlign.Center)) { name -> AsyncImage(url, name, Modifier.fillMaxSize()) } })

/** The newest message as it comes, and the way to the rest. */
@Composable internal fun ChatPreview(feed: ChatFeed, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(vertical = WatchLook.chipEdge).testTag("watch_chat_preview")) {
        Text(string(if (feed.replay) R.string.watch_chat_replay else R.string.watch_live_chat), color = White, style = WatchLook.button, modifier = Modifier.padding(horizontal = WatchLook.chipEdge))
        val last = if (feed.replay) string(R.string.watch_chat_replay_help) else feed.lines.lastOrNull()?.let { it.author + "  " + it.whole }; if (last != null) Text(last, color = Color.White.copy(alpha = .8f), style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.chipEdge).padding(top = WatchLook.gap))
    }
}
