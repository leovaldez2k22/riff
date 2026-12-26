package com.musicglass.personal.watch

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** What YouTube's machine says the video is about: two lines, and all of it after a tap. */
@Composable internal fun SummaryCard(summary: String, modifier: Modifier = Modifier, open: Boolean = false) { var whole by remember(summary) { mutableStateOf(open) }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(onClickLabel = string(if (whole) R.string.watch_read_less else R.string.watch_read_more), role = Role.Button) { uiHaptic(); whole = !whole }
        .animateContentSize(GlassMotion.settle(LocalMotionPolicy.current)).padding(WatchLook.badgeEdge).testTag("watch_summary"), verticalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Icon(WatchSigns.Star, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.card))
            Text(string(if (whole) R.string.watch_summary_by else R.string.watch_summary), color = White, style = WatchLook.button, modifier = Modifier.weight(1f)); Icon(if (whole) WatchSigns.Up else WatchSigns.Down, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.roundIcon)) }
        Text(summary, color = White.copy(alpha = .9f), style = if (whole) WatchLook.body else WatchLook.small, maxLines = if (whole) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        if (whole) Text(string(R.string.watch_summary_note), color = WatchLook.dim, style = WatchLook.small) } }

/** YouTube's own app, whichever answers its address; Riff, which answers it too, is passed over. */
internal fun openInYouTube(context: Context, id: String): Boolean {
    for (address in listOf("vnd.youtube:$id", "https://www.youtube.com/watch?v=$id")) { val open = Intent(Intent.ACTION_VIEW, Uri.parse(address))
        val other = context.packageManager.queryIntentActivities(open, 0).map { it.activityInfo }.firstOrNull { it.packageName != context.packageName && it.packageName.contains("youtube") && !it.packageName.contains("music") } ?: continue
        try { context.startActivity(open.setClassName(other.packageName, other.name)); return true } catch (_: ActivityNotFoundException) { } catch (_: SecurityException) { } }
    return false }

/** Who is spoken of, or what is played, with a face for each. */
@Composable internal fun NamedRow(one: WatchNamedOne, onListen: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().then(if (onListen == null) Modifier else Modifier.clickable(onClickLabel = string(R.string.watch_play_in_listen), role = Role.Button) { uiHaptic(); onListen() }.testTag("watch_named:${one.name}")).heightIn(min = WatchLook.touch).padding(vertical = WatchLook.headingTop), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Box(Modifier.size(WatchLook.touch).clip(RoundedCornerShape(WatchLook.gap)).background(WatchLook.soft)) { if (one.picture != null) AsyncImage(one.picture, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    Column(Modifier.weight(1f)) { Text(one.name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis); if (one.about.isNotBlank()) Text(one.about, color = WatchLook.dim, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    if (onListen != null) Icon(WatchSigns.Note, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)) }
@Composable internal fun NoteCard(note: WatchNote, onOpen: (String) -> Unit) = Column(Modifier.fillMaxWidth().padding(top = WatchLook.gap).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).then(note.url?.let { url -> Modifier.clickable(onClickLabel = string(R.string.watch_learn_more), role = Role.Button) { uiHaptic(); onOpen(url) } } ?: Modifier).padding(WatchLook.badgeEdge).testTag("watch_note")) {
    if (note.title.isNotBlank()) Text(note.title, color = White, style = WatchLook.button); Text(note.text, color = White.copy(alpha = .86f), style = WatchLook.small) }

/** Everything that is said in the video, with its times; the line that is said now is lit, and a tap goes to one. */
@Composable internal fun ColumnScope.TranscriptSheet(video: WatchVideo, model: WatchModel, pulls: Modifier, onClose: () -> Unit) {
    SheetHeading(string(R.string.watch_transcript), "watch_transcript_close", pulls, onClose)
    var lines by remember(video.id) { mutableStateOf<List<SpokenLine>?>(null) }; var failed by remember(video.id) { mutableStateOf<Throwable?>(null) }; var tries by remember(video.id) { mutableStateOf(0) }
    LaunchedEffect(video.id, tries) { failed = null; model.words.offer(video); val all = model.words.tracks.orEmpty()
        val track = model.words.chosen?.let { it to null } ?: chooseTrack(all, wordLanguage(model.choices.pick(WatchPick.WordsLanguage)), 0) ?: all.firstOrNull()?.let { it to null }
        if (track == null) lines = emptyList() else model.catalog.spoken(track.first, track.second).onSuccess { lines = it.whole() }.onFailure { failed = it } }
    val all = lines; val list = rememberLazyListState(); val playback = model.playback
    val now by remember(all) { derivedStateOf { all?.indexOfLast { it.startMs <= playback.positionMs } ?: -1 } }
    // It goes along with the video until a finger takes it.
    LaunchedEffect(now) { if (now > 1 && !list.isScrollInProgress && list.layoutInfo.visibleItemsInfo.any { it.index in now - 2..now }) list.animateScrollToItem(now - 1) }
    LaunchedEffect(all) { if (all != null && now > 1) list.scrollToItem(now - 1) }
    if (failed != null) ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge))
    else if (all == null) Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) }
    else if (all.isEmpty()) Text(string(R.string.watch_transcript_none), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge))
    else LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_transcript_list"), list, PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) {
        itemsIndexed(all) { at, line -> Row(Modifier.fillMaxWidth().background(if (at == now) WatchLook.soft else androidx.compose.ui.graphics.Color.Transparent).clickable(role = Role.Button) { uiHaptic(); playback.seekTo(line.startMs) }.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge, vertical = WatchLook.gap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Box(Modifier.width(WatchLook.touch)) { Text(clock((line.startMs / 1000).toInt()), color = WatchLook.accent, style = WatchLook.small, modifier = Modifier.clip(CircleShape)) }
            Text(line.parts.joinToString("") { it.second }.trim(), color = if (at == now) White else White.copy(alpha = .8f), style = WatchLook.body, modifier = Modifier.weight(1f)) } } }
}
/** Lines with words in them, each once: captions made by a machine carry some of them twice. */
internal fun List<SpokenLine>.whole(): List<SpokenLine> { var before = ""; return filter { line -> val said = line.parts.joinToString("") { it.second }.trim(); (said.isNotEmpty() && said != before).also { if (it) before = said } } }

@Composable internal fun SheetPart(name: String) = Text(name, color = White, style = WatchLook.heading, modifier = Modifier.padding(top = WatchLook.inset, bottom = WatchLook.badgeEdge).semantics { heading() })
/** What its maker wrote, on a card of its own: the first lines, and all of it once asked for. */
@Composable internal fun Written(details: WatchDetails, onSeek: (Int) -> Unit, onOpen: (String) -> Unit) { var whole by rememberSaveable(details.description) { mutableStateOf(false) }; var cut by remember(details) { mutableStateOf(false) }; var turned by rememberSaveable(details.description) { mutableStateOf(false) }; val context = LocalContext.current; val other = if (turned) WatchTranslations.of(context).known(details.description) else null
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).padding(WatchLook.badgeEdge)) {
        SelectionContainer { Text(remember(details, other) { if (other == null) written(details.description, details.links, onSeek, onOpen) else written(other, linksAfter(details.description, details.links, other), onSeek, onOpen) }, color = White.copy(alpha = .9f), style = WatchLook.body, maxLines = if (whole) Int.MAX_VALUE else WRITTEN_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) cut = true }) }
        if (cut) Box(Modifier.heightIn(min = WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); whole = !whole }.testTag("watch_description_whole"), contentAlignment = Alignment.CenterStart) { Text(string(if (whole) R.string.watch_read_less else R.string.watch_more_dots), color = White, style = WatchLook.button) }
        TranslateLine(details.description, other != null) { turned = !turned } } }
private const val WRITTEN_LINES = 8
/** The chapters beside each other, the one that plays now with a white edge. */
@Composable internal fun ChapterCards(video: WatchVideo, all: List<WatchChapter>, model: WatchModel, onSeek: (Int) -> Unit) { val playback = model.playback; val now by remember(all) { derivedStateOf { all.indexOfLast { it.startSeconds * 1000L <= playback.positionMs } } }
    LazyRow(Modifier.fillMaxWidth().testTag("watch_chapter_cards"), rememberLazyListState(now.coerceAtLeast(0)), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { itemsIndexed(all) { at, one ->
        Column(Modifier.width(WatchLook.chapterCard).clip(RoundedCornerShape(WatchLook.rowCorner)).clickable(role = Role.Button) { uiHaptic(); onSeek(one.startSeconds) }.testTag("watch_chapter:$at"), Arrangement.spacedBy(WatchLook.badgePadH)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot).then(if (at == now) Modifier.border(WatchLook.badgePadV, White, RoundedCornerShape(WatchLook.rowCorner)) else Modifier)) { if (one.picture != null) AsyncImage(one.picture, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) else WatchStill(video.id, Modifier.matchParentSize(), large = false) }
            Text(one.title, color = White, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(clock(one.startSeconds), color = WatchLook.accent, style = WatchLook.small) } } } }
@Composable internal fun WideOutlined(label: String, tag: String, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.pairHigh).clip(CircleShape).border(WatchLook.thinLine, White.copy(alpha = .24f), CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), contentAlignment = Alignment.Center) { Text(label, color = White, style = WatchLook.button) }
