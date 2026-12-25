package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.layout.ColumnScope

/** What stands over the lines of a chat: messages that were paid for, a poll, and what YouTube puts there itself. */
@Composable internal fun ChatOver(feed: ChatFeed, model: WatchModel, nav: WatchNav) { val more = feed.more; val motion = LocalMotionPolicy.current; var shown by remember(feed) { mutableStateOf<ChatTick?>(null) }
    Column(Modifier.fillMaxWidth()) {
        if (more.ticks.isNotEmpty()) TickRow(more) { shown = it }
        AnimatedVisibility(more.poll != null, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) + expandVertically(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) + shrinkVertically(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
            val last = remember { mutableStateOf(more.poll) }; more.poll?.let { last.value = it }; last.value?.let { ChatPollCard(it, feed, model) } }
        more.banners.forEach { ChatBannerCard(it, more, model) }
    }
    shown?.let { one -> one.line?.let { WatchPanel({ shown = null }) { Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = WatchLook.gap)) { ChatLineRow(it, model, nav) } } } }
}

/** The paid messages, the latest first. Each empties as its time runs out; a tap shows the whole message. */
@Composable private fun TickRow(more: ChatExtras, onShow: (ChatTick) -> Unit) { LaunchedEffect(more) { while (true) { delay(TICK_MS); more.tidy() } }
    LazyRow(Modifier.fillMaxWidth().testTag("watch_chat_ticks"), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { items(more.ticks.asReversed(), { it.tick.id }) { TickPill(it, more, onShow) } } }
@Composable private fun LazyItemScope.TickPill(one: TickNow, more: ChatExtras, onShow: (ChatTick) -> Unit) { val tick = one.tick; val tint = tick.tint?.let { Color(it).copy(alpha = 1f) } ?: WatchLook.chatJoins; val ink = if (tint.luminance() > .4f) WatchLook.ground else White
    var left by remember(one) { mutableFloatStateOf(more.left(one)) }; LaunchedEffect(one) { while (true) { left = more.left(one); delay(TICK_MS) } }
    val said = listOf(tick.line?.author.orEmpty(), tick.words).filter { it.isNotBlank() }.joinToString()
    Box(arrives().heightIn(min = WatchLook.touch).clickable(tick.line != null, onClickLabel = string(R.string.watch_chat_paid_show), role = Role.Button) { uiHaptic(); onShow(tick) }.semantics { contentDescription = said }.testTag("watch_chat_tick:${tick.id}"), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(CircleShape).drawBehind { drawRect(tint.copy(alpha = .4f)); val wide = size.width * left; drawRect(tint, if (layoutDirection == LayoutDirection.Rtl) Offset(size.width - wide, 0f) else Offset.Zero, Size(wide, size.height)) }.padding(WatchLook.badgePadV).padding(end = WatchLook.badgeRise), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
            WatchFace(tick.picture, tick.line?.author.orEmpty().removePrefix("@"), WatchLook.chip); Text(tick.words, color = if (left < .3f) White else ink, style = WatchLook.button, maxLines = 1) } } }
private const val TICK_MS = 1_000L

/** The poll that runs. A vote shows at once and goes back when YouTube did not take it; one that was given stays. */
@Composable private fun ChatPollCard(poll: ChatPoll, feed: ChatFeed, model: WatchModel) { val more = feed.more; val motion = LocalMotionPolicy.current; val shape = RoundedCornerShape(WatchLook.rowCorner); val mine = more.voted?.takeIf { it.first == poll.id }?.second ?: poll.choices.indexOfFirst { it.chosen }
    fun vote(at: Int) { val way = poll.choices[at].vote; uiHaptic(); if (!model.signedIn || !watchActs) { model.notice(string(R.string.watch_sign_in_vote)); return }; if (way == null) { model.notice(string(R.string.watch_vote_closed)); return }
        val before = more.voted; more.voted = poll.id to at; model.inBackground { model.acts.tellSite(way).onFailure { if (more.voted == poll.id to at) more.voted = before; model.notice(it.message.orEmpty()) } } }
    Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.soft).padding(WatchLook.badgeEdge).testTag("watch_chat_poll"), Arrangement.spacedBy(WatchLook.headingTop)) {
        Text(poll.question.ifBlank { string(R.string.watch_chat_poll) }, color = White, style = WatchLook.name, modifier = Modifier.semantics { heading() }); if (poll.about.isNotBlank()) Text(poll.about, color = WatchLook.dim, style = WatchLook.small)
        poll.choices.forEachIndexed { at, one -> val chosen = at == mine; val part by animateFloatAsState(one.part ?: 0f, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "chat poll")
            Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clip(shape).background(WatchLook.soft).drawBehind { val wide = size.width * part; drawRect(WatchLook.accent.copy(alpha = if (chosen) .5f else .22f), if (layoutDirection == LayoutDirection.Rtl) Offset(size.width - wide, 0f) else Offset.Zero, Size(wide, size.height)) }
                .border(WatchLook.thinLine, shade(if (chosen) WatchLook.accent else WatchLook.accent.copy(alpha = 0f)), shape).selectable(chosen, enabled = !feed.replay && mine < 0, role = Role.RadioButton) { vote(at) }.testTag("watch_chat_vote:$at").padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.headingTop), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
                Text(one.text, color = White, style = WatchLook.body, modifier = Modifier.weight(1f)); if (one.share.isNotBlank()) Text(one.share, color = White, style = WatchLook.button); Pops(chosen) { Icon(WatchSigns.Tick, null, tint = White, modifier = Modifier.size(WatchLook.card)) } } }
    } }

/** What YouTube's AI makes of the chat, or where the stream goes on. Either can be put away. */
@Composable private fun ChatBannerCard(one: ChatBanner, more: ChatExtras, model: WatchModel) { var whole by remember(one.id) { mutableStateOf(false) }; val leads = one.videoId != null
    Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.badgePadH).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.soft).clickable(role = Role.Button) { uiHaptic(); if (leads) model.play(WatchVideo(one.videoId!!, one.title, live = true)) else whole = !whole }.padding(start = WatchLook.badgeEdge).testTag("watch_chat_banner:${one.id}"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
        if (one.picture != null) WatchFace(one.picture, one.title, WatchLook.avatar)
        Column(Modifier.weight(1f).padding(vertical = WatchLook.badgeRise).animateContentSize(GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current))) { Text(one.title.ifBlank { string(R.string.watch_chat_summary) }, color = White, style = WatchLook.button)
            if (one.text.isNotBlank()) Text(one.text, color = if (leads) WatchLook.accent else White, style = WatchLook.body, maxLines = if (whole) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis) }
        WatchRound(WatchSigns.Close, string(R.string.close), "watch_chat_banner_close") { more.hide(one) } } }

/** What can be bought in the chat of a stream. It is bought at YouTube, which Riff opens. */
@Composable internal fun ChatShop(offers: List<ChatOffer>, page: String, model: WatchModel, onClose: () -> Unit) { val context = androidx.compose.ui.platform.LocalContext.current
    WatchWideSheet("watch_chat_shop", onClose) { close -> Text(string(R.string.watch_chat_support), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge).semantics { heading() })
        Text(string(R.string.watch_chat_support_help), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap))
        offers.forEach { one -> Column(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(one.title, color = White, style = WatchLook.menu); if (one.about.isNotBlank()) Text(one.about, color = WatchLook.dim, style = WatchLook.small) } }
        BellRow(WatchSigns.Open, string(R.string.watch_on_youtube), "watch_chat_shop_open") { close { toShop(context, model, page) } } } }

/** Who has the most points in this chat, to be read only. */
@Composable internal fun ChatBoardSheet(board: ChatBoard, page: String, model: WatchModel, onClose: () -> Unit) { val context = androidx.compose.ui.platform.LocalContext.current; var rows by remember(board) { mutableStateOf<Result<List<BoardRow>>?>(null) }; var tries by remember { mutableStateOf(0) }
    LaunchedEffect(board, tries) { rows = null; rows = model.acts.board(board) }
    WatchWideSheet("watch_chat_board", onClose) { close -> Text(string(R.string.watch_chat_board), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).semantics { heading() })
        if (board.points.isNotBlank()) Text(string(R.string.watch_chat_points_x, board.points), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap))
        val now = rows; val all = now?.getOrNull().orEmpty()
        if (now == null) WatchRowsWaiting(3)
        else if (all.isEmpty()) { Text(string(R.string.watch_chat_board_none), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge)); if (now.isFailure) BellRow(WatchSigns.Again, string(R.string.watch_bell_again), "watch_chat_board_again") { tries++ }; BellRow(WatchSigns.Open, string(R.string.watch_on_youtube), "watch_chat_board_open") { close { toShop(context, model, page) } } }
        else Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { all.forEach { one -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).padding(horizontal = WatchLook.edge).testTag("watch_chat_board_row"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
            Text(one.place, color = WatchLook.chatOwner, style = WatchLook.button); WatchFace(one.picture, one.name.removePrefix("@"), WatchLook.avatar); Text(one.name, color = White, style = WatchLook.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Text(one.points, color = WatchLook.dim, style = WatchLook.small) } } } } }

/** What can be done about who wrote [line]: YouTube is asked once the menu is open, and whatever changes something is asked about first. */
@Composable internal fun ColumnScope.ChatDeeds(line: ChatLine, model: WatchModel, close: () -> Unit, onSure: (ChatDeed) -> Unit) { val params = line.menu; if (params == null || !model.signedIn || !watchActs) return; var deeds by remember(line.id) { mutableStateOf<List<ChatDeed>?>(null) }
    LaunchedEffect(line.id) { deeds = model.acts.chatMenu(params).getOrDefault(emptyList()) }
    deeds?.forEachIndexed { at, one -> WatchMenuRow(if (one.report != null) WatchSigns.Flag else if (one.blocks) WatchSigns.PersonGone else WatchSigns.NotTheirs, one.title, "watch_chat_deed:$at") { close(); if (one.report != null) model.report(Reporting(ReportWhat.Chat, line.author, model.video?.let { "https://www.youtube.com/watch?v=${it.id}" } ?: "https://www.youtube.com/", ask = one.report)) else onSure(one) } } }
/** The question before something is done about somebody. */
@Composable internal fun ChatSure(deed: ChatDeed, line: ChatLine, feed: ChatFeed, model: WatchModel, onClose: () -> Unit) = WatchWideSheet("watch_chat_sure", onClose) { close -> Text(deed.title, color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge).semantics { heading() })
    Text(string(R.string.watch_chat_sure_x, line.author), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap))
    BellRow(WatchSigns.Tick, deed.title, "watch_chat_sure_yes") { val way = deed.command; close {}; if (way != null) model.inBackground { model.acts.tellSite(way).onSuccess { if (deed.blocks) line.authorId?.let(feed::without); model.notice(string(R.string.watch_inbox_done)) }.onFailure { model.notice(it.message.orEmpty()) } } }
    BellRow(WatchSigns.Close, string(R.string.cancel), "watch_chat_sure_no") { close {} } }
