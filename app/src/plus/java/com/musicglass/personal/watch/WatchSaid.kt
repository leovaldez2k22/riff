package com.musicglass.personal.watch

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.BarMark
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Comments that outlast the page they stood on: those the user kept, and those the user wrote from Riff or that were seen to be theirs.
 * Also where the moments that comments name lie on the video's line.
 */

/** [kept]: put aside by the user; [own]: written by the user. One that is neither is gone. */
internal data class SaidOne(val id: String, val video: WatchVideo?, val author: String, val authorId: String?, val face: String?, val text: String, val at: Long, val kept: Boolean, val own: Boolean) {
    fun thing() = Thing(ThingKind.Said, id, buildJsonObject { video?.let { put("video", it.brief()) }; put("author", author); authorId?.let { put("authorId", it) }; face?.let { put("face", it) }; put("text", text); put("kept", kept); put("own", own) }, at)
    companion object { fun of(thing: Thing): SaidOne = thing.body.let { SaidOne(thing.id, it["video"]?.let(::briefVideo), it["author"].string.orEmpty(), it["authorId"].string, it["face"].string, it["text"].string.orEmpty(), thing.at, it["kept"].flag, it["own"].flag) } }
}
internal fun WatchStore.saidOnes(scope: String): List<SaidOne> = things(scope, ThingKind.Said).map(SaidOne::of).sortedByDescending { it.at }
/** Changes what is known of a comment; when nothing is left to know it goes. */
internal fun WatchStore.said(scope: String, id: String, first: SaidOne?, how: (SaidOne) -> SaidOne) { val was = thing(scope, ThingKind.Said, id)?.let(SaidOne::of) ?: first ?: return; val now = how(was)
    if (!now.kept && !now.own) drop(scope, ThingKind.Said, id) else if (now != was || first != null) keep(scope, now.thing()) }

private fun WatchModel.asSaid(one: WatchComment, text: String): SaidOne { val about = if (shortPlays) shortNow?.video?.copy(short = true) else known?.video?.takeIf { it.id == video?.id } ?: video; return SaidOne(one.id, about, one.author, one.authorId, one.avatar, text, System.currentTimeMillis(), kept = false, own = false) }
internal fun WatchModel.keepSaid(one: WatchComment, text: String, on: Boolean) { val new = asSaid(one, text); change { said(owner, one.id, new) { it.copy(kept = on) } }; notice(string(if (on) R.string.watch_said_kept else R.string.watch_said_let_go)) }
/** What the user wrote is remembered as it stands now, and forgotten once it is deleted. */
@Composable internal fun RemembersOwn(one: WatchComment, text: String, model: WatchModel) { if (one.own && !model.choices.on(WatchSwitch.Private)) LaunchedEffect(one.id, text) { val new = model.asSaid(one, text)
    val known = withContext(Dispatchers.IO) { model.store.thing(model.owner, ThingKind.Said, one.id)?.let(SaidOne::of) }; if (known == null || !known.own || known.text != text) model.change { said(model.owner, one.id, new) { it.copy(own = true, text = text) } } } }
internal fun WatchModel.unsaid(id: String) = change { said(owner, id, null) { it.copy(own = false) } }
@Composable internal fun ColumnScope.SaidRow(one: WatchComment, text: String, model: WatchModel, close: () -> Unit) { val kept = model.kept(false) { thing(model.owner, ThingKind.Said, one.id)?.let(SaidOne::of)?.kept == true }
    WatchMenuRow(if (kept) WatchSigns.Saved else WatchSigns.Save, string(if (kept) R.string.watch_said_drop else R.string.watch_said_keep), "watch_written_keep") { close(); model.keepSaid(one, text, !kept) } }

/** Where Google lists everything an account ever wrote under videos. */
private const val EVERYTHING_SAID = "https://www.youtube.com/feed/history/comment_history"
@Composable internal fun WatchSaidScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { var own by rememberSaveable { mutableStateOf(false) }; val all = model.kept(null as List<SaidOne>?) { saidOnes(model.owner) }; val context = LocalContext.current
    var menu by remember { mutableStateOf<SaidOne?>(null) }; val shown = all?.filter { if (own) it.own else it.kept }
    UnderTop(string(R.string.watch_said), "watch_said_top", nav, padding, "watch_said", {}) {
        item("which") { WatchChips(listOf(false, true), own, "watch_said_which", { string(if (it) R.string.watch_said_yours else R.string.watch_said_saved) }) { own = it } }
        if (own) item("everything") { Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(EVERYTHING_SAID))) }.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge).testTag("watch_said_everything"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
            Icon(WatchSigns.Open, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon)); Text(string(R.string.watch_said_everything), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.weight(1f)) } }
        if (shown != null && shown.isEmpty()) item("none") { ContentEmpty(string(if (own) R.string.watch_said_none_own else R.string.watch_said_none), Modifier.padding(horizontal = WatchLook.edge)) }
        items(shown.orEmpty(), { it.id }) { one -> Row(Modifier.fillMaxWidth().then(arrives()).clickable(role = Role.Button) { uiHaptic(); one.video?.let { if (it.short) nav.openShort(WatchShort(it.id, it.title)) else model.play(it) } }.padding(start = WatchLook.edge, top = WatchLook.gap, bottom = WatchLook.gap).testTag("watch_said:${one.id}"), Arrangement.spacedBy(WatchLook.badgeEdge)) {
            WatchFace(one.face, one.author.removePrefix("@"), WatchLook.chip); Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(one.author, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(one.text, color = White, style = WatchLook.talk, maxLines = 6, overflow = TextOverflow.Ellipsis); one.video?.let { Text(shownTitle(it.id, it.title), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            WatchRound(WatchSigns.Dots, string(R.string.watch_options), "watch_said_more:${one.id}") { menu = one } } } }
    menu?.let { one -> WrittenMenu(one.author, one.text, one.authorId?.let { id -> { nav.open(WatchRoute.Channel(id, one.author)) } }, more = { close -> WatchMenuRow(WatchSigns.Close, string(R.string.watch_said_drop), "watch_said_drop") { close(); model.change { said(model.owner, one.id, null) { if (own) it.copy(own = false) else it.copy(kept = false) } } } }) { menu = null } } }

/** A comment for the switch "From the creator": theirs, or one they answered. */
internal fun WatchComment.fromMaker() = byCreator || makerSaid
@Composable internal fun MakerChip(on: Boolean, onChange: (Boolean) -> Unit) = Box(Modifier.padding(start = WatchLook.edge)) { WatchChip(string(R.string.watch_talk_maker), on, "watch_talk_maker") { onChange(!on) } }

/** The moments of [all] as marks on a line of [lengthMs]: those that would lie on each other are one, and there are never more than can be told apart. */
internal fun saidMarks(all: List<WatchComment>, lengthMs: Long): List<BarMark> { if (lengthMs <= 0) return emptyList(); val apart = lengthMs / SAID_PLACES; var last = Long.MIN_VALUE / 2
    return all.mapNotNull { it.moment }.map { it * 1000L }.filter { it in 1 until lengthMs }.sorted().mapNotNull { at -> if (at - last < apart) null else { last = at; BarMark(at, at + 1, WatchLook.talkLine) } } }
private const val SAID_PLACES = 120
/** Asked for once the video plays, for the start is not to wait for it. */
@Composable internal fun rememberSaidMarks(video: WatchVideo, lengthMs: Long, model: WatchModel): List<BarMark> { val about = model.known?.takeIf { it.video.id == video.id }; val token = about?.comments?.takeIf { hasMoments(about) }; val wants = model.choices.on(WatchSwitch.TalkMarks) && model.choices.on(WatchSwitch.Comments)
    if (wants && token != null) LaunchedEffect(token) { delay(MARKS_WAIT_MS); model.talk.timed.learn(token) }
    val all = if (wants && token != null) model.talk.timed.of(token) else null; return remember(all, lengthMs) { saidMarks(all.orEmpty(), lengthMs) } }
private const val MARKS_WAIT_MS = 2_500L
