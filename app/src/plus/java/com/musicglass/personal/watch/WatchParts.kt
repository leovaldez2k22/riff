package com.musicglass.personal.watch

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import android.text.format.DateFormat
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.staticCompositionLocalOf
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalOtherSide
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.hapticClick
import com.musicglass.personal.navIcon
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import com.musicglass.personal.HapticCue
import androidx.compose.ui.semantics.customActions

/** The tabs' icons, in the family of Listen's (NavIcons). */
internal object WatchIcons {
    val Shorts: ImageVector by lazy { navIcon("Shorts", bodies = listOf("M11.5 4.5h9A3.5 3.5 0 0 1 24 8v16a3.5 3.5 0 0 1-3.5 3.5h-9A3.5 3.5 0 0 1 8 24V8a3.5 3.5 0 0 1 3.5-3.5z"),
        solids = listOf("M13.8 12.5v7a.9.9 0 0 0 1.4.7l5.2-3.5a.9.9 0 0 0 0-1.4l-5.2-3.5a.9.9 0 0 0-1.4.7z")) }
    val Subs: ImageVector by lazy { navIcon("Subs", bodies = listOf("M7.8 13h16.4a3.3 3.3 0 0 1 3.3 3.3v7.9a3.3 3.3 0 0 1-3.3 3.3H7.8a3.3 3.3 0 0 1-3.3-3.3v-7.9A3.3 3.3 0 0 1 7.8 13z"),
        lines = listOf("M7.6 8.8h16.8", "M11 4.7h10"), solids = listOf("M14 17.5v5.5a.8.8 0 0 0 1.2.7l4.1-2.8a.8.8 0 0 0 0-1.3l-4.1-2.8a.8.8 0 0 0-1.2.7z")) }
    val You: ImageVector by lazy { navIcon("You", bodies = listOf("M16 4.8a5.6 5.6 0 1 1 0 11.2 5.6 5.6 0 0 1 0-11.2z", "M5.8 25.8c.6-4 4.9-6.6 10.2-6.6s9.6 2.6 10.2 6.6a1.4 1.4 0 0 1-1.4 1.6H7.2a1.4 1.4 0 0 1-1.4-1.6z")) }
}

/** "4:05", "1:02:03". */
internal fun clock(seconds: Int): String = if (seconds < 3600) "%d:%02d".format(seconds / 60, seconds % 60) else "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
/** The line under a title, from what is known. */
internal fun watchLine(video: WatchVideo, channel: Boolean = true): String = listOf(video.channel.takeIf { channel }.orEmpty(), video.views, ageOrStart(video)).filter { it.isNotBlank() }.joinToString(" · ")

/** A plain sign on the page, as large to the finger as any button. */
@Composable internal fun WatchRound(icon: ImageVector, label: String, tag: String, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null, holdWords: String? = null, onClick: () -> Unit) =
    Box(modifier.size(WatchLook.touch).clip(CircleShape).combinedClickable(role = Role.Button, onLongClickLabel = holdWords, onLongClick = onHold, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = White, modifier = Modifier.size(WatchLook.menuIcon)) }

/** To Listen: a tap asks "Listen or Watch?" and holding goes there at once, or the other way round where the user chose one tap. */
@Composable internal fun WatchToListen(tag: String, onListen: () -> Unit) { val other = LocalOtherSide.current; if (LocalWatchChoices.current?.onlySide == AppSide.Watch) return
    WatchRound(WatchSigns.Swap, string(R.string.watch_go_to_listen), tag, onHold = { uiHaptic(); if (other == null) onListen() else other.hold(onListen) }, holdWords = other?.holdWords()) { if (other == null) onListen() else other.tap(onListen) } }

/** The bar over a page: the way back, what it is, and what can be done with it. Without [onBack] it is the name over a tab. */
@Composable internal fun WatchTop(title: String, tag: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(WatchLook.bar).padding(start = if (onBack == null) WatchLook.inset else WatchLook.headingTop, end = WatchLook.headingTop), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) WatchRound(WatchSigns.Back, string(R.string.back), "watch_back", Modifier.padding(end = WatchLook.gap), onClick = onBack)
        Text(title, color = White, style = if (onBack == null) WatchLook.title else WatchLook.barName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() }.testTag(tag))
        actions()
    }
}

/** The name of a part of a page; with an arrow right behind it when there is more, and then all of it opens. */
@Composable internal fun WatchHeading(title: String, tag: String, sign: ImageVector? = null, edge: Dp = WatchLook.edge, onAll: (() -> Unit)? = null) {
    Row(Modifier.padding(start = edge - WatchLook.badgePadH).heightIn(min = WatchLook.touch).clip(RoundedCornerShape(WatchLook.chipCorner)).then(if (onAll == null) Modifier else Modifier.clickable(role = Role.Button, onClick = hapticClick(onAll)).testTag("$tag:all")).padding(horizontal = WatchLook.badgePadH), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH)) {
        if (sign != null) Icon(sign, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon))
        Text(title, color = White, style = WatchLook.heading, modifier = Modifier.weight(1f, fill = false).semantics { heading() }.testTag(tag))
        if (onAll != null) Icon(WatchSigns.Right, string(R.string.see_all), tint = White, modifier = Modifier.size(WatchLook.menuIcon))
    }
}

/** [arrow]: it opens a choice. */
@Composable internal fun WatchChip(label: String, chosen: Boolean, tag: String, arrow: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.height(WatchLook.touch).selectable(chosen, remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = WatchLook.chip).clip(RoundedCornerShape(WatchLook.chipCorner)).background(shade(if (chosen) WatchLook.chosen else WatchLook.pill)).padding(horizontal = WatchLook.chipEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH)) {
            val ink = shade(if (chosen) WatchLook.onChosen else White); Text(label, color = ink, style = WatchLook.button, maxLines = 1); if (arrow) Icon(WatchSigns.Down, null, tint = ink, modifier = Modifier.size(WatchLook.card)) }
    }
}
@Composable internal fun <T> WatchChips(all: List<T>, chosen: T, tag: String, label: (T) -> String, edge: Dp = WatchLook.edge, onChoose: (T) -> Unit) =
    LazyRow(Modifier.fillMaxWidth().testTag(tag), contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        items(all) { one -> WatchChip(label(one), one == chosen, "$tag:${label(one)}") { onChoose(one) } } }

/** A video's still: the sharp one, or the small one that every video has. */
@Composable internal fun WatchStill(id: String, modifier: Modifier = Modifier, large: Boolean = true) {
    var sharp by remember(id) { mutableStateOf(large) }
    val real = LocalWatchChoices.current?.on(WatchSwitch.RealPictures) == true && isVideoId(id)
    AsyncImage(if (real) realPicture(id, sharp) else watchPicture(id, sharp), null, modifier.background(WatchLook.slot), contentScale = ContentScale.Crop, onError = { sharp = false })
}
@Composable internal fun WatchFace(url: String?, name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(WatchLook.soft), contentAlignment = Alignment.Center) {
        if (url == null) Text(name.trim().take(1).uppercase(), color = White, style = WatchLook.button)
        else AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** A face; while its channel is live, with a ring around it and the word at its lower edge, as at YouTube. [modifier] is the face's own, the word lies over it. */
@Composable internal fun WatchLiveFace(url: String?, name: String, size: Dp, live: Boolean, modifier: Modifier = Modifier) {
    if (!live) { WatchFace(url, name, size, modifier); return }
    Box(contentAlignment = Alignment.BottomCenter) {
        WatchFace(url, name, size - WatchLook.dot * 2, modifier.border(WatchLook.badgePadV, WatchLook.live, CircleShape).padding(WatchLook.dot))
        val edge = RoundedCornerShape(WatchLook.dot); Text(string(R.string.watch_live).uppercase(), color = WatchLook.onAccent, style = WatchLook.tab, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            modifier = Modifier.offset(y = WatchLook.dot).background(WatchLook.ground, edge).padding(WatchLook.thinLine).background(WatchLook.live, edge).padding(horizontal = WatchLook.dot).testTag("watch_live_face")) }
}
/** The tick behind the name of a channel that YouTube knows. [said] where the row is not read out as one. */
@Composable internal fun WatchKnown(modifier: Modifier = Modifier, said: Boolean = true) = Icon(WatchSigns.Verified, if (said) string(R.string.watch_verified) else null, tint = WatchLook.dim, modifier = modifier.size(WatchLook.chipEdge))

/** How old a video is, or when it begins, in the hours this phone counts in. */
@Composable internal fun whenOf(video: WatchVideo): String = if (video.startsAt <= 0L) video.age else ageOrStart(video, DateFormat.is24HourFormat(LocalContext.current))
/** What stands under a title; [named] says whose it is, [numbers] how often it was seen and when. Under that YouTube's own small labels. */
@Composable private fun Facts(video: WatchVideo, named: Boolean, modifier: Modifier = Modifier, numbers: Boolean = true) = Column(modifier, Arrangement.spacedBy(WatchLook.dot)) {
    val views = if (numbers) video.views else ""; val age = if (numbers) whenOf(video) else ""; val waits = video.live || video.upcoming
    if (!named || video.channel.isBlank()) CardFacts("", views, age, waits)
    else Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeRise), verticalAlignment = Alignment.CenterVertically) { ChannelName(video, Modifier.weight(1f, fill = false)); if (views.isNotBlank() || age.isNotBlank()) CardFacts("", views, age, waits) }
    Labels(video)
}
@Composable private fun ChannelName(video: WatchVideo, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(WatchLook.dot), Alignment.CenterVertically) {
    JustThere { Text(video.channel, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).nameToChannel(video.channelId, video.channel)) }; if (video.verified) WatchKnown(said = false) }
/** "4K", "CC", "New": the short ones of YouTube's marks. The long ones speak of shops and sponsors. */
private val WatchVideo.labels get() = marks.filter { it.length <= LABEL_LONGEST }.take(LABELS)
@Composable private fun Labels(video: WatchVideo) { val marks = video.labels; if (!video.members && marks.isEmpty()) return
    Row(Modifier.testTag("watch_labels:${video.id}"), Arrangement.spacedBy(WatchLook.dot)) {
        if (video.members) Label(string(R.string.watch_members_only), WatchLook.chatMember, WatchSigns.Star); marks.forEach { Label(it, WatchLook.dim) } } }
private const val LABELS = 3; private const val LABEL_LONGEST = 5
@Composable private fun Label(words: String, ink: Color, sign: ImageVector? = null) = Row(Modifier.clip(RoundedCornerShape(WatchLook.dot)).background(WatchLook.soft).padding(horizontal = WatchLook.dot, vertical = WatchLook.thinLine), Arrangement.spacedBy(WatchLook.badgePadV), Alignment.CenterVertically) {
    if (sign != null) Icon(sign, null, tint = ink, modifier = Modifier.size(WatchLook.badgeRise)); Text(words, color = ink, style = WatchLook.small, maxLines = 1) }

/** Over a still: its length or that it is live, and how much of it was watched. */
@Composable internal fun BoxScope.StillMarks(video: WatchVideo) {
    val text = when { video.live -> string(R.string.watch_live); video.upcoming -> string(R.string.watch_upcoming); video.seconds > 0 -> clock(video.seconds); else -> null }
    if (text != null) Box(Modifier.align(Alignment.BottomEnd).padding(end = WatchLook.gap, bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.badgeCorner)).background(if (video.live) WatchLook.live else WatchLook.badge)
        .padding(horizontal = WatchLook.badgePadH, vertical = WatchLook.badgePadV)) { Text(text, color = if (video.live) WatchLook.onAccent else Color.White, style = WatchLook.length) }
    PickMark(video); val watched = watchedPart(video)
    if (watched > 0 && LocalWatchChoices.current?.on(WatchSwitch.Places) != false) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(WatchLook.line).background(Color.White.copy(alpha = .3f))) {
        Box(Modifier.fillMaxWidth(watched / 100f).height(WatchLook.line).background(WatchLook.accent)) }
}

/** What YouTube or this phone knows, whichever is further on. */
@Composable private fun watchedPart(video: WatchVideo): Int = maxOf(video.watched, LocalWatchPlaces.current[video.id] ?: 0)
@Composable private fun Modifier.seen(video: WatchVideo): Modifier = if (watchedPart(video) >= SEEN && LocalWatchChoices.current?.on(WatchSwitch.DimSeen) == true) alpha(.5f) else this
private const val SEEN = 90

private fun spoken(video: WatchVideo) = listOf(video.title, watchLine(video), if (video.live) string(R.string.watch_live) else if (video.seconds > 0) clock(video.seconds) else "", if (video.members) string(R.string.watch_members_only) else "").plus(video.labels).filter { it.isNotBlank() }.joinToString(", ")

/** True on a channel's own page, where its videos need not say whose they are. */
internal val LocalOwnPage = staticCompositionLocalOf { false }

/** How many big cards fit beside each other. */
@Composable internal fun cardsBeside(): Int = (LocalConfiguration.current.screenWidthDp.dp / WatchLook.cardLeast).toInt().coerceIn(1, 4)
/** Big cards one under another, or [beside] each other where there is room. */
internal fun LazyListScope.cards(videos: List<WatchVideo>, beside: Int, card: @Composable (WatchVideo) -> Unit) {
    if (beside == 1) return items(videos, { it.key }, { "card" }) { Box(arrives()) { card(it) } }
    items(videos.chunked(beside), { "row:${it.first().key}" }, { "cards" }) { row -> Row(arrives().fillMaxWidth().padding(horizontal = WatchLook.gap), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        row.forEach { Box(Modifier.weight(1f).clip(RoundedCornerShape(WatchLook.rowCorner))) { card(it) } }; repeat(beside - row.size) { Box(Modifier.weight(1f)) } } }
}

/** The big card: the still from edge to edge, then who, what and when. */
@Composable internal fun WatchCard(video: WatchVideo, onOpen: (WatchVideo) -> Unit, onMenu: (WatchVideo) -> Unit, modifier: Modifier = Modifier, under: Dp = WatchLook.cardUnder) {
    val still = rememberStillPlace(); val touch = LocalWatchTouch.current; val picks = LocalPicks.current; val asks = LocalReminds.current
    Column(modifier.fillMaxWidth().combinedClickable(onLongClick = { uiHaptic(HapticCue.Peek); onMenu(video) }, onLongClickLabel = string(R.string.watch_options), role = Role.Button) { if (picks?.turn(video) != true) { uiHaptic(); touch.from = still.bounds(); onOpen(video) } }
        .semantics(mergeDescendants = true) { contentDescription = spoken(video); customActions = cardActions(video, asks) }.padding(bottom = under).testTag("watch_card:${video.id}")) {
        Box(Modifier.fillMaxWidth().aspectRatio(WIDE).stillPlace(still)) { WatchStill(video.id, Modifier.fillMaxSize().seen(video)); val preview = LocalPreview.current; val moves = preview?.of == video.id && preview.moves; if (!moves) StillMarks(video); if (preview != null) MovingStill(preview, video.id); if (moves && video.live) StillMarks(video) }
        Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.dotsIn, top = WatchLook.textTop), horizontalArrangement = Arrangement.spacedBy(WatchLook.avatarGap)) {
            val own = LocalOwnPage.current
            if (video.channel.isNotBlank() && !own) WatchLiveFace(video.avatar, video.channel, WatchLook.avatar, video.live, Modifier.toChannel(video.channelId, video.channel))
            Column(Modifier.weight(1f)) {
                Text(shownTitle(video.id, video.title), color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Facts(video, !own, Modifier.padding(top = WatchLook.badgePadH)); if (video.upcoming) RemindPill(video)
            }
            WatchDots("watch_dots:${video.id}") { onMenu(video) }
        }
    }
}

/** How a row stands: as in most lists, close together on a channel's Home, or as History has it. */
internal enum class RowKind { Plain, Close, Seen }
/** The small row: Up next, search inside lists, history. */
@Composable internal fun WatchRow(video: WatchVideo, onOpen: (WatchVideo) -> Unit, onMenu: (WatchVideo) -> Unit, modifier: Modifier = Modifier, kind: RowKind = RowKind.Plain) {
    val still = rememberStillPlace(); val touch = LocalWatchTouch.current; val picks = LocalPicks.current; val asks = LocalReminds.current
    Row(modifier.fillMaxWidth().combinedClickable(onLongClick = { uiHaptic(HapticCue.Peek); onMenu(video) }, onLongClickLabel = string(R.string.watch_options), role = Role.Button) { if (picks?.turn(video) != true) { uiHaptic(); touch.from = still.bounds(); onOpen(video) } }
        .semantics(mergeDescendants = true) { contentDescription = spoken(video); customActions = cardActions(video, asks) }.padding(start = WatchLook.edge, top = WatchLook.headingTop, bottom = WatchLook.headingTop).testTag("watch_row:${video.id}"), horizontalArrangement = Arrangement.spacedBy(WatchLook.rowGap)) {
        val own = LocalOwnPage.current; val close = kind != RowKind.Plain
        Box(Modifier.width(if (own && !close) WatchLook.ownPicture else WatchLook.rowPicture).aspectRatio(WIDE).stillPlace(still).clip(RoundedCornerShape(WatchLook.rowCorner))) { WatchStill(video.id, Modifier.fillMaxSize().seen(video), large = false); StillMarks(video) }
        Column(Modifier.weight(1f).padding(top = WatchLook.badgePadV)) {
            Text(shownTitle(video.id, video.title), color = White, style = if (close) WatchLook.rowName else WatchLook.name, maxLines = if (kind == RowKind.Seen || own && !close) 3 else 2, overflow = TextOverflow.Ellipsis)
            if ((!own || close) && video.channel.isNotBlank()) ChannelName(video, Modifier.padding(top = WatchLook.badgePadH))
            if (close) { val facts = listOf(cardViews(video.views, video.live || video.upcoming), shortAge(whenOf(video))).filter { it.isNotBlank() }.joinToString(" · "); if (facts.isNotEmpty()) Text(facts, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis); Labels(video) }
            else Facts(video, false, Modifier.padding(top = WatchLook.badgePadH)); if (video.upcoming) RemindPill(video)
            if (video.addedBy.isNotBlank()) Text(video.addedBy, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        WatchDots("watch_dots:${video.id}", upright = kind == RowKind.Seen) { onMenu(video) }
    }
}

/** [named] says whose it is; on its own channel's page only how often and when. */
@Composable internal fun WatchContinueCard(video: WatchVideo, onOpen: (WatchVideo) -> Unit, onMenu: (WatchVideo) -> Unit, named: Boolean = true, dots: Boolean = false) {
    val still = rememberStillPlace(); val touch = LocalWatchTouch.current; val picks = LocalPicks.current; val asks = LocalReminds.current
    Column(Modifier.width(WatchLook.continueCard).combinedClickable(onLongClick = { uiHaptic(HapticCue.Peek); onMenu(video) }, onLongClickLabel = string(R.string.watch_options), role = Role.Button) { if (picks?.turn(video) != true) { uiHaptic(); touch.from = still.bounds(); onOpen(video) } }
        .semantics(mergeDescendants = true) { contentDescription = spoken(video); customActions = cardActions(video, asks) }.testTag("watch_continue:${video.id}")) {
        Box(Modifier.fillMaxWidth().aspectRatio(WIDE).stillPlace(still).clip(RoundedCornerShape(WatchLook.rowCorner))) { WatchStill(video.id, Modifier.fillMaxSize().seen(video), large = false); StillMarks(video) }
        Row { Text(shownTitle(video.id, video.title), color = White, style = WatchLook.button, maxLines = 2, minLines = if (dots) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(top = WatchLook.gap)); if (dots) WatchDots("watch_dots:${video.id}") { onMenu(video) } }
        Facts(video, named || video.views.isBlank(), Modifier.padding(top = WatchLook.badgePadV), numbers = !dots)
    }
}

/** A Short's upright still with its title on it. */
@Composable internal fun WatchShortCard(short: WatchShort, modifier: Modifier = Modifier.size(WatchLook.shortWide, WatchLook.shortHigh), onMenu: ((WatchVideo) -> Unit)? = null, bare: Boolean = false, onOpen: (WatchShort) -> Unit) {
    var upright by remember(short.id) { mutableStateOf(true) }
    Box(modifier.then(if (bare) Modifier.clipToBounds() else Modifier.clip(RoundedCornerShape(WatchLook.shortCorner))).background(WatchLook.slot).clickable(role = Role.Button, onClickLabel = short.title) { uiHaptic(); onOpen(short) }.testTag("watch_short:${short.id}")) {
        AsyncImage(if (upright) short.picture else watchPicture(short.id, large = false), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { upright = false })
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to Color.Black.copy(alpha = .85f))))
        Column(Modifier.align(Alignment.BottomStart).padding(WatchLook.badgeRise)) {
            if (!bare) Text(shownTitle(short.id, short.title), color = Color.White, style = WatchLook.button, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (short.views.isNotBlank()) Text(short.views, color = Color.White, style = WatchLook.small, maxLines = 1)
        }
        if (onMenu != null) WatchDots("watch_dots:${short.id}", Modifier.align(Alignment.TopEnd).padding(top = WatchLook.gap)) { onMenu(short.asVideo().copy(short = true)) }
    }
}

@Composable internal fun WatchChannelRow(channel: WatchChannel, onOpen: (WatchChannel) -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); onOpen(channel) }.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag("watch_channel:${channel.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.chipEdge)) {
        WatchLiveFace(channel.avatar, channel.name, WatchLook.face, channel.live)
        Column(Modifier.weight(1f)) {
            WatchChannelName(channel, WatchLook.name)
            listOf(channel.handle, channel.subscribers).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }?.let { Text(it, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        trailing()
    }
}
/** A channel's name with its tick. */
@Composable internal fun WatchChannelName(channel: WatchChannel, style: TextStyle, modifier: Modifier = Modifier, lines: Int = 1, name: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
    Text(channel.name, color = White, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).then(name)); if (channel.verified) WatchKnown() }
@Composable internal fun WatchPlaylistRow(playlist: WatchPlaylist, onOpen: (WatchPlaylist) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); onOpen(playlist) }.padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop).testTag("watch_playlist:${playlist.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.rowGap)) {
        Stacked(playlist.picture, playlist.stack, WatchSigns.List, WatchLook.rowPicture, playlist.count)
        Column(Modifier.weight(1f)) { Text(playlist.title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            MadeBy(playlist, Modifier.padding(top = WatchLook.badgePadH)) }
    }
}

/** Whose list it is, which leads there, and that it is a list. */
@Composable internal fun MadeBy(playlist: WatchPlaylist, modifier: Modifier = Modifier) = Row(modifier) { val kind = string(R.string.watch_playlist)
    if (playlist.channel.isNotBlank()) JustThere { Text(playlist.channel, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).nameToChannel(playlist.channelId, playlist.channel)) }
    Text(if (playlist.channel.isBlank()) kind else " · $kind", color = WatchLook.dim, style = WatchLook.small, maxLines = 1) }

/** One of any kind, as it stands in search results and on channels. */
@Composable internal fun WatchAny(item: WatchItem, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit, small: Boolean = false, kind: RowKind = RowKind.Plain) = when (item) {
    is WatchVideo -> Column {
        if (small) WatchRow(item, { nav.show(it, model) }, onMenu, kind = kind) else WatchCard(item, { nav.show(it, model) }, onMenu, under = if (item.moment == null) WatchLook.cardUnder else WatchLook.badgeRise)
        item.moment?.let { moment -> MomentRow(item, moment) { nav.show(item, model, moment.startSeconds * 1000L) } } }
    is WatchShort -> WatchRow(WatchVideo(item.id, item.title, views = item.views, channelId = item.channelId), { nav.openShort(item) }, onMenu)
    is WatchChannel -> WatchChannelRow(item, { nav.open(WatchRoute.Channel(it.id, it.name)) })
    is WatchPost -> WatchPostCard(item, model, nav, onMenu)
    is WatchAside -> WatchAsideCard(item, model, nav)
    is WatchPlaylist -> if (item.special) SpecialRow(item, model, nav) else WatchPlaylistRow(item) { nav.open(it.route) }
}
/** The part of a video that fits what was searched for, close under its card; it begins there. */
@Composable private fun MomentRow(video: WatchVideo, moment: WatchMoment, onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.under).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill)
    .clickable(role = Role.Button, onClick = hapticClick(onOpen)).padding(WatchLook.headingTop).testTag("watch_moment:${video.id}"), Arrangement.spacedBy(WatchLook.badgeRise), Alignment.CenterVertically) {
    Box(Modifier.width(WatchLook.wordsPicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.headingTop)).background(WatchLook.slot)) { if (moment.picture != null) AsyncImage(moment.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    Column(Modifier.weight(1f)) { if (moment.label.isNotBlank()) Text(moment.label, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(moment.title, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Text(clock(moment.startSeconds), color = WatchLook.accent, style = WatchLook.button, modifier = Modifier.padding(end = WatchLook.badgePadH))
}
/** A video on its page, a Short among Shorts. */
internal fun WatchNav.show(video: WatchVideo, model: WatchModel, startMs: Long = 0L) = if (video.short) openShort(WatchShort(video.id, video.title, video.views, video.channelId)) else model.play(video, startMs)

@Composable internal fun ColumnScope.WatchMenuRow(icon: ImageVector?, label: String, tag: String, value: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick(onClick)).padding(horizontal = WatchLook.inset, vertical = WatchLook.headingTop).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.inset)) {
        if (icon != null) Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Text(label, color = White, style = WatchLook.menu, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) Text(value, color = WatchLook.dim, style = WatchLook.button)
    }
}

// ---- while it loads

@Composable private fun rememberPulse(): State<Float> = if (LocalMotionPolicy.current.reduced) remember { mutableFloatStateOf(.8f) } else
    rememberInfiniteTransition(label = "watch waiting").animateFloat(.5f, 1f, infiniteRepeatable(tween(GlassMotion.breatheMs, easing = GlassMotion.breathEasing), RepeatMode.Reverse), label = "watch waiting")
@Composable private fun Bar(pulse: State<Float>, share: Float, height: Dp) = Box(Modifier.padding(bottom = WatchLook.gap).fillMaxWidth(share).height(height).graphicsLayer { alpha = pulse.value }.background(WatchLook.soft, RoundedCornerShape(WatchLook.barCorner)))

/** The shape of big cards before they come. */
@Composable internal fun WatchWaiting(cards: Int = 3) {
    val pulse = rememberPulse()
    Column(Modifier.fillMaxWidth().testTag("watch_waiting").clearAndSetSemantics { contentDescription = string(R.string.watch_loading); liveRegion = LiveRegionMode.Polite }) {
        repeat(cards) {
            Box(Modifier.fillMaxWidth().aspectRatio(WIDE).graphicsLayer { alpha = pulse.value }.background(WatchLook.slot))
            Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.edge, top = WatchLook.textTop, bottom = WatchLook.under), horizontalArrangement = Arrangement.spacedBy(WatchLook.avatarGap)) {
                Box(Modifier.size(WatchLook.avatar).graphicsLayer { alpha = pulse.value }.background(WatchLook.soft, CircleShape))
                Column(Modifier.weight(1f)) { Bar(pulse, .84f, WatchLook.barHigh); Bar(pulse, .53f, WatchLook.barHigh); Bar(pulse, .4f, WatchLook.barLow) }
            }
        }
    }
}
@Composable internal fun WatchRowsWaiting(rows: Int = 5) {
    val pulse = rememberPulse()
    Column(Modifier.fillMaxWidth().testTag("watch_waiting").clearAndSetSemantics { contentDescription = string(R.string.watch_loading); liveRegion = LiveRegionMode.Polite }) {
        repeat(rows) { Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop), horizontalArrangement = Arrangement.spacedBy(WatchLook.rowGap)) {
            Box(Modifier.width(WatchLook.rowPicture).aspectRatio(WIDE).graphicsLayer { alpha = pulse.value }.background(WatchLook.slot, RoundedCornerShape(WatchLook.rowCorner)))
            Column(Modifier.weight(1f)) { Spacer(Modifier.height(WatchLook.gap)); Bar(pulse, .9f, WatchLook.barHigh); Bar(pulse, .6f, WatchLook.barHigh); Bar(pulse, .4f, WatchLook.barLow) } } }
    }
}
internal const val WIDE = 16f / 9f
internal fun Modifier.clickableRound(label: String, tag: String, onClick: () -> Unit): Modifier = clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).semantics { contentDescription = label }.testTag(tag)
