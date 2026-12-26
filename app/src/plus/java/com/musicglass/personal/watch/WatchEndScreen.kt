package com.musicglass.personal.watch

import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import coil3.compose.AsyncImage
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.roundToInt

/** Where a picture of this [ratio] lies in a room of [wide] by [high], as large as fits. */
internal fun fitted(wide: Float, high: Float, ratio: Float): Rect { if (wide <= 0f || high <= 0f || ratio <= 0f) return Rect.Zero
    val across = minOf(wide, high * ratio); val tall = across / ratio; return Rect((wide - across) / 2, (high - tall) / 2, (wide + across) / 2, (high + tall) / 2) }

/** The corner of a room of [wide] by [high] where something of [size] covers the least of what is [taken]; the first of them where several are free. */
internal fun freeCorner(taken: List<Rect>, wide: Float, high: Float, size: Size): Alignment = listOf(Alignment.TopEnd to Offset(wide - size.width, 0f), Alignment.TopStart to Offset.Zero, Alignment.BottomEnd to Offset(wide - size.width, high - size.height), Alignment.BottomStart to Offset(0f, high - size.height))
    .minBy { (_, at) -> val here = Rect(at, size); taken.sumOf { val both = here.intersect(it); (maxOf(both.width, 0f) * maxOf(both.height, 0f)).toDouble() } }.first

/** Whether a video can have anything over its end: no live one, no Short, and nothing that is not YouTube's. */
internal fun endsWithMore(video: WatchVideo) = !video.live && !video.upcoming && !video.short && isVideoId(video.id)

/**
 * What the maker of a video lays over its last seconds, each where YouTube has it, and before that the small word of a card.
 * It keeps out of the way of the controls ([clear] is false while they show), and "Hide" takes it away until the video is opened again: "Undo" in its place, or the options, bring it back.
 */
@Composable internal fun BoxScope.EndScreen(model: WatchModel, video: WatchVideo, lengthMs: Long, clear: Boolean) {
    if (!endsWithMore(video) || !model.choices.on(WatchSwitch.Ends) ) return
    var undoes by remember(video.id) { mutableStateOf(false) }; val place = remember(video.id) { arrayOf(Alignment.TopEnd) }; LaunchedEffect(undoes) { if (undoes) { delay(UNDO_MS); undoes = false } }
    if (model.endsHidden == video.id) { if (undoes && clear) EndPill(R.string.undo, "watch_end_undo", Modifier.align(place[0]).padding(WatchLook.gap)) { undoes = false; model.endsHidden = null }; return }
    val playback = model.playback; val context = LocalContext.current; val door = LocalChannelDoor.current; val motion = LocalMotionPolicy.current
    val mine by remember(playback, video.id) { derivedStateOf { playback.state.mediaId == mediaIdOf(video.id) } }
    // Whoever is signed in has the answer already, from their own history; else it is asked for once, and only by whoever stays until the end.
    val near by remember(playback, video.id, lengthMs) { derivedStateOf { mine && lengthMs >= LEAST_MS && playback.positionMs > lengthMs - ASKED_BEFORE_MS } }
    LaunchedEffect(video.id, near) { if (near) model.learnEnding(video) }
    val ending = WatchEndings.of(video.id) ?: return
    val over by remember(playback, ending) { derivedStateOf { if (mine) ending.over(playback.positionMs) else emptyList() } }; val teased by remember(playback, ending) { derivedStateOf { if (mine) ending.teased(playback.positionMs) else null } }
    var maker by remember(video.id) { mutableStateOf<WatchChannel?>(null) }; var list by remember(video.id) { mutableStateOf(false) }
    fun go(goal: EndGoal, title: String, face: String?, subscribed: Boolean?) { uiHaptic(); when (goal) {
        is EndGoal.Video -> model.play(WatchVideo(goal.id, title))
        is EndGoal.Playlist -> WatchInbox.value = WatchLink.List(goal.id, goal.start)
        is EndGoal.Channel -> maker = WatchChannel(goal.id, title, face, subscribed = subscribed)
        is EndGoal.Link -> { if (watchLinkOf(goal.url) != null) model.full = false; openWritten(context, goal.url, model.choices.on(WatchSwitch.Straight)) } } }
    val comes = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)); val goes = fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))
    // What fades away is still what it was.
    val last = remember(ending) { LastEnds() }; if (over.isNotEmpty()) last.over = over; teased?.let { last.card = it }
    AnimatedVisibility(clear && over.isNotEmpty(), Modifier.matchParentSize(), enter = comes, exit = goes) { BoxWithConstraints(Modifier.fillMaxSize().testTag("watch_end_screen")) {
        val room = fitted(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), playback.state.videoAspectRatio); val density = LocalDensity.current
        last.over.forEach { one -> val wide = room.width * one.width; val high = wide / one.shape
            EndTile(one, Modifier.offset { IntOffset((room.left + room.width * one.left).roundToInt(), (room.top + room.height * one.top).roundToInt()) }.size(with(density) { wide.toDp() }, with(density) { high.toDp() })) { go(one.goal, one.title, one.picture, one.subscribed) } }
        // It goes by all that is still to come, so that it does not change its place while things appear.
        val hides = with(density) { Size((WatchLook.touch * 2).toPx(), (WatchLook.touch + WatchLook.gap).toPx()) }
        val corner = remember(ending, room, hides) { freeCorner(ending.elements.map { val left = room.left + room.width * it.left; val top = room.top + room.height * it.top; val wide = room.width * it.width; Rect(left, top, left + wide, top + wide / it.shape) }, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), hides) }
        EndPill(R.string.watch_end_hide, "watch_end_hide", Modifier.align(corner).padding(WatchLook.gap)) { place[0] = corner; undoes = true; model.endsHidden = video.id }
    } }
    AnimatedVisibility(clear && teased != null && over.isEmpty(), Modifier.align(Alignment.TopEnd).padding(WatchLook.gap), enter = comes, exit = goes) { last.card?.let { card ->
        Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); list = true }.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("watch_card_teaser"), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.heightIn(min = WatchLook.chip).background(WatchLook.badge, CircleShape).padding(horizontal = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
                Icon(WatchSigns.Info, null, tint = Color.White, modifier = Modifier.size(WatchLook.card)); Text(card.teaser, color = Color.White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = WatchLook.rowPicture)) } } } }
    if (list) WatchPanel({ list = false }) { Text(string(R.string.watch_cards), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).semantics { heading() })
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = WatchLook.badgeEdge).testTag("watch_cards")) { ending.cards.forEachIndexed { at, card -> CardRow(card, at) { list = false; go(card.goal, card.title, card.picture, null) } } } }
    maker?.let { channel -> WatchPanel({ maker = null }) { Column(Modifier.fillMaxWidth().padding(bottom = WatchLook.gap).testTag("watch_end_maker")) {
        WatchChannelRow(channel, { maker = null; model.full = false; door?.open(channel.id, channel.name) }) { FollowButton(channel, model) } } } }
}
private class LastEnds { var over: List<EndElement> = emptyList(); var card: EndCard? = null }
/** A shorter video has no such end. */
private const val LEAST_MS = 25_000L
/** YouTube lays it over at most the last twenty seconds. */
private const val ASKED_BEFORE_MS = 35_000L
private const val UNDO_MS = 6_000L

@Composable private fun EndTile(one: EndElement, modifier: Modifier, onClick: () -> Unit) { val round = one.goal is EndGoal.Channel; val shape = if (round) CircleShape else RoundedCornerShape(WatchLook.rowCorner)
    val said = listOf(one.title, one.more).filter { it.isNotBlank() }.joinToString(", ").ifBlank { string(if (round) R.string.watch_open_channel else R.string.watch_video) }
    Box(modifier.clip(shape).background(WatchLook.raised).border(WatchLook.thinLine, Color.White.copy(alpha = .55f), shape).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = said }.testTag("watch_end:${one.goal.tag}")) {
        val face = one.picture ?: (one.goal as? EndGoal.Video)?.let { watchPicture(it.id, large = false) }
        if (face != null) AsyncImage(face, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        if (!round && one.title.isNotBlank()) Text(one.title, color = Color.White, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().background(Brush.verticalGradient(listOf(WatchLook.badge, Color.Transparent))).padding(horizontal = WatchLook.badgePadH, vertical = WatchLook.badgePadV))
        if (!round && one.length.isNotBlank()) Text(one.length, color = Color.White, style = WatchLook.length, maxLines = 1, modifier = Modifier.align(Alignment.BottomEnd).padding(WatchLook.dot).background(WatchLook.badge, RoundedCornerShape(WatchLook.dot)).padding(horizontal = WatchLook.dot))
    } }
private val EndGoal.tag get() = when (this) { is EndGoal.Video -> id; is EndGoal.Playlist -> id; is EndGoal.Channel -> id; is EndGoal.Link -> "link" }

@Composable private fun EndPill(words: Int, tag: String, modifier: Modifier, onClick: () -> Unit) = Box(modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), contentAlignment = Alignment.Center) {
    Text(string(words), color = Color.White, style = WatchLook.small, modifier = Modifier.background(WatchLook.badge, CircleShape).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH)) }

@Composable private fun CardRow(card: EndCard, at: Int, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = onClick).padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag("watch_card:$at"), Arrangement.spacedBy(WatchLook.rowGap), Alignment.CenterVertically) {
    val round = card.goal is EndGoal.Channel
    Box((if (round) Modifier.size(WatchLook.face).clip(CircleShape) else Modifier.width(WatchLook.sheetPicture).heightIn(min = WatchLook.face).clip(RoundedCornerShape(WatchLook.rowCorner))).background(WatchLook.slot)) { if (card.picture != null) AsyncImage(card.picture, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    Column(Modifier.weight(1f)) { Text(card.title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis); if (card.more.isNotBlank()) Text(card.more, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
