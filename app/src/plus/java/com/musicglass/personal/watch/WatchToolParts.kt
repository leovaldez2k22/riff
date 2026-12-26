package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.CapsuleSlider
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PillAction
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.SliderHaptics
import com.musicglass.personal.White
import com.musicglass.personal.keep.GIF_MOST_MS
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.KeptCut
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.ownServer
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The page of the options with everything that can be done with a video beyond watching it. */
@Composable internal fun ColumnScope.ToolRows(model: WatchModel, video: WatchVideo, onClose: () -> Unit) { val tools = model.tools; val open = model.open && !video.live
    fun sheet(which: ToolSheet) { onClose(); tools.sheet = which }
    if (open) { WatchMenuRow(WatchSigns.Loop, string(R.string.watch_tool_loop), "watch_tool_loop", if (tools.loops) "${clock((tools.loopFrom!! / 1000).toInt())}–${clock((tools.loopTo!! / 1000).toInt())}" else "") { onClose(); tools.strip = ToolStrip.Loop }
        WatchMenuRow(WatchSigns.Saved, string(R.string.watch_tool_mark), "watch_tool_mark") { sheet(ToolSheet.Mark) }
        if (tools.marked.isNotEmpty()) WatchMenuRow(WatchSigns.List, string(R.string.watch_marks), "watch_tool_marks", "${tools.marked.size}") { sheet(ToolSheet.Marks) }
        if (PlaybackModes.watch) WatchMenuRow(WatchSigns.Next, string(R.string.watch_tool_frames), "watch_tool_frames") { onClose(); model.playback.pause(); tools.strip = ToolStrip.Frames } }
    if (model.open && PlaybackModes.watch) WatchMenuRow(WatchSigns.Copy, string(R.string.watch_tool_picture), "watch_tool_picture") { onClose(); tools.picture() }
    if (open) WatchMenuRow(WatchSigns.Load, string(R.string.watch_tool_part), "watch_tool_part") { sheet(ToolSheet.Part) }
    if (model.open && PlaybackModes.watch) WatchMenuRow(WatchSigns.Sun, string(R.string.watch_tool_look), "watch_tool_look", if (tools.look != null) string(R.string.watch_on) else "") { sheet(ToolSheet.Look) }
    WatchMenuRow(WatchSigns.Moon, string(R.string.watch_tool_stop), "watch_tool_stop", if (tools.stopAfter > 0) quantity(R.plurals.watch_stop_n, tools.stopAfter) else string(R.string.watch_off)) { sheet(ToolSheet.Stop) }
    if (video.channelId != null) WatchMenuRow(WatchSigns.Account, string(R.string.watch_tool_channel), "watch_tool_channel", string(if (tools.manner(video.channelId) != null) R.string.watch_on else R.string.watch_off)) { sheet(ToolSheet.Channel) }
    if (model.twin.of != null) WatchMenuRow(WatchSigns.Close, string(R.string.watch_twin_close), "watch_tool_twin") { onClose(); model.twin.close() }
}

/** A small button with a word, as they stand in the bar of a tool. */
@Composable internal fun ToolButton(words: String, tag: String, icon: ImageVector? = null, chosen: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Row(Modifier.heightIn(min = WatchLook.touch).clickable(enabled = enabled, role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.heightIn(min = WatchLook.chip).clip(CircleShape).background(if (chosen) WatchLook.chosen else WatchLook.pill).padding(horizontal = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) { val ink = if (chosen) WatchLook.onChosen else if (enabled) White else WatchLook.dim
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.card)); Text(words, color = ink, style = WatchLook.button, maxLines = 1) } }

/** The bar of the tool that is in hand: under the picture on its page, over it in full screen. */
@Composable internal fun ToolBar(model: WatchModel, modifier: Modifier = Modifier) { val tools = model.tools; val strip = tools.strip ?: return; val playback = model.playback
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = WatchLook.edge).testTag("watch_tool_bar"), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
        when (strip) {
            ToolStrip.Loop -> { ToolButton(tools.loopFrom?.let { clock((it / 1000).toInt()) } ?: string(R.string.watch_loop_from), "watch_loop_from", chosen = tools.loopFrom != null) { tools.setFrom(playback.currentPositionMs()) }
                ToolButton(tools.loopTo?.let { clock((it / 1000).toInt()) } ?: string(R.string.watch_loop_to), "watch_loop_to", chosen = tools.loopTo != null) { tools.setTo(playback.currentPositionMs()) }
                if (tools.loops) { ToolButton(string(R.string.watch_loop_save), "watch_loop_save", WatchSigns.Load) { tools.sheet = ToolSheet.Part }; ToolButton(string(R.string.watch_loop_end), "watch_loop_end") { tools.endLoop() } } }
            ToolStrip.Frames -> { ToolButton(string(R.string.watch_frame_back), "watch_frame_back", WatchSigns.Previous) { tools.step(-1) }; ToolButton(string(R.string.watch_frame_on), "watch_frame_on", WatchSigns.Next) { tools.step(1) }
                ToolButton(string(R.string.watch_tool_picture), "watch_frame_picture", WatchSigns.Copy) { tools.picture() } }
        }
        Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_tool_close") { if (strip == ToolStrip.Loop) tools.endLoop(); tools.strip = null }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = White, modifier = Modifier.size(WatchLook.roundIcon)) }
    } }

/** For a few seconds after a jump: the way back to where the video was. */
@Composable internal fun JumpBackPill(model: WatchModel, modifier: Modifier) { val motion = LocalMotionPolicy.current; val back = model.tools.back; var last by remember { mutableStateOf(0L) }; if (back != null) last = back
    AnimatedVisibility(back != null, modifier, enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
        Row(Modifier.heightIn(min = WatchLook.touch).clickable(role = Role.Button) { model.tools.goBack() }.testTag("watch_jump_undo"), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.overPicture().padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
            Icon(WatchSigns.Again, null, tint = Color.White, modifier = Modifier.size(WatchLook.chipEdge)); Text(string(R.string.watch_back_to_x, clock((last / 1000).toInt())), color = Color.White, style = WatchLook.length) } } } }

/** The sheets of the tools, over everything else. */
@Composable internal fun ToolSheets(model: WatchModel) { val tools = model.tools; val which = tools.sheet ?: return; val video = model.video ?: return; val shut = { tools.sheet = null }
    when (which) {
        ToolSheet.Mark -> { val at = remember { model.playback.currentPositionMs() }; EditWords(string(R.string.watch_mark_at_x, clock((at / 1000).toInt())), "", NOTE_LONGEST, needed = false, tag = "watch_mark_note", onClose = shut, hint = string(R.string.watch_mark_hint)) { shut(); tools.mark(at, it) } }
        ToolSheet.Marks -> WatchPanel(shut, full = true) { Text(string(R.string.watch_marks), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card)); Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = WatchLook.gap)) { tools.marked.sortedBy { it.atMs }.forEach { MarkRow(it, model, alone = true) { shut(); model.playback.seekTo(it.atMs) } } } }
        ToolSheet.Part -> PartSheet(video, model, shut)
        ToolSheet.Look -> LookSheet(model, shut)
        ToolSheet.Stop -> WatchPanel(shut) { Text(string(R.string.watch_tool_stop), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.gap))
            STOPS.forEach { count -> WatchChoiceRow(if (count == 0) string(R.string.watch_off) else quantity(R.plurals.watch_stop_n, count), tools.stopAfter == count, "watch_stop:$count") { shut(); tools.stopsAfter(count) } }; Box(Modifier.size(WatchLook.gap)) }
        ToolSheet.Channel -> ChannelSheet(video, model, shut)
    } }
private const val NOTE_LONGEST = 500; private val STOPS = listOf(0, 1, 2, 3, 5, 10)

/** How the channel of this video is watched, and how loud. */
@Composable private fun ChannelSheet(video: WatchVideo, model: WatchModel, onClose: () -> Unit) = WatchPanel(onClose, full = true) { val tools = model.tools; val manner = tools.manner(video.channelId); val name = video.channel.ifBlank { string(R.string.watch_this_channel) }
    Text(name, color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card))
    SetTurn(string(R.string.watch_channel_keeps), string(R.string.watch_channel_keeps_help), manner != null, true, "watch_channel_keeps") { tools.remembers(it) }
    if (manner != null) Text(listOfNotNull(manner.speed?.let(::playbackSpeedLabel), manner.quality?.let { if (it == 0) string(qualityOf(0).labelRes) else "${it}p" }, manner.captions?.let { string(if (it) R.string.watch_with_captions else R.string.watch_without_captions) }).joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.gap).testTag("watch_channel_kept"))
    Slides(string(if (manner != null) R.string.watch_channel_loud else R.string.watch_video_loud), tools.loud, 0f..2f, "${(tools.loud * 100).roundToInt()}%", "watch_channel_loud") { tools.loudness(if (it in .96f..1.04f) 1f else (it * 20).roundToInt() / 20f) }
    Box(Modifier.size(WatchLook.under)) }

/** A named slider with what it stands at. */
@Composable internal fun Slides(name: String, value: Float, range: ClosedFloatingPointRange<Float>, said: String, tag: String, onChange: (Float) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset, vertical = WatchLook.badgePadH)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(name, color = White, style = WatchLook.menu, modifier = Modifier.weight(1f)); Text(said, color = WatchLook.dim, style = WatchLook.button, modifier = Modifier.testTag("$tag:said")) }
    CapsuleSlider(value, onChange, range, Modifier.fillMaxWidth().testTag(tag), haptics = SliderHaptics.Intensity, label = name, spokenValue = said, tint = WatchLook.accent) }

@Composable private fun LookSheet(model: WatchModel, onClose: () -> Unit) = WatchPanel(onClose) { val tools = model.tools
    Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.gap)) {
        ToolButton(string(R.string.watch_look_mirror), "watch_look_mirror", WatchSigns.Swap, tools.mirrored) { tools.mirrored = !tools.mirrored }
        ToolButton(string(R.string.watch_look_turn), "watch_look_turn", WatchSigns.Again, tools.quarters != 0) { tools.quarters = (tools.quarters + 1) % 4 }
        if (tools.look != null) ToolButton(string(R.string.watch_look_plain), "watch_look_plain") { tools.plainLook() } }
    @Composable fun one(name: Int, value: Float, tag: String, onChange: (Float) -> Unit) = Slides(string(name), value, -1f..1f, "${if (value > 0) "+" else ""}${(value * 100).roundToInt()}", tag) { onChange(if (it in -.04f..(.04f)) 0f else (it * 50).roundToInt() / 50f) }
    one(R.string.watch_look_light, tools.light, "watch_look_light") { tools.light = it }; one(R.string.watch_look_contrast, tools.contrast, "watch_look_contrast") { tools.contrast = it }
    one(R.string.watch_look_colour, tools.colour, "watch_look_colour") { tools.colour = it }; one(R.string.watch_look_warmth, tools.warmth, "watch_look_warmth") { tools.warmth = it }
    Box(Modifier.size(WatchLook.gap)) }

/** A part of [video] as a file: as a video, as its sound, or as a picture that moves. */
@Composable private fun PartSheet(video: WatchVideo, model: WatchModel, onClose: () -> Unit) = WatchPanel(onClose, full = true) { val context = LocalContext.current; val tools = model.tools; val length = model.playback.state.durationMs.coerceAtLeast(PART_LEAST)
    var from by remember { mutableLongStateOf(tools.loopFrom ?: model.playback.currentPositionMs().coerceIn(0, length - PART_LEAST)) }; var to by remember { mutableLongStateOf(tools.loopTo ?: (from + PART_FIRST).coerceAtMost(length)) }; var kind by remember { mutableStateOf(PartAs.Video) }
    fun first(ms: Long) { from = ms.coerceIn(0, length - PART_LEAST); if (to < from + PART_LEAST) to = (from + PART_FIRST).coerceAtMost(length) }
    fun last(ms: Long) { to = ms.coerceIn(PART_LEAST, length); if (from > to - PART_LEAST) from = (to - PART_FIRST).coerceAtLeast(0) }
    Text(string(R.string.watch_tool_part), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card))
    PartEnd(string(R.string.watch_part_from), from, model, "watch_part_from", ::first); PartEnd(string(R.string.watch_part_to), to, model, "watch_part_to", ::last)
    Row(Modifier.padding(horizontal = WatchLook.edge).padding(top = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { PartAs.entries.forEach { one -> if (one != PartAs.Moving || !ownServer(video.id)) ToolButton(string(one.label), "watch_part_as:${one.name}", chosen = kind == one) { kind = one } } }
    val short = kind == PartAs.Moving && to - from > GIF_MOST_MS
    Text(if (short) string(R.string.watch_part_gif_most, (GIF_MOST_MS / 1000).toInt()) else string(R.string.watch_part_long_x, clock(((to - from) / 1000).toInt())), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap).testTag("watch_part_long"))
    Row(Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.inset)) { PillAction(WatchSigns.Load, string(R.string.save), "watch_part_save", light = true) { uiHaptic(HapticCue.Confirm); onClose()
        keepPart(context, video, KeptCut(from, if (kind == PartAs.Moving) minOf(to, from + GIF_MOST_MS) else to, kind == PartAs.Moving), when (kind) { PartAs.Sound -> 0; PartAs.Moving -> 480; PartAs.Video -> KeepCopy.high(context) ?: 1080 }, model) } } }
private enum class PartAs(val label: Int) { Video(R.string.keep_video), Sound(R.string.keep_audio), Moving(R.string.watch_part_gif) }
private const val PART_LEAST = 1_000L; private const val PART_FIRST = 15_000L

@Composable private fun PartEnd(name: String, at: Long, model: WatchModel, tag: String, onChange: (Long) -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
    Text(name, color = White, style = WatchLook.menu, modifier = Modifier.weight(1f).padding(start = WatchLook.badgePadH))
    ToolButton("−1", "$tag:less") { onChange(at - 1_000) }; Text(clock((at / 1000).toInt()), color = White, style = WatchLook.name, modifier = Modifier.testTag("$tag:at")); ToolButton("+1", "$tag:more") { onChange(at + 1_000) }
    ToolButton(string(R.string.watch_part_here), "$tag:here") { onChange(model.playback.currentPositionMs()) } }

/** Makes a file of its own out of a part of [video]. */
internal fun keepPart(context: android.content.Context, video: WatchVideo, cut: KeptCut, high: Int, model: WatchModel) { val one = video.toKeep(high).outside(high, cut).copy(title = "${video.title} (${clock((cut.fromMs / 1000).toInt())}–${clock((cut.toMs / 1000).toInt())})", seconds = (cut.lengthMs / 1000).toInt().coerceAtLeast(1))
    Keeping.add(context, listOf(one)); model.notice(string(if (Keeping.waitsForWifi(context)) R.string.keep_began_wifi else R.string.watch_part_began)) }

/** A kept moment: its picture, its time and what was written. [alone]: all are of one video, whose name need not be said. */
@Composable internal fun MarkRow(mark: MomentMark, model: WatchModel, alone: Boolean = false, onOpen: () -> Unit) { var edits by remember { mutableStateOf(false) }; val time = clock((mark.atMs / 1000).toInt())
    if (edits) EditWords(string(R.string.watch_mark_at_x, time), mark.note, NOTE_LONGEST, needed = false, tag = "watch_mark_edit", onClose = { edits = false }, hint = string(R.string.watch_mark_hint)) { edits = false; model.tools.write(mark.copy(note = it)) }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgePadH).testTag("watch_mark:${mark.id}"), Arrangement.spacedBy(WatchLook.rowGap), Alignment.CenterVertically) {
        if (!alone) Box(Modifier.width(WatchLook.sheetPicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.rowCorner))) { WatchStill(mark.video.id, Modifier.fillMaxSize(), large = false) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(time, color = WatchLook.accent, style = WatchLook.button); if (mark.note.isNotBlank()) Text(mark.note, color = White, style = WatchLook.body); if (!alone) Text(shownTitle(mark.video.id, mark.video.title), color = WatchLook.dim, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        WatchRound(WatchSigns.Pencil, string(R.string.watch_mark_edit), "watch_mark_pencil:${mark.id}") { edits = true }; WatchRound(WatchSigns.Bin, string(R.string.delete), "watch_mark_bin:${mark.id}") { uiHaptic(HapticCue.Remove); model.tools.drop(mark) } } }

/** Every kept moment, the newest first. */
@Composable internal fun WatchMarksScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val list = rememberLazyListState()
    val marks by produceState<List<MomentMark>?>(null, model.owner, model.store.revision) { value = withContext(Dispatchers.IO) { runCatching { model.tools.marks() }.getOrDefault(emptyList()) } }
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_marks), "watch_marks_top", nav::back) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_marks"), list, under) { val all = marks ?: return@LazyColumn
        if (all.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_marks_none), Modifier.padding(horizontal = WatchLook.edge)) }
        items(all, { it.id }) { Box(arrives()) { MarkRow(it, model) { model.play(it.video, it.atMs.coerceAtLeast(1)) } } } } } }
